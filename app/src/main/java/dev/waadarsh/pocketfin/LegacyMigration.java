package dev.waadarsh.pocketfin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.Set;

/** Moves what {@link LegacyNames} lists to its present name. */
public final class LegacyMigration {

    private static final String TAG = "LegacyMigration";
    private static final String NAME = "pocketfin";

    private LegacyMigration() {}

    /**
     * Moves the settings files to their present names. Runs before anything reads them. An old file
     * is deleted only once the new one is on disk, so a cut-off move is finished at the next start.
     */
    static void preferences(Context context) {
        File folder = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        for (String suffix : LegacyNames.PREFERENCE_SUFFIXES) {
            String old = LegacyNames.PREFERENCES_PREFIX + suffix;
            try {
                SharedPreferences from = context.getSharedPreferences(old, Context.MODE_PRIVATE);
                Map<String, ?> values = from.getAll();
                if (values.isEmpty()) {
                    if (new File(folder, old + ".xml").exists()) context.deleteSharedPreferences(old);
                    continue;
                }
                if (copy(values, context.getSharedPreferences(NAME + suffix, Context.MODE_PRIVATE))) {
                    context.deleteSharedPreferences(old);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not move the settings in " + old, e);
            }
        }
    }

    /** What is already under the present name is newer, and stays. */
    @SuppressWarnings("unchecked")
    private static boolean copy(Map<String, ?> values, SharedPreferences to) {
        SharedPreferences.Editor editor = to.edit();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (to.contains(key)) continue;
            if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
            else if (value instanceof Float) editor.putFloat(key, (Float) value);
            else if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof Set) editor.putStringSet(key, (Set<String>) value);
        }
        return editor.commit();
    }

    /** The present file name for a settings file in a backup. */
    static String preferencesFile(String fileName) {
        for (String suffix : LegacyNames.PREFERENCE_SUFFIXES) {
            if (fileName.equals(LegacyNames.PREFERENCES_PREFIX + suffix + ".xml")) {
                return NAME + suffix + ".xml";
            }
        }
        return fileName;
    }

    /**
     * Gives {@code replacement} what the owner chose for the old channel, and removes that one. Call
     * before creating the replacement.
     */
    static void retireChannel(NotificationManager manager, String oldId, NotificationChannel replacement) {
        try {
            NotificationChannel old = manager.getNotificationChannel(oldId);
            if (old == null) return;
            replacement.setImportance(old.getImportance());
            replacement.setSound(old.getSound(), old.getAudioAttributes());
            replacement.enableVibration(old.shouldVibrate());
            replacement.setShowBadge(old.canShowBadge());
            manager.deleteNotificationChannel(oldId);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not replace the notification channel " + oldId, e);
        }
    }

    /**
     * Renames the backup an earlier version wrote under {@code name}'s old name, so that it is looked
     * after as that one: kept aside if it holds another library, replaced if not.
     *
     * @return false if the old file is there and could not be renamed
     */
    static boolean adoptBackup(File folder, String name) {
        String oldName = BackupRestoreManager.LATEST_NAME.equals(name) ? LegacyNames.BACKUP_LATEST
                : BackupRestoreManager.SAFETY_NAME.equals(name) ? LegacyNames.BACKUP_BEFORE_RESET : null;
        if (oldName == null) return true;
        File old = new File(folder, oldName);
        File present = new File(folder, name);
        if (!old.isFile() || present.exists()) return true;
        try {
            Files.move(old.toPath(), present.toPath());
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Could not rename " + oldName, e);
            return false;
        }
    }
}
