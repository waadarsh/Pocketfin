package dev.waadarsh.pocketfin;

import android.app.Application;
import android.content.Context;
import android.util.Log;

/**
 * Native Android Application class for Pocketfin Media Server.
 *
 * Coordinates standalone application lifecycle, background runtime preparation,
 * external media storage initialization (/storage/emulated/0/PocketfinMedia),
 * and non-root execution environment safety.
 */
public class PocketfinApplication extends Application {

    private static final String TAG = "PocketfinApplication";
    private static PocketfinApplication sInstance;

    public static PocketfinApplication getInstance() {
        return sInstance;
    }

    @Override
    public void onCreate() {
        sInstance = this;
        super.onCreate();
        LegacyMigration.preferences(this); // before anything reads a setting
        getFilesDir(); // creates the files folder
        registerActivityLifecycleCallbacks(new SystemBarPadding());
        AppLanguage.apply(this);

        Context context = getApplicationContext();
        Log.i(TAG, "Initializing Pocketfin standalone media server application");

        // Before anything can write into the runtime folder
        JellyfinBootstrapper.recoverInterruptedInstall();
        JellyfinBootstrapper.makeRuntimeFolder();

        try {
            // Scaffold and ensure core unified external storage paths
            MediaStorageManager.getInstance(context).initializeOnLaunch(context);
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize unified PocketfinMedia storage directories", e);
        }
    }
}
