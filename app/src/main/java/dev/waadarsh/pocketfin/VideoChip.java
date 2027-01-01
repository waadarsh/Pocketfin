package dev.waadarsh.pocketfin;

import android.content.Context;
import android.os.Build;
import android.system.Os;
import android.util.Log;


import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Transcoding on the phone's video chip. The bundled jellyfin-ffmpeg is built with MediaCodec
 * (.github/workflows/ffmpeg-build.yml on the ci/runtime-build branch), and a launcher script in
 * front of it picks the chip or software encoder and falls back to software.
 */
public final class VideoChip {
    private static final String TAG = "VideoChip";
    static final String SWITCH_FILE = "opt/jellyfin/use-video-chip";

    interface Linker {
        void link(String target, File link) throws Exception;
    }

    private VideoChip() {}

    /**
     * Lets Jellyfin send HEVC to players that take it, only while the chip makes it: HEVC on the
     * processor is very heavy. Jellyfin reads the file as it starts.
     */
    static void applyHevcOutput(File encodingXml, boolean allowed) throws IOException {
        if (!encodingXml.isFile()) return;
        String xml = MemoryProfile.readText(encodingXml);
        String wanted = String.valueOf(allowed);
        if (wanted.equals(MemoryProfile.read(xml, "AllowHevcEncoding"))) return;
        MemoryProfile.save(encodingXml, MemoryProfile.write(xml, "AllowHevcEncoding", wanted));
    }

    /** Present when HDR is converted without tone mapping; absent, the usual case, means with it. */
    static final String NO_TONEMAP_FILE = "opt/jellyfin/no-tonemap";

    public static boolean isToneMappingOn() {
        return !new File(AppPaths.PREFIX_DIR, NO_TONEMAP_FILE).exists();
    }

    /** Read by the launcher like the video chip switch. Jellyfin's own setting does not reach this. */
    public static boolean setToneMappingOn(boolean on) {
        return setFlag(NO_TONEMAP_FILE, !on);
    }

    public static boolean isSwitchedOn() {
        return new File(AppPaths.PREFIX_DIR, SWITCH_FILE).exists();
    }

    /** The launcher reads this file at the start of every transcode, so no restart is needed. */
    public static boolean setSwitchedOn(boolean on) {
        return setFlag(SWITCH_FILE, on);
    }

    private static boolean setFlag(String path, boolean present) {
        File flag = new File(AppPaths.PREFIX_DIR, path);
        try {
            if (present) return flag.exists() || flag.createNewFile();
            return !flag.exists() || flag.delete();
        } catch (IOException e) {
            Log.w(TAG, "Could not change " + flag + ": " + e.getMessage());
            return false;
        }
    }

    public static void deploy(Context context) {
        if (context == null) return;
        Linker linker = (target, link) -> Os.symlink(target, link.getAbsolutePath());
        deploy(AppPaths.PREFIX_DIR, new File("/system/lib64"), linker);
        copyGpuDriver(AppPaths.PREFIX_DIR, new File("/vendor/lib64/libOpenCL.so"));
        // Decoder tone mapping arrived with Android 12
        notePipe(AppPaths.PREFIX_DIR,
                Build.VERSION.SDK_INT >= 31 ? context.getApplicationInfo().sourceDir : null);
    }

    /**
     * Tells the launcher where the app's own code is, so it can run {@link VideoPipe} from it. The
     * path changes with every update, so it is written again at each deploy.
     */
    static void notePipe(File prefixDir, String apk) {
        File root = new File(prefixDir, "opt/jellyfin");
        if (!new File(root, "lib").isDirectory()) return;
        File note = new File(root, "video-pipe");
        try {
            if (apk == null) Files.deleteIfExists(note.toPath());
            else Files.write(note.toPath(), (apk + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "HDR conversion on the chips not set up: " + e.getMessage());
        }
    }

    /** Cheap when already done. */
    static void deploy(File prefixDir, File systemLibDir, Linker linker) {
        File root = new File(prefixDir, "opt/jellyfin");
        if (!new File(root, "lib").isDirectory()) return; // bundle not unpacked yet
        try {
            linkSystemLibraries(new File(prefixDir, "lib"), new File(root, "syslib"), systemLibDir, linker);
        } catch (Exception e) {
            Log.w(TAG, "Video chip transcoding not set up: " + e.getMessage());
        }
    }

    /**
     * The MediaCodec libraries need Android's own libEGL, libcrypto and so on. The bundle has
     * libraries of the same names that are found first, so the launcher lists these links ahead.
     */
    /**
     * Copies the phone's OpenCL driver for the launcher, so video can be resized on the graphics
     * chip. The bundle's own libOpenCL finds no driver, and Android will not let a program in the
     * app's storage load the vendor's file where it is. A copy in the app's storage is allowed.
     * It sits apart from the other libraries: the launcher adds it only for a resize it has tried.
     */
    static void copyGpuDriver(File prefixDir, File driver) {
        File root = new File(prefixDir, "opt/jellyfin");
        if (!new File(root, "lib").isDirectory() || !driver.exists()) return;
        File dir = new File(root, "gpulib");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not create " + dir);
            for (String name : new String[]{"libOpenCL.so", "libOpenCL.so.1"}) {
                // Written beside it and renamed, so a running FFmpeg never sees half a library
                File part = new File(dir, name + ".part");
                Files.copy(driver.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.move(part.toPath(), new File(dir, name).toPath(), StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Resizing on the graphics chip not set up: " + e.getMessage());
        }
    }

    private static void linkSystemLibraries(File bundleLibDir, File linkDir, File systemLibDir, Linker linker)
            throws Exception {
        if (!linkDir.isDirectory() && !linkDir.mkdirs()) throw new IOException("Could not create " + linkDir);
        String[] names = bundleLibDir.list();
        if (names == null) return;
        for (String name : names) {
            File system = new File(systemLibDir, name);
            if (!name.endsWith(".so") || !system.exists()) continue;
            File link = new File(linkDir, name);
            link.delete();
            linker.link(system.getAbsolutePath(), link);
        }
    }
}
