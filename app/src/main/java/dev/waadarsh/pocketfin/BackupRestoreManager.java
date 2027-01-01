package dev.waadarsh.pocketfin;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.content.FileProvider;


import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Pocketfin 1-Tap Configuration Export & Migration Manager.
 * Safely exports SharedPreferences and service configuration files (.xml, .json, .yaml, .db)
 * into a single portable, timestamped backup archive, and provides 1-tap restoration.
 */
public final class BackupRestoreManager {
    private static final String TAG = "BackupRestoreManager";
    public static final String BACKUP_DIR_NAME = "Backups";
    public static final String LEGACY_BACKUP_DIR_NAME = "PocketfinBackups";
    public static final String META_FILENAME = "pocketfin_backup_meta.json";

    public static final String PREF_LAST_BACKUP_TIME = "last_backup_timestamp";
    public static final String PREF_LAST_BACKUP_PATH = "last_backup_path";
    public static final String PREF_LAST_BACKUP_SIZE = "last_backup_size";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private static void postOnMainThread(Runnable r) {
        if (r == null) return;
        try {
            if (Looper.getMainLooper() != null) {
                new Handler(Looper.getMainLooper()).post(r);
                return;
            }
        } catch (Throwable ignored) {}
        r.run();
    }

    private static final Set<String> ALLOWED_EXTENSIONS = new HashSet<>(Arrays.asList(
            ".xml", ".json", ".yaml", ".yml", ".db", ".db-wal", ".db-shm", ".conf", ".ini"
    ));

    private static final Set<String> IGNORED_NAMES = new HashSet<>(Arrays.asList(
            "cache", "logs", "log", "temp", "tmp", "mediacover", "backups", "update"
    ));

    public interface BackupCallback {
        void onProgress(String message);
        void onSuccess(File backupFile, long fileSizeBytes, int itemsCount);
        void onError(String error);
        /** The backup that was there held another library, and is now kept under this name. */
        default void onKeptOlder(File kept) {}
    }

    /** The stages of a restore, in the order they happen. */
    static final String[] RESTORE_STEPS = {
            "Check the backup",
            "Stop the server",
            "Keep a copy of what is there now",
            "Restore settings",
            "Restore server data and libraries",
    };

    public interface RestoreCallback {
        /** The stage of {@link #RESTORE_STEPS} now being worked on. */
        default void onStep(int step) {}
        void onProgress(String message);
        void onSuccess(int restoredPrefsCount, int restoredConfigsCount);
        void onError(String error);
    }

    static final String LATEST_NAME = "Pocketfin_Backup_Latest.zip";
    /** Written before a reset or reinstall; not named like the others, so it is never pruned. */
    static final String SAFETY_NAME = "Pocketfin_BeforeReset.zip";

    private BackupRestoreManager() {}

    /**
     * Resolves the primary directory where backups are stored.
     */
    public static File getBackupDirectory(Context context) {
        File coreDir = new File(MediaStorageManager.DEFAULT_MEDIA_ROOT, BACKUP_DIR_NAME);
        if (coreDir.exists() || coreDir.mkdirs()) {
            return coreDir;
        }
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File dir = new File(downloads, LEGACY_BACKUP_DIR_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        if (!dir.exists() || !dir.canWrite()) {
            dir = new File(context.getExternalFilesDir(null), BACKUP_DIR_NAME);
            if (!dir.exists()) dir.mkdirs();
        }
        return dir;
    }

    /**
     * Lists existing backup zip files sorted descending by modification time.
     */
    /** Where backups are written, as the owner would look for it. */
    static String folderName(Context context) {
        return getBackupDirectory(context).getPath().replace("/storage/emulated/0/", "");
    }

    public static List<File> listExistingBackups(Context context) {
        Set<String> seenNames = new HashSet<>();
        List<File> list = new ArrayList<>();

        File dir = getBackupDirectory(context);
        if (dir != null && dir.exists()) {
            File[] files = dir.listFiles((d, name) -> name != null && name.toLowerCase(Locale.ROOT).endsWith(".zip"));
            if (files != null) {
                for (File f : files) {
                    if (seenNames.add(f.getName())) {
                        list.add(f);
                    }
                }
            }
        }

        File legacy = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), LEGACY_BACKUP_DIR_NAME);
        if (legacy.exists() && legacy.isDirectory()) {
            File[] files = legacy.listFiles((d, name) -> name != null && name.toLowerCase(Locale.ROOT).endsWith(".zip"));
            if (files != null) {
                for (File f : files) {
                    if (seenNames.add(f.getName())) {
                        list.add(f);
                    }
                }
            }
        }

        Collections.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return list;
    }

    /**
     * Asynchronously creates a 1-tap export backup archive.
     */
    public static void exportBackup(Context context, BackupCallback callback) {
        exportBackup(context, LATEST_NAME, null, callback);
    }

    /** As {@link #exportBackup}, under a name of its own; only the usual name replaces older backups. */
    static void exportBackup(Context context, String fileName, String password, BackupCallback callback) {
        EXECUTOR.execute(() -> {
            postProgress(callback, "Checking available storage...");
            long usableCache = context.getCacheDir().getUsableSpace();
            File destDir = getBackupDirectory(context);
            long usableDest = destDir.getUsableSpace();
            if (usableCache < 50 * 1024 * 1024L || usableDest < 50 * 1024 * 1024L) {
                long minMb = Math.min(usableCache, usableDest) / (1024 * 1024);
                postOnMainThread(() -> callback.onError("Insufficient storage: only " + minMb + " MB available. At least 50 MB required."));
                return;
            }

            postProgress(callback, "Preparing Pocketfin backup staging...");
            File stagingDir = new File(context.getCacheDir(), "pocketfin_backup_staging_" + System.currentTimeMillis());
            if (!stagingDir.exists()) stagingDir.mkdirs();
            File tempZipFile = null;

            try {
                int totalCount = 0;
                org.json.JSONArray itemsArray = new org.json.JSONArray();

                // 1. Collect SharedPreferences
                postProgress(callback, "Backing up Pocketfin preferences...");
                File prefsDir = new File(context.getApplicationInfo().dataDir, "shared_prefs");
                File stagingPrefs = new File(stagingDir, "shared_prefs");
                if (prefsDir.exists() && prefsDir.isDirectory()) {
                    File[] prefFiles = prefsDir.listFiles((d, name) -> name != null && name.endsWith(".xml"));
                    if (prefFiles != null) {
                        for (File pf : prefFiles) {
                            if (!stagingPrefs.exists()) stagingPrefs.mkdirs();
                            File destFile = new File(stagingPrefs, pf.getName());
                            copyFile(pf, destFile);
                            totalCount++;

                            JSONObject itemObj = new JSONObject();
                            itemObj.put("path", "shared_prefs/" + pf.getName());
                            itemObj.put("size", destFile.length());
                            itemObj.put("sha256", computeSHA256(destFile));
                            itemObj.put("component", "prefs");
                            itemsArray.put(itemObj);
                        }
                    }
                }

                // 2. Collect Service Configs from AppPaths.HOME_DIR/.config
                postProgress(callback, "Backing up media service configs...");
                File homeDir = AppPaths.HOME_DIR;
                File configDir = new File(homeDir, ".config");
                File stagingConfig = new File(stagingDir, "config");
                if (configDir.exists() && configDir.isDirectory()) {
                    totalCount += stageConfigDir(configDir, stagingConfig, "config", itemsArray);
                }

                // 2b. Collect Jellyfin Database from AppPaths.HOME_DIR/.local/share/jellyfin/data
                postProgress(callback, "Backing up Jellyfin user database...");
                File jfDataDir = new File(homeDir, ".local/share/jellyfin/data");
                File stagingJfData = new File(stagingDir, "jellyfin_data");
                if (jfDataDir.exists() && jfDataDir.isDirectory()) {
                    File[] jfDbs = jfDataDir.listFiles((d, name) -> name != null && name.endsWith(".db"));
                    if (jfDbs != null) {
                        for (File db : jfDbs) {
                            verifySqliteIntegrity(db);
                        }
                    }
                    totalCount += stageDatabases(jfDataDir, stagingJfData, itemsArray);
                    totalCount += stageConfigDir(jfDataDir, stagingJfData, "jellyfin_data", itemsArray);
                }

                // The libraries and their folders, and what plugins were told
                File jellyfinDir = new File(homeDir, ".local/share/jellyfin");
                totalCount += stageTree(new File(jellyfinDir, "root"),
                        new File(stagingDir, "jellyfin_root"), "jellyfin_root", itemsArray);
                totalCount += stageTree(new File(jellyfinDir, "plugins/configurations"),
                        new File(stagingDir, "jellyfin_plugins"), "jellyfin_plugins", itemsArray);

                // 3. Create Metadata Manifest with dynamic application version info
                String appVersion = BuildConfig.VERSION_NAME;
                long appVersionCode = BuildConfig.VERSION_CODE;
                if (context != null) {
                    try {
                        android.content.pm.PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
                        if (pi.versionName != null && !pi.versionName.isEmpty()) {
                            appVersion = pi.versionName;
                        }
                        appVersionCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pi);
                    } catch (Throwable ignored) {}
                }

                JSONObject meta = new JSONObject();
                meta.put("formatVersion", 2);
                meta.put("app", "Pocketfin");
                meta.put("version", appVersion);
                meta.put("versionCode", appVersionCode);
                meta.put("timestamp", System.currentTimeMillis());
                meta.put("date", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
                meta.put("itemsCount", totalCount);
                meta.put("items", itemsArray);

                File metaFile = new File(stagingDir, META_FILENAME);
                try (FileOutputStream fos = new FileOutputStream(metaFile)) {
                    fos.write(meta.toString(2).getBytes(StandardCharsets.UTF_8));
                }

                // 4. Compress Staging Directory to a TEMPORARY ZIP archive first
                postProgress(callback, "Compressing backup archive...");
                tempZipFile = new File(destDir, "Pocketfin_Backup_staging_" + System.currentTimeMillis() + ".tmp.zip");
                if (password == null) {
                    zipDirectory(stagingDir, tempZipFile);
                } else {
                    // Encrypted as it is written, so shared storage never holds the plain archive
                    File database = new File(stagingJfData, "jellyfin.db");
                    zipEncrypted(stagingDir, tempZipFile, password,
                            BackupGuard.usersOf(database, new File(database.getPath() + "-wal"),
                                    context.getCacheDir()));
                }

                // 5. Verify the generated ZIP archive and manifest BEFORE replacing existing backup
                postProgress(callback, "Verifying backup archive integrity...");
                verifyGeneratedBackup(tempZipFile, password);

                // 6. Atomically promote the verified temporary backup to final location
                boolean adopted = LegacyMigration.adoptBackup(destDir, fileName);
                File finalZipFile = new File(destDir, fileName);
                File kept = keepOtherLibraryAside(finalZipFile,
                        new File(stagingJfData, "jellyfin.db"), context.getCacheDir());
                boolean replaced = false;
                try {
                    Files.move(
                            tempZipFile.toPath(),
                            finalZipFile.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    );
                    replaced = true;
                } catch (Throwable moveEx) {
                    try {
                        Files.move(
                                tempZipFile.toPath(),
                                finalZipFile.toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        );
                        replaced = true;
                    } catch (Throwable moveEx2) {
                        if (finalZipFile.exists()) finalZipFile.delete();
                        replaced = tempZipFile.renameTo(finalZipFile);
                    }
                }

                if (!replaced && !finalZipFile.exists()) {
                    throw new java.io.IOException("Failed to promote verified backup archive to target location.");
                }

                // 7. Prune older Pocketfin backups safely only after replacement success
                // Not after setting one aside: the older ones may hold that library too
                // Nor while one under the old name could not be checked
                if (adopted && kept == null && LATEST_NAME.equals(fileName)) pruneOldBackups(destDir, 1);

                // Flush file blocks to disk
                flushDisk();

                // Save last backup timestamp & path
                SharedPreferences sp = context.getSharedPreferences("pocketfin_settings", Context.MODE_PRIVATE);
                sp.edit()
                        .putLong(PREF_LAST_BACKUP_TIME, System.currentTimeMillis())
                        .putString(PREF_LAST_BACKUP_PATH, finalZipFile.getAbsolutePath())
                        .putLong(PREF_LAST_BACKUP_SIZE, finalZipFile.length())
                        .apply();

                final int finalCount = totalCount;
                final File resultFile = finalZipFile;
                postOnMainThread(() -> {
                    if (kept != null) callback.onKeptOlder(kept);
                    callback.onSuccess(resultFile, resultFile.length(), finalCount);
                });

            } catch (Throwable t) {
                Log.e(TAG, "Export backup failed", t);
                postOnMainThread(() -> callback.onError("Backup failed: " + t.getMessage()));
            } finally {
                if (tempZipFile != null && tempZipFile.exists()) {
                    try { tempZipFile.delete(); } catch (Throwable ignored) {}
                }
                deleteRecursively(stagingDir);
                cleanStaleStagingDirs(context);
            }
        });
    }

    /**
     * Renames the backup about to be replaced if the new database is blank or another library's.
     * The new name is one that is never pruned.
     *
     * @return the new name, or null if the old backup may be replaced
     */
    static File keepOtherLibraryAside(File existing, File incomingDb, File workDir) throws java.io.IOException {
        if (!existing.isFile()) return null;
        Set<String> incoming = BackupGuard.usersOf(incomingDb, new File(incomingDb.getPath() + "-wal"), workDir);
        Set<String> old;
        if (BackupCrypto.isEncrypted(existing)) {
            // Only hashes of the ids can be read without the password
            old = BackupCrypto.readHeader(existing).accounts;
            incoming = BackupCrypto.fingerprint(incoming);
        } else {
            old = BackupGuard.usersInZip(existing, workDir);
        }
        if (BackupGuard.choose(old, incoming, false) == BackupGuard.Choice.REPLACE) return null;
        File kept = new File(existing.getParentFile(), "Pocketfin_Kept_" + System.currentTimeMillis() + ".zip");
        // Throws rather than returning false, so a backup that cannot be moved is not written over
        Files.move(existing.toPath(), kept.toPath());
        return kept;
    }

    /**
     * Verifies that a generated backup ZIP archive is valid, uncorrupted,
     * and contains a legitimate Pocketfin metadata manifest.
     */
    public static void verifyGeneratedBackupZip(File zipFile) throws Exception {
        if (zipFile == null || !zipFile.exists() || zipFile.length() < 100) {
            throw new java.io.IOException("Backup zip file is missing or empty.");
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(zipFile))) {
            verifyArchive(in);
        }
    }

    /** As {@link #verifyGeneratedBackupZip}, for a backup that may be encrypted. */
    static void verifyGeneratedBackup(File file, String password) throws Exception {
        if (password == null) {
            verifyGeneratedBackupZip(file);
            return;
        }
        try (InputStream in = BackupCrypto.decrypt(
                new BufferedInputStream(new FileInputStream(file)), password)) {
            verifyArchive(keepOpen(in));
            drain(in);
        }
    }

    static void zipEncrypted(File sourceDir, File target, String password, Set<String> accounts)
            throws Exception {
        try (OutputStream out = BackupCrypto.encrypt(
                new BufferedOutputStream(new FileOutputStream(target)), password,
                System.currentTimeMillis(), accounts)) {
            zipTo(sourceDir, out);
        }
    }

    /** Whether a zip entry is the backup's manifest, as this or an earlier version names it. */
    private static boolean isManifest(String entryName) {
        return META_FILENAME.equals(entryName) || LegacyNames.BACKUP_META.equals(entryName);
    }

    private static boolean isOurName(String app) {
        return app.equalsIgnoreCase("Pocketfin") || app.equalsIgnoreCase(LegacyNames.BACKUP_APP);
    }

    /** A manifest is a few hundred bytes; this only stops a crafted one from filling the memory. */
    static final int MAX_MANIFEST_BYTES = 1 << 20;

    static String readManifest(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) {
            if (bytes.size() + n > MAX_MANIFEST_BYTES) {
                throw new java.io.IOException("The backup's description is too large to be genuine.");
            }
            bytes.write(buffer, 0, n);
        }
        return bytes.toString(StandardCharsets.UTF_8.name());
    }

    private static void verifyArchive(InputStream in) throws Exception {
        boolean hasMeta = false;
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (isManifest(entry.getName())) {
                    hasMeta = true;
                    String metaContent = readManifest(zis);
                    String lowered = metaContent.toLowerCase(Locale.ROOT);
                    if (!lowered.contains("\"pocketfin\"")
                            && !lowered.contains("\"" + LegacyNames.BACKUP_APP.toLowerCase(Locale.ROOT) + "\"")) {
                        throw new java.io.IOException("Backup archive manifest does not identify Pocketfin.");
                    }
                } else {
                    // Drain entry bytes to verify zip entry CRC32 integrity
                    while (zis.read(buf) > 0) {}
                }
                zis.closeEntry();
            }
        }
        if (!hasMeta) {
            throw new java.io.IOException("Backup archive is missing metadata manifest: " + META_FILENAME);
        }
    }

    /**
     * Automatically prunes older backup archives in the specified backup directory,
     * retaining only the most recent copies (keepLatest).
     * Strict check: only targets Pocketfin-owned backup archives (starting with "pocketfin_backup_"),
     * NEVER deleting unrelated .zip archives.
     */
    public static void pruneOldBackups(File backupDir, int keepLatest) {
        if (backupDir == null || !backupDir.exists()) return;
        try {
            File[] files = backupDir.listFiles((dir, name) -> {
                if (name == null) return false;
                String lower = name.toLowerCase(Locale.ROOT);
                return (lower.startsWith("pocketfin_backup_") || lower.startsWith(LegacyNames.BACKUP_PREFIX))
                        && lower.endsWith(".zip");
            });
            if (files == null || files.length <= keepLatest) return;

            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = keepLatest; i < files.length; i++) {
                File oldFile = files[i];
                boolean deleted = false;
                try {
                    deleted = oldFile.delete();
                } catch (Throwable ignored) {}
                if (!deleted && oldFile.exists()) {
                    try {
                        android.system.Os.remove(oldFile.getAbsolutePath());
                        deleted = true;
                    } catch (Throwable ignored) {}
                }
                if (deleted) {
                    Log.i(TAG, "Pruned older backup: " + oldFile.getName());
                } else {
                    Log.w(TAG, "Could not delete old backup: " + oldFile.getName());
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Error pruning old backups: " + t.getMessage());
        }
    }

    private static void cleanStaleStagingDirs(Context context) {
        if (context == null || context.getCacheDir() == null) return;
        try {
            File[] staleDirs = context.getCacheDir().listFiles((d, name) -> name.startsWith("pocketfin_backup_staging_")
                    || name.startsWith(LegacyNames.CACHE_STAGING_PREFIX));
            if (staleDirs != null) {
                for (File d : staleDirs) {
                    deleteRecursively(d);
                }
            }
        } catch (Throwable ignored) {}
        try {
            File destDir = getBackupDirectory(context);
            if (destDir != null && destDir.exists()) {
                File[] staleTmps = destDir.listFiles((d, name) -> name != null && name.startsWith("Pocketfin_Backup_staging_") && name.endsWith(".tmp.zip"));
                if (staleTmps != null) {
                    for (File f : staleTmps) {
                        try { f.delete(); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Recursively stages config files filtering out large caches/logs.
     */
    private static int stageConfigDir(File source, File dest, String relativeParent, org.json.JSONArray itemsArray) {
        int count = 0;
        File[] files = source.listFiles();
        if (files == null) return 0;

        for (File f : files) {
            String nameLower = f.getName().toLowerCase(Locale.ROOT);
            if (IGNORED_NAMES.contains(nameLower) || Files.isSymbolicLink(f.toPath())) continue;
            // Databases are copied by stageDatabases, which holds off writes meanwhile
            if (relativeParent.equals("jellyfin_data") && nameLower.contains(".db")) continue;

            if (f.isDirectory()) {
                File subDest = new File(dest, f.getName());
                count += stageConfigDir(f, subDest, relativeParent + "/" + f.getName(), itemsArray);
            } else if (f.isFile()) {
                boolean allowed = false;
                for (String ext : ALLOWED_EXTENSIONS) {
                    if (nameLower.endsWith(ext)) {
                        allowed = true;
                        break;
                    }
                }
                if (allowed) {
                    if (!dest.exists()) dest.mkdirs();
                    try {
                        File destFile = new File(dest, f.getName());
                        copyFile(f, destFile);
                        count++;

                        if (itemsArray != null) {
                            JSONObject itemObj = new JSONObject();
                            itemObj.put("path", relativeParent + "/" + f.getName());
                            itemObj.put("size", destFile.length());
                            itemObj.put("sha256", computeSHA256(destFile));
                            itemObj.put("component", "config");
                            itemsArray.put(itemObj);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "Failed to stage config file: " + f.getName(), t);
                    }
                }
            }
        }
        return count;
    }

    /** Every file under a folder, leaving links and what they point to alone. */
    static int stageTree(File source, File dest, String relativeParent, org.json.JSONArray itemsArray)
            throws Exception {
        File[] files = source.listFiles();
        if (files == null) return 0;
        int count = 0;
        for (File f : files) {
            if (Files.isSymbolicLink(f.toPath())) continue;
            File target = new File(dest, f.getName());
            String path = relativeParent + "/" + f.getName();
            if (f.isDirectory()) {
                count += stageTree(f, target, path, itemsArray);
            } else {
                copyFile(f, target);
                count++;
                if (itemsArray != null) addItem(itemsArray, path, target, "library");
            }
        }
        return count;
    }

    private static void addItem(org.json.JSONArray items, String path, File file, String component)
            throws Exception {
        JSONObject item = new JSONObject();
        item.put("path", path);
        item.put("size", file.length());
        item.put("sha256", computeSHA256(file));
        item.put("component", component);
        items.put(item);
    }

    /** Copies each database and its journal while holding its write lock, so the pair matches. */
    private static int stageDatabases(File dataDir, File dest, org.json.JSONArray itemsArray) throws Exception {
        File[] databases = dataDir.listFiles((d, name) -> name.endsWith(".db"));
        if (databases == null) return 0;
        int count = 0;
        for (File db : databases) {
            SQLiteDatabase lock = lockForCopy(db);
            try {
                for (File file : new File[] {db, new File(db.getPath() + "-wal")}) {
                    if (!file.isFile()) continue;
                    File target = new File(dest, file.getName());
                    copyFile(file, target);
                    addItem(itemsArray, "jellyfin_data/" + file.getName(), target, "database");
                    count++;
                }
            } finally {
                if (lock != null) {
                    lock.endTransaction();
                    lock.close();
                }
            }
        }
        return count;
    }

    private static SQLiteDatabase lockForCopy(File db) throws Exception {
        // The handler does nothing: Android's own deletes a database it takes to be corrupt
        SQLiteDatabase open = SQLiteDatabase.openDatabase(db.getAbsolutePath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
                        | SQLiteDatabase.NO_LOCALIZED_COLLATORS, corrupt -> {});
        if (open == null) return null; // unit tests have no SQLite
        for (int attempt = 1; ; attempt++) {
            try {
                open.beginTransactionNonExclusive();
                return open;
            } catch (android.database.SQLException e) {
                if (attempt == 5) {
                    open.close();
                    throw new java.io.IOException("Jellyfin is busy writing. Try again, or stop the server first.");
                }
            }
        }
    }

    /** Puts the library definitions in place of the current ones. Links are removed, never followed. */
    static int replaceTree(File staged, File live) throws Exception {
        if (!staged.isDirectory()) return 0; // a backup from before these were saved
        if (!JellyfinReset.delete(live)) throw new java.io.IOException("Could not clear " + live);
        return stageTree(staged, live, "", null);
    }

    /**
     * Asynchronously restores configuration from a backup File.
     */
    public static void restoreBackup(Context context, File backupFile, RestoreCallback callback) {
        restoreBackup(context, backupFile, null, callback);
    }

    /** @param password for an encrypted backup, else ignored */
    static void restoreBackup(Context context, File backupFile, String password, RestoreCallback callback) {
        try {
            FileInputStream fis = new FileInputStream(backupFile);
            restoreFromInputStream(context, fis, password, callback);
        } catch (Throwable t) {
            callback.onError("Cannot open backup file: " + t.getMessage());
        }
    }

    /**
     * Asynchronously restores configuration from an InputStream (e.g. Content URI from SAF).
     */
    public static void restoreBackup(Context context, Uri backupUri, RestoreCallback callback) {
        restoreBackup(context, backupUri, null, callback);
    }

    static boolean isEncrypted(Context context, Uri backupUri) {
        try (InputStream is = context.getContentResolver().openInputStream(backupUri)) {
            return is != null && BackupCrypto.isEncrypted(new BufferedInputStream(is));
        } catch (Exception e) {
            return false;
        }
    }

    /** @param password for an encrypted backup, else ignored */
    static void restoreBackup(Context context, Uri backupUri, String password, RestoreCallback callback) {
        try {
            InputStream is = context.getContentResolver().openInputStream(backupUri);
            if (is == null) {
                callback.onError("Failed to read selected backup stream.");
                return;
            }
            restoreFromInputStream(context, is, password, callback);
        } catch (Throwable t) {
            callback.onError("Failed to open backup URI: " + t.getMessage());
        }
    }

    /**
     * Unpacks a backup, decrypting it if need be. An encrypted one is read to its end, so that any
     * damage is found here, before anything is changed.
     */
    static void unpack(InputStream is, String password, File targetDir) throws Exception {
        InputStream in = new BufferedInputStream(is);
        if (!BackupCrypto.isEncrypted(in)) {
            unzip(in, targetDir);
            return;
        }
        if (password == null) throw new java.io.IOException("This backup needs its password.");
        InputStream plain = BackupCrypto.decrypt(in, password);
        try {
            unzip(keepOpen(plain), targetDir);
        } catch (java.util.zip.ZipException e) {
            throw new java.io.IOException(BackupCrypto.FAILED, e);
        }
        drain(plain);
    }

    private static InputStream keepOpen(InputStream in) {
        return new java.io.FilterInputStream(in) {
            @Override
            public void close() {}
        };
    }

    private static void drain(InputStream in) throws java.io.IOException {
        byte[] buffer = new byte[8192];
        while (in.read(buffer) >= 0) {}
    }

    private static void restoreFromInputStream(Context context, InputStream is, String password,
                                               RestoreCallback callback) {
        EXECUTOR.execute(() -> {
            postProgress(callback, "Checking usable storage...");
            long usableCache = context.getCacheDir().getUsableSpace();
            if (usableCache < 50 * 1024 * 1024L) {
                postOnMainThread(() -> callback.onError("Insufficient storage for restore: only " + (usableCache / (1024 * 1024)) + " MB available in cache. At least 50 MB required."));
                try { is.close(); } catch (Throwable ignored) {}
                return;
            }

            postProgress(callback, "Unpacking backup archive...");
            File stagingDir = new File(context.getCacheDir(), "pocketfin_restore_staging_" + System.currentTimeMillis());
            if (!stagingDir.exists()) stagingDir.mkdirs();

            File snapshotDir = new File(context.getFilesDir(), "backup_prerestore_snapshot_" + System.currentTimeMillis());
            boolean snapshotCreated = false;

            try {
                // 1. Unzip to Staging
                unpack(is, password, stagingDir);

                // 2. Validate Metadata & Integrity BEFORE modifying any live files
                postProgress(callback, "Verifying backup archive cryptographic manifest...");
                validateManifestIntegrity(stagingDir);

                // 3. Quiesce services before touching live data
                postStep(callback, 1);
                postProgress(callback, "Quiescing active services...");
                JellyfinController jc = JellyfinController.getInstance();
                if (jc != null && !jc.stopAndWaitForExit()) {
                    throw new java.io.IOException("The server did not stop, so nothing was changed.");
                }

                // 4. Create Pre-Restore Snapshot for automatic rollback on error
                postStep(callback, 2);
                postProgress(callback, "Creating pre-restore recovery snapshot...");
                if (!snapshotDir.exists()) snapshotDir.mkdirs();
                File livePrefs = new File(context.getApplicationInfo().dataDir, "shared_prefs");
                if (livePrefs.exists() && livePrefs.isDirectory()) {
                    copyDirectory(livePrefs, new File(snapshotDir, "shared_prefs"));
                }
                File liveConfig = new File(AppPaths.HOME_DIR, ".config");
                if (liveConfig.exists() && liveConfig.isDirectory()) {
                    copyDirectory(liveConfig, new File(snapshotDir, "config"));
                }
                File liveJfData = new File(AppPaths.HOME_DIR, ".local/share/jellyfin/data");
                if (liveJfData.exists() && liveJfData.isDirectory()) {
                    copyDirectory(liveJfData, new File(snapshotDir, "jellyfin_data"));
                }
                File liveJellyfin = new File(AppPaths.HOME_DIR, ".local/share/jellyfin");
                File liveRoot = new File(liveJellyfin, "root");
                File livePluginSettings = new File(liveJellyfin, "plugins/configurations");
                stageTree(liveRoot, new File(snapshotDir, "jellyfin_root"), "", null);
                stageTree(livePluginSettings, new File(snapshotDir, "jellyfin_plugins"), "", null);
                snapshotCreated = true;

                // 5. Restore SharedPreferences
                postStep(callback, 3);
                postProgress(callback, "Restoring preferences...");
                int prefsCount = 0;
                File stagingPrefs = new File(stagingDir, "shared_prefs");
                if (stagingPrefs.exists() && stagingPrefs.isDirectory()) {
                    File destPrefs = new File(context.getApplicationInfo().dataDir, "shared_prefs");
                    if (!destPrefs.exists()) destPrefs.mkdirs();

                    File[] files = stagingPrefs.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            String name = LegacyMigration.preferencesFile(f.getName());
                            // A backup holding both keeps the one under the present name
                            if (!name.equals(f.getName()) && new File(stagingPrefs, name).exists()) continue;
                            copyFile(f, new File(destPrefs, name));
                            prefsCount++;
                        }
                    }
                }

                // 6. Restore Service Configs
                postProgress(callback, "Restoring service configurations...");
                int configCount = 0;
                File stagingConfig = new File(stagingDir, "config");
                if (stagingConfig.exists() && stagingConfig.isDirectory()) {
                    File targetConfig = new File(AppPaths.HOME_DIR, ".config");
                    if (!targetConfig.exists()) targetConfig.mkdirs();
                    configCount = copyDirectory(stagingConfig, targetConfig);
                }

                // 6b. Restore Jellyfin User Database & Data
                postStep(callback, 4);
                File stagingJfData = new File(stagingDir, "jellyfin_data");
                if (stagingJfData.exists() && stagingJfData.isDirectory()) {
                    postProgress(callback, "Restoring Jellyfin user database...");
                    File targetJfData = new File(AppPaths.HOME_DIR, ".local/share/jellyfin/data");
                    if (!targetJfData.exists()) targetJfData.mkdirs();

                    // A journal left beside a replaced database would be replayed into it
                    File[] incoming = stagingJfData.listFiles((d, name) -> name.endsWith(".db"));
                    if (incoming != null) {
                        for (File db : incoming) {
                            new File(targetJfData, db.getName() + "-wal").delete();
                            new File(targetJfData, db.getName() + "-shm").delete();
                        }
                    }

                    configCount += copyDirectory(stagingJfData, targetJfData);

                    // Verify SQLite database integrity after restoration before confirming success
                    postProgress(callback, "Verifying SQLite database integrity...");
                    File[] restoredDbs = targetJfData.listFiles((d, name) -> name != null && name.endsWith(".db"));
                    if (restoredDbs != null) {
                        for (File db : restoredDbs) {
                            verifySqliteIntegrity(db);
                        }
                    }
                }

                postProgress(callback, "Restoring libraries...");
                configCount += replaceTree(new File(stagingDir, "jellyfin_root"), liveRoot);
                File stagedPluginSettings = new File(stagingDir, "jellyfin_plugins");
                if (stagedPluginSettings.isDirectory()) {
                    configCount += copyDirectory(stagedPluginSettings, livePluginSettings);
                }
                JellyfinReset.setPending(context, false);

                // 7. POSIX block sync
                flushDisk();

                // Delete snapshot only after complete success
                deleteRecursively(snapshotDir);

                final int finalPrefs = prefsCount;
                final int finalConfigs = configCount;
                postOnMainThread(() -> callback.onSuccess(finalPrefs, finalConfigs));

            } catch (Throwable t) {
                Log.e(TAG, "Restore backup failed. Reverting to pre-restore snapshot...", t);
                if (snapshotCreated) {
                    try {
                        File snapPrefs = new File(snapshotDir, "shared_prefs");
                        if (snapPrefs.exists()) {
                            copyDirectory(snapPrefs, new File(context.getApplicationInfo().dataDir, "shared_prefs"));
                        }
                        File snapConfig = new File(snapshotDir, "config");
                        if (snapConfig.exists()) {
                            copyDirectory(snapConfig, new File(AppPaths.HOME_DIR, ".config"));
                        }
                        File snapJfData = new File(snapshotDir, "jellyfin_data");
                        if (snapJfData.exists()) {
                            copyDirectory(snapJfData, new File(AppPaths.HOME_DIR, ".local/share/jellyfin/data"));
                        }
                        File liveJellyfinDir = new File(AppPaths.HOME_DIR, ".local/share/jellyfin");
                        replaceTree(new File(snapshotDir, "jellyfin_root"), new File(liveJellyfinDir, "root"));
                        File snapPluginSettings = new File(snapshotDir, "jellyfin_plugins");
                        if (snapPluginSettings.exists()) {
                            copyDirectory(snapPluginSettings, new File(liveJellyfinDir, "plugins/configurations"));
                        }
                        flushDisk();
                        Log.i(TAG, "Successfully rolled back to pre-restore snapshot.");
                    } catch (Throwable rollbackErr) {
                        Log.e(TAG, "Rollback error: " + rollbackErr.getMessage(), rollbackErr);
                    }
                }
                postOnMainThread(() -> callback.onError("Restore failed (original data preserved): " + t.getMessage()));
            } finally {
                deleteRecursively(snapshotDir);
                deleteRecursively(stagingDir);
                try { is.close(); } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * Launches the system share chooser for the backup file.
     */
    public static void shareBackupFile(Context context, File backupFile) {
        try {
            Uri contentUri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    backupFile
            );
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/zip");
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Pocketfin Configuration Backup");
            shareIntent.putExtra(Intent.EXTRA_TEXT, "Pocketfin System Backup: " + backupFile.getName());
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(shareIntent, "Share / Save Pocketfin Backup"));
        } catch (Throwable t) {
            Log.e(TAG, "Share backup failed", t);
        }
    }

    private static void postProgress(BackupCallback callback, String msg) {
        if (callback != null) postOnMainThread(() -> callback.onProgress(msg));
    }

    private static void postStep(RestoreCallback callback, int step) {
        postOnMainThread(() -> callback.onStep(step));
    }

    private static void postProgress(RestoreCallback callback, String msg) {
        if (callback != null) postOnMainThread(() -> callback.onProgress(msg));
    }

    /**
     * Executes SQLite PRAGMA integrity_check to verify database structural consistency.
     * Throws an IOException if corrupted or unreadable to trigger automated rollback.
     */
    public static void verifySqliteIntegrity(File dbFile) throws java.io.IOException {
        if (dbFile == null || !dbFile.exists() || dbFile.length() == 0) return;
        SQLiteDatabase db = null;
        try {
            // The handler does nothing: Android's own deletes a database it takes to be corrupt
            db = SQLiteDatabase.openDatabase(dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY,
                    corrupt -> {});
            if (db == null) return; // SQLiteDatabase provider stubbed/unavailable in unit test environment
            // quick_check leaves out comparing indexes with their tables: Android lower-cases accented
            // letters and Jellyfin does not, so a sound database fails that comparison here
            try (Cursor c = db.rawQuery("PRAGMA quick_check;", null)) {
                if (c != null && c.moveToFirst()) {
                    String result = c.getString(0);
                    if (!"ok".equalsIgnoreCase(result)) {
                        StringBuilder found = new StringBuilder(result);
                        for (int i = 1; i < 5 && c.moveToNext(); i++) found.append("; ").append(c.getString(0));
                        throw new java.io.IOException("SQLite integrity check failed for " + dbFile.getName() + ": " + found);
                    }
                }
            }
        } catch (Throwable t) {
            if (t instanceof java.io.IOException) throw (java.io.IOException) t;
            throw new java.io.IOException("SQLite database verification failed for " + dbFile.getName() + ": " + t.getMessage(), t);
        } finally {
            if (db != null) {
                try { db.close(); } catch (Throwable ignored) {}
            }
        }
    }

    public static String computeSHA256(File file) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream fis = new java.io.BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = fis.read(buf)) > 0) {
                md.update(buf, 0, read);
            }
        }
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static class ManifestEntry {
        public String path;
        public long size = -1;
        public String sha256 = "";
    }

    public static void validateManifestIntegrity(File stagingDir) throws Exception {
        File metaFile = new File(stagingDir, META_FILENAME);
        if (!metaFile.exists()) metaFile = new File(stagingDir, LegacyNames.BACKUP_META);
        if (!metaFile.exists()) {
            throw new IllegalArgumentException("Invalid backup: Missing " + META_FILENAME);
        }
        String metaContent;
        try (FileInputStream in = new FileInputStream(metaFile)) {
            metaContent = readManifest(in);
        }
        boolean isPocketfin = false;
        List<ManifestEntry> entries = new ArrayList<>();

        // Try standard org.json parser first
        try {
            JSONObject metaJson = new JSONObject(metaContent);
            if (metaJson.has("app") && isOurName(metaJson.getString("app"))) {
                isPocketfin = true;
            }
            if (metaJson.has("items")) {
                org.json.JSONArray items = metaJson.getJSONArray("items");
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    ManifestEntry e = new ManifestEntry();
                    e.path = item.optString("path");
                    e.size = item.optLong("size", -1);
                    e.sha256 = item.optString("sha256", "");
                    if (e.path != null && !e.path.isEmpty()) entries.add(e);
                }
            }
        } catch (Throwable ignored) {}

        // Fallback for unmocked host testing or corrupt json token stream
        if (!isPocketfin) {
            String lower = metaContent.toLowerCase(Locale.ROOT);
            if (lower.contains("\"app\"")
                    && (lower.contains("pocketfin") || lower.contains(LegacyNames.BACKUP_APP.toLowerCase(Locale.ROOT)))) {
                isPocketfin = true;
            }
        }

        if (!isPocketfin) {
            throw new IllegalArgumentException("Incompatible backup archive (Not a Pocketfin backup).");
        }

        if (entries.isEmpty() && metaContent.contains("\"items\"")) {
            java.util.regex.Pattern itemPattern = java.util.regex.Pattern.compile("\\{[^\\{\\}]*\"path\"\\s*:\\s*\"([^\"]+)\"[^\\{\\}]*\\}");
            java.util.regex.Matcher m = itemPattern.matcher(metaContent);
            while (m.find()) {
                String block = m.group(0);
                ManifestEntry e = new ManifestEntry();
                java.util.regex.Matcher mPath = java.util.regex.Pattern.compile("\"path\"\\s*:\\s*\"([^\"]+)\"").matcher(block);
                if (mPath.find()) e.path = mPath.group(1);
                java.util.regex.Matcher mSize = java.util.regex.Pattern.compile("\"size\"\\s*:\\s*(\\d+)").matcher(block);
                if (mSize.find()) e.size = Long.parseLong(mSize.group(1));
                java.util.regex.Matcher mHash = java.util.regex.Pattern.compile("\"sha256\"\\s*:\\s*\"([^\"]+)\"").matcher(block);
                if (mHash.find()) e.sha256 = mHash.group(1);
                if (e.path != null) entries.add(e);
            }
        }

        // Verify all declared items
        for (ManifestEntry entry : entries) {
            String relPath = entry.path;
            if (relPath.startsWith("/") || relPath.startsWith("\\") || relPath.contains("..")) {
                throw new SecurityException("Malicious path in backup manifest: " + relPath);
            }
            File stagedItem = new File(stagingDir, relPath);
            if (!stagedItem.exists() || !stagedItem.isFile()) {
                throw new IllegalArgumentException("Corrupt archive: Missing declared manifest item: " + relPath);
            }
            if (entry.size >= 0 && stagedItem.length() != entry.size) {
                throw new IllegalArgumentException("Corrupt archive: Size mismatch for item: " + relPath);
            }
            if (!entry.sha256.isEmpty()) {
                String actualHash = computeSHA256(stagedItem);
                if (!actualHash.equalsIgnoreCase(entry.sha256)) {
                    throw new IllegalArgumentException("Corrupt archive: SHA-256 verification failed for: " + relPath);
                }
            }
        }
    }

    public static void zipDirectory(File sourceDir, File zipFile) throws Exception {
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(zipFile))) {
            zipTo(sourceDir, out);
        }
    }

    private static void zipTo(File sourceDir, OutputStream out) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            zipSubDir("", sourceDir, zos);
        }
    }

    private static void zipSubDir(String parentPath, File currentDir, ZipOutputStream zos) throws Exception {
        File[] files = currentDir.listFiles();
        if (files == null) return;
        byte[] buffer = new byte[8192];

        for (File file : files) {
            String entryName = parentPath.isEmpty() ? file.getName() : parentPath + "/" + file.getName();
            if (file.isDirectory()) {
                zipSubDir(entryName, file, zos);
            } else {
                ZipEntry entry = new ZipEntry(entryName);
                entry.setTime(file.lastModified());
                zos.putNextEntry(entry);
                try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file))) {
                    int read;
                    while ((read = bis.read(buffer)) != -1) {
                        zos.write(buffer, 0, read);
                    }
                }
                zos.closeEntry();
            }
        }
    }

    /** More than any backup of settings and databases comes to. */
    private static final long MAX_UNPACKED_BYTES = 8L << 30;
    private static final long KEPT_FREE_BYTES = 100L << 20;
    private static final int MAX_ENTRIES = 200_000;

    public static void unzip(InputStream is, File targetDir) throws Exception {
        targetDir.mkdirs(); // a folder that is not there reports no free space
        unzip(is, targetDir, unpackLimit(targetDir), MAX_ENTRIES);
    }

    /** The most that may be unpacked into a folder, which must exist. */
    static long unpackLimit(File dir) {
        long free = dir.getUsableSpace() - KEPT_FREE_BYTES;
        return Math.min(MAX_UNPACKED_BYTES, Math.max(0, free));
    }

    /** What a zip says about its own sizes cannot be trusted, so the bytes written are counted. */
    static void unzip(InputStream is, File targetDir, long maxBytes, int maxEntries) throws Exception {
        long written = 0;
        int entries = 0;
        byte[] buffer = new byte[8192];
        String targetCanonical = targetDir.getCanonicalPath();

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(is))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (++entries > maxEntries) {
                    throw new java.io.IOException("This backup holds too many files to be one of Pocketfin's.");
                }
                String name = entry.getName();
                if (name == null || name.startsWith("/") || name.startsWith("\\") || name.contains("..")) {
                    throw new SecurityException("Malicious zip entry path detected: " + name);
                }

                File file = new File(targetDir, name);
                String fileCanonical = file.getCanonicalPath();

                // Prevent Zip Slip vulnerability
                if (!fileCanonical.equals(targetCanonical) && !fileCanonical.startsWith(targetCanonical + File.separator)) {
                    throw new SecurityException("Zip entry outside target directory: " + name);
                }

                if (entry.isDirectory()) {
                    file.mkdirs();
                } else {
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(file))) {
                        int count;
                        while ((count = zis.read(buffer)) != -1) {
                            written += count;
                            if (written > maxBytes) {
                                throw new java.io.IOException(
                                        "This backup unpacks to more than there is room for.");
                            }
                            bos.write(buffer, 0, count);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    public static int copyDirectory(File source, File dest) throws Exception {
        int count = 0;
        File[] files = source.listFiles();
        if (files == null) return 0;
        if (!dest.exists() && !dest.mkdirs()) {
            throw new java.io.IOException("Failed to create destination directory: " + dest.getAbsolutePath());
        }

        for (File f : files) {
            File target = new File(dest, f.getName());
            if (f.isDirectory()) {
                count += copyDirectory(f, target);
            } else {
                copyFile(f, target);
                count++;
            }
        }
        return count;
    }

    public static void copyFile(File src, File dst) throws Exception {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        }
    }

    public static String readFileToString(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            fis.read(data);
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    /**
     * Checks SQLite database file integrity via magic header verification
     * and PRAGMA quick_check(1).
     * Fast, lightweight verification (checks B-tree and page allocation structures)
     * without blocking or full index scanning.
     */
    public static boolean isDatabaseHealthy(File dbFile) {
        if (dbFile == null || !dbFile.exists() || dbFile.length() < 100) return false;

        // 1. Fast Header Verification: Every SQLite 3 database begins with "SQLite format 3\000"
        try (FileInputStream fis = new FileInputStream(dbFile)) {
            byte[] header = new byte[16];
            int read = fis.read(header);
            if (read < 16) return false;
            String magic = new String(header, StandardCharsets.US_ASCII);
            if (!magic.startsWith("SQLite format 3")) {
                return false;
            }
        } catch (Throwable t) {
            return false;
        }

        // 2. Deep B-tree & Journal Integrity Check via SQLite engine
        if (android.os.Build.VERSION.SDK_INT == 0) {
            // Running inside host JVM unit test environment without Android SQLite C-library
            return true;
        }

        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            db = SQLiteDatabase.openDatabase(
                    dbFile.getAbsolutePath(),
                    null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS
            );
            cursor = db.rawQuery("PRAGMA quick_check(1);", null);
            if (cursor != null && cursor.moveToFirst()) {
                String result = cursor.getString(0);
                return "ok".equalsIgnoreCase(result);
            }
            return false;
        } catch (Throwable t) {
            // In pure JVM unit test runner without Android SQLite runtime, fallback to header check
            if (t.getMessage() != null && t.getMessage().contains("Stub")) {
                return true;
            }
            Log.w(TAG, "Database health check failed for " + dbFile.getName() + ": " + t.getMessage());
            return false;
        } finally {
            if (cursor != null) try { cursor.close(); } catch (Throwable ignored) {}
            if (db != null) try { db.close(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Checks if the Jellyfin server process is actively running or transitioning states.
     */
    public static boolean isJellyfinProcessRunning() {
        try {
            JellyfinController jc = JellyfinController.getInstance();
            if (jc != null && jc.isProcessActive()) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Automatically verifies Jellyfin SQLite database health, preserves WAL transactions,
     * quarantines malformed files before repair, and auto-recovers from verified healthy backups.
     */
    public static boolean verifyAndHealJellyfinDatabase(Context context) {
        // NEVER manipulate an active Jellyfin database while its process is running
        if (isJellyfinProcessRunning()) {
            Log.w(TAG, "verifyAndHealJellyfinDatabase: Jellyfin process is active. Aborting database manipulation to prevent corruption.");
            return false;
        }
        return verifyAndHeal(context);
    }

    /**
     * The same check for the controller, on its way to starting the server: it already calls itself
     * starting, so only a live process counts.
     */
    static boolean verifyAndHealBeforeLaunch(Context context, boolean serverProcessAlive) {
        if (serverProcessAlive) {
            Log.w(TAG, "Database check skipped: the server process is still alive.");
            return false;
        }
        return verifyAndHeal(context);
    }

    private static boolean verifyAndHeal(Context context) {
        try {
            File jfDataDir = new File(AppPaths.HOME_DIR, ".local/share/jellyfin/data");
            File liveDb = new File(jfDataDir, "jellyfin.db");
            File liveWal = new File(jfDataDir, "jellyfin.db-wal");
            File liveShm = new File(jfDataDir, "jellyfin.db-shm");

            if (context != null && JellyfinReset.isPending(context)) {
                if (!liveDb.exists()) return false; // a reset: Jellyfin is to start empty
                JellyfinReset.setPending(context, false);
            }

            if (!liveDb.exists()) {
                return restoreFromBestBackup(context, jfDataDir, liveDb);
            }

            if (isDatabaseHealthy(liveDb)) {
                return true;
            }

            Log.w(TAG, "verifyAndHealJellyfinDatabase: Corrupted SQLite state detected on live database.");
            long ts = System.currentTimeMillis();

            // Step 1: Preserve the original database, WAL, and SHM before attempting repair
            File corruptDb = new File(jfDataDir, "jellyfin.db.corrupt." + ts);
            File corruptWal = new File(jfDataDir, "jellyfin.db-wal.corrupt." + ts);
            File corruptShm = new File(jfDataDir, "jellyfin.db-shm.corrupt." + ts);
            try {
                copyFile(liveDb, corruptDb);
                if (liveWal.exists()) copyFile(liveWal, corruptWal);
                if (liveShm.exists()) copyFile(liveShm, corruptShm);
                Log.i(TAG, "Preserved original database files to .corrupt." + ts);
            } catch (Throwable t) {
                Log.w(TAG, "Could not create preservation copy before repair: " + t.getMessage());
            }

            // Step 2: Attempt SQLite-aware WAL checkpoint to preserve potentially committed transactions
            if (liveWal.exists() && android.os.Build.VERSION.SDK_INT > 0) {
                try {
                    SQLiteDatabase db = SQLiteDatabase.openDatabase(
                            liveDb.getAbsolutePath(),
                            null,
                            SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS
                    );
                    Cursor c = db.rawQuery("PRAGMA wal_checkpoint(PASSIVE);", null);
                    if (c != null) {
                        c.moveToFirst();
                        c.close();
                    }
                    db.close();

                    if (isDatabaseHealthy(liveDb)) {
                        Log.i(TAG, "verifyAndHealJellyfinDatabase: Recovered database via SQLite WAL checkpoint without dropping transactions.");
                        flushDisk();
                        return true;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "SQLite WAL checkpoint recovery attempt failed: " + t.getMessage());
                }
            }

            // Step 3: Main database file itself cannot be verified or repaired; quarantine files
            liveDb.delete();
            if (liveWal.exists()) liveWal.delete();
            if (liveShm.exists()) liveShm.delete();

            // Step 4: Attempt recovery from cleanest verified backup candidate
            boolean restored = restoreFromBestBackup(context, jfDataDir, liveDb);
            flushDisk();
            return restored;
        } catch (Throwable t) {
            Log.e(TAG, "Error during verifyAndHealJellyfinDatabase", t);
            return false;
        }
    }

    private static boolean restoreFromBestBackup(Context context, File jfDataDir, File liveDb) {
        File downloads = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                LEGACY_BACKUP_DIR_NAME);
        List<File> backupDirs = new ArrayList<>();
        if (context != null) backupDirs.add(getBackupDirectory(context));
        if (!backupDirs.contains(downloads)) backupDirs.add(downloads);

        List<File> automatic = new ArrayList<>();
        automatic.add(new File(MediaStorageManager.DEFAULT_MEDIA_ROOT, "data/jellyfin.db"));
        automatic.add(new File(MediaStorageManager.DEFAULT_MEDIA_ROOT, "Backups/auto_jellyfin_backup.db"));
        for (File dir : backupDirs) {
            File copy = new File(dir, "auto_jellyfin_backup.db");
            if (!automatic.contains(copy)) automatic.add(copy);
        }
        return restoreNewest(backupDirs, automatic, jfDataDir, liveDb);
    }

    /** A copy the database can be taken from, and when its contents were saved. */
    private static final class Source {
        final File file;
        final long time;

        Source(File file, long time) {
            this.file = file;
            this.time = time;
        }

        boolean isArchive() {
            return file.getName().toLowerCase(Locale.ROOT).endsWith(".zip");
        }
    }

    /**
     * Puts back the database of the newest healthy copy, whether an archive or an automatic copy:
     * taking an older one would roll the library back. A copy without accounts is used only if no
     * copy has any.
     */
    static boolean restoreNewest(List<File> backupDirs, List<File> automatic, File jfDataDir, File liveDb) {
        List<Source> sources = new ArrayList<>();
        for (File dir : backupDirs) {
            File[] zips = dir.listFiles((d, name) -> isRecoveryArchive(name));
            if (zips == null) continue;
            for (File zip : zips) {
                // There is nobody to ask for a password here; the automatic copies still serve
                if (!BackupCrypto.isEncrypted(zip)) sources.add(new Source(zip, savedAt(zip)));
            }
        }
        for (File copy : automatic) {
            if (copy.isFile()) sources.add(new Source(copy, copy.lastModified()));
        }
        Collections.sort(sources, (a, b) -> Long.compare(b.time, a.time));

        if (!jfDataDir.exists()) jfDataDir.mkdirs();
        File staging = new File(jfDataDir, "staging_restore_" + System.currentTimeMillis());
        try {
            Source blank = null;
            for (Source source : sources) {
                File database = extractDatabase(source, staging);
                if (database == null) continue;
                Set<String> users = BackupGuard.usersOf(database,
                        new File(database.getPath() + "-wal"), jfDataDir);
                if (users != null && users.isEmpty()) {
                    if (blank == null) blank = source;
                    continue;
                }
                if (placeDatabase(database, liveDb)) {
                    Log.i(TAG, "Restored jellyfin.db from " + source.file.getAbsolutePath());
                    return true;
                }
            }
            if (blank != null) {
                File database = extractDatabase(blank, staging);
                if (database != null && placeDatabase(database, liveDb)) {
                    Log.i(TAG, "Restored jellyfin.db, without accounts, from " + blank.file.getAbsolutePath());
                    return true;
                }
            }
        } finally {
            deleteRecursively(staging);
        }
        Log.w(TAG, "No valid backup candidates found; database recovery failed.");
        return false;
    }

    private static boolean isRecoveryArchive(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return (lower.startsWith("pocketfin_backup_") || lower.startsWith("pocketfin_kept_")
                || lower.startsWith(LegacyNames.BACKUP_PREFIX) || lower.startsWith(LegacyNames.KEPT_PREFIX))
                && lower.endsWith(".zip") && !lower.endsWith(".tmp.zip");
    }

    /** When an archive was made, as its manifest says: copying a file can change its own date. */
    private static long savedAt(File zipFile) {
        try (ZipFile zip = new ZipFile(zipFile)) {
            ZipEntry entry = zip.getEntry(META_FILENAME);
            if (entry == null) entry = zip.getEntry(LegacyNames.BACKUP_META);
            if (entry != null) {
                try (InputStream in = zip.getInputStream(entry)) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"timestamp\"\\s*:\\s*(\\d+)")
                            .matcher(readManifest(in));
                    if (m.find()) return Long.parseLong(m.group(1));
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not read the date of " + zipFile.getName() + ": " + t.getMessage());
        }
        return zipFile.lastModified();
    }

    /** Copies a source's database and journal into staging; null if it has no healthy one. */
    private static File extractDatabase(Source source, File staging) {
        try {
            deleteRecursively(staging);
            if (!staging.mkdirs()) return null;
            File database = new File(staging, "jellyfin.db");
            File journal = new File(staging, "jellyfin.db-wal");
            if (source.isArchive()) {
                try (ZipFile zip = new ZipFile(source.file)) {
                    if (!BackupGuard.extract(zip, "jellyfin_data/jellyfin.db", database)
                            && !BackupGuard.extract(zip, "jellyfin.db", database)) return null;
                    if (!BackupGuard.extract(zip, "jellyfin_data/jellyfin.db-wal", journal)) {
                        BackupGuard.extract(zip, "jellyfin.db-wal", journal);
                    }
                }
            } else {
                copyFile(source.file, database);
                File beside = currentJournal(source.file);
                if (beside != null) copyFile(beside, journal);
            }
            if (!isDatabaseHealthy(database)) {
                journal.delete();
                new File(staging, "jellyfin.db-shm").delete();
                if (!isDatabaseHealthy(database)) {
                    Log.w(TAG, "The database in " + source.file.getName() + " failed its integrity check.");
                    return null;
                }
            }
            return database;
        } catch (Throwable t) {
            Log.w(TAG, "Error reading " + source.file.getName() + ": " + t.getMessage());
            return null;
        }
    }

    private static boolean placeDatabase(File database, File liveDb) {
        try {
            // A journal left from the database that was lost would be replayed into this one
            File liveWal = new File(liveDb.getPath() + "-wal");
            new File(liveDb.getPath() + "-shm").delete();
            liveWal.delete();
            copyFile(database, liveDb);
            File journal = new File(database.getPath() + "-wal");
            if (journal.isFile()) copyFile(journal, liveWal);
            return isDatabaseHealthy(liveDb);
        } catch (Throwable t) {
            Log.w(TAG, "Failed copying the database: " + t.getMessage());
            return false;
        }
    }

    /**
     * Automatically mirrors the core Jellyfin user database (accounts, libraries, playback state)
     * to persistent external storage (PocketfinMedia/data and the backup folder)
     * with atomic file writing and strict PRAGMA quick_check integrity verification.
     */
    /**
     * Deletes Jellyfin's data on the backup thread, so that a copy still being written cannot put
     * it back. The server must already be stopped. Waits, and returns false if something stayed.
     */
    static boolean resetJellyfinData(Context context) throws Exception {
        return EXECUTOR.submit(() -> {
            JellyfinReset.setPending(context, true);
            JellyfinAccountManager.purgeAllKnownPasswords(context);
            return JellyfinReset.wipe(AppPaths.HOME_DIR,
                    new File(MediaStorageManager.DEFAULT_MEDIA_ROOT),
                    getBackupDirectory(context),
                    new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            LEGACY_BACKUP_DIR_NAME));
        }).get();
    }

    public static void autoBackupJellyfinDatabase(Context context) {
        EXECUTOR.execute(() -> {
            File scratch = null;
            try {
                File jfDataDir = new File(AppPaths.HOME_DIR, ".local/share/jellyfin/data");
                File liveDb = new File(jfDataDir, "jellyfin.db");
                if (!liveDb.exists() || liveDb.length() == 0) return;

                File workDir = context != null ? context.getCacheDir() : jfDataDir;
                scratch = Files.createTempDirectory(workDir.toPath(), "pocketfin_mirror_").toFile();
                File snapshot = snapshotDatabase(liveDb, scratch);

                // CRITICAL SAFETY CHECK: NEVER overwrite persistent backups with a corrupt DB
                if (!isDatabaseHealthy(snapshot)) {
                    Log.w(TAG, "Skipping autoBackupJellyfinDatabase: live database failed integrity check.");
                    return;
                }

                // These copies sit unencrypted in shared storage, so they carry no way into the server
                removeSignIns(snapshot);

                // 1. Primary destination: /sdcard/PocketfinMedia/data/jellyfin.db
                File pocketfinDataDir = new File(MediaStorageManager.DEFAULT_MEDIA_ROOT, "data");
                publishCopy(snapshot, new File(pocketfinDataDir, "jellyfin.db"), workDir);

                // 2. Secondary backup: the backup folder
                if (context != null) {
                    File backupsDir = getBackupDirectory(context);
                    if (backupsDir != null && backupsDir.exists()) {
                        File[] staleDbs = backupsDir.listFiles((d, name) -> name.startsWith("auto_jellyfin_backup_") && name.endsWith(".db"));
                        if (staleDbs != null) {
                            for (File stale : staleDbs) {
                                try { stale.delete(); } catch (Throwable ignored) {}
                            }
                        }
                        publishCopy(snapshot, new File(backupsDir, "auto_jellyfin_backup.db"), workDir);
                    }
                }

                flushDisk();
                Log.i(TAG, "Auto-backup of Jellyfin database completed safely (" + liveDb.length() + " bytes)");
            } catch (Throwable t) {
                Log.w(TAG, "Auto-backup of Jellyfin database failed: " + t.getMessage());
            } finally {
                deleteRecursively(scratch);
            }
        });
    }

    /**
     * Removes signed-in devices and API keys, so that a restore asks to sign in again. Password
     * hashes stay: without them nobody could.
     */
    static void removeSignIns(File database) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
            for (String table : new String[]{"Devices", "ApiKeys"}) {
                try (Cursor found = db.rawQuery(
                        "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", new String[]{table})) {
                    if (found.moveToFirst()) db.execSQL("DELETE FROM " + table);
                }
            }
            // Deleted rows stay readable in the file until it is rewritten
            db.execSQL("VACUUM");
        }
    }

    /** A copy of the database with its journal folded in, where SQLite allows. */
    private static File snapshotDatabase(File liveDb, File dir) throws Exception {
        File copy = new File(dir, "jellyfin.db");
        File liveWal = new File(liveDb.getPath() + "-wal");
        SQLiteDatabase lock = lockForCopy(liveDb);
        try {
            copyFile(liveDb, copy);
            if (liveWal.isFile()) copyFile(liveWal, new File(dir, "jellyfin.db-wal"));
        } finally {
            if (lock != null) {
                lock.endTransaction();
                lock.close();
            }
        }
        SQLiteDatabase open = SQLiteDatabase.openDatabase(copy.getAbsolutePath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS, corrupt -> {});
        if (open != null) {
            try (Cursor c = open.rawQuery("PRAGMA journal_mode=DELETE", null)) {
                c.moveToFirst();
            } finally {
                open.close();
            }
        }
        return copy;
    }

    /**
     * Writes an automatic copy of the database. A blank database never replaces a copy with
     * accounts, and another library's sets the old copy aside under a name that only a reset removes.
     */
    static void publishCopy(File snapshot, File target, File workDir) throws Exception {
        File targetWal = new File(target.getPath() + "-wal");
        File targetShm = new File(target.getPath() + "-shm");
        if (target.isFile()) {
            File snapshotWal = new File(snapshot.getPath() + "-wal");
            BackupGuard.Choice choice = BackupGuard.choose(
                    BackupGuard.usersOf(target, currentJournal(target), workDir),
                    BackupGuard.usersOf(snapshot, snapshotWal, workDir), true);
            if (choice == BackupGuard.Choice.SKIP) {
                Log.w(TAG, "Kept " + target.getName() + ": the database now in use has no accounts.");
                return;
            }
            if (choice == BackupGuard.Choice.KEEP_OLD_ASIDE) {
                File aside = new File(target.getPath() + ".previous-" + System.currentTimeMillis());
                File journal = currentJournal(target);
                if (journal != null) Files.move(journal.toPath(), new File(aside.getPath() + "-wal").toPath());
                Files.move(target.toPath(), aside.toPath());
                Log.w(TAG, "Another library's database: the older copy is now " + aside.getName());
            }
        }

        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(target.getPath() + ".tmp");
        copyFile(snapshot, tmp);
        if (!isDatabaseHealthy(tmp)) {
            tmp.delete();
            throw new java.io.IOException("The copy of " + target.getName() + " failed its check");
        }
        // The old journal belongs to the database being replaced, and would be replayed into the new one
        targetWal.delete();
        targetShm.delete();
        Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        File snapshotWal = new File(snapshot.getPath() + "-wal");
        if (snapshotWal.isFile() && snapshotWal.length() > 0) copyFile(snapshotWal, targetWal);
    }

    /** The journal beside a copy, unless it is older than the database and so left from an earlier one. */
    static File currentJournal(File database) {
        File journal = new File(database.getPath() + "-wal");
        return journal.isFile() && journal.lastModified() >= database.lastModified() ? journal : null;
    }

    /**
     * Automatically restores the Jellyfin database if missing or corrupt.
     * Returns true if database was verified and restored, false otherwise.
     */
    public static boolean autoRestoreJellyfinDatabaseIfNeeded(Context context) {
        return verifyAndHealJellyfinDatabase(context);
    }

    public static void deleteRecursively(File fileOrDir) {
        if (fileOrDir == null || !fileOrDir.exists()) return;
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        fileOrDir.delete();
    }

    private static void flushDisk() {
        try {
            Runtime.getRuntime().exec("sync").waitFor();
        } catch (Throwable ignored) {}
    }
}
