package com.fishbowl.app;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Android only lets an app targeting 29 or higher start programs that came inside its APK. The
 * programs the server needs are packaged as lib*.so, which Android unpacks into the native library
 * folder, and are linked from the places the bundle expects them.
 */
public final class ServerPrograms {
    private static final String TAG = "ServerPrograms";

    /** Place under $PREFIX and the packaged file behind it. */
    static final String[][] LINKS = {
            {"opt/jellyfin/bin/ffmpeg.bin", "libffmpeg.so"},
            {"opt/jellyfin/bin/ffprobe.bin", "libffprobe.so"},
            {"opt/jellyfin/bin/ffmpeg", "libffmpegsh.so"},     // video chip launcher script
            {"opt/jellyfin/bin/ffprobe", "libffprobesh.so"},
    };

    private ServerPrograms() {}

    /** The native library folder moves with every app update, so this runs before every start. */
    public static void link(Context context) {
        link(TermuxConstants.TERMUX_PREFIX_DIR, new File(context.getApplicationInfo().nativeLibraryDir),
                (target, link) -> Os.symlink(target, link.getAbsolutePath()));
    }

    static void link(File prefixDir, File nativeDir, VideoChip.Linker linker) {
        for (String[] entry : LINKS) {
            File link = new File(prefixDir, entry[0]);
            if (!link.getParentFile().isDirectory()) continue; // bundle not unpacked yet
            try {
                link.delete(); // also removes a link left by the previous install
                linker.link(new File(nativeDir, entry[1]).getAbsolutePath(), link);
            } catch (Exception e) {
                Log.w(TAG, "Could not link " + link + ": " + e.getMessage());
            }
        }
    }

    /** Ends a server of ours that outlived the app process, and then what it was running. */
    public static void killLeftoverServer() {
        List<Integer> servers = serverProcesses();
        for (int pid : servers) android.os.Process.killProcess(pid);
        // Its programs are orphans only once it has gone
        for (int waited = 0; waited < 20 && !servers.isEmpty() && !serverProcesses().isEmpty(); waited++) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        killOrphanedTranscoders();
    }

    /** One process as /proc shows it. */
    static final class Running {
        final int parent;
        final String cmdline;

        Running(int parent, String cmdline) {
            this.parent = parent;
            this.cmdline = cmdline;
        }
    }

    /**
     * Ends FFmpeg, ffprobe and their helpers left behind by a server that has died. Android only
     * shows us our own processes, and one of these whose parent is still there is left alone.
     */
    public static void killOrphanedTranscoders() {
        Map<Integer, Running> running = new HashMap<>();
        File[] processes = new File("/proc").listFiles();
        if (processes == null) return;
        for (File process : processes) {
            try {
                int pid = Integer.parseInt(process.getName());
                if (pid == android.os.Process.myPid()) {
                    running.put(pid, new Running(0, ""));
                    continue;
                }
                String stat = readStart(new File(process, "stat"));
                int parent = Integer.parseInt(stat.substring(stat.lastIndexOf(')') + 2).split(" ")[1]);
                running.put(pid, new Running(parent, readStart(new File(process, "cmdline"))));
            } catch (Exception ignored) {
                // not a process folder, or it has already exited
            }
        }
        for (int pid : orphanedTranscoders(running)) {
            Log.i(TAG, "Ending a leftover transcoding process " + pid);
            android.os.Process.killProcess(pid);
        }
    }

    /** The orphans among our transcoding programs, and everything they started. */
    static Set<Integer> orphanedTranscoders(Map<Integer, Running> running) {
        Set<Integer> found = new HashSet<>();
        for (Map.Entry<Integer, Running> entry : running.entrySet()) {
            int parent = entry.getValue().parent;
            boolean orphan = parent == 1 || !running.containsKey(parent);
            if (orphan && isTranscoder(entry.getValue().cmdline)) found.add(entry.getKey());
        }
        boolean added = !found.isEmpty();
        while (added) {
            added = false;
            for (Map.Entry<Integer, Running> entry : running.entrySet()) {
                if (found.contains(entry.getValue().parent)) added |= found.add(entry.getKey());
            }
        }
        return found;
    }

    /** Jellyfin's FFmpeg or ffprobe, the launcher script in front of it, or {@link VideoPipe}. */
    static boolean isTranscoder(String cmdline) {
        String[] args = cmdline.split("\0");
        for (int i = 0; i < args.length; i++) {
            // The program itself, or the script a shell was given
            if ((i == 0 || (i == 1 && args[0].endsWith("sh")))
                    && args[i].matches(".*/opt/jellyfin/bin/ff(mpeg|probe)(\\.bin)?")) return true;
            if (args[i].equals("com.fishbowl.app.VideoPipe")) return true;
        }
        return false;
    }

    private static String readStart(File file) throws java.io.IOException {
        byte[] buffer = new byte[4096];
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            int length = in.read(buffer);
            return new String(buffer, 0, Math.max(0, length));
        }
    }

    public static boolean hasServerProcess() {
        return !serverProcesses().isEmpty();
    }

    /** Android only shows us our own processes, so another app's server is never in this list. */
    private static List<Integer> serverProcesses() {
        List<Integer> found = new ArrayList<>();
        File[] processes = new File("/proc").listFiles();
        if (processes == null) return found;
        for (File process : processes) {
            try {
                int pid = Integer.parseInt(process.getName());
                if (pid == android.os.Process.myPid()) continue;
                if (readStart(new File(process, "cmdline")).contains("jellyfin.dll")) found.add(pid);
            } catch (Exception ignored) {
                // not a process folder, or it has already exited
            }
        }
        return found;
    }

    /** The command that runs a .NET program: our launcher, the runtime folder, the host library. */
    public static List<String> dotnet(Context context, File prefixDir, File program) {
        File root = new File(prefixDir, "lib/dotnet");
        return new ArrayList<>(Arrays.asList(
                new File(context.getApplicationInfo().nativeLibraryDir, "libdotnethost.so").getAbsolutePath(),
                root.getAbsolutePath(),
                new File(newestHost(new File(root, "host/fxr")), "libhostfxr.so").getAbsolutePath(),
                program.getAbsolutePath()));
    }

    static File newestHost(File fxrDir) {
        String[] versions = fxrDir.list();
        String newest = "";
        if (versions != null) {
            for (String version : versions) {
                if (newest.isEmpty() || compareVersions(version, newest) > 0) newest = version;
            }
        }
        return new File(fxrDir, newest);
    }

    private static int compareVersions(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int diff = number(x, i) - number(y, i);
            if (diff != 0) return diff;
        }
        return 0;
    }

    private static int number(String[] parts, int index) {
        if (index >= parts.length) return 0;
        try {
            return Integer.parseInt(parts[index]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
