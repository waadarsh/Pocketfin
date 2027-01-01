package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class ServerProgramsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void newestHostComparesNumbersNotText() throws Exception {
        File fxr = folder.newFolder("fxr");
        new File(fxr, "9.0.19").mkdir();
        new File(fxr, "10.0.12").mkdir();
        assertEquals("10.0.12", ServerPrograms.newestHost(fxr).getName());
    }

    @Test
    public void linksNothingBeforeTheBundleIsUnpacked() throws Exception {
        List<String> linked = new ArrayList<>();
        ServerPrograms.link(folder.newFolder("usr"), folder.newFolder("lib"), (t, l) -> linked.add(t));
        assertEquals(0, linked.size());
    }

    @Test
    public void linksEveryProgramOnceUnpacked() throws Exception {
        File usr = folder.newFolder("usr");
        new File(usr, "opt/jellyfin/bin").mkdirs();
        List<String> linked = new ArrayList<>();
        ServerPrograms.link(usr, folder.newFolder("lib"), (t, l) -> linked.add(t));
        assertEquals(ServerPrograms.LINKS.length, linked.size());
    }

    private static final String BIN = "/data/data/app/files/usr/opt/jellyfin/bin/";
    private static final String FFMPEG = BIN + "ffmpeg.bin\0-i\0film.mkv\0";
    private static final String SCRIPT = "/system/bin/sh\0" + BIN + "ffmpeg\0-i\0film.mkv\0";

    private static ServerPrograms.Running process(int parent, String cmdline) {
        return new ServerPrograms.Running(parent, cmdline);
    }

    @Test
    public void onlyOrphanedTranscodersAreEnded() {
        java.util.Map<Integer, ServerPrograms.Running> running = new java.util.HashMap<>();
        running.put(10, process(2, "dev.waadarsh.pocketfin\0"));
        running.put(20, process(10, "dotnethost\0jellyfin.dll\0"));
        running.put(21, process(20, FFMPEG));          // the server's own, still wanted
        running.put(30, process(10, FFMPEG));          // started by the app, such as diagnostics
        running.put(40, process(1, FFMPEG));           // left behind
        running.put(41, process(999, SCRIPT));         // left behind, parent not visible
        running.put(42, process(41, BIN + "ffprobe.bin\0film.mkv\0")); // and what it started
        running.put(50, process(1, "/system/bin/sh\0-c\0sleep 9\0"));
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(40, 41, 42)),
                ServerPrograms.orphanedTranscoders(running));
    }

    @Test
    public void knowsItsTranscodingPrograms() {
        org.junit.Assert.assertTrue(ServerPrograms.isTranscoder(FFMPEG));
        org.junit.Assert.assertTrue(ServerPrograms.isTranscoder(SCRIPT));
        org.junit.Assert.assertTrue(ServerPrograms.isTranscoder(
                "/system/bin/app_process\0/\0dev.waadarsh.pocketfin.VideoPipe\0film.mkv\0"));
        org.junit.Assert.assertFalse(ServerPrograms.isTranscoder("/usr/bin/ffmpeg\0-i\0x\0"));
        org.junit.Assert.assertFalse(ServerPrograms.isTranscoder("cat\0" + BIN + "ffmpeg\0"));
        org.junit.Assert.assertFalse(ServerPrograms.isTranscoder(""));
    }

    @Test
    public void launcherScriptsUseUnixLineEndings() throws Exception {
        for (String name : new String[] {"libffmpegsh.so", "libffprobesh.so"}) {
            java.io.File script = new java.io.File("src/main/programs", name);
            byte[] bytes = java.nio.file.Files.readAllBytes(script.toPath());
            for (byte b : bytes) org.junit.Assert.assertNotEquals(name + " has a carriage return", 13, b);
        }
    }
}
