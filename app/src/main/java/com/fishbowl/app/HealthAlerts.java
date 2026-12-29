package com.fishbowl.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.StatFs;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import com.termux.R;

/** Watches the server, the storage and the power while the server service runs, and posts alerts. */
final class HealthAlerts {

    private static final String PREFS = "pocketfin_health";
    private static final String CHANNEL = "pocketfin_health";
    private static final int FIRST_ID = 2010;
    static final int[] STORAGE_GB = {1, 2, 5};
    static final int[] BATTERY_HOURS = {1, 2, 4};

    private final Context context;
    private final HealthMonitor monitor = new HealthMonitor();

    HealthAlerts(Context context) {
        this.context = context.getApplicationContext();
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context context) {
        return prefs(context).getBoolean("on", true);
    }

    static int storageGb(Context context) {
        return prefs(context).getInt("storage_gb", 2);
    }

    static int batteryHours(Context context) {
        return prefs(context).getInt("battery_hours", 2);
    }

    void check(JellyfinController.State state) {
        if (!isOn(context)) {
            clearAll();
            return;
        }
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean onBattery = battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0;
        long free = -1;
        try {
            free = new StatFs(context.getFilesDir().getAbsolutePath()).getAvailableBytes();
        } catch (IllegalArgumentException ignored) {
        }
        boolean down = state == JellyfinController.State.CRASHED
                || state == JellyfinController.State.CRASH_LOOP
                || state == JellyfinController.State.FAILED;
        HealthMonitor.Change change = monitor.check(down, state == JellyfinController.State.RUNNING,
                free, storageGb(context) * 1024L * 1024 * 1024,
                onBattery, batteryHours(context) * 60L * 60 * 1000, SystemClock.elapsedRealtime());
        for (HealthMonitor.Alert alert : change.raise) post(alert);
        for (HealthMonitor.Alert alert : change.clear) manager().cancel(FIRST_ID + alert.ordinal());
    }

    /** For a server stopped on purpose: nothing is left to warn about except a full phone. */
    void serverStopped() {
        manager().cancel(FIRST_ID + HealthMonitor.Alert.SERVER_DOWN.ordinal());
        manager().cancel(FIRST_ID + HealthMonitor.Alert.ON_BATTERY.ordinal());
    }

    private void clearAll() {
        for (HealthMonitor.Alert alert : HealthMonitor.Alert.values()) {
            manager().cancel(FIRST_ID + alert.ordinal());
        }
    }

    private void post(HealthMonitor.Alert alert) {
        manager().createNotificationChannel(new NotificationChannel(
                CHANNEL, "Server health", NotificationManager.IMPORTANCE_HIGH));
        String title;
        String text;
        if (alert == HealthMonitor.Alert.SERVER_DOWN) {
            title = "Jellyfin server stopped";
            text = "It crashed or could not start. Tap to see why.";
        } else if (alert == HealthMonitor.Alert.LOW_STORAGE) {
            title = "Phone storage is low";
            text = "Less than " + storageGb(context) + " GB is free. The server needs room to work.";
        } else {
            title = "Server running on battery";
            text = "The phone has been off the charger for over " + batteryHours(context) + " h.";
        }
        Intent open = new Intent(context, FishbowlActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        manager().notify(FIRST_ID + alert.ordinal(), new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification_jellyfin)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 15, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build());
    }

    private NotificationManager manager() {
        return context.getSystemService(NotificationManager.class);
    }
}
