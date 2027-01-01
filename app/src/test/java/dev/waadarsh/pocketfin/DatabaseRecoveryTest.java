package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

public class DatabaseRecoveryTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private BackupGuard.UserReader real;
    private File backups;
    private File mirror;
    private File live;

    @Before
    public void setUp() throws IOException {
        real = BackupGuard.reader;
        BackupGuard.reader = TestDatabases::users;
        backups = temp.newFolder("Backups");
        mirror = new File(temp.newFolder("mirror"), "jellyfin.db");
        live = new File(temp.newFolder("data"), "jellyfin.db");
    }

    @After
    public void tearDown() {
        BackupGuard.reader = real;
    }

    private boolean recover() {
        return BackupRestoreManager.restoreNewest(Collections.singletonList(backups),
                Collections.singletonList(mirror), live.getParentFile(), live);
    }

    private void mirrorSavedAt(String users, long time) throws IOException {
        TestDatabases.write(mirror, users);
        assertTrue(mirror.setLastModified(time));
    }

    private File archive(String users, long time) throws IOException {
        return TestDatabases.zip(new File(backups, "Pocketfin_Backup_Latest.zip"), users, time);
    }

    @Test
    public void aNewerMirrorWinsOverAnOlderArchive() throws Exception {
        // The archive's own date is newer, as after copying it to the phone
        archive("old", 1_000_000_000L);
        mirrorSavedAt("new", 2_000_000_000L);
        assertTrue(recover());
        assertEquals("new", TestDatabases.read(live));
    }

    @Test
    public void aNewerArchiveWinsOverAnOlderMirror() throws Exception {
        mirrorSavedAt("old", 1_000_000_000L);
        archive("new", 2_000_000_000L);
        assertTrue(recover());
        assertEquals("new", TestDatabases.read(live));
    }

    @Test
    public void aDamagedNewestCopyIsPassedOver() throws Exception {
        archive("good", 1_000_000_000L);
        Files.write(mirror.toPath(), "not a database".getBytes(StandardCharsets.UTF_8));
        assertTrue(recover());
        assertEquals("good", TestDatabases.read(live));
    }

    @Test
    public void aBlankNewerCopyDoesNotBeatOneWithAccounts() throws Exception {
        mirrorSavedAt("a", 1_000_000_000L);
        archive("", 2_000_000_000L);
        assertTrue(recover());
        assertEquals("a", TestDatabases.read(live));
    }

    @Test
    public void aJournalOlderThanTheMirrorAndOneLeftBesideTheLiveFileAreDropped() throws Exception {
        mirrorSavedAt("a", 2_000_000_000L);
        File stale = new File(mirror.getPath() + "-wal");
        Files.write(stale.toPath(), "stale".getBytes(StandardCharsets.UTF_8));
        assertTrue(stale.setLastModified(1_000_000_000L));
        File leftover = new File(live.getPath() + "-wal");
        Files.write(leftover.toPath(), "lost".getBytes(StandardCharsets.UTF_8));
        assertTrue(recover());
        assertFalse(leftover.exists());
    }

    @Test
    public void nothingToRecoverFrom() {
        assertFalse(recover());
        assertFalse(live.exists());
    }
}
