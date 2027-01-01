package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class RuntimeInstallTest {

    private static final String OLD = ".jellyfin_initialized_v1";
    private static final String NEW = ".jellyfin_initialized_v2";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private File files;
    private File live;
    private RuntimeInstall install;

    @Before
    public void setUp() throws Exception {
        files = folder.newFolder("files");
        live = new File(files, "usr");
        install = new RuntimeInstall(files, live);
        write(new File(live, "lib/server"), "old");
        write(new File(files, OLD), "");
        write(new File(files, "home/.local/share/jellyfin/data/jellyfin.db"), "library");
    }

    private static void write(File file, String text) throws IOException {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private void assertOld() throws IOException {
        assertEquals("old", read(new File(live, "lib/server")));
        assertTrue(new File(files, OLD).isFile());
        assertFalse(new File(files, NEW).exists());
        assertFalse(install.hasLeftovers());
    }

    private void assertNew() throws IOException {
        assertEquals("new", read(new File(live, "lib/server")));
        assertTrue(new File(files, NEW).isFile());
        assertFalse(new File(files, OLD).exists());
        assertFalse(install.hasLeftovers());
    }

    private void assertUserDataUntouched() throws IOException {
        assertEquals("library", read(new File(files, "home/.local/share/jellyfin/data/jellyfin.db")));
    }

    private static final String R1 = ".jellyfin_initialized_runtime-12.4.0-1";
    private static final String R2 = ".jellyfin_initialized_runtime-12.4.0-2";

    private void installTrial(String before, String after) throws Exception {
        write(new File(live, RuntimeInstall.MARKER_NOTE), before);
        install.install(after, dir -> write(new File(dir, "lib/server"), "new"));
    }

    @Test
    public void keepsThePreviousRuntimeUntilTheServerStarts() throws Exception {
        installTrial(R1, R2);
        assertTrue(install.onTrial());
        install.recover();
        install.clean();
        assertTrue(install.previous.isDirectory());

        install.confirm();
        assertFalse(install.previous.exists());
        assertFalse(install.onTrial());
        assertEquals("new", read(new File(live, "lib/server")));
    }

    @Test
    public void goesBackAfterTwoFailedStarts() throws Exception {
        installTrial(R1, R2);
        assertFalse(install.failedStart());
        assertTrue(install.failedStart());
        assertEquals("old", read(new File(live, "lib/server")));
        // Counted as installed, so the new one is not unpacked again
        assertTrue(new File(files, R2).isFile());
        install.clean();
        assertFalse(install.hasLeftovers());
        assertUserDataUntouched();
    }

    @Test
    public void doesNotGoBackAcrossJellyfinVersions() throws Exception {
        installTrial(R1, ".jellyfin_initialized_runtime-13.0.0-1");
        assertFalse(install.onTrial());
        assertFalse(install.previous.exists());
        assertFalse(install.failedStart());
        assertEquals("new", read(new File(live, "lib/server")));
    }

    @Test
    public void reinstallingOnTrialKeepsTheRuntimeThatWorked() throws Exception {
        installTrial(R1, R2);
        install.install(R2, dir -> write(new File(dir, "lib/server"), "again"));
        assertFalse(install.failedStart());
        assertTrue(install.failedStart());
        assertEquals("old", read(new File(live, "lib/server")));
    }

    @Test
    public void replacesTheRuntimeAndKeepsTheSwitch() throws Exception {
        write(new File(live, "opt/switch"), "");
        write(new File(live, "stale"), "");

        install.install(NEW, dir -> {
            assertEquals("old", read(new File(live, "lib/server"))); // still there while unpacking
            write(new File(dir, "lib/server"), "new");
        }, "opt/switch");

        assertNew();
        assertTrue(new File(live, "opt/switch").isFile());
        assertFalse(new File(live, "stale").exists());
        assertUserDataUntouched();
    }

    @Test
    public void aFailedUnpackLeavesThePreviousRuntime() throws Exception {
        assertThrows(IOException.class, () -> install.install(NEW, dir -> {
            write(new File(dir, "lib/server"), "half");
            throw new IOException("No space left on device");
        }));

        assertOld();
        assertUserDataUntouched();
    }

    @Test
    public void aFirstInstallThatFailsLeavesNothing() throws Exception {
        RuntimeInstall.delete(live);

        assertThrows(IOException.class, () -> install.install(NEW, dir -> {
            throw new IOException("broken");
        }));

        assertFalse(live.exists());
        assertFalse(install.hasLeftovers());
    }

    @Test
    public void interruptedWhileUnpacking() throws Exception {
        write(new File(install.staging, "lib/server"), "half");

        install.recover();
        install.clean();

        assertOld();
    }

    @Test
    public void interruptedBetweenTheRenames() throws Exception {
        write(new File(install.staging, "lib/server"), "new");
        assertTrue(live.renameTo(install.previous));
        write(new File(live, "tmp/stub"), ""); // made by something that ran before the recovery

        install.recover();
        install.clean();

        assertOld();
        assertFalse(new File(live, "tmp").exists());
    }

    @Test
    public void interruptedAfterTheSwapIsFinished() throws Exception {
        assertTrue(live.renameTo(install.previous));
        write(new File(live, "lib/server"), "new");
        write(new File(live, RuntimeInstall.MARKER_NOTE), NEW);

        install.recover();

        assertNew();
        assertUserDataUntouched();
    }

    @Test
    public void aBareFolderDoesNotPassForTheNewRuntime() throws Exception {
        assertTrue(live.renameTo(install.previous));
        write(new File(live, "etc/env"), ""); // no staging folder, and nothing installed here

        install.recover();

        assertOld();
    }

    @Test
    public void deletingDoesNotFollowLinks() throws Exception {
        File media = folder.newFolder("media");
        write(new File(media, "film.mkv"), "film");
        try {
            Files.createSymbolicLink(new File(live, "shared").toPath(), media.toPath());
        } catch (IOException | UnsupportedOperationException e) {
            Assume.assumeNoException(e); // Windows needs a permission for links
        }

        RuntimeInstall.delete(live);

        assertFalse(live.exists());
        assertEquals("film", read(new File(media, "film.mkv")));
    }

    @Test
    public void namesWhatAnIncompleteRuntimeLacks() throws Exception {
        File dir = folder.newFolder("unpacked");
        write(new File(dir, "lib/dotnet/dotnet"), "x");
        write(new File(dir, "lib/jellyfin/jellyfin.dll"), ""); // cut off
        write(new File(dir, "opt/jellyfin/bin/ffmpeg"), "x");
        write(new File(dir, "opt/jellyfin/bin/ffprobe"), "x");
        write(new File(dir, "lib/dotnet/host/fxr/10.0.1/libhostfxr.so"), "x");

        assertEquals("[lib/jellyfin/jellyfin.dll]", JellyfinBootstrapper.missingParts(dir).toString());
    }
}
