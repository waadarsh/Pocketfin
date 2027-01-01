package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class MemoryProfileTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final String XML = "<EncodingOptions>\n"
            + "  <EncodingThreadCount>-1</EncodingThreadCount>\n"
            + "  <EnableThrottling>false</EnableThrottling>\n"
            + "  <ThrottleDelaySeconds>180</ThrottleDelaySeconds>\n"
            + "  <SegmentKeepSeconds>720</SegmentKeepSeconds>\n"
            + "  <AllowHevcEncoding>true</AllowHevcEncoding>\n"
            + "</EncodingOptions>\n";

    private static String text(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String text) throws Exception {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void autoLimitsPhonesUpTo4Gb() {
        assertEquals(MemoryProfile.Mode.ULTRA_LOW, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 1900));
        assertEquals(MemoryProfile.Mode.LOW, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 2900));
        assertEquals(MemoryProfile.Mode.LOW, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 3700));
        assertEquals(MemoryProfile.Mode.LOW, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 4096));
        assertEquals(MemoryProfile.Mode.BALANCED, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 4097));
        assertEquals(MemoryProfile.Mode.BALANCED, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 5500));
        assertEquals(MemoryProfile.Mode.BALANCED, MemoryProfile.effective(MemoryProfile.Mode.AUTO, 0));
        assertEquals(MemoryProfile.Mode.LOW, MemoryProfile.effective(MemoryProfile.Mode.LOW, 8000));
    }

    @Test
    public void flagsLimitedPhonesForTheLauncher() throws Exception {
        File prefix = folder.newFolder();
        File flag = new File(prefix, MemoryProfile.LOW_MEMORY_FILE);
        MemoryProfile.noteLimits(prefix, MemoryProfile.Mode.LOW); // nothing unpacked yet
        assertFalse(flag.exists());
        assertTrue(flag.getParentFile().mkdirs());
        File lock = new File(prefix, MemoryProfile.LOCK_FILE);
        write(lock, "123\n");
        MemoryProfile.noteLimits(prefix, MemoryProfile.Mode.LOW);
        assertTrue(flag.exists());
        assertFalse(lock.exists());
        MemoryProfile.noteLimits(prefix, MemoryProfile.Mode.BALANCED);
        assertFalse(flag.exists());
    }

    @Test
    public void takesARefusalOnce() throws Exception {
        File note = folder.newFile("refused");
        write(note, "tonemap\n");
        assertEquals("tonemap", ConversionRefusals.take(note));
        assertNull(ConversionRefusals.take(note));
        assertTrue(ConversionRefusals.message("tonemap").contains("HDR"));
        assertTrue(ConversionRefusals.message("busy").contains("one video"));
    }

    @Test
    public void keepsTheWebViewWhileItMayBeNeeded() {
        assertTrue(JellyfinWebActivity.releasesWebView(40, false, false));
        assertTrue(JellyfinWebActivity.releasesWebView(15, false, false));
        assertFalse(JellyfinWebActivity.releasesWebView(20, false, false)); // only hidden
        assertFalse(JellyfinWebActivity.releasesWebView(15, true, false));
        assertFalse(JellyfinWebActivity.releasesWebView(80, false, true));
    }

    @Test
    public void balancedAddsNothingToTheEnvironment() {
        Map<String, String> env = new HashMap<>();
        MemoryProfile.addEnvironment(env, MemoryProfile.Mode.BALANCED, 8000);
        assertTrue(env.isEmpty());
    }

    @Test
    public void limitsAreWrittenInHexadecimal() {
        Map<String, String> env = new HashMap<>();
        MemoryProfile.addEnvironment(env, MemoryProfile.Mode.ULTRA_LOW, 1000);
        // 24% of 1000 MB is 240 MB
        assertEquals("f000000", env.get("DOTNET_GCHeapHardLimit"));
        assertEquals("32", env.get("DOTNET_GCHighMemPercent"));
        assertEquals(704, MemoryProfile.heapLimitMb(MemoryProfile.Mode.LOW, 8000));
        assertEquals(224, MemoryProfile.heapLimitMb(MemoryProfile.Mode.ULTRA_LOW, 700));
    }

    @Test
    public void balancedLeavesTheTranscodingSettingsAlone() throws Exception {
        File xml = folder.newFile("encoding.xml");
        File memo = new File(folder.getRoot(), "memo");
        write(xml, XML);
        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.BALANCED);
        assertEquals(XML, text(xml));
        assertFalse(memo.exists());
    }

    @Test
    public void liftingTheLimitsRestoresTheFileExactly() throws Exception {
        File xml = folder.newFile("encoding.xml");
        File memo = new File(folder.getRoot(), "memo");
        write(xml, XML);

        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.LOW);
        assertTrue(text(xml).contains("<EncodingThreadCount>2</EncodingThreadCount>"));
        assertTrue(text(xml).contains("<MaxMuxingQueueSize>1024</MaxMuxingQueueSize>"));
        assertTrue(text(xml).contains("<AllowHevcEncoding>true</AllowHevcEncoding>"));

        // Moving between limited profiles must not forget the first values
        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.ULTRA_LOW);
        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.ULTRA_LOW);
        assertTrue(text(xml).contains("<SegmentKeepSeconds>180</SegmentKeepSeconds>"));

        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.BALANCED);
        assertEquals(XML, text(xml));
        assertFalse(memo.exists());
    }

    @Test
    public void aValueChangedWhileLimitedIsKept() throws Exception {
        File xml = folder.newFile("encoding.xml");
        File memo = new File(folder.getRoot(), "memo");
        write(xml, XML);
        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.LOW);
        write(xml, text(xml).replace("<EncodingThreadCount>2<", "<EncodingThreadCount>4<"));

        MemoryProfile.updateEncodingXml(xml, memo, MemoryProfile.Mode.BALANCED);
        assertTrue(text(xml).contains("<EncodingThreadCount>4</EncodingThreadCount>"));
        assertTrue(text(xml).contains("<SegmentKeepSeconds>720</SegmentKeepSeconds>"));
    }
}
