package com.fishbowl.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The heat guard and the rule for heavy Jellyfin tasks, checked while the server service runs. Both
 * are off until switched on. The FFmpeg launcher reads the flag file written here.
 */
final class PowerRules {

    private static final String TAG = "PowerRules";
    private static final String PREFS = "pocketfin_power";
    private static final String CHANNEL = "pocketfin_health";
    private static final int NOTIFICATION = 2020;
    private static final long CHECK_SECONDS = 30;
    static final String FLAG_FILE = "opt/jellyfin/too-hot";
    static final int[] LIMITS_C = {40, 42, 45};

    /** Kept for the whole process so the chart survives a restart of the service. */
    private static final HeatPolicy POLICY = new HeatPolicy();

    private final Context context;
    private final JellyfinTasks tasks = new JellyfinTasks();
    private final BooleanSupplier serverRunning;
    private ScheduledExecutorService worker;

    PowerRules(Context context, BooleanSupplier serverRunning) {
        this.context = context.getApplicationContext();
        this.serverRunning = serverRunning;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean heatGuardOn(Context context) {
        return prefs(context).getBoolean("heat_guard", false);
    }

    static int limitC(Context context) {
        return prefs(context).getInt("limit_c", 42);
    }

    static boolean tasksRuleOn(Context context) {
        return prefs(context).getBoolean("tasks_rule", false);
    }

    static List<HeatPolicy.Sample> temperatures() {
        return POLICY.samples();
    }

    synchronized void start() {
        if (worker != null) return;
        worker = Executors.newSingleThreadScheduledExecutor();
        worker.scheduleWithFixedDelay(this::check, 0, CHECK_SECONDS, TimeUnit.SECONDS);
    }

    synchronized void stop() {
        if (worker == null) return;
        worker.shutdownNow();
        worker = null;
        setFlag(false);
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
    }

    private void check() {
        try {
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int tenths = battery == null ? Integer.MIN_VALUE
                    : battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            float celsius = tenths == Integer.MIN_VALUE ? Float.NaN : tenths / 10f;
            boolean charging = battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            int status = context.getSystemService(PowerManager.class).getCurrentThermalStatus();

            boolean hot = POLICY.update(celsius, status, limitC(context));
            POLICY.record(SystemClock.elapsedRealtime(), celsius);
            boolean guarding = hot && heatGuardOn(context);
            setFlag(guarding);
            notifyHot(guarding);

            // Only a running server can be asked about its tasks
            if (!serverRunning.getAsBoolean()) return;
            boolean allowed = !tasksRuleOn(context) || POLICY.heavyWorkAllowed(charging);
            Set<String> stopped = new HashSet<>(prefs(context).getStringSet("stopped", new HashSet<>()));
            if (tasks.apply(context, allowed, stopped)) {
                prefs(context).edit().putStringSet("stopped", stopped).apply();
            }
        } catch (RuntimeException e) {
            // A failed check must not stop the next ones
            Log.w(TAG, "Power check failed", e);
        }
    }

    private static void setFlag(boolean on) {
        File flag = new File(TermuxConstants.TERMUX_PREFIX_DIR, FLAG_FILE);
        try {
            if (on && !flag.exists() && !flag.createNewFile()) Log.w(TAG, "Could not create " + flag);
            if (!on && flag.exists() && !flag.delete()) Log.w(TAG, "Could not delete " + flag);
        } catch (IOException e) {
            Log.w(TAG, "Could not create " + flag + ": " + e.getMessage());
        }
    }

    private void notifyHot(boolean hot) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!hot) {
            manager.cancel(NOTIFICATION);
            return;
        }
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Server health", NotificationManager.IMPORTANCE_HIGH));
        String text = "New video conversions are refused until it cools. Direct play still works.";
        Intent open = new Intent(context, FishbowlActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        manager.notify(NOTIFICATION, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_fishbowl_logo)
                .setContentTitle("Phone is hot")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 16, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setOnlyAlertOnce(true)
                .build());
    }
}
