package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.pm.Signature;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.GZIPOutputStream;

/** Patch updates and the checks an update has to pass. */
@RunWith(RobolectricTestRunner.class)
public class PatchUpdateTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final byte[] oldBytes = random(300_000, 7);
    private final byte[] fresh = random(5_000, 8);

    private static byte[] random(int length, long seed) {
        byte[] bytes = new byte[length];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    /** First 100 KB of old with every byte plus 3, then 5 KB of new data, then old from 150 KB on. */
    private byte[] newBytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < 100_000; i++) out.write(oldBytes[i] + 3);
        out.write(fresh, 0, fresh.length);
        out.write(oldBytes, 150_000, 150_000);
        return out.toByteArray();
    }

    private static byte[] longs(long... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        for (long value : values) buffer.putLong(value);
        return buffer.array();
    }

    private static byte[] gzip(byte[] bytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(bytes);
        }
        return out.toByteArray();
    }

    /** A hand-built patch in the layout PatchGen writes. */
    private byte[] patch() throws Exception {
        byte[] diff = new byte[250_000];
        Arrays.fill(diff, 0, 100_000, (byte) 3);
        byte[] ctrl = gzip(longs(100_000, 5_000, 50_000, 150_000, 0, 0));
        byte[] gzDiff = gzip(diff);
        byte[] gzExtra = gzip(fresh);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("PFPATCH1".getBytes(StandardCharsets.US_ASCII));
        out.write(longs(newBytes().length));
        out.write(MessageDigest.getInstance("SHA-256").digest(oldBytes));
        out.write(MessageDigest.getInstance("SHA-256").digest(newBytes()));
        out.write(longs(ctrl.length, gzDiff.length, gzExtra.length));
        out.write(ctrl);
        out.write(gzDiff);
        out.write(gzExtra);
        return out.toByteArray();
    }

    private File file(String name, byte[] bytes) throws IOException {
        File file = folder.newFile(name);
        Files.write(file.toPath(), bytes);
        return file;
    }

    private void assertRefused(byte[] installed, byte[] patchBytes) throws Exception {
        File out = new File(folder.getRoot(), "new.apk");
        File old = file("old.apk", installed);
        File patch = file("update.patch", patchBytes);
        assertThrows(IOException.class, () -> BsPatch.apply(old, patch, out, () -> false));
        assertFalse("A failed patch must leave no file behind", out.exists());
    }

    @Test
    public void rebuildsTheNewFileExactly() throws Exception {
        File out = new File(folder.getRoot(), "new.apk");
        BsPatch.apply(file("old.apk", oldBytes), file("update.patch", patch()), out, () -> false);
        assertArrayEquals(newBytes(), Files.readAllBytes(out.toPath()));
    }

    @Test
    public void refusesAPatchForAnotherInstalledFile() throws Exception {
        byte[] other = oldBytes.clone();
        other[10]++;
        assertRefused(other, patch());
    }

    @Test
    public void refusesADamagedPatch() throws Exception {
        byte[] bad = patch();
        bad[bad.length - 20]++;
        assertRefused(oldBytes, bad);
    }

    @Test
    public void refusesATruncatedPatch() throws Exception {
        byte[] whole = patch();
        assertRefused(oldBytes, Arrays.copyOf(whole, whole.length / 2));
    }

    @Test
    public void refusesAFileThatIsNotAPatch() throws Exception {
        assertRefused(oldBytes, new byte[500]);
    }

    @Test
    public void stopsWhenCancelled() throws Exception {
        File out = new File(folder.getRoot(), "new.apk");
        File old = file("old.apk", oldBytes);
        File patch = file("update.patch", patch());
        assertThrows(IOException.class, () -> BsPatch.apply(old, patch, out, () -> true));
        assertFalse(out.exists());
    }

    /** Runs only when the environment names two real APKs and the patch between them. */
    @Test
    public void rebuildsARealApk() throws Exception {
        String old = System.getenv("PF_OLD_APK");
        String patch = System.getenv("PF_PATCH");
        String wanted = System.getenv("PF_NEW_APK");
        assumeTrue(old != null && patch != null && wanted != null);
        File out = new File(folder.getRoot(), "rebuilt.apk");
        BsPatch.apply(new File(old), new File(patch), out, () -> false);
        assertEquals(UpdateManager.calculateSHA256(new File(wanted)), UpdateManager.calculateSHA256(out));
    }

    private static JSONObject asset(String name, String url) throws Exception {
        return new JSONObject().put("name", name).put("browser_download_url", url);
    }

    @Test
    public void onlyTheChecksumOfTheChosenApkCounts() throws Exception {
        String apk = "Pocketfin-v1.3.2-release-arm64-v8a.apk";
        JSONArray assets = new JSONArray()
                .put(asset("release-checksums.sha256", "https://example.test/all"))
                .put(asset(apk + ".patch.sha256", "https://example.test/patch"));
        assertEquals("", UpdateManager.assetUrl(assets, apk + ".sha256"));

        assets.put(asset(apk + ".sha256", "http://example.test/insecure"));
        assertEquals("", UpdateManager.assetUrl(assets, apk + ".sha256"));
    }

    @Test
    public void aSkippedVersionFindsNoPatch() throws Exception {
        String apk = "Pocketfin-v1.3.3-release-arm64-v8a.apk";
        JSONArray assets = new JSONArray().put(asset(
                "Pocketfin-v1.3.3-release-arm64-v8a-from-1.3.2.patch", "https://example.test/p"));
        assertEquals("https://example.test/p",
                UpdateManager.assetUrl(assets, UpdateManager.patchName(apk, "1.3.2")));
        assertEquals("", UpdateManager.assetUrl(assets, UpdateManager.patchName(apk, "1.3.1")));
    }

    @Test
    public void readsOnlyARealChecksum() {
        String hash = new String(new char[64]).replace('\0', 'A');
        assertEquals(hash.toLowerCase(), UpdateManager.parseChecksum(hash + "  Pocketfin.apk"));
        for (String bad : new String[] {null, "", "  ", "not found", hash.substring(1)}) {
            assertEquals("", UpdateManager.parseChecksum(bad));
        }
    }

    @Test
    public void aMissingSignatureIsRefused() {
        Signature[] ours = {new Signature("0a0b")};
        assertTrue(UpdateManager.sameSigner(ours, new Signature[] {new Signature("0a0b")}));
        assertFalse(UpdateManager.sameSigner(ours, new Signature[] {new Signature("0c0d")}));
        assertFalse(UpdateManager.sameSigner(ours, null));
        assertFalse(UpdateManager.sameSigner(ours, new Signature[0]));
        assertFalse(UpdateManager.sameSigner(null, ours));
        assertFalse(UpdateManager.sameSigner(new Signature[0], ours));
    }
}
