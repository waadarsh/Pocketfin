package dev.waadarsh.pocketfin;

import android.annotation.SuppressLint;

import java.io.File;

/**
 * The folders the server lives in. The paths are spelled out, not taken from getFilesDir(), which
 * gives /data/user/0/...: the installed runtime, its links and Jellyfin's database hold this form.
 */
@SuppressLint("SdCardPath")
public final class AppPaths {

    static final File FILES_DIR = new File("/data/data/dev.waadarsh.pocketfin/files");

    /** The unpacked runtime. */
    public static final File PREFIX_DIR = new File(FILES_DIR, "usr");

    /** HOME for the server processes: Jellyfin's configuration and database are under here. */
    static final File HOME_DIR = new File(FILES_DIR, "home");

    private AppPaths() {}
}
