package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A phone updated from an earlier version keeps its settings, channels and backups. */
@RunWith(RobolectricTestRunner.class)
public class LegacyMigrationTest {

    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private final Context context = RuntimeEnvironment.getApplication();

    private SharedPreferences prefs(String name) {
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    @Test
    public void settingsMoveWithEveryTypeOfValue() {
        prefs("fishbowl_settings").edit().putBoolean("on", true).putInt("i", 3).putLong("l", 4L)
                .putFloat("f", 1.5f).putString("s", "text")
                .putStringSet("set", new HashSet<>(Collections.singletonList("a"))).commit();
        prefs("fishbowl").edit().putBoolean("start_on_boot", true).commit();

        LegacyMigration.preferences(context);

        SharedPreferences moved = prefs("pocketfin_settings");
        assertTrue(moved.getBoolean("on", false));
        assertEquals(3, moved.getInt("i", 0));
        assertEquals(4L, moved.getLong("l", 0));
        assertEquals(1.5f, moved.getFloat("f", 0), 0);
        assertEquals("text", moved.getString("s", null));
        assertEquals(Collections.singleton("a"), moved.getStringSet("set", null));
        assertTrue(BootReceiver.isOn(context));
        assertTrue(prefs("fishbowl_settings").getAll().isEmpty());
    }

    @Test
    public void aValueAlreadyUnderThePresentNameStays() {
        prefs("fishbowl_storage").edit().putString("media_root", "/old").putString("only_old", "x").commit();
        prefs("pocketfin_storage").edit().putString("media_root", "/new").commit();

        LegacyMigration.preferences(context);
        LegacyMigration.preferences(context); // a second start changes nothing

        assertEquals("/new", prefs("pocketfin_storage").getString("media_root", null));
        assertEquals("x", prefs("pocketfin_storage").getString("only_old", null));
    }

    @Test
    public void onlyTheListedSettingsFilesAreRenamed() {
        assertEquals("pocketfin.xml", LegacyMigration.preferencesFile("fishbowl.xml"));
        assertEquals("pocketfin_jellyfin_secure_credentials.xml",
                LegacyMigration.preferencesFile("fishbowl_jellyfin_secure_credentials.xml"));
        assertEquals("web_theme.xml", LegacyMigration.preferencesFile("web_theme.xml"));
    }

    @Test
    public void aChannelKeepsWhatTheOwnerChose() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                LegacyNames.SERVER_CHANNEL, "Server", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel replacement = new NotificationChannel(
                JellyfinServerService.CHANNEL_ID, "Server", NotificationManager.IMPORTANCE_DEFAULT);

        LegacyMigration.retireChannel(manager, LegacyNames.SERVER_CHANNEL, replacement);

        assertEquals(NotificationManager.IMPORTANCE_LOW, replacement.getImportance());
        assertEquals(null, manager.getNotificationChannel(LegacyNames.SERVER_CHANNEL));
    }

    @Test
    public void theOldLatestBackupIsRenamed() throws IOException {
        File folder = temp.newFolder();
        File old = new File(folder, "FishBowl_Backup_Latest.zip");
        Files.write(old.toPath(), new byte[] {1});

        assertTrue(LegacyMigration.adoptBackup(folder, BackupRestoreManager.LATEST_NAME));

        assertFalse(old.exists());
        assertTrue(new File(folder, BackupRestoreManager.LATEST_NAME).isFile());
    }

    @Test
    public void oldBackupsArePrunedByTheSameRule() throws IOException {
        File folder = temp.newFolder();
        File old = new File(folder, "FishBowl_Backup_20261101_100000.zip");
        File kept = new File(folder, "FishBowl_Kept_1.zip");
        File present = new File(folder, BackupRestoreManager.LATEST_NAME);
        for (File file : new File[] {old, kept, present}) Files.write(file.toPath(), new byte[] {1});
        assertTrue(old.setLastModified(1_000_000L));

        BackupRestoreManager.pruneOldBackups(folder, 1);

        assertFalse(old.exists());
        assertTrue(kept.exists());
        assertTrue(present.exists());
    }

    /** A backup as 1.19.0 wrote it. */
    private File oldBackup() throws Exception {
        String settings = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
                + "<map><string name=\"theme\">dark</string></map>\n";
        File plain = temp.newFile("settings.xml");
        Files.write(plain.toPath(), settings.getBytes(StandardCharsets.UTF_8));
        String meta = "{\"app\": \"FishBowl\", \"items\": [{\"path\": \"shared_prefs/fishbowl_settings.xml\", "
                + "\"size\": " + plain.length() + ", \"sha256\": \""
                + BackupRestoreManager.computeSHA256(plain) + "\"}]}";
        File zip = temp.newFile("FishBowl_Backup_Latest.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("shared_prefs/fishbowl_settings.xml"));
            out.write(settings.getBytes(StandardCharsets.UTF_8));
            out.putNextEntry(new ZipEntry("fishbowl_backup_meta.json"));
            out.write(meta.getBytes(StandardCharsets.UTF_8));
        }
        return zip;
    }

    @Test
    public void anOldBackupStillRestoresUnderThePresentNames() throws Exception {
        File zip = oldBackup();
        BackupRestoreManager.verifyGeneratedBackupZip(zip);
        AtomicReference<String> result = new AtomicReference<>();

        BackupRestoreManager.restoreBackup(context, zip, new BackupRestoreManager.RestoreCallback() {
            @Override public void onProgress(String message) {}
            @Override public void onSuccess(int prefs, int configs) { result.set("restored " + prefs); }
            @Override public void onError(String error) { result.set(error); }
        });
        for (int i = 0; i < 500 && result.get() == null; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }

        assertEquals("restored 1", result.get());
        File folder = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        assertTrue(new File(folder, "pocketfin_settings.xml").isFile());
        assertFalse(new File(folder, "fishbowl_settings.xml").exists());
    }
}
