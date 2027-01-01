package dev.waadarsh.pocketfin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Stand-ins for databases on a host without SQLite: the header, then the account ids. */
final class TestDatabases {
    private static final String HEADER = "SQLite format 3\u0000";

    static byte[] bytes(String users) {
        char[] padding = new char[100];
        Arrays.fill(padding, ' ');
        return (HEADER + users + new String(padding)).getBytes(StandardCharsets.UTF_8);
    }

    static File write(File file, String users) throws IOException {
        Files.write(file.toPath(), bytes(users));
        return file;
    }

    static String read(File file) {
        try {
            String all = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            return all.substring(HEADER.length()).trim();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static Set<String> users(File database) {
        String text = read(database);
        return text.isEmpty() ? new HashSet<>() : new HashSet<>(Arrays.asList(text.split(",")));
    }

    static File zip(File file, String users, long timestamp) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("jellyfin_data/jellyfin.db"));
            zip.write(bytes(users));
            zip.putNextEntry(new ZipEntry(BackupRestoreManager.META_FILENAME));
            zip.write(("{\"app\": \"Pocketfin\", \"timestamp\": " + timestamp + "}")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }
}
