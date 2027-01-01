package dev.waadarsh.pocketfin;


import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The folders Jellyfin's libraries read. Jellyfin keeps each as a small file holding the path, and
 * repeats it in the library's options. A backup brought to another phone can name folders that are
 * not there.
 */
public final class LibraryFolders {

    static final class Folder {
        final String library;
        final String path;

        Folder(String library, String path) {
            this.library = library;
            this.path = path;
        }
    }

    private LibraryFolders() {}

    static File ofThisPhone() {
        return new File(AppPaths.HOME_DIR, ".local/share/jellyfin/root/default");
    }

    /** The folders of this phone's libraries. */
    public static List<File> paths() {
        List<File> paths = new ArrayList<>();
        for (Folder folder : list(ofThisPhone())) paths.add(new File(folder.path));
        return paths;
    }

    static List<Folder> list(File libraries) {
        List<Folder> folders = new ArrayList<>();
        File[] dirs = libraries.listFiles(File::isDirectory);
        if (dirs == null) return folders;
        for (File library : dirs) {
            File[] links = library.listFiles((d, name) -> name.endsWith(".mblink"));
            if (links == null) continue;
            for (File link : links) {
                String path = read(link).trim();
                if (!path.isEmpty()) folders.add(new Folder(library.getName(), path));
            }
        }
        return folders;
    }

    static List<Folder> missing(File libraries) {
        List<Folder> missing = new ArrayList<>();
        for (Folder folder : list(libraries)) {
            if (!new File(folder.path).isDirectory()) missing.add(folder);
        }
        return missing;
    }

    /** Whether any library reads from this drive or a folder on it. */
    static boolean uses(File libraries, String drive) {
        for (Folder folder : list(libraries)) {
            if (folder.path.equals(drive) || folder.path.startsWith(drive + "/")) return true;
        }
        return false;
    }

    /** Points every library that reads {@code from} at {@code to}. Returns how many changed. */
    static int replace(File libraries, String from, String to) throws IOException {
        int changed = 0;
        File[] dirs = libraries.listFiles(File::isDirectory);
        if (dirs == null) return 0;
        for (File library : dirs) {
            File[] links = library.listFiles((d, name) -> name.endsWith(".mblink"));
            if (links == null) continue;
            boolean here = false;
            for (File link : links) {
                if (read(link).trim().equals(from)) {
                    write(link, to);
                    here = true;
                }
            }
            if (!here) continue;
            changed++;
            File options = new File(library, "options.xml");
            if (options.isFile()) {
                write(options, read(options).replace(
                        "<Path>" + xml(from) + "</Path>", "<Path>" + xml(to) + "</Path>"));
            }
        }
        return changed;
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}
