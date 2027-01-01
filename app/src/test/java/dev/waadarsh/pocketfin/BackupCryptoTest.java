package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

public class BackupCryptoTest {
    private static final String PASSWORD = "correct horse";
    private static final int SEALED = BackupCrypto.SEGMENT + 16;

    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static byte[] random(int length) {
        byte[] data = new byte[length];
        new Random(length).nextBytes(data);
        return data;
    }

    private static byte[] encrypt(byte[] plain) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (OutputStream out = BackupCrypto.encrypt(bytes, PASSWORD, 5, Collections.singleton("A"))) {
            // In uneven pieces, across segment boundaries
            for (int at = 0; at < plain.length; at += 1000) {
                out.write(plain, at, Math.min(1000, plain.length - at));
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] decrypt(byte[] sealed, String password) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = BackupCrypto.decrypt(new ByteArrayInputStream(sealed), password)) {
            byte[] buffer = new byte[3000];
            for (int n; (n = in.read(buffer)) >= 0; ) bytes.write(buffer, 0, n);
        }
        return bytes.toByteArray();
    }

    @Test
    public void whatGoesInComesOut() throws Exception {
        int s = BackupCrypto.SEGMENT;
        for (int length : new int[] {0, 1, s - 1, s, s + 1, 3 * s}) {
            byte[] plain = random(length);
            assertArrayEquals(plain, decrypt(encrypt(plain), PASSWORD));
        }
    }

    @Test
    public void wrongPasswordFails() throws Exception {
        byte[] sealed = encrypt(random(100));
        assertThrows(IOException.class, () -> decrypt(sealed, "correct horsf"));
    }

    @Test
    public void anyChangeToTheFileFails() throws Exception {
        byte[] sealed = encrypt(random(2 * BackupCrypto.SEGMENT + 500));
        int header = sealed.length - 2 * SEALED - 516;

        // A bit flipped in the header (saved-at), in the first segment and at the very end
        for (int at : new int[] {40, header + 10, sealed.length - 1}) {
            byte[] changed = sealed.clone();
            changed[at] ^= 1;
            assertThrows(IOException.class, () -> decrypt(changed, PASSWORD));
        }
        // Cut off at a segment boundary and inside one, or added to
        for (int length : new int[] {header, header + SEALED, header + 2 * SEALED, sealed.length - 1,
                sealed.length + 1}) {
            byte[] changed = Arrays.copyOf(sealed, length);
            assertThrows(IOException.class, () -> decrypt(changed, PASSWORD));
        }
        // Two segments the other way round
        byte[] swapped = sealed.clone();
        System.arraycopy(sealed, header, swapped, header + SEALED, SEALED);
        System.arraycopy(sealed, header + SEALED, swapped, header, SEALED);
        assertThrows(IOException.class, () -> decrypt(swapped, PASSWORD));
    }

    private File staged(String users) throws IOException {
        File source = temp.newFolder();
        Files.write(new File(source, BackupRestoreManager.META_FILENAME).toPath(),
                "{\"app\": \"Pocketfin\"}".getBytes(StandardCharsets.UTF_8));
        new File(source, "jellyfin_data").mkdir();
        TestDatabases.write(new File(source, "jellyfin_data/jellyfin.db"), users);
        Files.write(new File(source, "large").toPath(), random(200_000));
        return source;
    }

    private File export(String users) throws Exception {
        File target = temp.newFile("Pocketfin_Backup_Latest" + users + ".zip");
        BackupRestoreManager.zipEncrypted(staged(users), target, PASSWORD, Collections.singleton(users));
        return target;
    }

    private void unpack(File backup, String password, File into) throws Exception {
        try (InputStream in = Files.newInputStream(backup.toPath())) {
            BackupRestoreManager.unpack(in, password, into);
        }
    }

    @Test
    public void anEncryptedBackupVerifiesAndUnpacks() throws Exception {
        File backup = export("a");
        assertTrue(BackupCrypto.isEncrypted(backup));
        BackupRestoreManager.verifyGeneratedBackup(backup, PASSWORD);
        File into = temp.newFolder();
        unpack(backup, PASSWORD, into);
        assertEquals("a", TestDatabases.read(new File(into, "jellyfin_data/jellyfin.db")));

        assertThrows(IOException.class, () -> unpack(backup, null, temp.newFolder()));
        assertThrows(IOException.class, () -> unpack(backup, "wrong password", temp.newFolder()));
    }

    @Test
    public void damageAfterTheLastZipEntryIsStillFound() throws Exception {
        File backup = export("a");
        byte[] bytes = Files.readAllBytes(backup.toPath());
        // Only the archive's directory, which unpacking never reads, is in what is touched
        bytes[bytes.length - 1] ^= 1;
        Files.write(backup.toPath(), bytes);
        assertThrows(IOException.class, () -> unpack(backup, PASSWORD, temp.newFolder()));
    }

    @Test
    public void anUnencryptedBackupStillUnpacks() throws Exception {
        File plain = temp.newFile("old.zip");
        BackupRestoreManager.zipDirectory(staged("a"), plain);
        assertFalse(BackupCrypto.isEncrypted(plain));
        File into = temp.newFolder();
        unpack(plain, null, into);
        assertTrue(new File(into, "large").isFile());
    }

    @Test
    public void anEncryptedBackupOfAnotherLibraryIsKeptAside() throws Exception {
        File backup = export("a");
        File same = TestDatabases.write(temp.newFile("same.db"), "a");
        File blank = TestDatabases.write(temp.newFile("blank.db"), "");
        BackupGuard.UserReader real = BackupGuard.reader;
        BackupGuard.reader = TestDatabases::users;
        try {
            assertNull(BackupRestoreManager.keepOtherLibraryAside(backup, same, temp.newFolder()));
            assertNotNull(BackupRestoreManager.keepOtherLibraryAside(backup, blank, temp.newFolder()));
        } finally {
            BackupGuard.reader = real;
        }
    }
}
