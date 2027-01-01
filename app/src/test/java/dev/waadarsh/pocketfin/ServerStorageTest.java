package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public class ServerStorageTest {

    @Rule
    public final TemporaryFolder home = new TemporaryFolder();

    private File write(String path, int bytes) throws IOException {
        File file = new File(home.getRoot(), path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), new byte[bytes]);
        return file;
    }

    @Test
    public void measuresEachPart() throws IOException {
        write(".local/share/jellyfin/data/jellyfin.db", 100);
        write(".local/share/jellyfin/data/jellyfin.db-wal", 10);
        write(".local/share/jellyfin/data/trickplay/a/1.jpg", 20);
        write(".local/share/jellyfin/metadata/library/x/poster.jpg", 30);
        write(".local/share/jellyfin/metadata/library/x/movie.nfo", 4);
        write(".cache/jellyfin/transcodes/a.ts", 50);
        write(".local/share/jellyfin/log/log_1.log", 6);

        ServerStorage.Sizes sizes = new ServerStorage(home.getRoot()).measure();

        assertEquals(110, sizes.database);
        assertEquals(20, sizes.trickplay);
        assertEquals(30, sizes.artwork);
        assertEquals(4, sizes.metadata);
        assertEquals(50, sizes.transcodes);
        assertEquals(6, sizes.logs);
        assertEquals(220, sizes.total());
    }

    @Test
    public void clearingTranscodesTouchesNothingElse() throws IOException {
        File piece = write(".cache/jellyfin/transcodes/sub/a.ts", 50);
        File database = write(".local/share/jellyfin/data/jellyfin.db", 100);

        assertEquals(50, new ServerStorage(home.getRoot()).clearTranscodes());

        assertFalse(piece.exists());
        assertTrue(database.exists());
    }

    @Test
    public void clearingLogsKeepsTheOneBeingWritten() throws IOException {
        File old = write(".local/share/jellyfin/log/log_20261201.log", 7);
        File current = write(".local/share/jellyfin/log/log_20261229.log", 9);
        old.setLastModified(1_000_000L);
        current.setLastModified(2_000_000L);

        assertEquals(7, new ServerStorage(home.getRoot()).clearLogs());

        assertFalse(old.exists());
        assertTrue(current.exists());
    }

    @Test
    public void onlySteadyTrafficCountsAsPlaying() {
        assertFalse(ServerStorage.isStreaming(2_000, 3000));
        assertTrue(ServerStorage.isStreaming(3_000_000, 3000));
    }
}
