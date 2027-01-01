package dev.waadarsh.pocketfin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.core.content.ContextCompat;

/**
 * Starts the server again after the phone restarts. Android sends this only after the first unlock,
 * which is also when the app's files can be read. Android lets a special-use service, which the
 * server's is, start from here.
 */
public final class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";
    private static final String PREFS = "pocketfin";
    private static final String KEY = "start_on_boot";

    static boolean isOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    static void setOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply();
    }

    /** A server the owner stopped stays stopped, and one never set up is not set up unasked. */
    static boolean shouldStart(boolean on, boolean wasActive, boolean installed) {
        return on && wasActive && installed;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        if (!shouldStart(isOn(context), JellyfinServerService.wasActive(context),
                JellyfinBootstrapper.isInitialized(context))) {
            return;
        }
        try {
            ContextCompat.startForegroundService(context, new Intent(context, JellyfinServerService.class)
                    .setAction(JellyfinServerService.ACTION_START_JELLYFIN));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start the server after the restart: " + e.getMessage());
        }
    }
}
