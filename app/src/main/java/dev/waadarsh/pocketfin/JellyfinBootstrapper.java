package dev.waadarsh.pocketfin;

import android.content.Context;
import android.system.Os;
import android.util.Log;


import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import android.os.PowerManager;
import android.os.StatFs;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

public class JellyfinBootstrapper {

    private static final String TAG = "JellyfinBootstrapper";
    // Names the runtime this app carries (the tag in runtime/runtime.lock). After an update that changes it,
    // the marker on the phone no longer matches and the new runtime is unpacked; server data is not touched.
    static final String INITIALIZED_MARKER_FILE = RuntimeInstall.MARKER_PREFIX + "runtime-12.4.0-3";
    /** The runtime, as the pieces tools/pack-bootstrap.py makes. */
    private static final String ASSET_PREFIX = "jellyfin-bootstrap.tar.";
    private static final long MIN_REQUIRED_BYTES = 1000L * 1024L * 1024L; // ~1.0 GB minimum required free space
    /** With a runtime already there: the new one is unpacked beside it and takes about 265 MB. */
    private static final long MIN_REPLACING_BYTES = 600L * 1024L * 1024L;
    private static volatile String lastError = null;

    public interface ProgressCallback {
        void onProgress(String statusMessage, int percent);
    }

    public static String getLastError() {
        return lastError;
    }

    private static void setLastError(String error) {
        lastError = error;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int z = (63 - Long.numberOfLeadingZeros(bytes)) / 10;
        return String.format(java.util.Locale.US, "%.1f %cB", (double) bytes / (1L << (z * 10)), " KMGTPE".charAt(z));
    }

    private static final Object EXTRACT_LOCK = new Object();
    private static volatile Boolean isInitializedCached = null;
    /** True while a new runtime is being unpacked: the old one is still there, but on its way out. */
    private static volatile boolean installing = false;

    public static boolean isInitialized(Context context) {
        if (installing) return false;
        if (isInitializedCached != null && isInitializedCached) {
            return true;
        }
        File marker = new File(AppPaths.FILES_DIR, INITIALIZED_MARKER_FILE);
        File jellyfinDll = new File(AppPaths.PREFIX_DIR, "lib/jellyfin/jellyfin.dll");
        File dotnetBin = new File(AppPaths.PREFIX_DIR, "lib/dotnet/dotnet");
        File ffmpegBin = new File(AppPaths.PREFIX_DIR, "opt/jellyfin/bin/ffmpeg");
        // An app update moves the packaged programs, so point the links at them before looking
        if (context != null && marker.exists()) ServerPrograms.link(context);
        boolean ready = marker.exists() && jellyfinDll.exists() && dotnetBin.exists() && ffmpegBin.exists();
        if (ready) {
            isInitializedCached = true;
        }
        return ready;
    }

    /**
     * Unpacks a fresh copy of the runtime, keeping the present one until the copy is complete.
     * Note: Does NOT touch persistent user data in ~/.local/share/jellyfin or configs in ~/.config/jellyfin.
     */
    public static boolean reinstallRuntime(Context context, ProgressCallback callback) {
        synchronized (EXTRACT_LOCK) {
            if (callback != null) {
                callback.onProgress("Preparing a fresh copy of the runtime...", 0);
            }
            return initializeInternal(context, callback, true);
        }
    }

    private static RuntimeInstall runtimeInstall() {
        return new RuntimeInstall(AppPaths.FILES_DIR, AppPaths.PREFIX_DIR);
    }

    /**
     * Run as the app starts, before anything writes into the runtime folder: puts a runtime back
     * if an install was interrupted. What is left over is removed in the background.
     */
    static void recoverInterruptedInstall() {
        RuntimeInstall install = runtimeInstall();
        if (!install.hasLeftovers()) return;
        try {
            install.recover();
        } catch (IOException e) {
            Log.e(TAG, "Could not recover the runtime: " + e.getMessage(), e);
            return;
        }
        new Thread(() -> {
            synchronized (EXTRACT_LOCK) {
                try {
                    install.recover();
                    install.clean();
                } catch (IOException e) {
                    Log.w(TAG, "Could not remove leftovers of an install: " + e.getMessage());
                }
            }
        }, "RuntimeCleanup").start();
    }

    /** The server is up, so a runtime on trial is kept. Runs off the caller's thread. */
    static void confirmRuntime() {
        if (!runtimeInstall().trial.isFile()) return;
        new Thread(() -> {
            synchronized (EXTRACT_LOCK) {
                try {
                    runtimeInstall().confirm();
                } catch (IOException e) {
                    Log.w(TAG, "Could not remove the previous runtime: " + e.getMessage());
                }
            }
        }, "RuntimeConfirm").start();
    }

    /** The server did not start. True if the previous runtime is back in place. */
    static boolean runtimeFailedToStart() {
        try {
            boolean back = runtimeInstall().failedStart();
            if (back) isInitializedCached = null;
            return back;
        } catch (IOException e) {
            Log.e(TAG, "Could not go back to the previous runtime: " + e.getMessage(), e);
            return false;
        }
    }

    /**
     * The runtime folder is there before the runtime is, so that the switches kept in it (VideoChip,
     * PowerRules) can always be written. Not while a previous runtime still waits to be put back: an
     * empty folder here would pass for the new one, and the previous one would be removed.
     */
    static void makeRuntimeFolder() {
        RuntimeInstall install = runtimeInstall();
        if (!install.previous.exists()) AppPaths.PREFIX_DIR.mkdirs();
    }

    private static void ensureParentWritable(File file) {
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent != null) {
            if (!parent.exists()) {
                parent.mkdirs();
            }
            try {
                parent.setWritable(true, false);
                parent.setExecutable(true, false);
            } catch (Exception ignored) {}
        }
    }

    /**
     * Phase 14: Cross-package migration is NOT possible due to Android UID sandbox isolation.
     * /data/data/com.termux/ (UID u0_a1598) cannot be read by dev.waadarsh.pocketfin (UID u0_a1599).
     * Pocketfin starts with a fresh independent server instance under its own sandbox.
     * Users must reconfigure their Jellyfin server (add libraries, create accounts, etc.).
     */

    /** The bundled programs open some files under Termux's folder; this sends those to ours. */
    public static void addPathFix(Context context, java.util.Map<String, String> env) {
        File lib = new File(context.getApplicationInfo().nativeLibraryDir, "libpathfix.so");
        if (!lib.exists()) return;
        env.put("POCKETFIN_PREFIX", AppPaths.PREFIX_DIR.getAbsolutePath());
        env.put("LD_PRELOAD", lib.getAbsolutePath());
    }

    public static void ensureNetworkConfig(Context context) {
        try {
            File prefixDir = AppPaths.PREFIX_DIR;
            File tmpDir = new File(prefixDir, "tmp");
            if (!tmpDir.exists()) tmpDir.mkdirs();

            File etcDir = new File(prefixDir, "etc");
            if (!etcDir.exists()) etcDir.mkdirs();

            File hostsFile = new File(etcDir, "hosts");
            String hostsContent = "127.0.0.1 localhost\n::1 ip6-localhost\n";
            try (FileOutputStream out = new FileOutputStream(hostsFile)) {
                out.write(hostsContent.getBytes());
            }

            File resolvFile = new File(etcDir, "resolv.conf");
            String resolvContent = "nameserver 8.8.8.8\nnameserver 1.1.1.1\n";
            try (FileOutputStream out = new FileOutputStream(resolvFile)) {
                out.write(resolvContent.getBytes());
            }

            // Ensure CA Root certificate symlinks for OpenSSL and .NET SslStream
            File certPem = new File(AppPaths.PREFIX_DIR, "etc/tls/cert.pem");
            if (certPem.exists()) {
                File sslDir = new File(AppPaths.PREFIX_DIR, "etc/ssl");
                if (!sslDir.exists()) sslDir.mkdirs();
                File sslCertsDir = new File(sslDir, "certs");
                if (!sslCertsDir.exists()) sslCertsDir.mkdirs();

                File sslCertPem = new File(sslDir, "cert.pem");
                if (!sslCertPem.exists()) {
                    try {
                        Os.symlink(certPem.getAbsolutePath(), sslCertPem.getAbsolutePath());
                    } catch (Exception ignored) {}
                }

                File caCertsCrt = new File(sslCertsDir, "ca-certificates.crt");
                if (!caCertsCrt.exists()) {
                    try {
                        Os.symlink(certPem.getAbsolutePath(), caCertsCrt.getAbsolutePath());
                    } catch (Exception ignored) {}
                }

                File pkiDir = new File(AppPaths.PREFIX_DIR, "etc/pki/tls/certs");
                if (!pkiDir.exists()) pkiDir.mkdirs();
                File pkiBundle = new File(pkiDir, "ca-bundle.crt");
                if (!pkiBundle.exists()) {
                    try {
                        Os.symlink(certPem.getAbsolutePath(), pkiBundle.getAbsolutePath());
                    } catch (Exception ignored) {}
                }
            }

            // First-run network settings, and the few the app itself depends on
            ensureJellyfinNetworkXml();
            ensureStorageSymlinks();
            ensureNativeLibrarySymlinks();
        } catch (Exception e) {
            Log.e(TAG, "Failed to write network config: " + e.getMessage(), e);
        }
    }

    public static void ensureStorageSymlinks() {
        try {
            File homeDir = AppPaths.HOME_DIR;
            if (!homeDir.exists()) homeDir.mkdirs();

            // 1. Symlink /storage/emulated/0 to ~/storage/shared
            File storageDir = new File(homeDir, "storage");
            if (!storageDir.exists()) storageDir.mkdirs();

            File sharedLink = new File(storageDir, "shared");
            if (!sharedLink.exists()) {
                try {
                    Os.symlink("/storage/emulated/0", sharedLink.getAbsolutePath());
                    Log.i(TAG, "Created storage symlink ~/storage/shared -> /storage/emulated/0");
                } catch (Exception e) {
                    Log.w(TAG, "Failed to create ~/storage/shared symlink: " + e.getMessage());
                }
            }

            // 2. Symlink /storage to ~/storage/external (for SD cards / USB OTG)
            File extLink = new File(storageDir, "external");
            if (!extLink.exists()) {
                try {
                    Os.symlink("/storage", extLink.getAbsolutePath());
                    Log.i(TAG, "Created storage symlink ~/storage/external -> /storage");
                } catch (Exception e) {
                    Log.w(TAG, "Failed to create ~/storage/external symlink: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to create storage symlinks: " + e.getMessage(), e);
        }
    }

    public static void ensureJellyfinNetworkXml() {
        try {
            File configDir = new File(AppPaths.HOME_DIR, ".config/jellyfin");
            if (!configDir.exists()) configDir.mkdirs();

            File networkXml = new File(configDir, "network.xml");
            byte[] existing = networkXml.exists()
                    ? java.nio.file.Files.readAllBytes(networkXml.toPath()) : null;
            String updated = JellyfinNetworkConfig.updated(existing);
            if (updated != null) {
                if (MediaStorageManager.safeAtomicWrite(networkXml,
                        updated.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                    Log.i(TAG, "Written network.xml");
                } else {
                    Log.e(TAG, "Failed to write network.xml");
                }
            }
            JellyfinEncodingConfig.ensureDefaultEncodingXml(null);
        } catch (Exception e) {
            Log.e(TAG, "Failed to write network.xml: " + e.getMessage(), e);
        }
    }

    public static void ensureNativeLibrarySymlinks() {
        try {
            File libDir = new File(AppPaths.PREFIX_DIR, "lib");
            if (!libDir.exists() || !libDir.isDirectory()) return;

            // 1. Repair libexpat.so.1 soname symlink if missing or pointing to non-existent target
            File expatLink = new File(libDir, "libexpat.so.1");
            boolean repairExpat = false;
            try {
                if (!expatLink.exists()) {
                    repairExpat = true;
                } else {
                    File target = expatLink.getCanonicalFile();
                    if (!target.exists()) repairExpat = true;
                }
            } catch (Throwable t) {
                repairExpat = true;
            }

            if (repairExpat) {
                File[] expatCandidates = libDir.listFiles((dir, name) -> name.startsWith("libexpat.so.1.") && !name.endsWith(".tmp"));
                if (expatCandidates != null && expatCandidates.length > 0) {
                    File best = expatCandidates[0];
                    for (File f : expatCandidates) {
                        if (f.isFile() && f.length() > 0) {
                            best = f;
                            break;
                        }
                    }
                    try {
                        expatLink.delete();
                        Os.symlink(best.getName(), expatLink.getAbsolutePath());
                        Log.i(TAG, "Repaired native library symlink: libexpat.so.1 -> " + best.getName());
                    } catch (Throwable e) {
                        Log.w(TAG, "Failed to repair libexpat.so.1 symlink: " + e.getMessage());
                    }
                }
            }

            // 2. Also ensure libexpat.so points to a valid file
            File expatSo = new File(libDir, "libexpat.so");
            if (!expatSo.exists() && expatLink.exists()) {
                try {
                    Os.symlink("libexpat.so.1", expatSo.getAbsolutePath());
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Log.w(TAG, "ensureNativeLibrarySymlinks error: " + t.getMessage());
        }
    }

    /**
     * Atomically deploys Bionic libMonoPosixHelper.so from nativeLibraryDir (or APK assets fallback)
     * into prefix/lib and optionally into a service directory (including MonoPosixHelper.so alias)
     * using temp-file rename to avoid SIGBUS on already-mapped binaries.
     */
    public static void deployMonoPosixHelper(Context context, File prefixLibDir, File serviceDir) {
        if (context == null || prefixLibDir == null) return;
        if (!prefixLibDir.exists()) prefixLibDir.mkdirs();

        File nativeMono = new File(context.getApplicationInfo().nativeLibraryDir, "libMonoPosixHelper.so");
        File prefixMono = new File(prefixLibDir, "libMonoPosixHelper.so");

        if (!prefixMono.exists() || (nativeMono.exists() && prefixMono.length() != nativeMono.length())) {
            File tmpMono = new File(prefixLibDir, ".libMonoPosixHelper.so.tmp");
            boolean copied = false;
            if (nativeMono.exists()) {
                try (InputStream in = new java.io.FileInputStream(nativeMono)) {
                    copied = atomicWriteExecutable(in, tmpMono, prefixMono);
                } catch (Throwable ignored) {}
            }
            if (!copied) {
                try (InputStream in = context.getAssets().open("libMonoPosixHelper.so")) {
                    atomicWriteExecutable(in, tmpMono, prefixMono);
                } catch (Throwable ignored) {}
            }
        }
        ensureExecutablePermissions(prefixMono);

        if (serviceDir != null) {
            File monoSrc = nativeMono.exists() ? nativeMono : prefixMono;
            if (monoSrc.exists()) {
                for (String name : new String[] { "libMonoPosixHelper.so", "MonoPosixHelper.so" }) {
                    File dst = new File(serviceDir, name);
                    if (!dst.exists() || dst.length() != monoSrc.length()) {
                        File tmpDst = new File(serviceDir, "." + name + ".tmp");
                        try (InputStream in = new java.io.FileInputStream(monoSrc)) {
                            atomicWriteExecutable(in, tmpDst, dst);
                        } catch (Throwable ignored) {
                            if (tmpDst.exists()) tmpDst.delete();
                        }
                    }
                    ensureExecutablePermissions(dst);
                }
            }
        }
    }

    private static boolean atomicWriteExecutable(InputStream in, File tmpFile, File targetFile) {
        try (OutputStream out = new FileOutputStream(tmpFile)) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
            }
        } catch (Throwable t) {
            if (tmpFile.exists()) tmpFile.delete();
            return false;
        }
        if (!tmpFile.exists() || tmpFile.length() <= 0) {
            if (tmpFile.exists()) tmpFile.delete();
            return false;
        }
        ensureExecutablePermissions(tmpFile);
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.delete();
            return false;
        }
        return true;
    }

    private static void ensureExecutablePermissions(File file) {
        if (file == null || !file.exists()) return;
        file.setReadable(true, false);
        file.setExecutable(true, false);
        try {
            Os.chmod(file.getAbsolutePath(), 0755);
        } catch (Throwable ignored) {}
    }

    /**
     * Bundle files that are 4 KB aligned, so they would not load on 16 KB page devices.
     * Replacements live under assets/webp16k/ with the same paths as under $PREFIX.
     */
    static final String[] ALIGNED_WEBP_FILES = {
            "lib/libsharpyuv.so", "lib/libwebp.so", "lib/libwebpdecoder.so", "lib/libwebpdemux.so",
            "lib/libwebpmux.so", "bin/cwebp", "bin/dwebp", "bin/gif2webp", "bin/img2webp",
            "bin/webpinfo", "bin/webpmux"
    };

    interface AssetSource {
        InputStream open(String path) throws java.io.IOException;
    }

    /** Puts the 16 KB aligned WebP files over the bundled ones. Cheap when already done. */
    public static void deployAlignedWebp(Context context) {
        if (context == null) return;
        deployAlignedWebp(context.getAssets()::open, AppPaths.PREFIX_DIR);
    }

    static void deployAlignedWebp(AssetSource assets, File prefixDir) {
        for (String path : ALIGNED_WEBP_FILES) {
            File target = new File(prefixDir, path);
            if (!target.exists()) continue; // only replace what the bundle installed
            File tmp = new File(target.getParentFile(), "." + target.getName() + ".tmp");
            try {
                byte[] wanted;
                try (InputStream in = assets.open("webp16k/" + path)) {
                    wanted = readFully(in);
                }
                try (InputStream in = new java.io.FileInputStream(target)) {
                    if (java.util.Arrays.equals(wanted, readFully(in))) continue;
                }
                try (OutputStream out = new FileOutputStream(tmp)) {
                    out.write(wanted);
                }
                ensureExecutablePermissions(tmp);
                // Rename replaces the file in one step on Android; not every filesystem allows that
                if (!tmp.renameTo(target) && !(target.delete() && tmp.renameTo(target))) {
                    Log.w(TAG, "Could not replace " + target);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Could not replace " + target + ": " + t.getMessage());
            } finally {
                if (tmp.exists()) tmp.delete();
            }
        }
    }

    private static byte[] readFully(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) != -1) {
            out.write(buf, 0, r);
        }
        return out.toByteArray();
    }

    /**
     * Which of the setup screen's three stages a reported percentage belongs to: preparing (below
     * 10), extracting (below 90) or permissions and libraries. 3 once everything is in place.
     */
    static int setupStep(int percent, boolean initialized) {
        if (initialized || percent >= 100) return 3;
        if (percent >= 90) return 2;
        return percent >= 10 ? 1 : 0;
    }

    public static boolean initializeIfNeeded(Context context) {
        return initializeIfNeeded(context, null);
    }

    public static boolean initializeIfNeeded(Context context, ProgressCallback callback) {
        synchronized (EXTRACT_LOCK) {
            return initializeInternal(context, callback, false);
        }
    }

    private static boolean initializeInternal(Context context, ProgressCallback callback, boolean fresh) {
        lastError = null;
        RuntimeInstall install = runtimeInstall();
        try {
            install.recover();
            install.clean(); // frees the space an abandoned attempt took
        } catch (IOException e) {
            Log.w(TAG, "Could not tidy up an earlier install: " + e.getMessage());
        }
        ensureNetworkConfig(context);
        if (!fresh && isInitialized(context)) {
            Log.i(TAG, "Jellyfin environment already initialized.");
            if (callback != null) {
                callback.onProgress("Runtime verified and ready", 100);
            }
            return true;
        }

        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = null;
        if (pm != null) {
            try {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pocketfin:BootstrapWakeLock");
                wakeLock.acquire(10 * 60 * 1000L);
            } catch (Exception e) {
                Log.w(TAG, "Failed to acquire bootstrap WakeLock: " + e.getMessage());
            }
        }

        try {
            // Left behind by a version that put the bundle together here first
            new File(context.getCacheDir(), "jellyfin-bootstrap.tar.gz").delete();
            File filesDir = AppPaths.FILES_DIR;
            boolean replacing = new File(AppPaths.PREFIX_DIR, "lib/jellyfin/jellyfin.dll").exists();
            long requiredBytes = replacing ? MIN_REPLACING_BYTES : MIN_REQUIRED_BYTES;
            try {
                if (!filesDir.exists()) {
                    filesDir.mkdirs();
                }
                StatFs stat = new StatFs(filesDir.getAbsolutePath());
                long availableBytes = stat.getAvailableBytes();
                Log.i(TAG, "Available internal storage: " + formatSize(availableBytes));
                if (availableBytes < requiredBytes) {
                    String err = "Insufficient internal storage: " + formatSize(availableBytes)
                            + " free, but at least " + formatSize(requiredBytes) + " is required to unpack Jellyfin runtime.";
                    Log.e(TAG, err);
                    setLastError(err);
                    if (callback != null) {
                        callback.onProgress(err, 0);
                    }
                    return false;
                }
            } catch (Exception e) {
                Log.w(TAG, "Unable to inspect available storage: " + e.getMessage());
            }

            if (callback != null) {
                callback.onProgress("Preparing the runtime...", 5);
            }
            Log.i(TAG, "Initializing Jellyfin self-contained environment...");
            installing = true;
            isInitializedCached = null;
            install.install(INITIALIZED_MARKER_FILE, dir -> unpack(context, dir, callback),
                    VideoChip.SWITCH_FILE);
            installing = false;

            if (!isInitialized(context)) {
                String valErr = "The runtime was installed but is not complete";
                Log.e(TAG, valErr);
                setLastError(valErr);
                if (callback != null) {
                    callback.onProgress(valErr, 0);
                }
                return false;
            }
            ensureNativeLibrarySymlinks();

            ensureNetworkConfig(context);
            BackupRestoreManager.autoRestoreJellyfinDatabaseIfNeeded(context);
            Log.i(TAG, "Jellyfin self-contained environment initialized successfully!");
            if (callback != null) {
                callback.onProgress("Runtime installation complete!", 100);
            }
            return true;

        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Jellyfin bootstrap environment", e);
            String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            String fullErr = "Bootstrap extraction failed: " + errorMsg;
            if (installing && new File(AppPaths.PREFIX_DIR, "lib/jellyfin/jellyfin.dll").exists()) {
                fullErr += ". The previous runtime was not changed.";
            }
            setLastError(fullErr);
            if (callback != null) {
                callback.onProgress(fullErr, 0);
            }
            return false;
        } finally {
            installing = false;
            isInitializedCached = null;
            if (wakeLock != null && wakeLock.isHeld()) {
                try {
                    wakeLock.release();
                } catch (Exception ignored) {}
            }
        }
    }

    /** Unpacks the bundled runtime into an empty folder and checks that it is all there. */
    private static void unpack(Context context, File prefixDir, ProgressCallback callback) throws Exception {
        List<ParallelXzInputStream.Piece> pieces = new ArrayList<>();
        String[] assets = context.getAssets().list("");
        if (assets != null) {
            Arrays.sort(assets);
            for (String asset : assets) {
                if (asset.startsWith(ASSET_PREFIX) && asset.endsWith(".xz")) {
                    pieces.add(() -> context.getAssets().open(asset));
                }
            }
        }
        if (pieces.isEmpty()) {
            throw new IOException("The app holds no Jellyfin runtime");
        }
        int threads = ParallelXzInputStream.threads(
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory());

        if (callback != null) {
            callback.onProgress("Extracting Jellyfin runtime & FFmpeg...", 10);
        }
        Log.i(TAG, "Unpacking " + pieces.size() + " pieces on " + threads + " threads");
        try (InputStream pieceStream = new ParallelXzInputStream(pieces, threads);
             TarArchiveInputStream tarIn = new TarArchiveInputStream(pieceStream)) {

            TarArchiveEntry entry;
            byte[] buffer = new byte[65536];
            int extractedCount = 0;
            String canonicalDestPath = prefixDir.getCanonicalPath();
            while ((entry = tarIn.getNextTarEntry()) != null) {
                String name = entry.getName();
                while (name.startsWith("./") || name.startsWith("/")) {
                    name = name.startsWith("./") ? name.substring(2) : name.substring(1);
                }
                File targetFile = new File(prefixDir, name);
                if (name.contains("..") || !targetFile.toPath().normalize().startsWith(prefixDir.toPath().normalize())) {
                    throw new SecurityException("Zip slip detected in archive entry: " + name);
                }
                String canonicalTargetPath = targetFile.getCanonicalPath();
                if (!canonicalTargetPath.startsWith(canonicalDestPath + File.separator) && !canonicalTargetPath.equals(canonicalDestPath)) {
                    throw new SecurityException("Zip slip detected in archive entry: " + name);
                }

                if (entry.isDirectory()) {
                    targetFile.mkdirs();
                    try {
                        targetFile.setWritable(true, false);
                        targetFile.setReadable(true, false);
                        targetFile.setExecutable(true, false);
                    } catch (Exception ignored) {}
                } else if (entry.isSymbolicLink()) {
                    ensureParentWritable(targetFile);
                    // The folder is new, so a link that cannot be made means the copy is not complete
                    Os.symlink(entry.getLinkName(), targetFile.getAbsolutePath());
                } else {
                    ensureParentWritable(targetFile);
                    // delete() also removes a link whose target is gone, which exists() does not see
                    if (!targetFile.delete() && targetFile.exists()) {
                        try {
                            targetFile.setWritable(true, false);
                            targetFile.delete();
                        } catch (Exception ignored) {}
                    }
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(targetFile))) {
                        int count;
                        while ((count = tarIn.read(buffer, 0, buffer.length)) != -1) {
                            out.write(buffer, 0, count);
                        }
                    }
                    int mode = entry.getMode();
                    if (mode != 0) {
                        try {
                            Os.chmod(targetFile.getAbsolutePath(), mode);
                        } catch (Exception ignored) {}
                    }
                }
                extractedCount++;
                if (callback != null && extractedCount % 100 == 0) {
                    int pct = Math.min(88, 10 + (extractedCount / 72));
                    callback.onProgress("Extracting runtime files (" + extractedCount + ")...", pct);
                }
            }
            Log.i(TAG, "Extracted " + extractedCount + " entries");
        }

        if (callback != null) {
            callback.onProgress("Configuring permissions & binaries...", 90);
        }
        File dotnetBin = new File(prefixDir, "lib/dotnet/dotnet");
        if (dotnetBin.exists()) {
            Os.chmod(dotnetBin.getAbsolutePath(), 0755);
        }
        File ffmpegBin = new File(prefixDir, "opt/jellyfin/bin/ffmpeg");
        if (ffmpegBin.exists()) {
            Os.chmod(ffmpegBin.getAbsolutePath(), 0755);
        }

        deployMonoPosixHelper(context, new File(prefixDir, "lib"), null);

        // The video programs come with the app; link them now so the check below sees them
        ServerPrograms.link(prefixDir, new File(context.getApplicationInfo().nativeLibraryDir),
                (target, link) -> Os.symlink(target, link.getAbsolutePath()));
        List<String> missing = missingParts(prefixDir);
        if (!missing.isEmpty()) {
            throw new IOException("Extraction finished but validation failed: missing " + String.join(", ", missing));
        }
    }

    /** What an unpacked runtime lacks that the server cannot start without. */
    static List<String> missingParts(File prefixDir) {
        List<String> missing = new ArrayList<>();
        for (String path : new String[] {"lib/dotnet/dotnet", "lib/jellyfin/jellyfin.dll",
                "opt/jellyfin/bin/ffmpeg", "opt/jellyfin/bin/ffprobe"}) {
            if (new File(prefixDir, path).length() == 0) missing.add(path);
        }
        File fxr = new File(prefixDir, "lib/dotnet/host/fxr");
        if (new File(ServerPrograms.newestHost(fxr), "libhostfxr.so").length() == 0) missing.add("libhostfxr.so");
        return missing;
    }
}
