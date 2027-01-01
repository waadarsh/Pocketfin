package dev.waadarsh.pocketfin.repair;

import static dev.waadarsh.pocketfin.repair.Mkv.element;
import static dev.waadarsh.pocketfin.repair.Mkv.join;
import static dev.waadarsh.pocketfin.repair.Mkv.number;
import static org.junit.Assert.assertEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public class MkvInspectorTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private MkvInspector.Status status(byte[] bytes) throws IOException {
        File file = folder.newFile();
        Files.write(file.toPath(), bytes);
        return MkvInspector.inspect(file).status;
    }

    @Test
    public void indexedFileIsHealthy() throws IOException {
        assertEquals(MkvInspector.Status.HEALTHY, status(Mkv.healthy()));
    }

    @Test
    public void missingOrWrongIndexNeedsRepair() throws IOException {
        assertEquals(MkvInspector.Status.NEEDS_REPAIR, status(Mkv.unindexed()));
        assertEquals(MkvInspector.Status.NEEDS_REPAIR, status(Mkv.file(true, false, 0, new byte[0])));
        assertEquals(MkvInspector.Status.NEEDS_REPAIR, status(Mkv.file(true, true, 3, new byte[0])));
        assertEquals(MkvInspector.Status.NEEDS_REPAIR, status(Mkv.file(true, true, 1 << 20, new byte[0])));
    }

    @Test
    public void shortFileIsIncompleteNotRepairable() throws IOException {
        byte[] whole = Mkv.healthy();
        assertEquals(MkvInspector.Status.INCOMPLETE, status(Arrays.copyOf(whole, whole.length - 5)));
        byte[] unindexed = Mkv.unindexed();
        assertEquals(MkvInspector.Status.INCOMPLETE, status(Arrays.copyOf(unindexed, unindexed.length - 20)));
    }

    @Test
    public void orderedChaptersAreLeftAlone() throws IOException {
        byte[] ordered = element(Mkv.CHAPTERS, element(0x45B9, element(0x45DD, number(1, 1))));
        assertEquals(MkvInspector.Status.UNSUPPORTED, status(Mkv.file(false, false, 0, ordered)));
        byte[] linked = element(Mkv.CHAPTERS, element(0x45B9, element(0xB6, element(0x6E67, new byte[16]))));
        assertEquals(MkvInspector.Status.UNSUPPORTED, status(Mkv.file(true, true, 0, linked)));
        byte[] plain = element(Mkv.CHAPTERS, element(0x45B9, element(0xB6, element(0x91, number(0, 1)))));
        assertEquals(MkvInspector.Status.HEALTHY, status(Mkv.file(true, true, 0, plain)));
    }

    @Test
    public void otherFilesAreNotMatroska() throws IOException {
        assertEquals(MkvInspector.Status.NOT_MATROSKA, status(new byte[0]));
        assertEquals(MkvInspector.Status.NOT_MATROSKA, status("not a video at all".getBytes()));
        assertEquals(MkvInspector.Status.NOT_MATROSKA, status(join(Mkv.header(), new byte[64])));
    }
}
