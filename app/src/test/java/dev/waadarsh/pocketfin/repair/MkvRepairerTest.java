package dev.waadarsh.pocketfin.repair;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MkvRepairerTest {

    private static final String PROBE = "{\"streams\":[{\"codec_type\":\"video\",\"codec_name\":\"h264\","
            + "\"width\":64,\"height\":64,\"nb_read_packets\":\"100\"},{\"codec_type\":\"audio\","
            + "\"codec_name\":\"aac\",\"nb_read_packets\":\"200\"}],\"chapters\":[],"
            + "\"format\":{\"duration\":\"10.0\"}}";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private File original;
    private final byte[] before = Mkv.unindexed();

    /** Stands in for FFmpeg and ffprobe. */
    private class Fake implements MkvRepairer.Runner {
        byte[] written = Mkv.healthy();
        String copyProbe = PROBE;
        int exit;
        String errors = "";
        Runnable duringRewrite = () -> {};
        boolean cancelled;

        @Override
        public MkvRepairer.Output run(List<String> command) throws IOException {
            String last = command.get(command.size() - 1);
            if ("ffprobe".equals(command.get(0))) {
                return new MkvRepairer.Output(0, last.endsWith(".tmp") ? copyProbe : PROBE, "");
            }
            Files.write(new File(last).toPath(), written);
            duringRewrite.run();
            return new MkvRepairer.Output(exit, "", errors);
        }

        @Override
        public void cancel() {
            cancelled = true;
        }

        @Override
        public boolean cancelled() {
            return cancelled;
        }
    }

    private final Fake fake = new Fake();

    @Before
    public void createOriginal() throws IOException {
        original = folder.newFile("Film.mkv");
        Files.write(original.toPath(), before);
    }

    private void repair(MkvRepairer.Space space) throws Exception {
        new MkvRepairer("ffmpeg", "ffprobe", fake, space).repair(original, (stage, file) -> {});
    }

    private void repair() throws Exception {
        repair(folder -> Long.MAX_VALUE);
    }

    private void assertKept(byte[] expected) throws IOException {
        assertArrayEquals(expected, Files.readAllBytes(original.toPath()));
        assertEquals(Collections.singletonList("Film.mkv"), Arrays.asList(folder.getRoot().list()));
    }

    private void assertRefused() throws IOException {
        assertThrows(MkvRepairer.Failed.class, this::repair);
        assertKept(before);
    }

    @Test
    public void checkedCopyReplacesTheOriginal() throws Exception {
        repair();
        assertKept(Mkv.healthy());
    }

    @Test
    public void keepsOriginalWhenFfmpegFails() throws Exception {
        fake.exit = 1;
        assertRefused();
    }

    @Test
    public void keepsOriginalWhenFfmpegReportsDamage() throws Exception {
        fake.errors = "[matroska,webm] 0x00 at pos 4 (0x4) invalid as first byte of an EBML number";
        assertRefused();
    }

    @Test
    public void keepsOriginalWhenCopyStillCannotSeek() throws Exception {
        fake.written = Mkv.unindexed();
        assertRefused();
    }

    @Test
    public void keepsOriginalWhenCopyLosesData() throws Exception {
        fake.copyProbe = PROBE.replace("\"200\"", "\"199\"");
        assertRefused();
        fake.copyProbe = PROBE.replace("10.0", "4.0");
        assertRefused();
        fake.copyProbe = PROBE.replace("aac", "ac3");
        assertRefused();
        fake.copyProbe = "{\"streams\":[],\"format\":{}}";
        assertRefused();
        fake.copyProbe = "cut off {";
        assertRefused();
    }

    @Test
    public void keepsOriginalWithoutSpace() throws Exception {
        assertThrows(MkvRepairer.Failed.class, () -> repair(dir -> before.length));
        assertKept(before);
    }

    @Test
    public void keepsOriginalWhenCancelled() throws Exception {
        fake.duringRewrite = fake::cancel;
        assertThrows(MkvRepairer.Cancelled.class, this::repair);
        assertKept(before);
    }

    @Test
    public void keepsAFileThatChangedMeanwhile() throws Exception {
        byte[] newer = Mkv.join(before, new byte[1]);
        fake.duringRewrite = () -> {
            try {
                Files.write(original.toPath(), newer);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        };
        assertThrows(MkvRepairer.Failed.class, this::repair);
        assertKept(newer);
    }

    @Test
    public void jobCarriesOnPastAFailure() throws Exception {
        File healthy = folder.newFile("Good.mkv");
        Files.write(healthy.toPath(), Mkv.healthy());
        List<String> refreshed = new ArrayList<>();
        RepairJob job = new RepairJob(Arrays.asList(healthy, original),
                new MkvRepairer("ffmpeg", "ffprobe", fake, dir -> Long.MAX_VALUE), fake, () -> refreshed.add("yes"));
        job.run();
        assertTrue(job.finished());
        assertEquals("1 of 2 files repaired", job.summary());
        assertEquals(1, job.failed());
        assertEquals(1, refreshed.size());
    }

    @Test
    public void findsMkvFilesAndSweepsLeftovers() throws Exception {
        File downloads = folder.newFolder("Downloads", "radarr");
        new File(downloads, "Partial.mkv").createNewFile();
        File show = folder.newFolder("TV", "Show");
        File episode = new File(show, "E01.MKV");
        episode.createNewFile();
        new File(show, "E01.mp4").createNewFile();
        File leftover = new File(show, MkvRepairer.TEMP_PREFIX + "123" + MkvRepairer.TEMP_SUFFIX);
        leftover.createNewFile();
        File root = folder.getRoot();
        List<File> roots = Arrays.asList(root, show, downloads);

        assertEquals(Arrays.asList(original, episode),
                MkvRepairer.find(roots, new File(root, "Downloads"), false));
        assertTrue(leftover.exists());
        MkvRepairer.find(roots, new File(root, "Downloads"), true);
        assertEquals(false, leftover.exists());
    }
}
