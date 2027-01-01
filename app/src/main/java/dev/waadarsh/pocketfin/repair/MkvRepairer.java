package dev.waadarsh.pocketfin.repair;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rewrites one MKV without re-encoding. The new file is written beside the original, compared with
 * it, and only then renamed over it. Until that rename, which is atomic, the original is not touched.
 */
public final class MkvRepairer {

    /** What FFmpeg and ffprobe said. */
    public static final class Output {
        final int exit;
        final String out;
        final String err;

        public Output(int exit, String out, String err) {
            this.exit = exit;
            this.out = out;
            this.err = err;
        }
    }

    public interface Runner {
        /** Runs the program to its end. */
        Output run(List<String> command) throws IOException, InterruptedException;

        /** Kills what is running, and anything started later. Safe from any thread. */
        void cancel();

        boolean cancelled();
    }

    public enum Stage { READING, REWRITING, CHECKING }

    public interface Progress {
        /** {@code written} is the file being written during {@link Stage#REWRITING}, else null. */
        void stage(Stage stage, File written);
    }

    /** Why a file was left as it was. */
    public static final class Failed extends Exception {
        Failed(String message) {
            super(message);
        }
    }

    public static final class Cancelled extends Exception {}

    /** Ours alone: hidden from Jellyfin, and safe to delete when nothing is being repaired. */
    static final String TEMP_PREFIX = ".pocketfin-repair-";
    static final String TEMP_SUFFIX = ".tmp";

    private static final long SPARE_BYTES = 64L * 1024 * 1024;
    private static final double DURATION_SLACK_SECONDS = 2;
    /** What FFmpeg says when it had to skip over or give up on part of a file. */
    private static final String[] DAMAGE = {
            "invalid as first byte", "ended prematurely", "read error", "error reading",
            "exceeds containing", "exceeds max length", "truncat", "corrupt", "i/o error",
    };

    interface Space {
        long free(File folder);
    }

    private final String ffmpeg;
    private final String ffprobe;
    private final Runner runner;
    private final Space space;

    public MkvRepairer(String ffmpeg, String ffprobe, Runner runner) {
        this(ffmpeg, ffprobe, runner, File::getUsableSpace);
    }

    MkvRepairer(String ffmpeg, String ffprobe, Runner runner, Space space) {
        this.ffmpeg = ffmpeg;
        this.ffprobe = ffprobe;
        this.runner = runner;
        this.space = space;
    }

    static long spaceNeeded(long size) {
        return size + size / 20 + SPARE_BYTES;
    }

    /** Returns normally only when the original has been replaced by a checked copy. */
    public void repair(File original, Progress progress) throws Failed, Cancelled {
        File folder = original.getAbsoluteFile().getParentFile();
        long size = original.length();
        long modified = original.lastModified();
        MkvInspector.Report before = MkvInspector.inspect(original);
        if (before.status != MkvInspector.Status.NEEDS_REPAIR) throw new Failed(before.reason);
        if (space.free(folder) < spaceNeeded(size)) {
            throw new Failed("Not enough free space. A copy of the file is made first");
        }

        File temp = null;
        try {
            temp = File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, folder);
            stopIfCancelled();
            progress.stage(Stage.READING, null);
            JSONObject source = probe(original);

            progress.stage(Stage.REWRITING, temp);
            Output rewrite = run(Arrays.asList(ffmpeg, "-nostdin", "-hide_banner", "-v", "error", "-y",
                    "-i", original.getAbsolutePath(),
                    "-map", "0", "-c", "copy", "-map_metadata", "0", "-map_chapters", "0",
                    "-f", "matroska", temp.getAbsolutePath()));
            if (rewrite.exit != 0) throw new Failed("FFmpeg could not rewrite it: " + lastLine(rewrite.err));
            rejectDamage(rewrite.err);

            progress.stage(Stage.CHECKING, null);
            MkvInspector.Report after = MkvInspector.inspect(temp);
            if (after.status != MkvInspector.Status.HEALTHY) {
                throw new Failed("The new copy still does not seek properly: " + after.reason);
            }
            String difference = difference(source, probe(temp));
            if (difference != null) throw new Failed("The new copy does not match: " + difference);
            try (RandomAccessFile written = new RandomAccessFile(temp, "rw")) {
                written.getFD().sync();
            }

            stopIfCancelled();
            if (original.length() != size || original.lastModified() != modified) {
                throw new Failed("The file changed during the repair");
            }
            Files.move(temp.toPath(), original.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | JSONException e) {
            throw new Failed("Could not repair: " + e.getMessage());
        } finally {
            if (temp != null && temp.exists()) temp.delete();
        }
    }

    private void stopIfCancelled() throws Cancelled {
        if (runner.cancelled()) throw new Cancelled();
    }

    private Output run(List<String> command) throws IOException, Cancelled {
        stopIfCancelled();
        try {
            Output output = runner.run(command);
            stopIfCancelled();
            return output;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Cancelled();
        }
    }

    /** Reads the whole file, counting every packet. */
    private JSONObject probe(File file) throws IOException, JSONException, Failed, Cancelled {
        Output output = run(Arrays.asList(ffprobe, "-v", "error", "-count_packets", "-print_format", "json",
                "-show_format", "-show_streams", "-show_chapters", file.getAbsolutePath()));
        if (output.exit != 0) throw new Failed("It cannot be read through: " + lastLine(output.err));
        rejectDamage(output.err);
        return new JSONObject(output.out);
    }

    private static void rejectDamage(String errors) throws Failed {
        String lower = errors.toLowerCase(Locale.ROOT);
        for (String sign : DAMAGE) {
            if (lower.contains(sign)) {
                throw new Failed("The file is damaged, and a rewrite could lose part of it");
            }
        }
    }

    private static String lastLine(String text) {
        String[] lines = text.trim().split("\n");
        String last = lines[lines.length - 1].trim();
        return last.isEmpty() ? "no reason given" : last;
    }

    /** The first thing the copy has lost or changed, or null when nothing has. */
    static String difference(JSONObject source, JSONObject copy) throws JSONException {
        JSONArray from = source.getJSONArray("streams");
        JSONArray to = copy.getJSONArray("streams");
        if (from.length() == 0) return "no tracks were found";
        if (from.length() != to.length()) return "it has " + to.length() + " tracks instead of " + from.length();
        for (int i = 0; i < from.length(); i++) {
            JSONObject a = from.getJSONObject(i);
            JSONObject b = to.getJSONObject(i);
            String track = "track " + (i + 1);
            if (!describe(a).equals(describe(b))) return track + " changed";
            if (!sideData(b).containsAll(sideData(a))) return track + " lost HDR or other extra data";
            if (!picture(a) && !a.optString("nb_read_packets").equals(b.optString("nb_read_packets"))) {
                return track + " is missing data";
            }
        }
        if (length(source.optJSONArray("chapters")) != length(copy.optJSONArray("chapters"))) {
            return "chapters are missing";
        }
        double before = duration(source);
        double after = duration(copy);
        if (after <= 0) return "it has no duration";
        if (before > 0 && Math.abs(before - after) > DURATION_SLACK_SECONDS) return "the duration changed";
        return null;
    }

    /** Cover pictures and fonts: attached, not played, so they have no packets to count. */
    private static boolean picture(JSONObject stream) {
        JSONObject disposition = stream.optJSONObject("disposition");
        return "attachment".equals(stream.optString("codec_type"))
                || disposition != null && disposition.optInt("attached_pic") == 1;
    }

    private static String describe(JSONObject stream) {
        StringBuilder text = new StringBuilder();
        for (String key : new String[]{"codec_type", "codec_name", "width", "height", "channels", "sample_rate"}) {
            text.append(stream.optString(key)).append('|');
        }
        JSONObject tags = stream.optJSONObject("tags");
        String language = tags == null ? "" : tags.optString("language");
        text.append("und".equals(language) ? "" : language).append('|');
        JSONObject disposition = stream.optJSONObject("disposition");
        if (disposition != null) {
            text.append(disposition.optInt("default")).append(disposition.optInt("forced"));
        }
        return text.toString();
    }

    private static Set<String> sideData(JSONObject stream) {
        Set<String> types = new HashSet<>();
        JSONArray list = stream.optJSONArray("side_data_list");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject entry = list.optJSONObject(i);
            if (entry != null) types.add(entry.optString("side_data_type"));
        }
        return types;
    }

    private static int length(JSONArray array) {
        return array == null ? 0 : array.length();
    }

    private static double duration(JSONObject probe) {
        JSONObject format = probe.optJSONObject("format");
        return format == null ? 0 : format.optDouble("duration", 0);
    }

    /**
     * Every MKV under the folders, except hidden ones, links and anything under {@code excluded}.
     * With {@code clean}, also removes copies left behind by a repair that was interrupted.
     */
    static List<File> find(List<File> roots, File excluded, boolean clean) {
        List<File> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (File root : roots) walk(root, excluded, clean, seen, found);
        return found;
    }

    private static void walk(File folder, File excluded, boolean clean, Set<String> seen, List<File> found) {
        try {
            String path = folder.getCanonicalPath();
            String skip = excluded.getCanonicalPath();
            if (path.equals(skip) || path.startsWith(skip + File.separator) || !seen.add(path)) return;
        } catch (IOException e) {
            return;
        }
        File[] children = folder.listFiles();
        if (children == null) return;
        Arrays.sort(children);
        for (File child : children) {
            String name = child.getName();
            if (Files.isSymbolicLink(child.toPath())) continue;
            if (child.isDirectory()) {
                if (!name.startsWith(".")) walk(child, excluded, clean, seen, found);
            } else if (name.startsWith(TEMP_PREFIX) && name.endsWith(TEMP_SUFFIX)) {
                if (clean) child.delete();
            } else if (!name.startsWith(".") && name.toLowerCase(Locale.ROOT).endsWith(".mkv")
                    && seen.add(child.getAbsolutePath())) {
                found.add(child);
            }
        }
    }
}
