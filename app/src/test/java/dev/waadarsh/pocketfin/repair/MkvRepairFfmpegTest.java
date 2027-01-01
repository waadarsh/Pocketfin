package dev.waadarsh.pocketfin.repair;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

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

/** The whole repair with a real FFmpeg. Skipped where none is installed. */
public class MkvRepairFfmpegTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final ProcessRunner runner = new ProcessRunner(Collections.emptyMap());

    private int run(String... command) throws Exception {
        return runner.run(Arrays.asList(command)).exit;
    }

    @Before
    public void needsFfmpeg() {
        boolean installed;
        try {
            installed = run("ffmpeg", "-version") == 0 && run("ffprobe", "-version") == 0;
        } catch (Exception e) {
            installed = false;
        }
        assumeTrue(installed);
    }

    /** Video, audio, subtitles, a chapter and a font, written so that there is no index. */
    private File unindexed() throws Exception {
        File subtitles = folder.newFile("s.srt");
        Files.write(subtitles.toPath(), "1\n00:00:00,500 --> 00:00:02,000\nHello\n".getBytes());
        File chapters = folder.newFile("c.txt");
        Files.write(chapters.toPath(),
                ";FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=0\nEND=3000\ntitle=One\n".getBytes());
        File font = folder.newFile("font.ttf");
        Files.write(font.toPath(), new byte[]{0, 1, 0, 0, 5, 6, 7, 8});
        File file = new File(folder.newFolder("media"), "Film.mkv");
        assertEquals(0, run("ffmpeg", "-nostdin", "-v", "error",
                "-f", "lavfi", "-i", "testsrc=duration=3:size=64x64:rate=10",
                "-f", "lavfi", "-i", "sine=duration=3",
                "-i", subtitles.getAbsolutePath(), "-i", chapters.getAbsolutePath(),
                "-map", "0", "-map", "1", "-map", "2", "-map_chapters", "3",
                "-c:v", "mpeg4", "-c:a", "aac", "-c:s", "srt",
                "-metadata:s:a:0", "language=mal",
                "-attach", font.getAbsolutePath(), "-metadata:s:t", "mimetype=application/x-truetype-font",
                // A live stream is written without seeking back: no sizes and no index
                "-live", "1", "-f", "matroska", file.getAbsolutePath()));
        return file;
    }

    private MkvRepairer repairer() {
        return new MkvRepairer("ffmpeg", "ffprobe", runner);
    }

    @Test
    public void repairsAFileWithoutAnIndex() throws Exception {
        File file = unindexed();
        assertEquals(MkvInspector.Status.NEEDS_REPAIR, MkvInspector.inspect(file).status);
        repairer().repair(file, (stage, written) -> {});
        assertEquals(MkvInspector.Status.HEALTHY, MkvInspector.inspect(file).status);
        assertArrayEquals(new String[]{"Film.mkv"}, file.getParentFile().list());
    }

    @Test
    public void keepsADamagedFile() throws Exception {
        File file = unindexed();
        byte[] bytes = Files.readAllBytes(file.toPath());
        Arrays.fill(bytes, bytes.length / 2, bytes.length / 2 + 600, (byte) 0);
        Files.write(file.toPath(), bytes);
        assertThrows(MkvRepairer.Failed.class, () -> repairer().repair(file, (stage, written) -> {}));
        assertArrayEquals(bytes, Files.readAllBytes(file.toPath()));
        assertArrayEquals(new String[]{"Film.mkv"}, file.getParentFile().list());
    }
}
