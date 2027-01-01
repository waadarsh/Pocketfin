package dev.waadarsh.pocketfin;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class LibraryBackupTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private static File write(File file, String text) throws Exception {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void findsAndRepointsAMissingFolder() throws Exception {
        File libraries = temp.newFolder("default");
        File there = temp.newFolder("Films");
        File link = write(new File(libraries, "Movies/movies.mblink"), "/storage/ABCD-1234/Movies");
        File options = write(new File(libraries, "Movies/options.xml"),
                "<PathInfos><Path>/storage/ABCD-1234/Movies</Path></PathInfos>");
        write(new File(libraries, "Shows/shows.mblink"), there.getPath());

        Assert.assertEquals(1, LibraryFolders.missing(libraries).size());
        Assert.assertEquals("Movies", LibraryFolders.missing(libraries).get(0).library);
        Assert.assertTrue(LibraryFolders.uses(libraries, "/storage/ABCD-1234"));
        Assert.assertFalse(LibraryFolders.uses(libraries, "/storage/ABCD"));

        Assert.assertEquals(1, LibraryFolders.replace(libraries, "/storage/ABCD-1234/Movies", there.getPath()));
        Assert.assertEquals(there.getPath(), read(link));
        Assert.assertTrue(read(options).contains("<Path>" + there.getPath() + "</Path>"));
        Assert.assertTrue(LibraryFolders.missing(libraries).isEmpty());
    }

    @Test
    public void librariesAreReplacedByTheBackupsOnes() throws Exception {
        File staged = temp.newFolder("staged");
        File live = temp.newFolder("live");
        write(new File(staged, "default/Movies/movies.mblink"), "/a");
        write(new File(live, "default/Old/old.mblink"), "/b");

        BackupRestoreManager.replaceTree(staged, live);

        Assert.assertEquals("/a", read(new File(live, "default/Movies/movies.mblink")));
        Assert.assertFalse(new File(live, "default/Old").exists());
    }

    @Test
    public void anOlderBackupLeavesTheLibrariesAlone() throws Exception {
        File live = temp.newFolder("live");
        File kept = write(new File(live, "default/Movies/movies.mblink"), "/a");

        BackupRestoreManager.replaceTree(new File(temp.getRoot(), "absent"), live);

        Assert.assertTrue(kept.exists());
    }
}
