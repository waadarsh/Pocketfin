package dev.waadarsh.pocketfin.widget;

import android.app.PendingIntent;
import android.app.usage.StorageStatsManager;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.RelativeSizeSpan;
import android.util.ArrayMap;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import dev.waadarsh.pocketfin.JellyfinController;
import dev.waadarsh.pocketfin.NetworkUtils;
import dev.waadarsh.pocketfin.PocketfinActivity;
import dev.waadarsh.pocketfin.JellyfinServerService;
import dev.waadarsh.pocketfin.JellyfinWebActivity;
import dev.waadarsh.pocketfin.PlayingCount;
import dev.waadarsh.pocketfin.R;
import dev.waadarsh.pocketfin.ServerAdminActivity;
import dev.waadarsh.pocketfin.ui.AdminPage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Android Home Screen Widget Provider for Pocketfin.
 * Sizes: status and Open; adds the address, Restart and Stop; adds streams, temperature and storage;
 * adds a row that opens the server screens.
 */
public class PocketfinWidgetProvider extends AppWidgetProvider {

    private static final String TAG = "PocketfinWidgetProvider";

    private static final Handler sWidgetHandler = new Handler(Looper.getMainLooper());
    private static final ExecutorService sAsyncExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService sRedrawExecutor = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean sRedrawWaiting = new AtomicBoolean();

    public static final String ACTION_START_JELLYFIN = "dev.waadarsh.pocketfin.widget.ACTION_START_JELLYFIN";
    public static final String ACTION_START_ALL      = "dev.waadarsh.pocketfin.widget.ACTION_START_ALL";
    public static final String ACTION_RESTART_ALL    = "dev.waadarsh.pocketfin.widget.ACTION_RESTART_ALL";
    public static final String ACTION_STOP_ALL       = "dev.waadarsh.pocketfin.widget.ACTION_STOP_ALL";
    public static final String ACTION_PIN_WIDGET     = "dev.waadarsh.pocketfin.widget.ACTION_PIN_WIDGET";
    public static final String ACTION_TOGGLE_SERVER  = "dev.waadarsh.pocketfin.widget.ACTION_TOGGLE_SERVER";
    public static final String ACTION_WIDGET_UPDATE  = "dev.waadarsh.pocketfin.widget.ACTION_WIDGET_UPDATE";
    private static final String ACTION_ASK_STOP      = "dev.waadarsh.pocketfin.widget.ACTION_ASK_STOP";
    private static final String ACTION_KEEP_RUNNING  = "dev.waadarsh.pocketfin.widget.ACTION_KEEP_RUNNING";

    /** The Stop question goes away by itself after this long. */
    private static final long ASK_MS = 15_000;
    private static volatile long sAskingUntil;
    private static volatile int sStreams = -1;

    /** The same widget under other names, so that the picker offers each size. */
    public static final class Small extends PocketfinWidgetProvider {}

    public static final class Large extends PocketfinWidgetProvider {}

    private static int[] ids(Context context, AppWidgetManager manager) {
        List<Integer> found = new ArrayList<>();
        for (Class<?> kind : new Class<?>[] {PocketfinWidgetProvider.class, Small.class, Large.class}) {
            for (int id : manager.getAppWidgetIds(new ComponentName(context, kind))) found.add(id);
        }
        int[] ids = new int[found.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = found.get(i);
        return ids;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId);
        }
    }

    public static void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        Status status = Status.read(context);
        RemoteViews views;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The launcher picks the largest of these that fits, and again after a resize
            Map<SizeF, RemoteViews> sizes = new ArrayMap<>();
            sizes.put(new SizeF(110, 100), build(context, WidgetFormat.Size.SMALL, status));
            sizes.put(new SizeF(WidgetFormat.MEDIUM_WIDTH_DP, 100), build(context, WidgetFormat.Size.MEDIUM, status));
            sizes.put(new SizeF(WidgetFormat.MEDIUM_WIDTH_DP, WidgetFormat.LARGE_HEIGHT_DP),
                    build(context, WidgetFormat.Size.LARGE, status));
            sizes.put(new SizeF(WidgetFormat.MEDIUM_WIDTH_DP, WidgetFormat.FULL_HEIGHT_DP),
                    build(context, WidgetFormat.Size.FULL, status));
            views = new RemoteViews(sizes);
        } else {
            Bundle options = appWidgetManager.getAppWidgetOptions(appWidgetId);
            int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WidgetFormat.MEDIUM_WIDTH_DP);
            int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140);
            views = build(context, WidgetFormat.size(width, height), status);
        }
        appWidgetManager.updateAppWidget(appWidgetId, views);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAppWidget(context, manager, id);
    }

    /** What the widget shows, read once for all its sizes. */
    private static final class Status {
        JellyfinController.State state = JellyfinController.State.STOPPED;
        boolean running;
        boolean starting;
        boolean stopping;
        boolean problem;
        long uptime;
        String step = "Jellyfin on this phone";
        String address;
        float celsius = Float.NaN;
        long free;
        long total;

        static Status read(Context context) {
            Status s = new Status();
            JellyfinController controller = JellyfinController.getInstance();
            if (controller != null) s.state = controller.getState();
            // A restart passes through a stopped moment; it is still on its way up
            boolean restarting = controller != null && controller.isRestarting()
                    && s.state == JellyfinController.State.STOPPED;
            s.running = s.state == JellyfinController.State.RUNNING;
            s.starting = restarting || s.state == JellyfinController.State.STARTING
                    || s.state == JellyfinController.State.INITIALIZING;
            s.stopping = s.state == JellyfinController.State.STOPPING;
            s.problem = s.state == JellyfinController.State.CRASHED
                    || s.state == JellyfinController.State.CRASH_LOOP
                    || s.state == JellyfinController.State.FAILED;
            if (s.running) s.uptime = controller.getServerHealth().uptimeSeconds;
            if (s.starting && controller != null) {
                s.step = startupStep(controller.getStartupStage(), controller.getBootstrapProgressMessage(),
                        controller.getBootstrapProgressPercent());
            }
            s.address = getLanAddress();
            Intent battery = context.getApplicationContext()
                    .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                int tenths = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (tenths != Integer.MIN_VALUE) s.celsius = tenths / 10f;
            }
            try {
                StorageStatsManager storage = context.getSystemService(StorageStatsManager.class);
                s.total = storage.getTotalBytes(StorageManager.UUID_DEFAULT);
                s.free = storage.getFreeBytes(StorageManager.UUID_DEFAULT);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Could not read storage: " + e.getMessage());
            }
            return s;
        }
    }

    private static RemoteViews build(Context context, WidgetFormat.Size size, Status status) {
        boolean small = size == WidgetFormat.Size.SMALL;
        boolean asking = (status.running || status.starting) && SystemClock.elapsedRealtime() < sAskingUntil;
        int layout = asking ? (small ? R.layout.widget_confirm_small : R.layout.widget_confirm)
                : small ? R.layout.widget_small
                : size == WidgetFormat.Size.MEDIUM ? R.layout.widget_medium : R.layout.widget_large;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        // Set either way: the launcher may draw this over the widget it already has
        views.setInt(android.R.id.background, "setBackgroundResource",
                dev.waadarsh.pocketfin.ui.Oled.wanted(context) ? R.drawable.widget_bg_card_oled : R.drawable.widget_bg_card);
        views.setOnClickPendingIntent(android.R.id.background, activity(context, 100,
                new Intent(context, PocketfinActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        if (asking) {
            if (!small) views.setTextViewText(R.id.widget_confirm_line, WidgetFormat.stopWarning(sStreams));
            views.setOnClickPendingIntent(R.id.widget_btn_keep, broadcast(context, 108, ACTION_KEEP_RUNNING));
            views.setOnClickPendingIntent(R.id.widget_btn_confirm_stop,
                    service(context, 106, JellyfinServerService.ACTION_STOP_ALL, false));
            return views;
        }

        boolean busy = status.starting || status.stopping;
        views.setImageViewResource(R.id.widget_shape,
                status.running ? R.drawable.widget_shape_running
                        : status.problem ? R.drawable.widget_shape_problem : R.drawable.widget_shape_stopped);
        views.setImageViewResource(R.id.widget_sail,
                status.running ? R.drawable.widget_sail_running
                        : busy ? R.drawable.widget_sail_busy
                        : status.problem ? R.drawable.widget_sail_problem : R.drawable.widget_sail_stopped);
        // The cookie turns only while the server is starting or stopping. A turning one makes the
        // launcher draw every frame for as long as the home screen shows, so a running server keeps it still.
        show(views, R.id.widget_shape, !busy);
        show(views, R.id.widget_spin_fast, busy);
        String word = status.starting ? "Starting" : status.stopping ? "Stopping"
                : status.problem ? "Problem" : "Stopped";
        views.setViewVisibility(R.id.widget_uptime, status.running ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_word, status.running ? View.GONE : View.VISIBLE);
        views.setTextViewText(R.id.widget_word, word);
        views.setTextViewText(R.id.widget_uptime, smallUnits(WidgetFormat.uptime(status.uptime, small)));

        show(views, R.id.widget_btn_start, !status.running && !status.starting && !status.stopping);
        show(views, R.id.widget_btn_web, status.running);
        show(views, R.id.widget_btn_busy, status.starting || status.stopping);
        views.setTextViewText(R.id.widget_busy_text, word + "\u2026");
        views.setOnClickPendingIntent(R.id.widget_btn_start,
                service(context, 104, JellyfinServerService.ACTION_START_JELLYFIN, true));
        views.setOnClickPendingIntent(R.id.widget_btn_web, activity(context, 101,
                new Intent(context, JellyfinWebActivity.class)
                        .putExtra(JellyfinWebActivity.EXTRA_URL, "http://127.0.0.1:8096")
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        if (small) return views;

        views.setTextViewText(R.id.widget_line, status.running ? "Running \u00b7 " + status.address
                : status.starting ? status.step
                : status.stopping ? "Waiting for Jellyfin to close"
                : status.problem ? "Tap to see what happened" : "Jellyfin on this phone");
        show(views, R.id.widget_btn_restart, status.running || status.starting);
        show(views, R.id.widget_btn_stop, status.running || status.starting);
        views.setOnClickPendingIntent(R.id.widget_btn_restart,
                service(context, 105, JellyfinServerService.ACTION_RESTART_ALL, true));
        // Stop only asks; the service is told from the question
        views.setOnClickPendingIntent(R.id.widget_btn_stop, broadcast(context, 107, ACTION_ASK_STOP));
        // The figures and the text by the shape lead into the server screens
        views.setOnClickPendingIntent(R.id.widget_header, console(context, 110, AdminPage.DASHBOARD));
        if (size == WidgetFormat.Size.MEDIUM) return views;
        views.setOnClickPendingIntent(R.id.widget_tile_streams, console(context, 111, AdminPage.DASHBOARD));
        views.setOnClickPendingIntent(R.id.widget_storage_slot, console(context, 112, AdminPage.DASHBOARD));
        show(views, R.id.widget_shortcuts, size == WidgetFormat.Size.FULL);
        views.setOnClickPendingIntent(R.id.widget_go_dashboard, console(context, 113, AdminPage.DASHBOARD));
        views.setOnClickPendingIntent(R.id.widget_go_libraries, console(context, 114, AdminPage.LIBRARIES));
        views.setOnClickPendingIntent(R.id.widget_go_users, console(context, 115, AdminPage.USERS));
        views.setOnClickPendingIntent(R.id.widget_go_server, console(context, 116, AdminPage.SERVER));

        int streams = status.running ? sStreams : -1;
        views.setTextViewText(R.id.widget_streams, streams < 0 ? "\u2014" : String.valueOf(streams));
        views.setTextViewText(R.id.widget_streams_label, streams == 1 ? "stream playing" : "streams playing");
        views.setTextViewText(R.id.widget_temp, Float.isNaN(status.celsius)
                ? "\u2014" : Math.round(status.celsius) + "\u00b0");
        views.setTextViewText(R.id.widget_temp_label, "battery temp");

        WidgetFormat.Storage level = WidgetFormat.storage(status.free, status.total);
        RemoteViews tile = new RemoteViews(context.getPackageName(),
                level == WidgetFormat.Storage.CRITICAL ? R.layout.widget_storage_critical
                        : level == WidgetFormat.Storage.LOW ? R.layout.widget_storage_low
                        : R.layout.widget_storage_normal);
        tile.setTextViewText(R.id.widget_storage_title, level == WidgetFormat.Storage.CRITICAL ? "Storage almost full"
                : level == WidgetFormat.Storage.LOW ? "Storage running low" : "Storage");
        if (status.total > 0) {
            tile.setProgressBar(R.id.widget_storage_bar, 1000,
                    (int) ((status.total - status.free) * 1000 / status.total), false);
            tile.setTextViewText(R.id.widget_storage_text, Formatter.formatShortFileSize(context, status.free)
                    + " free of " + Formatter.formatShortFileSize(context, status.total));
        }
        views.removeAllViews(R.id.widget_storage_slot);
        views.addView(R.id.widget_storage_slot, tile);
        return views;
    }

    private static void show(RemoteViews views, int id, boolean visible) {
        views.setViewVisibility(id, visible ? View.VISIBLE : View.GONE);
    }

    /** The h and m at half the size of the figures. */
    private static CharSequence smallUnits(String text) {
        SpannableString spanned = new SpannableString(text);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 'h' || c == 'm') {
                spanned.setSpan(new RelativeSizeSpan(0.55f), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return spanned;
    }

    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private static PendingIntent activity(Context context, int code, Intent intent) {
        return PendingIntent.getActivity(context, code, intent, FLAGS);
    }

    private static PendingIntent console(Context context, int code, AdminPage page) {
        return activity(context, code, ServerAdminActivity.open(context, page)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    private static PendingIntent broadcast(Context context, int code, String action) {
        return PendingIntent.getBroadcast(context, code,
                new Intent(context, PocketfinWidgetProvider.class).setAction(action), FLAGS);
    }

    private static PendingIntent service(Context context, int code, String action, boolean foreground) {
        Intent intent = new Intent(context, JellyfinServerService.class).setAction(action);
        return foreground ? PendingIntent.getForegroundService(context, code, intent, FLAGS)
                : PendingIntent.getService(context, code, intent, FLAGS);
    }

    /**
     * Asks the server how many streams are playing and redraws, off the main thread. The service
     * calls this each minute, which also moves the uptime on.
     */
    public static void refresh(Context context) {
        refresh(context, null);
    }

    private static void refresh(Context context, Runnable done) {
        Context app = context.getApplicationContext();
        sAsyncExecutor.execute(() -> {
            try {
                if (ids(app, AppWidgetManager.getInstance(app)).length > 0) {
                    sStreams = PlayingCount.read(app);
                    updateAllWidgets(app);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Widget refresh failed: " + e.getMessage());
            } finally {
                if (done != null) done.run();
            }
        });
    }

    /** The step the server is on, worded as on the app's Home screen. */
    static String startupStep(JellyfinController.StartupStage stage, String runtimeMessage, int runtimePercent) {
        switch (stage) {
            case STARTING_RUNTIME:
                return runtimeMessage == null || runtimeMessage.isEmpty()
                        ? "Starting runtime environment" : runtimeMessage + " (" + runtimePercent + "%)";
            case LAUNCHING_SERVER:
                return "Launching the server";
            case WAITING_FOR_SERVER:
                return "Waiting for port 8096";
            case CHECKING_READINESS:
                return "Checking the database";
            default:
                return "Jellyfin on this phone";
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null) return;

        String action = intent.getAction();
        Log.d(TAG, "onReceive action=" + action);

        // Security: Widget control actions are executed strictly via explicit PendingIntents
        // to JellyfinServerService (exported="false"). The broadcast receiver handles only
        // layout refresh and launcher lifecycle events.
        // Asking and taking it back only redraw, so it does no harm that other apps can send these
        if (ACTION_ASK_STOP.equals(action)) {
            sAskingUntil = SystemClock.elapsedRealtime() + ASK_MS;
            updateAllWidgets(context);
            PendingResult result = goAsync();
            refresh(context, result::finish);
            sWidgetHandler.postDelayed(() -> updateAllWidgets(context.getApplicationContext()), ASK_MS + 100);
        } else if (ACTION_KEEP_RUNNING.equals(action)) {
            sAskingUntil = 0;
            updateAllWidgets(context);
        } else if (ACTION_PIN_WIDGET.equals(action)) {
            Log.i(TAG, "Requesting launcher to pin Pocketfin widget");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                    ComponentName myProvider = new ComponentName(context, PocketfinWidgetProvider.class);
                    if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported()) {
                        appWidgetManager.requestPinAppWidget(myProvider, null, null);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "requestPinAppWidget error: " + t.getMessage());
                }
            }
        } else if (ACTION_WIDGET_UPDATE.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED.equals(action)) {
            updateAllWidgets(context);
        }
    }

    /**
     * The same, away from the caller's thread: building every size and handing it to the launcher
     * takes a quarter of a second. Calls made while one is waiting are covered by it.
     */
    public static void updateAllWidgetsLater(Context context) {
        if (!sRedrawWaiting.compareAndSet(false, true)) return;
        Context app = context.getApplicationContext();
        sRedrawExecutor.execute(() -> {
            sRedrawWaiting.set(false);
            updateAllWidgets(app);
        });
    }

    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(context);
            for (int id : ids(context, mgr)) updateAppWidget(context, mgr, id);
        } catch (Throwable t) {
            Log.w(TAG, "updateAllWidgets failed: " + t.getMessage());
        }
    }

        private static String getLanAddress() {
        String ip = NetworkUtils.getRawLanIp();
        return (ip != null ? ip : "127.0.0.1") + ":8096";
    }
}
