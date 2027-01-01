package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class VideoChipTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final List<String> links = new ArrayList<>();

    private static void write(File file, String text) throws IOException {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private void deploy(File prefix, File system) {
        VideoChip.deploy(prefix, system, (target, link) -> links.add(link.getName()));
    }

    @Test
    public void redirectsOnlyTheNamesAndroidAlsoHas() throws IOException {
        File prefix = folder.newFolder("usr");
        write(new File(prefix, "opt/jellyfin/lib/libavcodec.so.62"), "codec");
        write(new File(prefix, "lib/libEGL.so"), "bundle");
        write(new File(prefix, "lib/libass.so"), "bundle");
        File system = folder.newFolder("system");
        write(new File(system, "libEGL.so"), "system");

        deploy(prefix, system);

        assertEquals(1, links.size());
        assertEquals("libEGL.so", links.get(0));
        assertTrue(new File(prefix, "opt/jellyfin/syslib").isDirectory());
    }

    @Test
    public void doesNothingBeforeTheBundleIsUnpacked() throws IOException {
        File prefix = folder.newFolder("usr");

        deploy(prefix, folder.newFolder("system"));

        assertTrue(links.isEmpty());
        assertTrue(!new File(prefix, "opt/jellyfin/syslib").exists());
    }

    @Test
    public void copiesTheGraphicsDriverAsAFileOfItsOwn() throws Exception {
        java.io.File prefix = java.nio.file.Files.createTempDirectory("prefix").toFile();
        assertTrue(new java.io.File(prefix, "opt/jellyfin/lib").mkdirs());
        java.io.File driver = new java.io.File(prefix, "vendor.so");
        java.nio.file.Files.write(driver.toPath(), new byte[]{1, 2, 3});
        VideoChip.copyGpuDriver(prefix, driver);
        VideoChip.copyGpuDriver(prefix, driver);
        for (String name : new String[]{"libOpenCL.so", "libOpenCL.so.1"}) {
            java.io.File copy = new java.io.File(prefix, "opt/jellyfin/gpulib/" + name);
            assertTrue(copy.isFile() && copy.length() == 3
                    && !java.nio.file.Files.isSymbolicLink(copy.toPath()));
        }
    }
}
