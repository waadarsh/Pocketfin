package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

@RunWith(RobolectricTestRunner.class)
public class FontsAndSignInsTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void givesJellyfinAFolderOfTheFontsThePhoneHas() throws Exception {
        File system = temporary.newFolder("system");
        File folder = new File(temporary.getRoot(), "fonts");
        Files.write(new File(system, "NotoSansMalayalam-VF.ttf").toPath(), new byte[]{1, 2});
        Files.write(new File(system, "Unwanted.ttf").toPath(), new byte[]{3});
        assertEquals(1, JellyfinEncodingConfig.fillFontFolder(system, folder));
        assertEquals(1, folder.list().length);
    }

    @Test
    public void replacesOnlyTheOldSingleFontPath() {
        String old = "<A/><FallbackFontPath>/system/fonts/Roboto-Regular.ttf</FallbackFontPath>";
        assertEquals("<A/><FallbackFontPath>/data/fonts</FallbackFontPath>",
                JellyfinEncodingConfig.repairFontPath(old, "/data/fonts"));
        String own = "<FallbackFontPath>/sdcard/myfonts</FallbackFontPath>";
        assertEquals(own, JellyfinEncodingConfig.repairFontPath(own, "/data/fonts"));
    }

    @Test
    public void takesSignInsOutOfACopy() throws Exception {
        File file = new File(temporary.getRoot(), "jellyfin.db");
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            db.execSQL("CREATE TABLE Users (Username TEXT)");
            db.execSQL("CREATE TABLE Devices (AccessToken TEXT)");
            db.execSQL("CREATE TABLE ApiKeys (AccessToken TEXT)");
            db.execSQL("INSERT INTO Users VALUES ('someone')");
            db.execSQL("INSERT INTO Devices VALUES ('devicetoken12345')");
            db.execSQL("INSERT INTO ApiKeys VALUES ('apikeytoken67890')");
        }
        BackupRestoreManager.removeSignIns(file);
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor rows = db.rawQuery("SELECT (SELECT count(*) FROM Users), "
                     + "(SELECT count(*) FROM Devices) + (SELECT count(*) FROM ApiKeys)", null)) {
            rows.moveToFirst();
            assertEquals(1, rows.getInt(0));
            assertEquals(0, rows.getInt(1));
        }
        String raw = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("devicetoken12345"));
        assertFalse(raw.contains("apikeytoken67890"));
    }
}
