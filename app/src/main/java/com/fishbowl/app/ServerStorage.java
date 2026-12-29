package com.fishbowl.app;

import android.net.TrafficStats;
import android.os.Process;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.nio.file.Files;
import java.util.Locale;

/**
 * What the server keeps on the phone, and clearing the parts that can be made again. Links are never
 * followed: the library folders are links to the owner's media.
 */
final class ServerStorage {

    /** Outgoing traffic above this, over the sample, means something is being streamed. */
    private static final long BUSY_BYTES_PER_SECOND = 50 * 1024;
    private static final long SAMPLE_MS = 3000;

    static final class Sizes {
        long database;
        long metadata;
        long artwork;
        long trickplay;
        long transcodes;
        long logs;

        long total() {
            return database + metadata + artwork + trickplay + transcodes + logs;
        }
    }

    private final File data;
    private final File cache;

    ServerStorage(File home) {
        data = new File(home, ".local/share/jellyfin");
        cache = new File(home, ".cache/jellyfin");
    }

    static ServerStorage ofThisPhone() {
        return new ServerStorage(TermuxConstants.TERMUX_HOME_DIR);
    }

    Sizes measure() {
        Sizes sizes = new Sizes();
        File db = new File(data, "data");
        File[] files = db.listFiles();
        if (files != null) {
            for (File file : files) {
                // The database, its journal files and Jellyfin's own copies of it
                if (file.getName().contains(".db")) sizes.database += size(file);
            }
        }
        sizes.trickplay = size(new File(db, "trickplay"));
        addMetadata(new File(data, "metadata"), sizes);
        sizes.transcodes = size(new File(cache, "transcodes"));
        sizes.logs = size(new File(data, "log"));
        return sizes;
    }

    /** Removes the pieces of past transcodes. Returns the bytes freed. */
    long clearTranscodes() {
        return deleteChildren(new File(cache, "transcodes"), null);
    }

    /** Removes the logs except the newest, which the server is writing. Returns the bytes freed. */
    long clearLogs() {
        File logs = new File(data, "log");
        File newest = null;
        File[] files = logs.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().startsWith("log_")
                        && (newest == null || file.lastModified() > newest.lastModified())) {
                    newest = file;
                }
            }
        }
        return deleteChildren(logs, newest);
    }

    /**
     * Whether something seems to be playing: a transcode is running, or the app is sending data.
     * Takes a few seconds; call off the main thread.
     */
    static boolean isPlaying() {
        if (VitalsReader.transcodeRunning()) return true;
        long before = TrafficStats.getUidTxBytes(Process.myUid());
        try {
            Thread.sleep(SAMPLE_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
        long after = TrafficStats.getUidTxBytes(Process.myUid());
        return isStreaming(after - before, SAMPLE_MS) || VitalsReader.transcodeRunning();
    }

    static boolean isStreaming(long sentBytes, long millis) {
        return millis > 0 && sentBytes * 1000 / millis >= BUSY_BYTES_PER_SECOND;
    }

    private static void addMetadata(File file, Sizes sizes) {
        if (Files.isSymbolicLink(file.toPath())) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) addMetadata(child, sizes);
        } else if (file.isFile()) {
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")
                    || name.endsWith(".webp") || name.endsWith(".svg")) {
                sizes.artwork += file.length();
            } else {
                sizes.metadata += file.length();
            }
        }
    }

    private static long size(File file) {
        if (Files.isSymbolicLink(file.toPath())) return 0;
        if (file.isFile()) return file.length();
        long total = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) total += size(child);
        }
        return total;
    }

    private static long deleteChildren(File folder, File keep) {
        long freed = 0;
        File[] children = folder.listFiles();
        if (children == null || Files.isSymbolicLink(folder.toPath())) return 0;
        for (File child : children) {
            if (child.equals(keep)) continue;
            if (child.isDirectory() && !Files.isSymbolicLink(child.toPath())) {
                freed += deleteChildren(child, null);
                child.delete();
            } else {
                long length = Files.isSymbolicLink(child.toPath()) ? 0 : child.length();
                if (child.delete()) freed += length;
            }
        }
        return freed;
    }
}
