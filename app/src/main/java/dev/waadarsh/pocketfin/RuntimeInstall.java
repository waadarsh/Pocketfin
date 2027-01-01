package dev.waadarsh.pocketfin;

import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Replaces the runtime without ever being without a working one. The new runtime is unpacked beside
 * the live one and takes its place with two renames; until then the live one is not touched.
 *
 * <p>The folders say how far an interrupted install got, so no journal is needed. The second rename
 * is the point of no return:
 * <ul>
 * <li>a staging folder: not finished, so it is removed and the previous runtime, if it had already
 * been moved aside, is put back;</li>
 * <li>a previous runtime and no staging folder: the new one is in place, so it is marked as
 * installed and the previous one removed.</li>
 * </ul>
 *
 * <p>A new runtime of the same Jellyfin version is on trial until the server has started on it: the
 * previous one is kept, and comes back after {@link #FAILED_STARTS} failed starts. Across Jellyfin
 * versions it does not, because the newer server may already have changed the database.
 *
 * <p>Only the runtime folders and their marker files are touched. Jellyfin's data, settings and
 * cache are elsewhere, in the home folder. Not thread safe: the caller holds its own lock.
 */
final class RuntimeInstall {

    private static final String TAG = "RuntimeInstall";
    /** Inside the runtime: the name of the marker that says it is installed. */
    static final String MARKER_NOTE = ".pocketfin-runtime";
    static final String MARKER_PREFIX = ".jellyfin_initialized_";

    /** Fills an empty folder with a complete runtime, or throws. */
    interface Unpacker {
        void unpack(File dir) throws Exception;
    }

    static final int FAILED_STARTS = 2;

    private final File filesDir;
    private final File live;
    final File staging;
    final File previous;
    /** Present while the new runtime is on trial; holds the number of failed starts. */
    final File trial;
    private final File discarded;

    RuntimeInstall(File filesDir, File live) {
        this.filesDir = filesDir;
        this.live = live;
        this.staging = new File(filesDir, "runtime-staging");
        this.previous = new File(filesDir, "runtime-previous");
        this.trial = new File(filesDir, "runtime-trial");
        this.discarded = new File(filesDir, "runtime-discarded");
    }

    boolean hasLeftovers() {
        return exists(staging) || exists(discarded) || exists(previous) && !onTrial();
    }

    /** Puts back or finishes what an interrupted install left. Only renames, apart from a stub. */
    void recover() throws IOException {
        if (!exists(previous)) {
            trial.delete();
            return;
        }
        // Only the new runtime carries the note; a bare folder at the live path must not cost the previous one
        if ((onTrial() || !exists(staging)) && new File(live, MARKER_NOTE).isFile()) {
            commit();
            return;
        }
        // Whatever is at the live path now was made after the runtime was moved aside
        delete(live);
        rename(previous, live);
        trial.delete();
        Log.i(TAG, "Put the previous runtime back after an interrupted install");
    }

    /** Removes what is no longer needed. Call only after {@link #recover()} has succeeded. */
    void clean() throws IOException {
        delete(staging);
        delete(discarded);
        if (!onTrial()) delete(previous);
    }

    boolean onTrial() {
        return trial.isFile() && exists(previous);
    }

    /** The server started on the new runtime, so the previous one is not needed any more. */
    void confirm() throws IOException {
        if (!trial.isFile()) return;
        if (!trial.delete()) throw new IOException("Could not remove " + trial);
        delete(previous);
    }

    /**
     * The server did not start. True if that put the previous runtime back. The new one is then
     * counted as installed, so it is not unpacked again until an update brings another.
     */
    boolean failedStart() throws IOException {
        if (!onTrial()) return false;
        int failures = 1;
        try {
            failures += Integer.parseInt(text(trial).trim());
        } catch (NumberFormatException e) {
            Log.w(TAG, "Unreadable trial count");
        }
        if (failures < FAILED_STARTS) {
            write(trial, String.valueOf(failures));
            return false;
        }
        // Renames only; what is set aside is removed at the next start
        delete(discarded);
        if (exists(live)) rename(live, discarded);
        rename(previous, live);
        trial.delete();
        return true;
    }

    /** The Jellyfin version a marker names, or null. */
    static String jellyfinOf(String marker) {
        if (marker == null || !marker.startsWith(MARKER_PREFIX + "runtime-")) return null;
        String rest = marker.substring((MARKER_PREFIX + "runtime-").length());
        int dash = rest.lastIndexOf('-');
        return dash > 0 ? rest.substring(0, dash) : null;
    }

    private static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Unpacks a new runtime and puts it in place of the live one. On failure the live one is as it
     * was. {@code kept} are files under the runtime folder that are the person's choice.
     */
    void install(String marker, Unpacker unpacker, String... kept) throws Exception {
        recover();
        clean();
        // A runtime still on trial is not worth keeping: the one before it is
        boolean replacingTrial = onTrial();
        try {
            if (!staging.mkdirs()) throw new IOException("Could not create " + staging);
            unpacker.unpack(staging);
            for (String path : kept) {
                if (!new File(live, path).isFile()) continue;
                File copy = new File(staging, path);
                copy.getParentFile().mkdirs();
                if (!copy.isFile() && !copy.createNewFile()) throw new IOException("Could not create " + copy);
            }
            Files.write(new File(staging, MARKER_NOTE).toPath(), marker.getBytes(StandardCharsets.UTF_8));
            flush();
            if (replacingTrial) {
                rename(live, discarded);
                rename(staging, live);
                write(trial, "0");
            } else {
                File old = new File(live, MARKER_NOTE);
                String before = old.isFile() ? jellyfinOf(text(old).trim()) : null;
                if (before != null && before.equals(jellyfinOf(marker))) write(trial, "0");
                else trial.delete();
                swap();
            }
        } finally {
            if (exists(staging)) {
                // Moved aside but not replaced: put it back now rather than at the next start
                try {
                    recover();
                    delete(staging);
                } catch (IOException e) {
                    Log.w(TAG, "Could not clean up after a failed install: " + e.getMessage());
                }
            }
        }
        commit();
    }

    private void swap() throws IOException {
        if (exists(live)) rename(live, previous);
        rename(staging, live);
    }

    /** Marks the live runtime as installed, then removes the one it replaced. */
    private void commit() throws IOException {
        File note = new File(live, MARKER_NOTE);
        if (note.isFile()) {
            String marker = new String(Files.readAllBytes(note.toPath()), StandardCharsets.UTF_8).trim();
            if (!marker.startsWith(MARKER_PREFIX) || marker.contains("/")) {
                throw new IOException("Unreadable runtime note in " + note);
            }
            File[] files = filesDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.getName().startsWith(MARKER_PREFIX) && !file.getName().equals(marker)) file.delete();
                }
            }
            File wanted = new File(filesDir, marker);
            if (!wanted.isFile() && !wanted.createNewFile()) throw new IOException("Could not create " + wanted);
        }
        try {
            delete(discarded);
            if (!onTrial()) delete(previous);
        } catch (IOException e) {
            // Only takes space; the next start tries again
            Log.w(TAG, e.getMessage());
        }
    }

    /** Gets the new files onto storage before the old ones can be removed. */
    private static void flush() {
        try {
            Runtime.getRuntime().exec("sync").waitFor();
        } catch (IOException e) {
            Log.w(TAG, "Could not flush to storage: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean exists(File file) {
        return file.exists() || Files.isSymbolicLink(file.toPath());
    }

    private static void rename(File from, File to) throws IOException {
        if (!from.renameTo(to)) throw new IOException("Could not rename " + from + " to " + to);
    }

    /** Removes a file or folder. A link is removed itself; what it points to is never entered. */
    static void delete(File file) throws IOException {
        if (!Files.isSymbolicLink(file.toPath())) {
            if (!file.exists()) return;
            if (file.isDirectory()) {
                file.setWritable(true, false);
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) delete(child);
                }
            }
        }
        if (!file.delete() && exists(file)) {
            file.setWritable(true, false);
            if (!file.delete() && exists(file)) throw new IOException("Could not remove " + file);
        }
    }
}
