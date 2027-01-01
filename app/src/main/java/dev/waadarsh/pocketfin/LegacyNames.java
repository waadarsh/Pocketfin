package dev.waadarsh.pocketfin;

/**
 * Names that versions up to 1.19.0 wrote to the phone and into backups, from the project this app
 * started as. They are only read, moved or recognised, so that an update keeps its data; nothing new
 * is written under them. {@link LegacyMigration} does the moving.
 */
public final class LegacyNames {

    /** SharedPreferences files: this prefix, then one of {@link #PREFERENCE_SUFFIXES}. */
    public static final String PREFERENCES_PREFIX = "fishbowl";
    static final String[] PREFERENCE_SUFFIXES = {
            "", "_settings", "_storage", "_importer", "_importer_signatures",
            "_jellyfin_known_passwords", "_jellyfin_secure_credentials", "_transcoding",
            "_service", "_updates",
    };

    /** The Android Keystore key that saved passwords are encrypted with. It cannot be renamed. */
    public static final String KEYSTORE_ALIAS = "fishbowl_credential_master_key_v1";

    public static final String SERVER_CHANNEL = "fishbowl_server_service";
    public static final String PASSWORD_RESET_CHANNEL = "fishbowl_password_reset_channel";

    /** The manifest's entry name and "app" value inside a backup. */
    static final String BACKUP_META = "fishbowl_backup_meta.json";
    static final String BACKUP_APP = "FishBowl";

    /** Backup file names, and lower case prefixes of them. */
    static final String BACKUP_LATEST = "FishBowl_Backup_Latest.zip";
    static final String BACKUP_BEFORE_RESET = "FishBowl_BeforeReset.zip";
    static final String BACKUP_PREFIX = "fishbowl_backup_";
    static final String KEPT_PREFIX = "fishbowl_kept_";
    /** Left in the cache by a backup that was cut off. */
    static final String CACHE_STAGING_PREFIX = "fishbowl_backup_staging_";

    /** A movie import that was cut off leaves a file ending in this beside the library. */
    public static final String IMPORT_STAGING_SUFFIX = ".fishbowl_tmp";

    /** The other project's media folder, which is never used even if an old setting points at it. */
    static final String FOREIGN_MEDIA_FOLDER = "FishbowlMedia";

    private LegacyNames() {}
}
