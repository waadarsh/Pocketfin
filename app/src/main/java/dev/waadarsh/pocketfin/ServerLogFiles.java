package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The server's log files. They can hold names of files and people, so nothing here keeps them. */
final class ServerLogFiles {

    /** How much of a file's end is shown; a log can reach 100 MB. */
    static final int SHOWN = 200 * 1024;
    /** A longer line is cut into pieces, which a screen can lay out. */
    private static final int LINE = 1000;

    private ServerLogFiles() {}

    static final class LogFile {
        String name;
        String modified;
        long size;
    }

    /** The end of a log, and whether there is more before it. */
    static final class Tail {
        final List<String> lines;
        final boolean cut;

        Tail(List<String> lines, boolean cut) {
            this.lines = lines;
            this.cut = cut;
        }
    }

    static List<LogFile> files(JSONArray items) throws JSONException {
        List<LogFile> files = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            LogFile file = new LogFile();
            file.name = item.getString("Name");
            file.modified = item.optString("DateModified");
            file.size = item.optLong("Size");
            files.add(file);
        }
        files.sort((a, b) -> b.modified.compareTo(a.modified));
        return files;
    }

    static ServerApi.Request read(String name) {
        return new ServerApi.Request("GET", ServerApi.query("/System/Logs/Log", "name", name), null);
    }

    /** The last {@code max} bytes of a stream, as whole lines where the start had to be cut. */
    static Tail tail(InputStream in, int max) throws IOException {
        byte[] ring = new byte[max];
        byte[] buffer = new byte[8192];
        long total = 0;
        for (int n; (n = in.read(buffer)) >= 0; ) {
            for (int done = 0; done < n; ) {
                int at = (int) (total % max);
                int part = Math.min(n - done, max - at);
                System.arraycopy(buffer, done, ring, at, part);
                done += part;
                total += part;
            }
        }
        boolean cut = total > max;
        byte[] bytes;
        if (cut) {
            int start = (int) (total % max);
            bytes = new byte[max];
            System.arraycopy(ring, start, bytes, 0, max - start);
            System.arraycopy(ring, 0, bytes, max - start, start);
        } else {
            bytes = Arrays.copyOf(ring, (int) total);
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        // The first line of a cut file is half a line
        if (cut && text.indexOf('\n') >= 0) text = text.substring(text.indexOf('\n') + 1);
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\r?\n")) {
            for (int i = 0; i < line.length(); i += LINE) {
                lines.add(line.substring(i, Math.min(i + LINE, line.length())));
            }
        }
        return new Tail(lines, cut);
    }
}
