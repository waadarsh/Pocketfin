package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;

import org.junit.Test;

public class RuntimeMarkerTest {
    /** A new runtime under an old marker would never be unpacked on phones that have the app already. */
    @Test
    public void installedMarkerNamesTheLockedRuntime() throws Exception {
        File lock = new File("../runtime/runtime.lock");
        Matcher tag = Pattern.compile("\"tag\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(new String(Files.readAllBytes(lock.toPath()), StandardCharsets.UTF_8));
        assertEquals(true, tag.find());
        assertEquals(RuntimeInstall.MARKER_PREFIX + tag.group(1), JellyfinBootstrapper.INITIALIZED_MARKER_FILE);
    }

    /** FFmpeg's two programs ship in the APK and load the runtime's libraries, so they must be the same build. */
    @Test
    public void packagedProgramsAreTheRuntimesOwn() throws Exception {
        File[] pieces = new File(System.getProperty("runtime.dir")).listFiles((dir, name) -> name.endsWith(".xz"));
        Arrays.sort(pieces);
        List<InputStream> streams = new ArrayList<>();
        for (File piece : pieces) streams.add(new XZCompressorInputStream(new FileInputStream(piece), true));
        int checked = 0;
        try (TarArchiveInputStream tar = new TarArchiveInputStream(
                new SequenceInputStream(Collections.enumeration(streams)))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextTarEntry()) != null) {
                String name = entry.getName().replaceFirst("^\\./", "");
                if (!name.equals("opt/jellyfin/bin/ffmpeg") && !name.equals("opt/jellyfin/bin/ffprobe")) continue;
                File packaged = new File("src/main/programs/lib" + name.substring(name.lastIndexOf('/') + 1) + ".so");
                byte[] wanted = new byte[(int) entry.getSize()];
                for (int at = 0; at < wanted.length; ) at += tar.read(wanted, at, wanted.length - at);
                org.junit.Assert.assertArrayEquals(packaged.getName(), wanted, Files.readAllBytes(packaged.toPath()));
                checked++;
            }
        }
        assertEquals(2, checked);
    }
}
