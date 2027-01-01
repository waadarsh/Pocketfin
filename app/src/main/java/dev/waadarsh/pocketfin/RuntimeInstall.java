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

    private final File filesDir;
    private final File live;
    final File staging;
    final File previous;

    RuntimeInstall(File filesDir, File live) {
        this.filesDir = filesDir;
        this.live = live;
        this.staging = new File(filesDir, "runtime-staging");
        this.previous = new File(filesDir, "runtime-previous");
    }

    boolean hasLeftovers() {
        return exists(staging) || exists(previous);
    }

    /** Puts back or finishes what an interrupted install left. Only renames, apart from a stub. */
    void recover() throws IOException {
        if (!exists(previous)) return;
        // Only the new runtime carries the note; a bare folder at the live path must not cost the previous one
        if (!exists(staging) && new File(live, MARKER_NOTE).isFile()) {
            commit();
            return;
        }
        // Whatever is at the live path now was made after the runtime was moved aside
        delete(live);
        rename(previous, live);
        Log.i(TAG, "Put the previous runtime back after an interrupted install");
    }

    /** Removes what is no longer needed. Call only after {@link #recover()} has succeeded. */
    void clean() throws IOException {
        delete(staging);
        delete(previous);
    }

    /**
     * Unpacks a new runtime and puts it in place of the live one. On failure the live one is as it
     * was. {@code kept} are files under the runtime folder that are the person's choice.
     */
    void install(String marker, Unpacker unpacker, String... kept) throws Exception {
        recover();
        clean();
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
            swap();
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
            delete(previous);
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
