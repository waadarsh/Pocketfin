package dev.waadarsh.pocketfin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;


import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Universal Android Background Survival & Multi-Service Foreground Service.
 *
 * Keeps Pocketfin media server process alive across all Android devices & OEMs.
 * Holds PARTIAL_WAKE_LOCK as long as the server is running or active.
 * Activity does not own service lifetime.
 */
public class JellyfinServerService extends Service implements JellyfinController.Listener {

    private static final String TAG              = "JellyfinServerService";
    public  static final String ACTION_START          = "dev.waadarsh.pocketfin.START";
    public  static final String ACTION_START_JELLYFIN = "dev.waadarsh.pocketfin.START_JELLYFIN";
    public  static final String ACTION_STOP_JELLYFIN  = "dev.waadarsh.pocketfin.STOP_JELLYFIN";
    public  static final String ACTION_START_ALL      = "dev.waadarsh.pocketfin.START_ALL";
    public  static final String ACTION_RESTART_ALL    = "dev.waadarsh.pocketfin.RESTART_ALL";
    public  static final String ACTION_TOGGLE_SERVICE = "dev.waadarsh.pocketfin.TOGGLE_SERVICE";
    public  static final String EXTRA_SERVICE_ID      = "service_id";
    public  static final String ACTION_STOP           = "dev.waadarsh.pocketfin.STOP";
    public  static final String ACTION_STOP_ALL       = "dev.waadarsh.pocketfin.STOP_ALL";
    public  static final String ACTION_KEEP_ALIVE     = "dev.waadarsh.pocketfin.KEEP_ALIVE";
    public  static final String CHANNEL_ID            = "pocketfin_server_service";
    private static final int    NOTIFICATION_ID       = 1001;

    private JellyfinController controller;
    private PowerManager.WakeLock wakeLock;
    private android.net.wifi.WifiManager.MulticastLock multicastLock;
    private final android.os.Handler lockHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long HEALTH_CHECK_MS = 60_000L;
    /** Given again at every health check; this long only matters if the checks stop. */
    private static final long WAKE_LOCK_MS = 10 * HEALTH_CHECK_MS;
    private boolean locksWanted;
    private static final long PLAYBACK_CHECK_MS = 10_000L;
    private android.net.wifi.WifiManager.WifiLock wifiLock;
    private final PlaybackActivity playback = new PlaybackActivity();
    private final Runnable playbackCheck = new Runnable() {
        @Override
        public void run() {
            checkPlayback();
            lockHandler.postDelayed(this, PLAYBACK_CHECK_MS);
        }
    };
    private HealthAlerts healthAlerts;
    private PowerRules powerRules;
    private DriveWatcher driveWatcher;
    private final Runnable healthCheck = new Runnable() {
        @Override
        public void run() {
            healthAlerts.check(controller.getState());
            dev.waadarsh.pocketfin.widget.PocketfinWidgetProvider.refresh(JellyfinServerService.this);
            renewWakeLock();
            lockHandler.postDelayed(this, HEALTH_CHECK_MS);
        }
    };
    private boolean hasStarted = false;
    private long serviceStartTimeMs = 0;

    private static final String PREF_NAME = "pocketfin_service";
    private static final String KEY_STACK_ACTIVE = "stack_active";

    private boolean isStackActivePref() {
        return wasActive(this);
    }

    /** Whether the server was last started and not stopped by the owner. */
    static boolean wasActive(Context context) {
        return context.getSharedPreferences(PREF_NAME, MODE_PRIVATE).getBoolean(KEY_STACK_ACTIVE, false);
    }

    private void setStackActivePref(boolean active) {
        getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putBoolean(KEY_STACK_ACTIVE, active).apply();
    }

    private static final String ACTION_LIVE_DISMISSED = "dev.waadarsh.pocketfin.LIVE_UPDATE_DISMISSED";
    /** Set when the Live Update is swiped away; it stays an ordinary notification until a new start. */
    private boolean liveDismissed;

    // -- Lifecycle -------------------------------------------------------------

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        controller = JellyfinController.getInstance();
        controller.setContext(getApplicationContext());
        controller.addListener(this);
        healthAlerts = new HealthAlerts(this);
        lockHandler.post(healthCheck);
        lockHandler.post(playbackCheck);
        powerRules = new PowerRules(this,
                () -> controller.getState() == JellyfinController.State.RUNNING);
        powerRules.start();
        driveWatcher = new DriveWatcher(this,
                () -> controller.getState() == JellyfinController.State.RUNNING);
        driveWatcher.start();
        acquireLocks();
        PasswordResetManager.getInstance(getApplicationContext()).startMonitoring();
        promoteToForeground(buildNotification("Jellyfin Server", "Starting...", false));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_LIVE_DISMISSED.equals(action)) {
                liveDismissed = true;
                return START_STICKY;
            }
            if (ACTION_START_JELLYFIN.equals(action) || ACTION_START.equals(action)) {
                liveDismissed = false;
                Log.i(TAG, "Service received START_JELLYFIN - launching Jellyfin server only");
                setStackActivePref(true);
                hasStarted = true;
                acquireLocks();
                promoteToForeground(buildNotification("Jellyfin Server", "Starting...", false));
                controller.start(getApplicationContext());
                updateNotificationState();
            } else if (ACTION_RESTART_ALL.equals(action)) {
                liveDismissed = false;
                Log.i(TAG, "Service received RESTART - restarting the server");
                setStackActivePref(true);
                hasStarted = true;
                acquireLocks();
                promoteToForeground(buildNotification("Jellyfin Server", "Restarting...", false));
                controller.restart(getApplicationContext());
                updateNotificationState();
            } else if (ACTION_STOP_JELLYFIN.equals(action)) {
                Log.i(TAG, "Service received STOP_JELLYFIN - stopping Jellyfin server only");
                setStackActivePref(false);
                controller.stop();
                updateNotificationState();
            } else if (ACTION_STOP_ALL.equals(action) || ACTION_STOP.equals(action)) {
                Log.i(TAG, "Service received STOP - stopping the server");
                setStackActivePref(false);
                hasStarted = false;
                releaseLocks();
                controller.stop();
                updateNotificationState();
                stopSelf();
            } else if (ACTION_TOGGLE_SERVICE.equals(action)) {
                String serviceId = intent.getStringExtra(EXTRA_SERVICE_ID);
                Log.i(TAG, "Service received TOGGLE_SERVICE for: " + serviceId);
                if ("jellyfin".equalsIgnoreCase(serviceId)) {
                    if (controller.getState() == JellyfinController.State.RUNNING) {
                        Log.i(TAG, "Stopping Jellyfin via service toggle");
                        setStackActivePref(false);
                        controller.stop();
                    } else {
                        Log.i(TAG, "Starting Jellyfin via service toggle");
                        setStackActivePref(true);
                        hasStarted = true;
                        acquireLocks();
                        promoteToForeground(buildNotification("Jellyfin Server", "Starting...", false));
                        controller.start(getApplicationContext());
                    }
                }
                updateNotificationState();
            } else if (ACTION_KEEP_ALIVE.equals(action)) {
                hasStarted = true;
                acquireLocks();
                updateNotificationState();
            }
        } else {
            // Intent is null: Restarted by Android OS after Low Memory Killer (START_STICKY)
            boolean wasActive = isStackActivePref();
            Log.i(TAG, "JellyfinServerService restarted by Android OS (wasActive=" + wasActive + ")");
            if (wasActive) {
                // LMK Revival: Fast background cold-start of server & auto-revival of all previously active services
                hasStarted = true;
                acquireLocks();
                promoteToForeground(buildNotification("Jellyfin Server", "Recovering...", false));
                controller.start(getApplicationContext());
                updateNotificationState();
            } else {
                // User previously stopped services; dismiss any transient notification
                Log.i(TAG, "No services were active prior to OS kill; releasing resources and terminating service.");
                releaseLocks();
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE);
                    } else {
                        stopForeground(true);
                    }
                    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null) {
                        nm.cancel(NOTIFICATION_ID);
                    }
                } catch (Throwable ignored) {}
                stopSelf();
            }
        }

        return START_STICKY; // Restart service if killed by the OS
    }

    @Override
    public void onDestroy() {
        if (driveWatcher != null) driveWatcher.stop();
        controller.removeListener(this);
        lockHandler.removeCallbacks(healthCheck);
        lockHandler.removeCallbacks(playbackCheck);
        powerRules.stop();
        JellyfinController.State last = controller.getState();
        if (last != JellyfinController.State.CRASHED && last != JellyfinController.State.CRASH_LOOP
                && last != JellyfinController.State.FAILED) {
            healthAlerts.serverStopped();
        }
        PasswordResetManager.getInstance(getApplicationContext()).stopMonitoring();
        releaseLocks();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ID);
            }
        } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Log.i(TAG, "Pocketfin task removed from recents - preserving foreground streaming & download service");
        super.onTaskRemoved(rootIntent);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    // -- Listeners -------------------------------------------------------------

    @Override
    public void onServerChanged(final JellyfinController.State state) {
        lockHandler.post(() -> healthAlerts.check(state));
        updateNotificationState();
        PocketfinQuickSettingsTileService.requestTileUpdate(this);
    }

    @Override
    public void onBootstrapProgress(final String message, final int percent) {
        updateNotificationState();
    }

    private void updateNotificationState() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            JellyfinController.State jfState = controller != null ? controller.getState() : JellyfinController.State.STOPPED;
            boolean jfRunning = (jfState == JellyfinController.State.RUNNING);
            List<String> activeCompanions = new ArrayList<>();
            List<String> pendingCompanions = new ArrayList<>(); // starting or waiting to restart

            boolean isInitializing = (jfState == JellyfinController.State.INITIALIZING);
            boolean isStarting = (jfState == JellyfinController.State.STARTING || isInitializing
                    || (controller != null && (controller.isRestarting() || controller.isRecovering())));
            boolean anyRunning = jfRunning || !activeCompanions.isEmpty();
            // A failure with a restart on its way shows as starting, and so keeps the locks
            boolean isFailed = !isStarting && (jfState == JellyfinController.State.FAILED || jfState == JellyfinController.State.CRASHED || jfState == JellyfinController.State.CRASH_LOOP);

            if (anyRunning) {
                if (serviceStartTimeMs == 0) {
                    serviceStartTimeMs = System.currentTimeMillis();
                }
            } else if (!isStarting) {
                serviceStartTimeMs = 0;
            }

            if (anyRunning || isStarting || !pendingCompanions.isEmpty()) {
                hasStarted = true;
                acquireLocks();

                String lan = getLanAddress();
                String fullUrl = (lan != null) ? lan : "http://127.0.0.1:8096";

                String title;
                String shortText;
                String expandedText;
                String subText;
                int iconRes;

                if (isInitializing) {
                    int pct = controller != null ? controller.getBootstrapProgressPercent() : 0;
                    String bMsg = controller != null ? controller.getBootstrapProgressMessage() : "Extracting runtime...";
                    int displayPct = Math.max(5, pct);
                    title = "Jellyfin Setup (" + displayPct + "%)";
                    shortText = (bMsg != null && !bMsg.isEmpty()) ? bMsg : "Configuring server environment...";
                    expandedText = shortText;
                    subText = displayPct + "%";
                    iconRes = R.drawable.ic_pocketfin_logo;
                } else if (!isStarting && !anyRunning) {
                    // Only companions that are still starting or recovering
                    title = "Pocketfin Services";
                    shortText = "Starting: " + android.text.TextUtils.join(", ", pendingCompanions);
                    expandedText = shortText;
                    subText = "Starting";
                    iconRes = R.drawable.ic_pocketfin_logo;
                } else if (isStarting && !anyRunning) {
                    title = "Jellyfin Server";
                    shortText = "Starting server...";
                    expandedText = "Starting server...";
                    subText = "Starting";
                    iconRes = R.drawable.ic_pocketfin_logo;
                } else if (jfRunning) {
                    title = "Jellyfin Server";
                    shortText = fullUrl;
                    if (!activeCompanions.isEmpty()) {
                        subText = "Online • " + activeCompanions.size() + " Active";
                        expandedText = fullUrl + "\nServices: " + android.text.TextUtils.join(", ", activeCompanions);
                    } else {
                        subText = "Online";
                        expandedText = fullUrl;
                    }
                    iconRes = R.drawable.ic_pocketfin_logo;
                } else {
                    // Only companions are running; Jellyfin is stopped
                    title = "Pocketfin Services";
                    shortText = activeCompanions.size() + " active: " + android.text.TextUtils.join(", ", activeCompanions);
                    expandedText = "Running services:\n• " + android.text.TextUtils.join("\n• ", activeCompanions);
                    subText = activeCompanions.size() + " Active";
                    iconRes = R.drawable.ic_pocketfin_logo;
                }

                Notification notification = buildNotification(title, shortText, expandedText, subText, iconRes, jfRunning, anyRunning, isInitializing, isFailed);
                promoteToForeground(notification);
                dev.waadarsh.pocketfin.widget.PocketfinWidgetProvider.updateAllWidgetsLater(getApplicationContext());
            } else if (isFailed && hasStarted) {
                // Failure occurred - report real error instead of leaving "Starting..." or stopping silently
                serviceStartTimeMs = 0;
                releaseLocks();
                String err = (controller != null && controller.getLastError() != null) ? controller.getLastError() : "Server stopped unexpectedly";
                String title = (jfState == JellyfinController.State.CRASH_LOOP) ? "Jellyfin: Crash Loop" : "Jellyfin: Server Error";
                Notification failNotif = buildNotification(title, err, err, "Error", R.drawable.ic_pocketfin_logo, false, false, false, true);
                promoteToForeground(failNotif);
                dev.waadarsh.pocketfin.widget.PocketfinWidgetProvider.updateAllWidgetsLater(getApplicationContext());
            } else if (hasStarted) {
                // Fully stopped cleanly after having been active
                serviceStartTimeMs = 0;
                hasStarted = false;
                releaseLocks();
                dev.waadarsh.pocketfin.widget.PocketfinWidgetProvider.updateAllWidgetsLater(getApplicationContext());
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE);
                    } else {
                        stopForeground(true);
                    }
                    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null) {
                        nm.cancel(NOTIFICATION_ID);
                    }
                } catch (Throwable ignored) {}
                stopSelf();
            }
        });
    }

    private void promoteToForeground(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                try {
                    int type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
                    startForeground(NOTIFICATION_ID, notification, type);
                    return;
                } catch (Throwable t) {
                    Log.w(TAG, "startForeground with specialUse type failed, falling back: " + t.getMessage());
                }
            }
            startForeground(NOTIFICATION_ID, notification);
        } catch (Throwable e) {
            Log.e(TAG, "startForeground error: " + e.getMessage(), e);
        }
    }

    // -- WakeLock & MulticastLock Management -----------------------------------

    private synchronized void acquireLocks() {
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pocketfin:ServerWakeLock");
                wakeLock.setReferenceCounted(false);
            }
        }
        locksWanted = true;
        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire(WAKE_LOCK_MS);
            Log.i(TAG, "CPU WakeLock acquired for Pocketfin media stack & background supervision");
        }

        acquireMulticastLock();
    }

    /**
     * A server can run for days with nothing else calling {@link #acquireLocks}. The lock does not
     * count references, so taking it again only moves its end further off.
     */
    private synchronized void renewWakeLock() {
        if (locksWanted && wakeLock != null) wakeLock.acquire(WAKE_LOCK_MS);
    }

    /** Held with the server, so that it keeps hearing players that look for it on the network. */
    private synchronized void acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm == null) return;
                multicastLock = wm.createMulticastLock("Pocketfin:Discovery");
                multicastLock.setReferenceCounted(false);
            }
            if (!multicastLock.isHeld()) {
                multicastLock.acquire();
                Log.i(TAG, "Wi-Fi MulticastLock acquired");
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to acquire MulticastLock: " + e.getMessage());
        }
    }

    /** The Wi-Fi lock is held only while something plays: it costs battery. */
    private synchronized void checkPlayback() {
        if (!locksWanted || controller.getState() != JellyfinController.State.RUNNING) {
            playback.reset();
            releaseWifiLock();
            return;
        }
        boolean playing = playback.update(VitalsReader.transcodeRunning(),
                android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid()),
                android.os.SystemClock.elapsedRealtime());
        if (playing) {
            acquireWifiLock();
            DeviceChecks.sample(this);
        } else {
            releaseWifiLock();
        }
    }

    /**
     * From Android 14 the system turns this mode into the low latency one, which only works with
     * the screen on and the app in front.
     */
    @SuppressWarnings("deprecation")
    private void acquireWifiLock() {
        try {
            if (wifiLock == null) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm == null) return;
                wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Pocketfin:Playback");
                wifiLock.setReferenceCounted(false);
            }
            if (!wifiLock.isHeld()) {
                wifiLock.acquire();
                Log.i(TAG, "Wi-Fi lock acquired: something is playing");
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to acquire Wi-Fi lock: " + e.getMessage());
        }
    }

    private void releaseWifiLock() {
        if (wifiLock != null && wifiLock.isHeld()) {
            try {
                wifiLock.release();
                Log.i(TAG, "Wi-Fi lock released");
            } catch (Exception e) {
                Log.w(TAG, "Failed to release Wi-Fi lock: " + e.getMessage());
            }
        }
    }

    private synchronized void releaseLocks() {
        locksWanted = false;
        playback.reset();
        releaseWifiLock();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            Log.i(TAG, "CPU WakeLock released");
        }
        if (multicastLock != null && multicastLock.isHeld()) {
            try {
                multicastLock.release();
                Log.i(TAG, "Wi-Fi MulticastLock released");
            } catch (Exception e) {
                Log.w(TAG, "Failed to release MulticastLock: " + e.getMessage());
            }
        }
    }

    // -- Notification helpers --------------------------------------------------

    private Notification buildNotification(String title, String text, boolean isRunning) {
        return buildNotification(title, text, null, isRunning ? "Online" : "Starting", R.drawable.ic_pocketfin_logo, isRunning, isRunning, false, false);
    }

    private Notification buildNotification(String title, String shortText, String expandedText, boolean isRunning) {
        return buildNotification(title, shortText, expandedText, isRunning ? "Online" : "Starting", R.drawable.ic_pocketfin_logo, isRunning, isRunning, false, false);
    }

    private Notification buildNotification(String title, String shortText, String expandedText, boolean isRunning, boolean isInitializing, boolean isFailed) {
        String subText = isFailed ? "Error" : (isInitializing ? "Installing" : (isRunning ? "Online" : "Starting"));
        return buildNotification(title, shortText, expandedText, subText, R.drawable.ic_pocketfin_logo, isRunning, isRunning, isInitializing, isFailed);
    }

    private Notification buildNotification(String title, String shortText, String expandedText, String subText, int iconRes, boolean isJfRunning, boolean isAnyRunning, boolean isInitializing, boolean isFailed) {
        Intent openIntent = new Intent(this, PocketfinActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, JellyfinServerService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(shortText)
                .setSmallIcon(iconRes != 0 ? iconRes : R.drawable.ic_pocketfin_logo)
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        if (subText != null && !subText.isEmpty()) {
            builder.setSubText(subText);
        }

        if (isAnyRunning) {
            builder.setColor(Color.parseColor("#10B981")); // Emerald green for active stack
            if (serviceStartTimeMs > 0) {
                builder.setWhen(serviceStartTimeMs);
                builder.setUsesChronometer(true);
            }
        } else if (isInitializing) {
            builder.setColor(Color.parseColor("#38BDF8")); // Electric sky blue for setup
            int pct = controller != null ? controller.getBootstrapProgressPercent() : 0;
            builder.setProgress(100, Math.max(5, pct), false);
        } else if (isFailed) {
            builder.setColor(Color.parseColor("#EF4444")); // Crimson for error
        } else {
            builder.setColor(Color.parseColor("#F59E0B")); // Amber for starting
        }

        if (expandedText != null && !expandedText.isEmpty()) {
            builder.setStyle(new NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(expandedText));
        }

        if (isJfRunning) {
            Intent webIntent = new Intent(this, JellyfinWebActivity.class);
            webIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent webPi = PendingIntent.getActivity(
                    this, 2, webIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(R.drawable.ic_open_in_browser, "Open", webPi);
            builder.addAction(R.drawable.ic_stop, "Stop", stopPi);
        } else if (isAnyRunning) {
            // Companions running, but Jellyfin stopped
            builder.addAction(R.drawable.ic_pocketfin_logo, "Dashboard", openPi);
            builder.addAction(R.drawable.ic_stop, "Stop All", stopPi);
        } else if (isFailed) {
            Intent retryIntent = new Intent(this, JellyfinServerService.class);
            // A plain start is refused after a crash loop; a restart asked for by the owner is not
            retryIntent.setAction(ACTION_RESTART_ALL);
            PendingIntent retryPi = PendingIntent.getService(
                    this, 3, retryIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(R.drawable.ic_restart, "Retry", retryPi);
            builder.addAction(R.drawable.ic_pocketfin_logo, "Dashboard", openPi);
        } else {
            builder.addAction(R.drawable.ic_stop, "Stop", stopPi);
        }

        if (LiveUpdate.wanted(Build.VERSION.SDK_INT, isFailed, liveDismissed)) {
            Intent dismissed = new Intent(this, JellyfinServerService.class);
            dismissed.setAction(ACTION_LIVE_DISMISSED);
            builder.setDeleteIntent(PendingIntent.getService(
                    this, 4, dismissed,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            int percent = isInitializing && controller != null ? controller.getBootstrapProgressPercent() : 0;
            LiveUpdate.apply(builder, isInitializing, isAnyRunning, percent);
        }

        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                try {
                    nm.deleteNotificationChannel("jellyfin_server");
                } catch (Throwable ignored) {}
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Jellyfin Media Server",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("Jellyfin media server and background supervision");
            channel.setShowBadge(false);
            channel.enableVibration(false);
            channel.setSound(null, null);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            if (nm != null) {
                LegacyMigration.retireChannel(nm, LegacyNames.SERVER_CHANNEL, channel);
                nm.createNotificationChannel(channel);
            }
        }
    }

    private String getLanAddress() {
        return NetworkUtils.getLanAddress();
    }
}
