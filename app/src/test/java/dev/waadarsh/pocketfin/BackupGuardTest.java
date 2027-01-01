package dev.waadarsh.pocketfin;

import static dev.waadarsh.pocketfin.BackupGuard.Choice.KEEP_OLD_ASIDE;
import static dev.waadarsh.pocketfin.BackupGuard.Choice.REPLACE;
import static dev.waadarsh.pocketfin.BackupGuard.Choice.SKIP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class BackupGuardTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private BackupGuard.UserReader real;

    @Before
    public void fakeSqlite() {
        real = BackupGuard.reader;
        BackupGuard.reader = TestDatabases::users;
    }

    @After
    public void restoreSqlite() {
        BackupGuard.reader = real;
    }

    private static Set<String> ids(String... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    @Test
    public void choiceProtectsACopyWithAccounts() {
        assertEquals(SKIP, BackupGuard.choose(ids("a"), ids(), true));
        assertEquals(KEEP_OLD_ASIDE, BackupGuard.choose(ids("a"), ids(), false));
        assertEquals(KEEP_OLD_ASIDE, BackupGuard.choose(ids("a"), ids("b"), true));
        assertEquals(KEEP_OLD_ASIDE, BackupGuard.choose(ids("a"), null, true));
        assertEquals(KEEP_OLD_ASIDE, BackupGuard.choose(null, ids("a"), true));
        assertEquals(REPLACE, BackupGuard.choose(ids("a", "b"), ids("b", "c"), true));
        assertEquals(REPLACE, BackupGuard.choose(ids(), ids("a"), true));
        assertEquals(REPLACE, BackupGuard.choose(null, null, true));
    }

    @Test
    public void anEntryOverTheLimitIsRefusedAndLeavesNoFile() throws Exception {
        File archive = temp.newFile("backup.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
            out.putNextEntry(new ZipEntry("jellyfin.db"));
            out.write(new byte[100_000]);
        }
        File target = new File(temp.newFolder(), "jellyfin.db");
        try (ZipFile zip = new ZipFile(archive)) {
            assertThrows(IOException.class,
                    () -> BackupGuard.extract(zip, "jellyfin.db", target, 99_999));
            assertFalse(target.exists());
            assertTrue(BackupGuard.extract(zip, "jellyfin.db", target, 100_000));
            assertEquals(100_000, target.length());
        }
    }

    private String publish(File target, String users) throws Exception {
        File snapshot = TestDatabases.write(new File(temp.newFolder(), "jellyfin.db"), users);
        BackupRestoreManager.publishCopy(snapshot, target, temp.newFolder());
        return TestDatabases.read(target);
    }

    @Test
    public void blankDatabaseDoesNotReplaceTheMirror() throws Exception {
        File target = TestDatabases.write(temp.newFile("jellyfin.db"), "a");
        assertEquals("a", publish(target, ""));
    }

    @Test
    public void anotherLibraryKeepsTheOldMirrorAside() throws Exception {
        File dir = temp.newFolder("mirror");
        File target = TestDatabases.write(new File(dir, "jellyfin.db"), "a");
        assertEquals("b", publish(target, "b"));
        File[] aside = dir.listFiles((d, name) -> name.startsWith("jellyfin.db.previous-"));
        assertEquals(1, aside.length);
        assertEquals("a", TestDatabases.read(aside[0]));
    }

    @Test
    public void theSameLibraryReplacesTheMirrorAndDropsItsJournal() throws Exception {
        File dir = temp.newFolder("mirror");
        File target = TestDatabases.write(new File(dir, "jellyfin.db"), "a");
        File journal = new File(dir, "jellyfin.db-wal");
        Files.write(journal.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        assertEquals("a,b", publish(target, "a,b"));
        assertFalse(journal.exists());
        assertEquals(1, dir.list().length);
    }

    @Test
    public void exportKeepsABackupWithAccountsWhenTheServerIsBlank() throws Exception {
        File dir = temp.newFolder("Backups");
        File latest = TestDatabases.zip(new File(dir, "Pocketfin_Backup_Latest.zip"), "a", 1000);
        File blank = TestDatabases.write(temp.newFile("blank.db"), "");
        File kept = BackupRestoreManager.keepOtherLibraryAside(latest, blank, temp.newFolder());
        assertNotNull(kept);
        assertTrue(kept.isFile());
        assertFalse(latest.exists());
        // Pruning must leave it alone
        BackupRestoreManager.pruneOldBackups(dir, 0);
        assertTrue(kept.isFile());
    }

    @Test
    public void exportReplacesABackupOfTheSameLibrary() throws Exception {
        File latest = TestDatabases.zip(temp.newFile("Pocketfin_Backup_Latest.zip"), "a", 1000);
        File live = TestDatabases.write(temp.newFile("live.db"), "a");
        assertNull(BackupRestoreManager.keepOtherLibraryAside(latest, live, temp.newFolder()));
        assertTrue(latest.isFile());
    }

    @Test
    public void manifestIsReadOnlyUpToItsLimit() throws IOException {
        byte[] most = new byte[BackupRestoreManager.MAX_MANIFEST_BYTES];
        Arrays.fill(most, (byte) 'a');
        assertEquals(most.length,
                BackupRestoreManager.readManifest(new java.io.ByteArrayInputStream(most)).length());

        byte[] over = Arrays.copyOf(most, most.length + 1);
        over[most.length] = 'a';
        assertThrows(IOException.class,
                () -> BackupRestoreManager.readManifest(new java.io.ByteArrayInputStream(over)));
    }
}
