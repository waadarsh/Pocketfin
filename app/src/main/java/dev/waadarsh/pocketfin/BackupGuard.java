package dev.waadarsh.pocketfin;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Keeps an empty or unrelated database from taking the place of a backup that has a library in it.
 * A database is told apart by its accounts: Jellyfin gives each a random id.
 */
final class BackupGuard {
    private static final String TAG = "BackupGuard";

    /** Reads the account ids of a database that may be written to; null when they cannot be read. */
    interface UserReader {
        Set<String> read(File database);
    }

    static UserReader reader = BackupGuard::readUsers;

    enum Choice { REPLACE, KEEP_OLD_ASIDE, SKIP }

    private BackupGuard() {}

    /**
     * What to do with an existing copy, given its accounts and those of the one about to replace it.
     * A null set means unreadable.
     *
     * @param automatic the new copy was not asked for, so a blank one is simply not written
     */
    static Choice choose(Set<String> existing, Set<String> incoming, boolean automatic) {
        if (existing != null && existing.isEmpty()) return Choice.REPLACE;
        // Neither can be judged: carry on, or every backup would set another copy aside
        if (existing == null && incoming == null) return Choice.REPLACE;
        if (incoming != null && incoming.isEmpty()) {
            return automatic ? Choice.SKIP : Choice.KEEP_OLD_ASIDE;
        }
        if (existing == null || incoming == null) return Choice.KEEP_OLD_ASIDE;
        for (String id : incoming) {
            if (existing.contains(id)) return Choice.REPLACE;
        }
        return Choice.KEEP_OLD_ASIDE;
    }

    /** The accounts of a database and its journal, read from a throwaway copy so neither is touched. */
    static Set<String> usersOf(File database, File journal, File workDir) {
        if (!database.isFile()) return new HashSet<>();
        File scratch = null;
        try {
            scratch = Files.createTempDirectory(workDir.toPath(), "guard_").toFile();
            File copy = new File(scratch, "jellyfin.db");
            BackupRestoreManager.copyFile(database, copy);
            if (journal != null && journal.isFile()) {
                BackupRestoreManager.copyFile(journal, new File(scratch, "jellyfin.db-wal"));
            }
            return reader.read(copy);
        } catch (Exception e) {
            Log.w(TAG, "Could not read the accounts in " + database.getName() + ": " + e.getMessage());
            return null;
        } finally {
            BackupRestoreManager.deleteRecursively(scratch);
        }
    }

    /** The accounts in a backup archive: none if it holds no database, null if it cannot be read. */
    static Set<String> usersInZip(File zipFile, File workDir) {
        File scratch = null;
        try (ZipFile zip = new ZipFile(zipFile)) {
            scratch = Files.createTempDirectory(workDir.toPath(), "guard_").toFile();
            File database = new File(scratch, "jellyfin.db");
            if (!extract(zip, "jellyfin_data/jellyfin.db", database)) return new HashSet<>();
            extract(zip, "jellyfin_data/jellyfin.db-wal", new File(scratch, "jellyfin.db-wal"));
            return reader.read(database);
        } catch (Exception e) {
            Log.w(TAG, "Could not read the accounts in " + zipFile.getName() + ": " + e.getMessage());
            return null;
        } finally {
            BackupRestoreManager.deleteRecursively(scratch);
        }
    }

    /** Copies one entry out, within the room a restore has; false if the zip does not hold it. */
    static boolean extract(ZipFile zip, String name, File target) throws IOException {
        return extract(zip, name, target, BackupRestoreManager.unpackLimit(target.getParentFile()));
    }

    static boolean extract(ZipFile zip, String name, File target, long maxBytes) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) return false;
        long written = 0;
        try (InputStream in = zip.getInputStream(entry);
             OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) {
                written += n;
                if (written > maxBytes) break;
                out.write(buffer, 0, n);
            }
        }
        if (written > maxBytes) {
            target.delete();
            throw new IOException(name + " unpacks to more than there is room for.");
        }
        return true;
    }

    private static Set<String> readUsers(File database) {
        SQLiteDatabase db = null;
        try {
            // The handler does nothing: Android's own deletes a database it takes to be corrupt
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS, corrupt -> {});
            if (db == null) return null; // unit tests have no SQLite
            Set<String> ids = new HashSet<>();
            try (Cursor c = db.rawQuery("SELECT Id FROM Users", null)) {
                while (c.moveToNext()) ids.add(String.valueOf(c.getString(0)).toUpperCase(Locale.ROOT));
            }
            return ids;
        } catch (Throwable t) {
            Log.w(TAG, "Could not read the accounts: " + t.getMessage());
            return null;
        } finally {
            if (db != null) db.close();
        }
    }
}
