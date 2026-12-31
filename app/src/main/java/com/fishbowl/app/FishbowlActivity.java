package com.fishbowl.app;

import android.content.ActivityNotFoundException;
import com.fishbowl.app.ui.SetupUi;
import com.fishbowl.app.ui.VitalCard;
import com.fishbowl.app.ui.SetupActions;
import com.fishbowl.app.ui.SetupViews;
import com.fishbowl.app.ui.ButtonBlock;
import com.fishbowl.app.ui.ButtonKind;
import com.fishbowl.app.ui.FieldBlock;
import com.fishbowl.app.ui.PocketfinDialog;
import com.fishbowl.app.ui.ResultBlock;
import com.fishbowl.app.ui.StepsBlock;
import com.fishbowl.app.ui.TextBlock;
import com.fishbowl.app.ui.Tone;
import com.fishbowl.app.ui.*;
import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.app.ActivityManager;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.StyleSpan;
import android.widget.HorizontalScrollView;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import java.nio.charset.StandardCharsets;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.core.app.NotificationManagerCompat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Date;
import java.util.function.Consumer;
import java.util.Map;
import java.util.HashMap;
import java.util.Enumeration;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.HashSet;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import com.fishbowl.app.ui.ViewMotion;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.termux.R;
import com.termux.shared.termux.TermuxConstants;


import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Map;
import java.util.HashMap;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.commons.compress.archivers.ar.ArArchiveEntry;
import org.apache.commons.compress.archivers.ar.ArArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;
import org.json.JSONObject;
import org.json.JSONArray;

/**
 * Phase 15: FishBowl UI Polish, Simplified 3-Tab Navigation & Network Connection Card.
 *  - High-visibility Pure Dark Mode (#121316 surface background) with clean separation.
 *  - Fully functional 3-Tab Bottom Navigation: Home (Hero, Stages, Actions, Network Cards), Logs, Settings (Server Config & Storage).
 *  - Dual-band IP presentation (Local + LAN IP) with individual COPY IP buttons.
 *  - Material Ripple touch effects and high-contrast Action buttons (Red STOP SERVER).
 *  - Transparent FishBowl white header logo.
 *  - Strict NO-EMOJI enforcement across all views.
 */
public final class FishbowlActivity extends AppCompatActivity
        implements JellyfinController.Listener, JellyfinController.LogListener, HomeActions, SettingsActions, ActivityActions, SetupActions {

    private static final String TAG = "FishbowlActivity";
    private JellyfinController controller;
    private SharedPreferences settingsPrefs;

    // Active tab state (0: Home, 1: Logs, 2: Settings)
    private int activeTab = 0;

    // Vitals on Home: read every two seconds, and only while Home is on screen.
    private static final long VITALS_INTERVAL_MS = 2000L;
    private final Handler vitalsHandler = new Handler(Looper.getMainLooper());
    private VitalsReader vitalsReader;
    private boolean vitalsResumed = false;
    private boolean openingJellyfin;
    private final Runnable vitalsRunnable = new Runnable() {
        @Override public void run() {
            final VitalsReader reader = vitalsReader;
            if (reader == null) return;
            try {
                bgExecutor.execute(() -> {
                    try {
                        List<VitalCard> cards = reader.sample(
                                MediaStorageManager.getInstance(getApplicationContext()).getMediaRoot(),
                                VideoChip.isSwitchedOn());
                        runOnUiThread(() -> {
                            if (vitalsReader == reader) {
                                homeUi.setVitals(cards);
                                showTemperatures();
                            }
                        });
                    } catch (Throwable ignored) {
                        // a missing reading is not worth a crash
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                return;
            }
            vitalsHandler.postDelayed(this, VITALS_INTERVAL_MS);
        }
    };

    private void updateVitals() {
        vitalsHandler.removeCallbacks(vitalsRunnable);
        vitalsReader = null;
        if (vitalsResumed && activeTab == 0) {
            vitalsReader = new VitalsReader(getApplicationContext());
            vitalsHandler.post(vitalsRunnable);
        }
    }

    // State of the Compose Home screen and navigation bar
    private final HomeUi homeUi = new HomeUi();
    /** Opens Settings at Software updates, for the download notification. */
    static final String EXTRA_SHOW_UPDATES = "com.fishbowl.app.SHOW_UPDATES";

    private final SettingsUi settingsUi = new SettingsUi();
    private Runnable updateAction;
    private final ActivityUi activityUi = new ActivityUi();
    private final SetupUi setupUi = new SetupUi();
    private Runnable forceDownloadAction;

    // Containers
    private LinearLayout rootLayout;
    private FrameLayout contentContainer;

    // Dynamic UI References for Dashboard
    private TextView healthStatusBadge;
    private TextView healthDetailText;
    private TextView healthRamText;
    private TextView healthStorageText;
    private final java.util.Map<String, ImageView> serviceTileMap = new java.util.HashMap<>();

    // Download Center References
    private LinearLayout downloadItemsContainer;
    private TextView downloadSummaryBadge;

    // Activity Timeline References
    private LinearLayout timelineContainer;
    private String selectedTimelineFilter = "ALL";


    // Button Debounce & Immediate In-Progress States
    private long lastButtonActionTimestamp = 0;
    private static final long BUTTON_DEBOUNCE_MS = 1500;

    // Error Diagnosis Card References
    private boolean errorCardDismissed = false;
    private boolean hasShownErrorPopupForIncident = false;
    private String lastPoppedIncident = "";

    // Permissions Card References

    // Password Reset In-App Notification Banner (Dynamic: 5-minute auto removal)
    private final Handler resetBannerCountdownHandler = new Handler(Looper.getMainLooper());
    private Runnable resetBannerCountdownRunnable;
    private PasswordResetManager.ResetStateListener passwordResetListener;

    // Home Linked Account References

    // Dynamic Multi-LAN Endpoints Container

    // Setup Permissions Card References

    // Security Section References

    // Real Startup Progress Card References
    private long startupCompletedTimeMs = 0;
    private final Runnable startupProgressPoller = () -> renderCurrentState();

    // Transcoding & Hardware Dashboard References
    private TextView transcodeEngineBadge;
    private TextView transcodeActiveBadge;
    private TextView transcodeDetailsText;
    private TextView transcodeCodecSummaryText;

    // External Storage Space Dashboard References
    private TextView healthExternalStorageText;
    private View healthExternalStorageRow;

    // Slim Header Loading Bar & Status Banner

    // Logs & Settings/Storage References
    private TextView storageInfoText;
    private volatile boolean isCalculatingStorage = false;

    // Logs & Console Tab Enhancements
    private LinearLayout logServiceChipsContainer;
    private String logFilter = "ALL";
    private Button btnFilterAll;
    private Button btnFilterError;
    private Button btnFilterWarn;
    private Button btnFilterInfo;

    // Updates Channel UI References

    // Backup & Restore References
    private ActivityResultLauncher<Intent> restoreFilePickerLauncher;
    private ActivityResultLauncher<Intent> saveCopyLauncher;
    private ActivityResultLauncher<Intent> folderPickerLauncher;
    private File fileToCopy;
    private String folderToReplace;

    // Cached Tab Views to prevent recreation and crashes on tab click (4 Destinations + Logs)
    private View cachedHomeView;
    private View cachedServicesView;
    private View cachedActivityView;
    private View cachedSettingsView;
    private View cachedLogsView;

    // Home Downloads Summary references
    private TextView homeDownloadsSummaryText;
    private TextView homeDownloadsCountBadge;

    // High-performance background thread pool for smooth asynchronous operations.
    // Work that arrives after the screen has closed (a late network report) is dropped, not thrown
    private final ExecutorService bgExecutor = new ThreadPoolExecutor(3, 3, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(), new ThreadFactory() {
        private final AtomicInteger count = new AtomicInteger(1);
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "fishbowl-opt-" + count.getAndIncrement());
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.setDaemon(true);
            return t;
        }
    }, new ThreadPoolExecutor.DiscardPolicy());

    // Download Center Auto-Refresh Poller (Dynamic throttle: 1.5s active, 3.5s idle)
    private final Handler downloadAutoRefreshHandler = new Handler(Looper.getMainLooper());
    private volatile boolean hasActiveDownloads = false;
    private final Runnable downloadRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (activeTab == 1 && !isFinishing() && (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !isDestroyed())) {
                long delay = hasActiveDownloads ? 1500L : 3500L;
                downloadAutoRefreshHandler.postDelayed(this, delay);
            }
        }
    };

    // Services Manager UI References
    private LinearLayout servicesCardsContainer;
    private TextView servicesSummaryBadge;
    private Button masterStackToggleBtn;
    private TextView homeServicesCountBadge;
    private LinearLayout homeServicesRow;
    private boolean isAvailableServicesDrawerOpen = false;

    // Server Kill & Crash History Tracker Container
    private LinearLayout killTrackerContentContainer;

    // Dedicated Full-Screen Setup / Loading Overlay
    private View setupOverlayView;
    private boolean isSetupOverlayManuallyOpened = false;

    // Throttled Log Handler (Section 4 UI Thread Protection)
    private final android.os.Handler logUpdateHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean logUpdatePending = false;
    private boolean showingDiskLog = true;
    private static final long LOG_REFRESH_THROTTLE_MS = 500;

    // Server Health Poller
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final android.os.Handler healthHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable healthPollRunnable = new Runnable() {
        @Override
        public void run() {
            refreshServerHealthUI();
            healthHandler.postDelayed(this, 4000);
        }
    };

    // Network Callback & Receiver
    private ConnectivityManager.NetworkCallback networkCallback;
    private BroadcastReceiver connectivityReceiver;

    // USB-OTG Receiver for Live Hot-Plug Detection
    private BroadcastReceiver usbReceiver;

    private void registerUsbReceiver() {
        if (usbReceiver != null) return;
        usbReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                mainHandler.postDelayed(() -> {
                    refreshServerHealthUI();
                }, 1000);
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_MEDIA_MOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_EJECT);
        filter.addAction(Intent.ACTION_MEDIA_REMOVED);
        filter.addDataScheme("file");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(usbReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(usbReceiver, filter);
            }
        } catch (Throwable t) {
            try {
                registerReceiver(usbReceiver, filter);
            } catch (Throwable ignored) {}
        }

        try {
            IntentFilter usbFilter = new IntentFilter();
            usbFilter.addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED);
            usbFilter.addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(usbReceiver, usbFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(usbReceiver, usbFilter);
            }
        } catch (Throwable ignored) {}
    }

    private void unregisterUsbReceiver() {
        if (usbReceiver != null) {
            try {
                unregisterReceiver(usbReceiver);
            } catch (Throwable ignored) {}
            usbReceiver = null;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        settingsPrefs = getSharedPreferences("fishbowl_settings", MODE_PRIVATE);
        applySavedThemeMode();

        super.onCreate(savedInstanceState);
        controller = JellyfinController.getInstance();
        controller.setContext(getApplicationContext());

        saveCopyLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        saveCopyTo(result.getData().getData());
                    }
                });
        folderPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        useFolder(result.getData().getData());
                    }
                });
        restoreFilePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                        Uri uri = result.getData().getData();
                        confirmAndRestoreFromUri(uri);
                    }
                }
        );

        try {
            android.system.Os.chmod(getApplicationInfo().dataDir, 0700);
        } catch (Throwable ignored) {}

        // Request Android 13+ Notification Permission if needed (non-blocking)
        requestNotificationPermissionIfNeeded();

        // Shared internal storage initialization & permissions (v1.4.8-beta.1)
        requestStoragePermissionIfNeeded();
        new Thread(() -> {
            MediaStorageManager.getInstance(getApplicationContext()).initializeOnLaunch(getApplicationContext());
        }, "FishbowlStorageInit").start();

        // Start watching for Jellyfin password reset token files and notify user
        PasswordResetManager.getInstance(getApplicationContext()).startMonitoring();
        passwordResetListener = info -> runOnUiThread(() -> updatePasswordResetBanner(info));
        PasswordResetManager.registerListener(passwordResetListener);

        setContentView(buildMainPixelShell());
        setupSystemBarsAndInsets();
        com.fishbowl.app.ui.Oled.applySplash(this); // again, in case the choice came from a restore
        getOnBackPressedDispatcher().addCallback(this, backCallback);
        registerUsbReceiver();

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt("activeTab", 0);
            updateBottomNavSelection();
            renderActiveTab();
        }

        // Auto-start server on app launch ONLY if explicitly enabled in preferences or uninitialized
        if (!JellyfinBootstrapper.isInitialized(this)) {
            Log.i(TAG, "Fishbowl runtime uninitialized on app launch. Automatically initiating initial setup & extraction.");
            showSetupOverlay(false);
            ensureBootstrapStartedIfNeeded();
        } else {
            triggerAutoStartOnAppLaunchIfEnabled();
            showWhatsNewAfterUpdate();
        }
    }

    private void triggerAutoStartOnAppLaunchIfEnabled() {
        if (!JellyfinBootstrapper.isInitialized(this)) return;
        SharedPreferences launchPrefs = getFishbowlPrefs();
        boolean startOnAppLaunch = launchPrefs.getBoolean("auto_start_app", launchPrefs.getBoolean("auto_start", false));
        if (startOnAppLaunch) {
            JellyfinController.State state = controller != null ? controller.getState() : JellyfinController.State.UNINITIALIZED;
            if (state != JellyfinController.State.RUNNING && state != JellyfinController.State.STARTING && state != JellyfinController.State.INITIALIZING) {
                Log.i(TAG, "Auto-start on app launch triggered: launching Jellyfin server only (current state=" + state + ")");
                if (controller != null) {
                    controller.start(getApplicationContext());
                }
                triggerServerAction(JellyfinServerService.ACTION_START_JELLYFIN);
                renderCurrentState();
            }
        }
    }

    private SharedPreferences getFishbowlPrefs() {
        return getSharedPreferences("fishbowl", MODE_PRIVATE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            triggerAutoStartOnAppLaunchIfEnabled();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        controller.addListener(this);
        controller.reconcileStateAsync();
        controller.addLogListener(this);
        // Only while on screen: networks report changes every few seconds, and each one queues work
        setupNetworkMonitor();
        UpdateManager.getInstance(this).addListener(updateListener);
        UpdateManager.getInstance(this).checkForUpdates(this, false);
        refreshLanAddress();
        renderCurrentState();
        refreshUpdateUI();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySystemBarStyle();
        vitalsResumed = true;
        updateVitals();
        PasswordResetManager.getInstance(getApplicationContext()).checkOnce();
        if (controller != null) {
            controller.reconcileStateAsync();
        }
        refreshUpdateUI();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_SHOW_UPDATES, false)) {
            getIntent().removeExtra(EXTRA_SHOW_UPDATES);
            settingsUi.setShowUpdates(true);
            selectTab(3);
        }
        healthHandler.removeCallbacks(healthPollRunnable);
        healthHandler.post(healthPollRunnable);
        refreshPermissionsUI();
        refreshRemoteAccess();
        refreshVideoFormats();
        updatePasswordResetBanner(PasswordResetManager.getActiveResetInfo());
        refreshHomeAccountsUI();

        // Background automatic cleanup for orphan media folders (e.g. movies deleted in Jellyfin leaving only .nfo or empty folders)
        bgExecutor.execute(() -> {
            try {
                MediaStorageManager.getInstance(FishbowlActivity.this).cleanupOrphanMediaFolders();
            } catch (Throwable ignored) {}
        });
        if (!JellyfinBootstrapper.isInitialized(this)) {
            showSetupOverlay(false);
            ensureBootstrapStartedIfNeeded();
        } else {
            triggerAutoStartOnAppLaunchIfEnabled();
        }
    }

    @Override
    protected void onStop() {
        vitalsResumed = false;
        updateVitals();
        teardownNetworkMonitor();
        mainHandler.removeCallbacks(accountRetry);
        controller.removeListener(this);
        controller.removeLogListener(this);
        UpdateManager.getInstance(this).removeListener(updateListener);
        logUpdateHandler.removeCallbacksAndMessages(null);
        logUpdatePending = false;
        healthHandler.removeCallbacks(healthPollRunnable);
        downloadAutoRefreshHandler.removeCallbacksAndMessages(null);
        mainHandler.removeCallbacks(startupProgressPoller);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        unregisterUsbReceiver();
        // The listener list is static, so one left in it keeps this whole screen in memory
        PasswordResetManager.unregisterListener(passwordResetListener);
        controller.removeLogListener(this);
        logUpdateHandler.removeCallbacksAndMessages(null);
        downloadAutoRefreshHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdown();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("activeTab", activeTab);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt("activeTab", 0);
            updateBottomNavSelection();
            renderActiveTab();
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applySystemBarStyle();
        // Configuration changes handled without destroying or restarting activity
    }

    /**
     * Back is claimed only while this screen has something to close. Otherwise Android leaves the
     * app itself, which lets it show the predictive back preview.
     */
    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        @Override
        public void handleOnBackPressed() {
            if (!viewMotion.getHeld()) {
                handleBack();
            } else if (setupShowing) {
                // The setup overview leaves first, then goes
                viewMotion.commit(FishbowlActivity.this::handleBack);
            } else {
                int left = activeTab;
                viewMotion.commit(() -> showTab(tabView(left), left));
                animatedTab = 0; // the gesture does the moving
                handleBack();
            }
        }

        @Override
        public void handleOnBackProgressed(@NonNull BackEventCompat event) {
            int edge = event.getSwipeEdge() == BackEventCompat.EDGE_RIGHT ? -1 : 1;
            if (setupShowing) {
                // The tab underneath is already showing
                if (isSetupOverlayManuallyOpened || JellyfinBootstrapper.isInitialized(FishbowlActivity.this)) {
                    viewMotion.peek(setupOverlayView, null, event.getProgress(), edge);
                }
            } else if (activeTab != 0) {
                viewMotion.peek(tabView(activeTab), cachedHomeView, event.getProgress(), edge);
            }
        }

        @Override
        public void handleOnBackCancelled() {
            viewMotion.cancel();
        }
    };

    private final ViewMotion viewMotion = new ViewMotion();

    private View tabView(int tab) {
        if (tab == 2) return cachedActivityView;
        if (tab == 3) return cachedSettingsView;
        if (tab == 4) return cachedLogsView;
        return cachedHomeView;
    }

    private int animatedTab = 0;

    /** Slides to the tab just chosen, the way the pill goes. */
    private void animateTabIn() {
        if (animatedTab == activeTab) return;
        View from = tabView(animatedTab);
        View to = tabView(activeTab);
        int way = activeTab > animatedTab ? 1 : -1;
        animatedTab = activeTab;
        if (from != null && to != null) viewMotion.slide(from, to, way);
    }

    /** Shows the tab's view if it is the chosen one; one still on its way out is left to finish. */
    private void showTab(View view, int tab) {
        if (view == null || (activeTab != tab && viewMotion.moving(view))) return;
        view.setVisibility(activeTab == tab ? View.VISIBLE : View.GONE);
    }

    private boolean setupShowing;

    private void updateBackCallback() {
        // Before Android 12, leaving the first screen would close it instead of keeping it
        backCallback.setEnabled(activeTab != 0 || setupShowing || Build.VERSION.SDK_INT < Build.VERSION_CODES.S);
    }

    private void handleBack() {
        // The setup overview lies over the tabs, so it closes first
        if (setupOverlayView != null && setupOverlayView.getVisibility() == View.VISIBLE) {
            if (isSetupOverlayManuallyOpened || JellyfinBootstrapper.isInitialized(this)) {
                isSetupOverlayManuallyOpened = false;
                setupOverlayView.setVisibility(View.GONE);
                setChromeVisibilityForSetup(false);
                setupUi.setDismissVisible(false);
                renderActiveTab();
                return;
            }
            Toast.makeText(this, "Setup in progress. Please keep Pocketfin open.", Toast.LENGTH_SHORT).show();
            moveTaskToBack(true);
            return;
        }
        if (activeTab != 0) {
            activeTab = 0;
            updateBottomNavSelection();
            renderActiveTab();
            return;
        }
        moveTaskToBack(true);
    }

    // -- System Bar & Inset Management -----------------------------------------

    private void setupSystemBarsAndInsets() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);

        WindowInsetsControllerCompat controllerCompat = new WindowInsetsControllerCompat(window, window.getDecorView());
        controllerCompat.setAppearanceLightStatusBars(false);
        controllerCompat.setAppearanceLightNavigationBars(false);

        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

    }


    // -- Theme Engine (Pure Dark Mode Only) -----------------------------------

    private void applySavedThemeMode() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
    }

    private boolean isDarkTheme() {
        return true;
    }

    // -- Colors & Design Tokens (Google Stitch Minimalist) --------------------

    private int getBgColor() { return Color.parseColor("#000000"); }
    private int getSurfaceColor() { return Color.parseColor("#000000"); }
    private int getSecondaryTextColor() { return Color.parseColor("#A1A1AA"); }
    private int getAccentColor() { return Color.parseColor("#38BDF8"); }
    private int getSuccessColor() { return Color.parseColor("#34D399"); }
    private int getWarningColor() { return Color.parseColor("#FFD51E"); }
    private int getDangerColor() { return Color.parseColor("#FF1744"); }


    // -- Root UI Shell Construction ---------------------------------------------

    private View buildMainPixelShell() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(getBgColor());

        // Content Area
        contentContainer = new FrameLayout(this);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        rootLayout.addView(contentContainer, contentParams);

        // Pre-build and cache tab views to guarantee zero crashes and instant tab switching
        cachedHomeView = buildHomeTab();
        contentContainer.addView(cachedHomeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        cachedActivityView = buildActivityTab();
        cachedActivityView.setVisibility(View.GONE);
        contentContainer.addView(cachedActivityView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        cachedSettingsView = buildSettingsTab();
        cachedSettingsView.setVisibility(View.GONE);
        contentContainer.addView(cachedSettingsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        cachedLogsView = buildLogsTab();
        cachedLogsView.setVisibility(View.GONE);
        contentContainer.addView(cachedLogsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The bar floats over the tabs, which scroll underneath it. It places itself along the bottom
        // or up the side, so its view covers them; touches beside the bar reach the tabs.
        contentContainer.addView(HomeViews.navigationBar(this, homeUi, this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Dedicated Full-Screen Setup / Loading Overlay (placed on top of tabs)
        setupOverlayView = buildSetupOverlay();
        contentContainer.addView(setupOverlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Initial tab render
        renderActiveTab();

        return rootLayout;
    }




    private void updateBottomNavSelection() {
        homeUi.setTab(activeTab);
        applySystemBarStyle();
        updateBackCallback();
    }

    // -- Tab View Router (Cached & Zero-Recreation) ---------------------------

    private void renderActiveTab() {
        updateBottomNavSelection();
        updateVitals();

        setChromeVisibilityForSetup(setupOverlayView != null && setupOverlayView.getVisibility() == View.VISIBLE);

        showTab(cachedHomeView, 0);
        showTab(cachedActivityView, 2);
        showTab(cachedSettingsView, 3);
        showTab(cachedLogsView, 4);
        animateTabIn();

        if (activeTab == 0) {
            refreshLanAddress();
            refreshHomeAccountsUI();
        } else if (activeTab == 2) {
            refreshUnifiedLogsDisplay();
            activityUi.setJump(activityUi.getJump() + 1);
        } else if (activeTab == 3) {
            updateStorageInfoText();
            refreshRuntimeStatusUI();
            refreshPermissionsUI();
            UpdateManager uMgr = UpdateManager.getInstance(this);
            if (uMgr.getCurrentState() == UpdateManager.State.IDLE) {
                uMgr.checkForUpdates(this, false);
            }
            refreshUpdateUI();
            refreshKillTrackerUI();
        } else if (activeTab == 4) {
            refreshUnifiedLogsDisplay();
        }

        if (activeTab == 2 || activeTab == 4 || (setupOverlayView != null && setupOverlayView.getVisibility() == View.VISIBLE)) {
            controller.addLogListener(this);
        } else {
            controller.removeLogListener(this);
            logUpdateHandler.removeCallbacksAndMessages(null);
            logUpdatePending = false;
        }

        renderCurrentState();
    }

    // -- Dedicated Full-Screen Setup & Extraction Screen -----------------------

    private void setChromeVisibilityForSetup(boolean setupActive) {
        homeUi.setNavVisible(!setupActive);
        setupShowing = setupActive;
        updateBackCallback();
    }

    private View buildSetupOverlay() {
        String abiStr = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "arm64-v8a";
        checkSetupPort();

        refreshPermissionsUI();
        View view = SetupViews.setup(this, homeUi, setupUi, settingsUi, this);
        view.setVisibility(JellyfinBootstrapper.isInitialized(this) ? View.GONE : View.VISIBLE);
        return view;
    }

    /** Says on the setup screen whether the server's port is free, or in use and by whom. */
    private void checkSetupPort() {
        String abiStr = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "arm64-v8a";
        String head = "\u2022 Architecture: " + abiStr + " (64-bit)\n\u2022 Core Port 8096: ";
        setupUi.setPreflight(head + "Probing...");
        new Thread(() -> {
            String status;
            try (java.net.ServerSocket ss = new java.net.ServerSocket()) {
                ss.setReuseAddress(true);
                ss.bind(new java.net.InetSocketAddress("127.0.0.1", 8096));
                status = "Available";
            } catch (Throwable t) {
                status = controller != null && controller.isRunning() ? "In use by your server" : "Port Conflict (In Use)";
            }
            final String shown = status;
            runOnUiThread(() -> setupUi.setPreflight(head + shown));
        }).start();
    }

    // -- Setup actions -------------------------------------------------------

    @Override
    public void dismissSetup() {
        isSetupOverlayManuallyOpened = false;
        setupUi.setDismissVisible(false);
        setupOverlayView.setVisibility(View.GONE);
        setChromeVisibilityForSetup(false);
        renderActiveTab();
    }

    @Override
    public void retryFailedSetup() {
        setupUi.setFailed(false);
        triggerServerAction(JellyfinServerService.ACTION_START);
        controller.reinstallRuntime(this);
    }

    @Override
    public void requestSetupStorage() {
        com.fishbowl.app.permissions.AppPermissionManager.requestStorage(this);
    }

    @Override
    public void requestSetupBattery() {
        com.fishbowl.app.permissions.AppPermissionManager.requestBatteryOptimizationExemption(this);
    }

    @Override
    public void requestSetupNotifications() {
        com.fishbowl.app.permissions.AppPermissionManager.requestNotification(this);
    }

    @Override
    public void requestSetupBackground() {
        com.fishbowl.app.permissions.AppPermissionManager.openOemBackgroundSettings(this);
    }





    private void ensureBootstrapStartedIfNeeded() {
        if (controller == null) return;
        boolean initialized = JellyfinBootstrapper.isInitialized(this);
        if (!initialized) {
            JellyfinController.State state = controller.getState();
            String lastErr = JellyfinBootstrapper.getLastError();
            boolean hasFailed = (state == JellyfinController.State.FAILED || state == JellyfinController.State.CRASHED)
                    || (lastErr != null && !lastErr.isEmpty() && state != JellyfinController.State.INITIALIZING && state != JellyfinController.State.STARTING);
            if (!hasFailed && state != JellyfinController.State.INITIALIZING && state != JellyfinController.State.STARTING) {
                Log.i(TAG, "ensureBootstrapStartedIfNeeded: initiating automatic Jellyfin runtime extraction & stack start");
                triggerServerAction(JellyfinServerService.ACTION_START);
                controller.start(getApplicationContext());
            }
        }
    }

    public void showSetupOverlay(boolean allowDismiss) {
        if (setupOverlayView == null) return;
        isSetupOverlayManuallyOpened = allowDismiss;
        setChromeVisibilityForSetup(true);
        setupUi.setDismissVisible(allowDismiss || JellyfinBootstrapper.isInitialized(this));
        setupOverlayView.setVisibility(View.VISIBLE);
        setupOverlayView.bringToFront();
        refreshPermissionsUI();
        checkSetupPort();
        // Lines written while the screen is open show as they come
        controller.addLogListener(this);
        renderSetupOverlayState();
    }

    private void renderSetupOverlayState() {
        if (setupOverlayView == null || controller == null) return;

        JellyfinController.State state = controller.getState();
        boolean initialized = JellyfinBootstrapper.isInitialized(this);
        boolean isInitializing = (state == JellyfinController.State.INITIALIZING);
        boolean isStarting = (state == JellyfinController.State.STARTING);
        boolean isRunning = (state == JellyfinController.State.RUNNING);
        boolean isFailed = (state == JellyfinController.State.FAILED || state == JellyfinController.State.CRASHED);

        // Overlay is visible ONLY when uninitialized, or manually opened from settings
        boolean showOverlay = (!initialized && (isInitializing || !isRunning)) || isSetupOverlayManuallyOpened;

        if (!initialized && !isFailed && !isInitializing && !isStarting && !isRunning) {
            ensureBootstrapStartedIfNeeded();
        }

        if (!showOverlay) {
            setupOverlayView.setVisibility(View.GONE);
            setChromeVisibilityForSetup(false);
            setupUi.setDismissVisible(false);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return;
        }

        setupOverlayView.setVisibility(View.VISIBLE);
        setChromeVisibilityForSetup(true);

        if (isInitializing || isStarting) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        setupOverlayView.bringToFront();

        int pct = controller.getBootstrapProgressPercent();
        String msg = controller.getBootstrapProgressMessage();
        String lastErr = JellyfinBootstrapper.getLastError();

        boolean noError = lastErr == null || lastErr.isEmpty();
        // A server that fails to start later is Home's to report; the runtime is still installed
        boolean installed = initialized && !isInitializing && noError;
        boolean hasFailed = !installed && (isFailed || (!noError && !isInitializing && !isStarting));

        setupUi.setInstalled(installed);
        setupUi.setFailed(hasFailed);
        if (hasFailed) {
            // Setup failed state
            String errSummary = (lastErr != null && !lastErr.isEmpty()) ? lastErr : "Installation failed or incomplete.";
            setupUi.setDetail(errSummary + "\nTap Retry setup or Clean reinstall to unpack fresh files.");
            setupUi.setDetailTone(Tone.BAD);
            setupUi.setDismissVisible(initialized); // a failed reinstall leaves a working runtime
        } else {
            // Active extraction / verification state
            setupUi.setPercent(Math.max(isInitializing ? 5 : 0, pct));
            String detail = (msg != null && !msg.isEmpty()) ? msg : (initialized ? "Runtime components fully verified & ready." : "Configuring runtime files...");
            setupUi.setDetail(detail);
            setupUi.setDetailTone(initialized ? Tone.GOOD : Tone.MUTED);
            setupUi.setDismissVisible(initialized || isSetupOverlayManuallyOpened);

            setupUi.setStep(JellyfinBootstrapper.setupStep(pct, initialized));
        }

        updateSetupLogSummary();
    }

    // -- Tab 0: Home (Dashboard & Server Controls) ------------------------------

    private View buildHomeTab() {
        homeUi.setVersion("v" + com.termux.BuildConfig.VERSION_NAME);
        renderClientStreamingEndpoints(cachedRawLanIp, cachedRawTailscaleIp);
        return HomeViews.home(this, homeUi, this);
    }

    // -- Home actions --------------------------------------------------------

    private boolean debounced() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastButtonActionTimestamp < BUTTON_DEBOUNCE_MS) return true;
        lastButtonActionTimestamp = now;
        return false;
    }

    @Override
    public void selectTab(int tabIndex) {
        if (activeTab != tabIndex) {
            activeTab = tabIndex;
            renderActiveTab();
        } else {
            // Tapping the open tab again goes back to its first page
            homeUi.setConnectOpen(false);
            settingsUi.setPage(null);
        }
    }

    @Override
    public void openServerAdmin() {
        startActivity(new Intent(this, ServerAdminActivity.class));
    }

    @Override
    public void openJellyfin() {
        if (openingJellyfin) return;
        openingJellyfin = true;
        new Thread(() -> {
            // A new server is set up here, so the web wizard is never needed
            boolean setUp = true;
            try {
                setUp = ServerApi.setupDone(new ServerApi(null).get("/System/Info/Public"));
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // The web page shows what is wrong
            }
            Class<?> screen = setUp ? JellyfinWebActivity.class : ServerAdminActivity.class;
            runOnUiThread(() -> {
                openingJellyfin = false;
                // Someone who has left in the meantime is not to have a screen thrown at them
                if (vitalsResumed) startActivity(new Intent(this, screen));
            });
        }).start();
    }

    @Override
    public void startServer() {
        if (debounced()) return;
        errorCardDismissed = false;
        homeUi.setStartLabel("Starting server…");
        homeUi.setStartEnabled(false);
        homeUi.setStopEnabled(false);
        homeUi.setRestartEnabled(false);
        controller.start(getApplicationContext());
        triggerServerAction(JellyfinServerService.ACTION_START_JELLYFIN);
    }

    @Override
    public void restartServer() {
        if (debounced()) return;
        errorCardDismissed = false;
        homeUi.setRestartEnabled(false);
        homeUi.setStopEnabled(false);
        // The controller starts the server again only once the old one has gone, however long that takes
        triggerServerAction(JellyfinServerService.ACTION_RESTART_ALL);
    }

    @Override
    public void stopServer() {
        PocketfinDialog d = new PocketfinDialog(this).title("Do you want to stop the server?");
        d.text("Anything playing from it stops too.");
        d.button("Cancel");
        d.button("Stop", ButtonKind.DANGER, this::stopConfirmed);
        d.show();
    }

    private void stopConfirmed() {
        if (debounced()) return;
        homeUi.setStopEnabled(false);
        homeUi.setRestartEnabled(false);
        controller.stop();
        triggerServerAction(JellyfinServerService.ACTION_STOP_JELLYFIN);
    }

    @Override
    public void resetCrashLoop() {
        if (debounced()) return;
        controller.resetCrashLoop(this);
    }

    @Override
    public void reinstallRuntime() {
        showReinstallConfirmation();
    }

    @Override
    public void openMovieImporter() {
        startActivity(new Intent(this, com.fishbowl.app.importer.MovieImportActivity.class));
    }

    @Override
    public void openMediaStorage() {
        startActivity(new Intent(this, JellyfinStorageActivity.class));
    }

    @Override
    public void copy(String label, String text) {
        copyUrlToClipboard(label, text);
    }

    @Override
    public void dismissError() {
        errorCardDismissed = true;
        homeUi.setError(null);
    }

    @Override
    public void copyDiagnostics() {
        copyDiagnosticsToClipboard();
    }

    @Override
    public void clearCache() {
        showClearCacheConfirmation();
    }

    @Override
    public void openStorageSettings() {
        openStorageSettingsScreen();
    }

    @Override
    public void openPasswordResetPage() {
        String resetUrl = "http://127.0.0.1:8096/web/index.html#!/forgotpasswordpin.html";
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(resetUrl)));
        } catch (Throwable t) {
            copyUrlToClipboard("Reset URL", resetUrl);
        }
    }

    @Override
    public void dismissPasswordReset() {
        PasswordResetManager.clearActiveResetInfo();
        updatePasswordResetBanner(null);
    }

    private void applySystemBarStyle() {
        int night = android.content.res.Resources.getSystem().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        homeUi.setDark(night != android.content.res.Configuration.UI_MODE_NIGHT_NO);
        WindowInsetsControllerCompat bars =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        boolean light = !homeUi.getDark();
        bars.setAppearanceLightStatusBars(light);
        bars.setAppearanceLightNavigationBars(light);
        // Shows around a screen that is sliding or held aside, so it is the screens' own colour
        String dark = com.fishbowl.app.ui.Oled.wanted(this) ? "#000000" : "#101526";
        if (contentContainer != null) contentContainer.setBackgroundColor(Color.parseColor(light ? "#FCF8FF" : dark));
    }



    private void updatePasswordResetBanner(PasswordResetManager.ActiveResetInfo info) {
        if (resetBannerCountdownRunnable != null) {
            resetBannerCountdownHandler.removeCallbacks(resetBannerCountdownRunnable);
            resetBannerCountdownRunnable = null;
        }

        if (info == null || info.isExpired()) {
            homeUi.setPasswordReset(null);
            return;
        }

        String user = info.userName != null && !info.userName.isEmpty() ? info.userName : "Administrator";
        String pin = info.pin != null ? info.pin : "----";
        resetBannerCountdownRunnable = new Runnable() {
            @Override
            public void run() {
                PasswordResetManager.ActiveResetInfo current = PasswordResetManager.getActiveResetInfo();
                if (current == null || current.isExpired() || current.getRemainingSeconds() <= 0) {
                    homeUi.setPasswordReset(null);
                    return;
                }
                long remSec = current.getRemainingSeconds();
                homeUi.setPasswordReset(new PasswordReset(user, pin,
                        String.format(Locale.ROOT, "Expires in %02d:%02d", remSec / 60, remSec % 60)));
                resetBannerCountdownHandler.postDelayed(this, 1000);
            }
        };
        resetBannerCountdownRunnable.run();
    }

    /** The server locks its database while writing, so a read can come back empty: try a few times. */
    private static final int ACCOUNT_RETRIES = 3;
    private int accountRetriesLeft;
    private final Runnable accountRetry = this::updateHomeLinkedAccountStatus;

    private void refreshHomeAccountsUI() {
        mainHandler.removeCallbacks(accountRetry);
        accountRetriesLeft = ACCOUNT_RETRIES;
        updateHomeLinkedAccountStatus();
    }

    private void updateHomeLinkedAccountStatus() {
        bgExecutor.execute(() -> {
            List<com.fishbowl.app.security.FishbowlSecurityManager.JellyfinUserRecord> users =
                    com.fishbowl.app.security.FishbowlSecurityManager.getRegisteredUsers(this);
            runOnUiThread(() -> {
                if (users == null || users.isEmpty()) {
                    homeUi.setAccount(new Endpoint("Account", "No account configured", null));
                    if (accountRetriesLeft > 0 && vitalsResumed) {
                        accountRetriesLeft--;
                        mainHandler.removeCallbacks(accountRetry);
                        mainHandler.postDelayed(accountRetry, 5000);
                    }
                    return;
                }
                StringBuilder shown = new StringBuilder();
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < users.size(); i++) {
                    if (i > 0) {
                        shown.append(", ");
                        names.append(", ");
                    }
                    shown.append(users.get(i).getUsername());
                    names.append(users.get(i).getUsername());
                    if (users.get(i).isAdmin()) shown.append(" (Admin)");
                }
                homeUi.setAccount(new Endpoint("Account", shown.toString(), names.toString()));
            });
        });
    }



    private void refreshTranscodeCardUI() {
        if (transcodeEngineBadge == null) return;
        JellyfinEncodingConfig.EncodingOptions opts = JellyfinEncodingConfig.loadEncodingConfig(this);
        boolean isHw = JellyfinEncodingConfig.HW_ACCEL_MEDIACODEC.equalsIgnoreCase(opts.hardwareAccelerationType);
        transcodeEngineBadge.setText(isHw ? "Android MediaCodec (Hardware SoC)" : "ARM NEON SIMD (Multi-threaded Software)");
        transcodeEngineBadge.setTextColor(isHw ? Color.parseColor("#FFB74D") : getAccentColor());
    }

    private void refreshServerHealthUI() {
        bgExecutor.execute(() -> {
            JellyfinController.ServerHealth health = controller.getServerHealth();
            StorageDriveHelper.DriveInfo extDrive = StorageDriveHelper.getPrimaryExternalDrive(this);
            JellyfinEncodingConfig.EncodingOptions encOpts = JellyfinEncodingConfig.loadEncodingConfig(this);
            long freeMb = controller != null ? controller.getAvailableInternalStorageMb() : 500;

            runOnUiThread(() -> {
                if (healthStatusBadge != null) {
                    if (freeMb < 50) {
                        healthStatusBadge.setText("● STORAGE FULL");
                        healthStatusBadge.setTextColor(getDangerColor());
                        healthStatusBadge.setBackground(createBorderedRoundedDrawable(Color.argb(25, 244, 63, 94), Color.argb(60, 244, 63, 94), dp(1), dp(6)));
                    } else if (health.isHealthy) {
                        healthStatusBadge.setText("● HTTP 200");
                        healthStatusBadge.setTextColor(getSuccessColor());
                        healthStatusBadge.setBackground(createBorderedRoundedDrawable(Color.argb(25, 16, 185, 129), Color.argb(60, 16, 185, 129), dp(1), dp(6)));
                    } else if (controller.getState() == JellyfinController.State.RUNNING) {
                        healthStatusBadge.setText("● Responding");
                        healthStatusBadge.setTextColor(getWarningColor());
                        healthStatusBadge.setBackground(createBorderedRoundedDrawable(Color.argb(25, 245, 158, 11), Color.argb(60, 245, 158, 11), dp(1), dp(6)));
                    } else {
                        healthStatusBadge.setText("● Offline");
                        healthStatusBadge.setTextColor(getDangerColor());
                        healthStatusBadge.setBackground(createBorderedRoundedDrawable(Color.argb(25, 244, 63, 94), Color.argb(60, 244, 63, 94), dp(1), dp(6)));
                    }
                }
                if (healthDetailText != null) {
                    if (freeMb < 50) {
                        healthDetailText.setText("Critical: Device storage exhausted (<50 MB free)");
                        healthDetailText.setTextColor(getDangerColor());
                    } else if (health.isHealthy) {
                        healthDetailText.setText("All server subsystems active & listening on port 8096");
                        healthDetailText.setTextColor(getSuccessColor());
                    } else if (controller.getState() == JellyfinController.State.RUNNING) {
                        healthDetailText.setText("Server process running, polling HTTP endpoint...");
                        healthDetailText.setTextColor(getWarningColor());
                    } else {
                        healthDetailText.setText("Server process is stopped");
                        healthDetailText.setTextColor(getSecondaryTextColor());
                    }
                }
                {
                    long s = health.uptimeSeconds;
                    long h = s / 3600;
                    long m = (s % 3600) / 60;
                    long sec = s % 60;
                    String uptimeStr = (h > 0) ? String.format(Locale.ROOT, "%dh %dm %ds", h, m, sec)
                            : (m > 0) ? String.format(Locale.ROOT, "%dm %ds", m, sec)
                            : String.format(Locale.ROOT, "%ds", sec);
                    homeUi.setUptime(uptimeStr);
                }
                if (healthStorageText != null) {
                    if (health.storageTotalMb > 0) {
                        double freeGb = health.storageFreeMb / 1024.0;
                        double totalGb = health.storageTotalMb / 1024.0;
                        healthStorageText.setText(String.format(Locale.ROOT, "%.1f GB free / %.1f GB", freeGb, totalGb));
                    } else {
                        healthStorageText.setText("N/A");
                    }
                }
                if (healthExternalStorageText != null) {
                    if (extDrive != null && extDrive.totalBytes > 0) {
                        String cap = StorageDriveHelper.formatCapacity(extDrive.freeBytes, extDrive.totalBytes);
                        healthExternalStorageText.setText(extDrive.name + " - " + cap);
                        healthExternalStorageText.setTextColor(getSuccessColor());
                    } else if (extDrive != null) {
                        healthExternalStorageText.setText(extDrive.name + " (Mounted)");
                        healthExternalStorageText.setTextColor(getSuccessColor());
                    } else {
                        healthExternalStorageText.setText("No external drive connected");
                        healthExternalStorageText.setTextColor(getSecondaryTextColor());
                    }
                }
                if (transcodeActiveBadge != null) {
                    if (health.isTranscodingActive) {
                        transcodeActiveBadge.setText("● TRANSCODING ACTIVE (" + health.activeTranscodeCount + " files)");
                        transcodeActiveBadge.setTextColor(getAccentColor());
                        if (transcodeDetailsText != null) {
                            transcodeDetailsText.setText("Active on-the-fly media transcoding to client");
                            transcodeDetailsText.setTextColor(getAccentColor());
                        }
                    } else {
                        transcodeActiveBadge.setText("● IDLE / DIRECT PLAY");
                        transcodeActiveBadge.setTextColor(getSuccessColor());
                    }
                }
                if (transcodeEngineBadge != null) {
                    boolean isHw = JellyfinEncodingConfig.HW_ACCEL_MEDIACODEC.equalsIgnoreCase(encOpts.hardwareAccelerationType);
                    transcodeEngineBadge.setText(isHw ? "Android MediaCodec (Hardware SoC)" : "ARM NEON SIMD (Software)");
                    transcodeEngineBadge.setTextColor(isHw ? Color.parseColor("#FFB74D") : getAccentColor());
                }
            });
        });
    }



    private void renderClientStreamingEndpoints(String rawLan, String rawTailscale) {
        List<Endpoint> endpoints = new java.util.ArrayList<>();
        String defaultIp = NetworkUtils.getDefaultIp() + ":8096";
        endpoints.add(new Endpoint("Default", defaultIp, "http://" + defaultIp));

        NetworkUtils.LanEndpoint activeLan = NetworkUtils.getActiveLanEndpoint();
        String lan = activeLan != null ? activeLan.ip : rawLan;
        String lanLabel = activeLan != null ? activeLan.label : "LAN";
        endpoints.add(lan != null && !lan.isEmpty()
                ? new Endpoint(lanLabel, lan + ":8096", "http://" + lan + ":8096")
                : new Endpoint(lanLabel, "Wi-Fi not connected", null));

        if (rawTailscale != null && !rawTailscale.isEmpty()) {
            endpoints.add(new Endpoint("Tailscale", rawTailscale + ":8096", "http://" + rawTailscale + ":8096"));
        }
        homeUi.setEndpoints(endpoints);
    }








    private void copyUrlToClipboard(String label, String url) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, url));
            Toast.makeText(this, "Copied " + label + " to clipboard", Toast.LENGTH_SHORT).show();
        }
    }



    private void triggerServerAction(String action) {
        if (JellyfinServerService.ACTION_STOP_JELLYFIN.equals(action)
                || JellyfinServerService.ACTION_STOP_ALL.equals(action)) {
            startupCompletedTimeMs = 0;
            mainHandler.removeCallbacks(startupProgressPoller);
        }
        Intent svc = new Intent(this, JellyfinServerService.class);
        svc.setAction(action);
        if (JellyfinServerService.ACTION_START.equals(action)
                || JellyfinServerService.ACTION_START_JELLYFIN.equals(action)
                || JellyfinServerService.ACTION_START_ALL.equals(action)
                || JellyfinServerService.ACTION_RESTART_ALL.equals(action)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
        } else {
            startService(svc);
        }
    }

    // -- Tab 0 Components: Home Services -------------------------------------

    private static class HomeServiceTileSpec {
        final String id;
        final String name;
        final int iconRes;
        final int brandColor;
        HomeServiceTileSpec(String id, String name, int iconRes, int brandColor) {
            this.id = id;
            this.name = name;
            this.iconRes = iconRes;
            this.brandColor = brandColor;
        }
    }

    // -- Home Downloads Summary Card -------------------------------------------

    // -- Tab 2: System Logs & Console View -------------------------------------

    private View buildActivityTab() {
        refreshUnifiedLogsDisplay();
        return ActivityViews.activity(this, homeUi, activityUi, this);
    }

    // -- Activity actions ----------------------------------------------------

    @Override
    public void setLogFilter(LogFilter filter) {
        activityUi.setFilter(filter);
        refreshUnifiedLogsDisplay();
    }

    @Override
    public void toggleAutoScroll() {
        activityUi.setAutoScroll(!activityUi.getAutoScroll());
        refreshUnifiedLogsDisplay();
        activityUi.setJump(activityUi.getJump() + 1);
    }

    @Override
    public void copyLogs() {
        StringBuilder content = new StringBuilder();
        for (LogLine line : activityUi.getShown()) {
            content.append("[JELLYFIN] ").append(line.getText()).append('\n');
        }
        if (content.length() == 0) content.append(activityUi.getEmptyText());
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null && content.length() > 0) {
            cm.setPrimaryClip(ClipData.newPlainText("Pocketfin Console Logs", content.toString()));
            Toast.makeText(this, "Logs copied", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void clearLogs() {
        if (controller != null) controller.clearDisplayedLogs();
        refreshUnifiedLogsDisplay();
        Toast.makeText(this, "Logs cleared", Toast.LENGTH_SHORT).show();
    }


    // -- Unified Download Center Card -----------------------------------------


    // -- Unified Console & Logs Engine ---------------------------------------



    

    public static class DiagnosticItem {
        public final String name;
        public final String category;
        public final String detail;
        public final String statusText;
        public final int statusColor;

        public DiagnosticItem(String name, String category, String detail, String statusText, int statusColor) {
            this.name = name;
            this.category = category;
            this.detail = detail;
            this.statusText = statusText;
            this.statusColor = statusColor;
        }
    }

    public List<DiagnosticItem> performSystemDiagnostics() {
        List<DiagnosticItem> results = new ArrayList<>();

        // 1. Device Architecture & ABI Check
        String primaryAbi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown";
        boolean is64Bit = primaryAbi.contains("arm64") || primaryAbi.contains("aarch64");
        results.add(new DiagnosticItem(
                "Processor Architecture",
                "SYSTEM COMPATIBILITY",
                "Device ABI: " + primaryAbi + (is64Bit ? " (64-bit Bionic)" : " (32-bit legacy)"),
                is64Bit ? "COMPATIBLE" : "INCOMPATIBLE",
                is64Bit ? Color.parseColor("#34D399") : Color.parseColor("#EF4444")
        ));

        // 2. Hardware RAM & Memory Health (Optimized via Kotlin Diagnostics)
        try {
            com.fishbowl.app.diagnostics.DiagnosticsOptimizer.RamHealthInfo ram =
                    com.fishbowl.app.diagnostics.DiagnosticsOptimizer.getRamHealth(this);
            results.add(new DiagnosticItem(
                    "System RAM & Memory Health",
                    "HARDWARE & MEMORY",
                    MediaStorageManager.formatBytes(ram.getUsedBytes()) + " used of " + MediaStorageManager.formatBytes(ram.getTotalBytes()) + (ram.isLowMemory() ? " (Low Memory Alert)" : " (Normal Headroom)"),
                    ram.isLowMemory() ? "LOW MEMORY" : "HEALTHY",
                    ram.isLowMemory() ? Color.parseColor("#EF4444") : Color.parseColor("#34D399")
            ));
        } catch (Throwable ignored) {}

        // 3. Storage Free Space Check
        try {
            File dataDir = getFilesDir();
            android.os.StatFs stat = new android.os.StatFs(dataDir.getAbsolutePath());
            long availBytes = stat.getAvailableBytes();
            long totalBytes = stat.getTotalBytes();
            boolean hasEnough = availBytes >= (500L * 1024L * 1024L); // 500MB
            boolean isOptimal = availBytes >= (2L * 1024L * 1024L * 1024L); // 2GB
            String statText = isOptimal ? "EXCELLENT" : (hasEnough ? "ADEQUATE" : "LOW SPACE");
            int statColor = isOptimal ? Color.parseColor("#34D399") : (hasEnough ? Color.parseColor("#F59E0B") : Color.parseColor("#EF4444"));
            results.add(new DiagnosticItem(
                    "Internal Storage Headroom",
                    "STORAGE",
                    MediaStorageManager.formatBytes(availBytes) + " free of " + MediaStorageManager.formatBytes(totalBytes),
                    statText,
                    statColor
            ));

            // App Cache & Logs Footprint
            com.fishbowl.app.diagnostics.DiagnosticsOptimizer.StorageFootprintInfo fp =
                    com.fishbowl.app.diagnostics.DiagnosticsOptimizer.getStorageFootprint(this);
            results.add(new DiagnosticItem(
                    "App Cache & Stale Logs",
                    "STORAGE",
                    "Cache & Logs: " + MediaStorageManager.formatBytes(fp.getAppCacheBytes()) + " | App Data: " + MediaStorageManager.formatBytes(fp.getAppDataBytes()),
                    "BOUNDED",
                    Color.parseColor("#34D399")
            ));

            // 3b. Jellyfin Database & Journal Health Check
            File jfDbFile = new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR, ".local/share/jellyfin/data/jellyfin.db");
            if (jfDbFile.exists()) {
                boolean isDbOk = BackupRestoreManager.isDatabaseHealthy(jfDbFile);
                File walFile = new File(jfDbFile.getParentFile(), "jellyfin.db-wal");
                String detail = MediaStorageManager.formatBytes(jfDbFile.length()) + (walFile.exists() ? " (WAL journal: " + MediaStorageManager.formatBytes(walFile.length()) + ")" : "");
                results.add(new DiagnosticItem(
                        "Jellyfin SQLite Database",
                        "STORAGE",
                        detail,
                        isDbOk ? "HEALTHY" : "CORRUPT / TORN WAL",
                        isDbOk ? Color.parseColor("#34D399") : Color.parseColor("#EF4444")
                ));
            }
        } catch (Throwable t) {
            results.add(new DiagnosticItem("Storage Check", "STORAGE", "Error: " + t.getMessage(), "UNKNOWN", Color.parseColor("#71717A")));
        }

        // 4. Service Port Occupancy & Zombie Process Conflict Checks (via Kotlin Security Manager)
        List<com.fishbowl.app.security.FishbowlSecurityManager.ZombiePortStatus> portAudits =
                com.fishbowl.app.security.FishbowlSecurityManager.auditPorts(this);

        for (com.fishbowl.app.security.FishbowlSecurityManager.ZombiePortStatus audit : portAudits) {
            String portStatus;
            int portColor;
            String portDetail;

            if (audit.isManagedOnline()) {
                portStatus = "ONLINE";
                portColor = Color.parseColor("#34D399"); // Green
                portDetail = "Port " + audit.getPort() + " (Active daemon)";
            } else if (audit.isZombieConflict()) {
                portStatus = "IN USE";
                portColor = Color.parseColor("#FBBF24");
                portDetail = "Port " + audit.getPort() + " is held by another app. Stop its server first.";
            } else {
                portStatus = "AVAILABLE";
                portColor = Color.parseColor("#71717A"); // Muted
                portDetail = "Port " + audit.getPort() + " (Unoccupied)";
            }

            results.add(new DiagnosticItem(
                    audit.getServiceName(),
                    "NETWORK PORTS & DAEMON AUDIT",
                    portDetail,
                    portStatus,
                    portColor
            ));
        }

        return results;
    }

    private PocketfinDialog showLoadingDialog(String title, String message) {
        PocketfinDialog d = new PocketfinDialog(this).title(title).cancelable(false);
        d.loading();
        d.text(message);
        return d.show();
    }

    private static Tone diagnosticTone(int color) {
        if (color == Color.parseColor("#34D399")) return Tone.GOOD;
        if (color == Color.parseColor("#EF4444")) return Tone.BAD;
        if (color == Color.parseColor("#F59E0B") || color == Color.parseColor("#FBBF24")) return Tone.WARNING;
        return Tone.MUTED;
    }

    public void showDiagnosticsModal() {
        PocketfinDialog dialog = new PocketfinDialog(this, true)
                .title("Diagnostics")
                .subtitle("Processor, leftover server processes and free space");
        final int[] report = new int[1];
        Runnable runAudit = () -> {
            dialog.cutTo(report[0]);
            dialog.text("Running hardware, memory and port checks...");
            new Thread(() -> {
                List<DiagnosticItem> items = performSystemDiagnostics();
                runOnUiThread(() -> {
                    dialog.cutTo(report[0]);
                    String lastCategory = "";
                    for (DiagnosticItem item : items) {
                        if (!item.category.equals(lastCategory)) {
                            lastCategory = item.category;
                            dialog.heading(lastCategory);
                        }
                        dialog.row(item.name, item.detail, item.statusText, diagnosticTone(item.statusColor));
                    }
                });
            }).start();
        };
        dialog.action("Purge cache and logs", () -> {
            long freed = com.fishbowl.app.diagnostics.DiagnosticsOptimizer.purgeTemporaryCache(this);
            Toast.makeText(this, "Purged temporary cache: " + MediaStorageManager.formatBytes(freed) + " reclaimed.", Toast.LENGTH_SHORT).show();
            runAudit.run();
        });
        dialog.action("End leftover server processes", ButtonKind.DANGER, () -> {
            com.fishbowl.app.ServerPrograms.killLeftoverServer();
            Toast.makeText(this, "Ended any leftover Pocketfin server process.", Toast.LENGTH_SHORT).show();
            runAudit.run();
        });
        dialog.action("Scan again", ButtonKind.PLAIN, runAudit);
        report[0] = dialog.mark();
        dialog.button("Close").show();
        runAudit.run();
    }


    private void renderTimelineEvents() {
        refreshUnifiedLogsDisplay();
    }

    // -- Tab 1: Services Manager View ------------------------------------------


    private void exportReportAsTxtFile(String reportText, String serviceName) {
        try {
            File reportsDir = new File(getCacheDir(), "reports");
            if (!reportsDir.exists()) reportsDir.mkdirs();
            String cleanName = (serviceName != null ? serviceName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_") : "system");
            String fileName = "fishbowl_report_" + cleanName + "_" + System.currentTimeMillis() + ".txt";
            File reportFile = new File(reportsDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(reportFile)) {
                fos.write(reportText.getBytes(StandardCharsets.UTF_8));
            }

            Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    reportFile
            );

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Pocketfin Diagnostic Report - " + (serviceName != null ? serviceName : "System"));
            shareIntent.putExtra(Intent.EXTRA_TEXT, "Pocketfin diagnostic report attached.");
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Save or Share Diagnostic Report"));
        } catch (Throwable t) {
            Log.e(TAG, "Failed to export report as txt: " + t.getMessage(), t);
            Toast.makeText(this, "Failed to create .txt file: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public String generateDiagnosticReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("======================================================================\n");
        sb.append("POCKETFIN - DIAGNOSTIC SYSTEM & ERROR REPORT\n");
        sb.append("Generated: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new java.util.Date())).append("\n");
        sb.append("======================================================================\n\n");

        // [1] Device & OS Info
        sb.append("[1] DEVICE & SYSTEM INFORMATION\n");
        sb.append("• Manufacturer: ").append(Build.MANUFACTURER).append("\n");
        sb.append("• Model: ").append(Build.MODEL).append(" (").append(Build.DEVICE).append(")\n");
        sb.append("• Board: ").append(Build.BOARD).append("\n");
        sb.append("• Android OS: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("• CPU ABIs: ").append(java.util.Arrays.toString(Build.SUPPORTED_ABIS)).append("\n");
        sb.append("• Build Fingerprint: ").append(Build.DISPLAY).append("\n\n");

        // [2] Memory & Storage Diagnostics
        sb.append("[2] MEMORY & STORAGE DIAGNOSTICS\n");
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                double totalRamGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
                double availRamGb = mi.availMem / (1024.0 * 1024.0 * 1024.0);
                sb.append(String.format(Locale.US, "• System RAM: %.2f GB total | %.2f GB available (Low Memory Flag: %s)\n", totalRamGb, availRamGb, mi.lowMemory ? "YES" : "NO"));
            }
        } catch (Throwable ignored) {}

        try {
            File filesDir = getFilesDir();
            StatFs stat = new StatFs(filesDir.getAbsolutePath());
            long freeBytes = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) ? stat.getAvailableBytes() : (long) stat.getAvailableBlocks() * stat.getBlockSize();
            long totalBytes = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) ? stat.getTotalBytes() : (long) stat.getBlockCount() * stat.getBlockSize();
            double freeGb = freeBytes / (1024.0 * 1024.0 * 1024.0);
            double totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
            sb.append(String.format(Locale.US, "• Internal Storage: %.2f GB free / %.2f GB total\n", freeGb, totalGb));
        } catch (Throwable ignored) {}

        try {
            StorageDriveHelper.DriveInfo extDrive = StorageDriveHelper.getPrimaryExternalDrive(this);
            if (extDrive != null && extDrive.totalBytes > 0) {
                sb.append("• External Storage: ").append(extDrive.name).append(" - ").append(StorageDriveHelper.formatCapacity(extDrive.freeBytes, extDrive.totalBytes)).append(" (Mounted)\n");
            } else if (extDrive != null) {
                sb.append("• External Storage: ").append(extDrive.name).append(" (Mounted)\n");
            } else {
                sb.append("• External Storage: None connected\n");
            }
        } catch (Throwable ignored) {}
        sb.append("\n");

        // [3] Complete Services Status Matrix
        sb.append("[3] SERVER STATUS\n");
        JellyfinController jf = JellyfinController.getInstance();
        if (jf != null) {
            JellyfinController.ServerHealth jfHealth = jf.getServerHealth();
            long sec = jfHealth != null ? jfHealth.uptimeSeconds : 0;
            long h = sec / 3600;
            long m = (sec % 3600) / 60;
            long s = sec % 60;
            String jfUptime = (h > 0) ? String.format(Locale.US, "%dh %02dm", h, m) : String.format(Locale.US, "%dm %02ds", m, s);
            sb.append("• Jellyfin:       [").append(jf.getState()).append("]  Port: 8096 | Uptime: ")
                    .append(jfUptime)
                    .append(jf.getLastError() != null ? " | Error: " + jf.getLastError() : "")
                    .append("\n");
        }
        sb.append("\n");

        // [4] Service Error & Operational Audit
        sb.append("[4] SERVER ERRORS\n");
        if (jf != null && jf.getLastError() != null && !jf.getLastError().isEmpty()) {
            sb.append("--- Jellyfin Error ---\n").append(jf.getLastError()).append("\n\n");
        } else {
            sb.append("[OK] No recorded server error.\n");
        }
        sb.append("======================================================================\n");
        return sb.toString();
    }

    public static class CompatibilityReport {
        public final boolean isCompatible;
        public final List<String> details;
        public final String failureReason;

        public CompatibilityReport(boolean isCompatible, List<String> details, String failureReason) {
            this.isCompatible = isCompatible;
            this.details = details;
            this.failureReason = failureReason;
        }
    }





    public interface DownloadProgressCallback {
        void onProgress(long currentBytes, long totalBytes, double speedKbps);
        default boolean isCancelled() { return false; }
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static String formatSpeed(double kbps) {
        if (kbps <= 0) return "0 KB/s";
        if (kbps < 1024) return String.format(Locale.US, "%.0f KB/s", kbps);
        return String.format(Locale.US, "%.1f MB/s", kbps / 1024.0);
    }

    private static final String[] TERMUX_MIRRORS = new String[] {
        "https://packages-cf.termux.dev/apt/termux-main/",
        "https://packages.termux.dev/apt/termux-main/",
        "https://grimler.se/termux/termux-main/"
    };

    private static final Map<String, String> TERMUX_POOL_MAP = new HashMap<>();
    static {
        TERMUX_POOL_MAP.put("transmission", "pool/main/t/transmission/transmission_4.1.4_aarch64.deb");
        TERMUX_POOL_MAP.put("libpsl", "pool/main/libp/libpsl/libpsl_0.23.3_aarch64.deb");
        TERMUX_POOL_MAP.put("libidn2", "pool/main/libi/libidn2/libidn2_2.3.8-1_aarch64.deb");
        TERMUX_POOL_MAP.put("miniupnpc", "pool/main/m/miniupnpc/miniupnpc_2.3.5_aarch64.deb");
        TERMUX_POOL_MAP.put("natpmpc", "pool/main/n/natpmpc/natpmpc_20230423-2_aarch64.deb");
        TERMUX_POOL_MAP.put("libc++", "pool/main/libc/libc++/libc++_30_aarch64.deb");
        TERMUX_POOL_MAP.put("7zip", "pool/main/7/7zip/7zip_26.06_aarch64.deb");
        TERMUX_POOL_MAP.put("nodejs-lts", "pool/main/n/nodejs-lts/nodejs-lts_24.22.3_aarch64.deb");
        TERMUX_POOL_MAP.put("zlib", "pool/main/z/zlib/zlib_1.4_aarch64.deb");
        TERMUX_POOL_MAP.put("openssl", "pool/main/o/openssl/openssl_1:3.6.5_aarch64.deb");
        TERMUX_POOL_MAP.put("libicu", "pool/main/libi/libicu/libicu_79.1_aarch64.deb");
        TERMUX_POOL_MAP.put("libcrypt", "pool/main/libc/libcrypt/libcrypt_0.2-6_aarch64.deb");
        TERMUX_POOL_MAP.put("libandroid-posix-semaphore", "pool/main/liba/libandroid-posix-semaphore/libandroid-posix-semaphore_0.1-4_aarch64.deb");
        TERMUX_POOL_MAP.put("ncurses-ui-libs", "pool/main/n/ncurses-ui-libs/ncurses-ui-libs_6.6.20260307+really6.5.20250830_aarch64.deb");
        TERMUX_POOL_MAP.put("zstd", "pool/main/z/zstd/zstd_1.6.0_aarch64.deb");
        TERMUX_POOL_MAP.put("c-ares", "pool/main/c/c-ares/c-ares_1.34.9_aarch64.deb");
        TERMUX_POOL_MAP.put("python", "pool/main/p/python/python_3.14.10_aarch64.deb");
        TERMUX_POOL_MAP.put("libbz2", "pool/main/libb/libbz2/libbz2_1.0.8-8_aarch64.deb");
        TERMUX_POOL_MAP.put("libexpat", "pool/main/libe/libexpat/libexpat_2.11.0_aarch64.deb");
        TERMUX_POOL_MAP.put("libevent", "pool/main/libe/libevent/libevent_2.1.13_aarch64.deb");
        TERMUX_POOL_MAP.put("libffi", "pool/main/libf/libffi/libffi_3.8.2_aarch64.deb");
        TERMUX_POOL_MAP.put("liblzma", "pool/main/libl/liblzma/liblzma_5.8.4_aarch64.deb");
        TERMUX_POOL_MAP.put("libsqlite", "pool/main/libs/libsqlite/libsqlite_3.54.1-1_aarch64.deb");
        TERMUX_POOL_MAP.put("libandroid-support", "pool/main/liba/libandroid-support/libandroid-support_29-1_aarch64.deb");
        TERMUX_POOL_MAP.put("ncurses", "pool/main/n/ncurses/ncurses_6.6.20260307+really6.5.20250830_aarch64.deb");
        TERMUX_POOL_MAP.put("readline", "pool/main/r/readline/readline_8.3.6_aarch64.deb");
    }

    private static final Map<String, String> sDynamicDebRelPathCache = new HashMap<>();

    private void deleteRecursive(File fileOrDir) {
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursive(child);
            }
        }
        fileOrDir.delete();
    }

    private void copyFile(File src, File dst) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(src);
             java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        } catch (Throwable ignored) {}
    }

    private static String readTextFile(File file) {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file);
             java.io.InputStreamReader isr = new java.io.InputStreamReader(fis, java.nio.charset.StandardCharsets.UTF_8);
             java.io.BufferedReader br = new java.io.BufferedReader(isr)) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeTextFile(File file, String content) {
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(file)) {
            fos.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) {}
    }

    private void exportSanitizedDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Pocketfin System Diagnostics ===\n");
        sb.append("App Version: ").append(com.termux.BuildConfig.VERSION_NAME)
                .append(" (").append(com.termux.BuildConfig.VERSION_CODE).append(")\n");
        sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Architecture: ").append(Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown").append("\n");
        sb.append("Jellyfin State: ").append(controller != null ? controller.getState().name() : "N/A").append("\n");
        if (controller != null) {
            JellyfinController.ServerHealth h = controller.getServerHealth();
            sb.append("Server Healthy: ").append(h.isHealthy).append("\n");
            sb.append("Uptime: ").append(h.uptimeSeconds).append("s\n");
            sb.append("Storage Free: ").append(h.storageFreeMb).append(" MB\n");
        }


        sb.append("\n--- Recent Jellyfin Logs (Sanitized) ---\n");
        String logs = controller != null ? controller.getLogs() : "";
        if (logs.length() > 3000) {
            logs = logs.substring(logs.length() - 3000);
        }
        sb.append(sanitizeText(logs));

        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("fishbowl_diagnostics", sb.toString()));
            Toast.makeText(this, "Sanitized diagnostics copied to clipboard", Toast.LENGTH_LONG).show();
        }
    }

    private String sanitizeText(String text) {
        if (text == null) return "";
        return text.replaceAll("(?i)(api[_-]?key|token|auth|password|secret)[=:][^\\s&]+", "$1=***REDACTED***");
    }

    // -- Tab 3: Logs View -------------------------------------------------------

    // -- Legacy Logs Tab Stub ----------------------------------------------------

    private void appendLogLine(List<LogLine> out, String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        LogLevel level = LogLevel.INFO;
        if (lower.contains("[err]") || lower.contains("[error]") || lower.contains("error:")
                || lower.contains("fail") || lower.contains("exception") || lower.contains("[ftl]")
                || lower.contains("fatal")) {
            level = LogLevel.ERROR;
        } else if (lower.contains("[wrn]") || lower.contains("[warn]") || lower.contains("warning:")) {
            level = LogLevel.WARNING;
        } else if (lower.contains("[dbg]") || lower.contains("[debug]")) {
            level = LogLevel.DEBUG;
        }

        // Clean up redundant Microsoft/Emby namespaces in line
        String cleanLine = line.replace("Microsoft.Hosting.Lifetime: ", "")
                .replace("Jellyfin.Server.Implementations.ApplicationHost: ", "App: ")
                .replace("Emby.Server.Implementations.HttpServer.HttpListenerHost: ", "Http: ")
                .replace("Emby.Server.Implementations.IO.LibraryMonitor: ", "Library: ")
                .replace("Emby.Server.Implementations.ScheduledTasks.TaskManager: ", "Task: ");

        out.add(new LogLine(level, cleanLine));
    }


    private void refreshUnifiedLogsDisplay() {
        List<LogLine> out = new java.util.ArrayList<>();

        if (!JellyfinBootstrapper.isInitialized(this)) {
            activityUi.setLines(out);
            activityUi.setEmptyText("Jellyfin server runtime is not installed");
            activityUi.setStatus("Not installed");
            return;
        }
        if (controller != null) {
            String raw = showingDiskLog ? controller.getDiskLogs() : controller.getLogs();
            if (showingDiskLog && (raw == null || raw.isEmpty())) raw = controller.getLogs();
            if (raw != null && !raw.isEmpty()) {
                String[] lines = raw.split("\n");
                for (int i = Math.max(0, lines.length - 250); i < lines.length; i++) {
                    appendLogLine(out, lines[i]);
                }
            }
            if (out.isEmpty() && controller.getPreservedErrorCount() > 0) {
                String errs = controller.getPreservedErrorLogs();
                if (errs != null && !errs.isEmpty()) {
                    for (String l : errs.split("\n")) {
                        appendLogLine(out, l);
                    }
                }
            }
        }

        out = com.fishbowl.app.ui.LogTools.group(out);
        int errors = 0;
        int warnings = 0;
        for (LogLine line : out) {
            if (line.getContinuation()) continue;
            if (line.getLevel() == LogLevel.ERROR) errors++;
            else if (line.getLevel() == LogLevel.WARNING) warnings++;
        }
        activityUi.setErrors(errors);
        activityUi.setWarnings(warnings);
        LogFilter chosen = activityUi.getFilter();
        String filter = chosen.getLabel();
        activityUi.setLines(out);
        activityUi.setEmptyText("No Jellyfin logs recorded for the filter: " + filter);
        activityUi.setStatus("");
    }


    private View buildLogsTab() {
        return new View(this);
    }

    private void refreshLogsDisplay() {
        refreshUnifiedLogsDisplay();
    }

    @Override
    public void onLogAppended() {
        scheduleThrottledLogUpdate();
    }

    private void scheduleThrottledLogUpdate() {
        if (logUpdatePending) return;
        logUpdatePending = true;
        logUpdateHandler.postDelayed(() -> {
            logUpdatePending = false;
            if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) return;
            if (setupOverlayView != null && setupOverlayView.getVisibility() == View.VISIBLE) {
                updateSetupLogSummary();
            }
            if (activeTab == 2 || activeTab == 4) refreshUnifiedLogsDisplay();
        }, 150);
    }

    private void updateSetupLogSummary() {
        if (controller == null) return;
        String logs = controller.getLogs();
        if (logs != null && !logs.isEmpty()) {
            String[] lines = logs.split("\n");
            int start = Math.max(0, lines.length - 4);
            StringBuilder lastFew = new StringBuilder();
            for (int i = start; i < lines.length; i++) {
                if (lines[i].trim().isEmpty()) continue;
                if (lastFew.length() > 0) lastFew.append("\n");
                lastFew.append(lines[i].trim());
            }
            setupUi.setLog(lastFew.toString());
        }
    }


    // -- Tab 3: Settings View (Integrated Settings & Media Storage) ------------

    // -- Tab 3: Settings View (Professional Grouped Architecture & Storage Bar) ------------

    private View buildSettingsTab() {
        SharedPreferences prefs = getFishbowlPrefs();
        settingsUi.setAutoStart(prefs.getBoolean("auto_start_app", prefs.getBoolean("auto_start", false)));
        settingsUi.setStartOnBoot(BootReceiver.isOn(this));
        settingsUi.setVideoChip(VideoChip.isSwitchedOn());
        settingsUi.setWebTheme(WebTheme.isOn(this));
        refreshMemoryProfile();
        com.fishbowl.app.importer.DownloadDetectionManager dm =
                com.fishbowl.app.importer.DownloadDetectionManager.getInstance(this);
        settingsUi.setDetectDownloads(dm.isDetectionEnabled());
        settingsUi.setKeepScreenOn(dm.isKeepScreenOnEnabled());
        settingsUi.setAppVersion(com.termux.BuildConfig.VERSION_NAME);
        settingsUi.setPackageName(getPackageName());
        settingsUi.setBackupFolder(BackupRestoreManager.folderName(this));

        showServerVersions();

        updateChannelSelectionUI();
        refreshUpdateUI();
        updateBackupStatusUI();
        refreshRuntimeStatusUI();
        refreshPermissionsUI();
        refreshSecurityUsersUI();
        refreshStorageBar();
        return SettingsViews.settings(this, homeUi, settingsUi, this);
    }

    // -- Settings actions ----------------------------------------------------

    @Override
    public void setWebTheme(boolean on) {
        WebTheme.setOn(this, on);
        settingsUi.setWebTheme(on);
    }

    @Override
    public void setOled(boolean on) {
        com.fishbowl.app.ui.Oled.choose(this, on);
        com.fishbowl.app.ui.Oled.applySplash(this);
        applySystemBarStyle();
        com.fishbowl.app.widget.FishbowlWidgetProvider.updateAllWidgetsLater(this);
    }

    @Override
    public void setAutoStart(boolean on) {
        settingsUi.setAutoStart(on);
        getFishbowlPrefs().edit().putBoolean("auto_start_app", on).putBoolean("auto_start", on).apply();
        if (on) triggerAutoStartOnAppLaunchIfEnabled();
    }

    @Override
    public void setStartOnBoot(boolean on) {
        BootReceiver.setOn(this, on);
        settingsUi.setStartOnBoot(on);
    }

    @Override
    public void addQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            FishbowlQuickSettingsTileService.requestAddTile(this,
                () -> Toast.makeText(this, "Pocketfin Quick Settings tile added!", Toast.LENGTH_SHORT).show(),
                () -> Toast.makeText(this, "Quick Settings tile request cancelled or already present.", Toast.LENGTH_SHORT).show()
            );
        } else {
            Toast.makeText(this, "To add the Pocketfin tile: swipe down twice from the top of your screen, tap Edit (pencil icon), and drag the Pocketfin tile into active tiles.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void showDatabaseBreakdown() {
        showStoragePage();
    }

    @Override
    public void showCacheBreakdown() {
        showStoragePage();
    }

    @Override
    public void syncStorage() {
        settingsUi.setSyncing(true);
        new Thread(() -> {
            boolean ok = MediaStorageManager.flushAndSyncStorage();
            runOnUiThread(() -> {
                settingsUi.setSyncing(false);
                Toast.makeText(this, ok ? "Storage buffers synced safely! Safe to unmount when idle." : "Storage sync completed.", Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    // -- Plugin starter pack -----------------------------------------------------

    @Override
    public void choosePlugins() {
        PocketfinDialog d = new PocketfinDialog(this).title("Plugin starter pack")
                .subtitle("Jellyfin downloads what you tick, over the internet. Restart the server afterwards.");
        boolean[] ticked = new boolean[PluginStarter.PACK.length];
        for (int i = 0; i < PluginStarter.PACK.length; i++) {
            final int index = i;
            d.toggle(PluginStarter.PACK[i].name, PluginStarter.PACK[i].detail, false, on -> ticked[index] = on);
        }
        com.fishbowl.app.ui.TextBlock result = d.text("");
        result.setVisible(false);
        d.action("Install what is ticked", com.fishbowl.app.ui.ButtonKind.PRIMARY, () -> {
            boolean[] chosen = ticked.clone();
            result.setVisible(true);
            result.setText("Asking Jellyfin...");
            new Thread(() -> {
                boolean signedIn = JellyfinTasks.signInUser(
                        JellyfinAccountManager.getRegisteredUsers(this)) != null;
                String report = signedIn ? PluginStarter.install(getApplicationContext(), chosen) : null;
                runOnUiThread(() -> {
                    if (report != null) {
                        result.setText(report);
                        return;
                    }
                    d.dismiss();
                    addAdminPassword();
                });
            }, "PluginStarterThread").start();
        });
        d.button("Close");
        d.show();
    }

    @Override
    public void sectionOpened(SettingsSection section) {
        if (section == SettingsSection.REMOTE) refreshRemoteAccess();
        else if (section == SettingsSection.PERMISSIONS) refreshPermissionsUI();
        else if (section == SettingsSection.SECURITY) refreshSecurityUsersUI();
        else if (section == SettingsSection.BACKUP) {
            updateBackupStatusUI();
            refreshMissingFolders();
        }
        else if (section == SettingsSection.UPDATES) refreshChangelog();
    }

    private File releaseNotesCache() {
        return new File(getFilesDir(), "release-notes.json");
    }

    /** Shows the saved notes at once, then the latest from GitHub. */
    private void refreshChangelog() {
        File cache = releaseNotesCache();
        new Thread(() -> {
            showChangelog(ReleaseNotes.saved(cache));
            showChangelog(ReleaseNotes.refresh(cache));
        }, "ReleaseNotesThread").start();
    }

    private void showChangelog(List<ReleaseNotes.Entry> entries) {
        int installed = UpdateManager.getInstance(this).getCurrentVersionCode(this);
        com.fishbowl.app.ui.ChangelogEntry current = null;
        List<com.fishbowl.app.ui.ChangelogEntry> earlier = new java.util.ArrayList<>();
        for (ReleaseNotes.Entry e : entries) {
            com.fishbowl.app.ui.ChangelogEntry shown =
                    new com.fishbowl.app.ui.ChangelogEntry(e.version, e.date, e.code, e.lines);
            if (e.code == installed) current = shown;
            else if (e.code < installed) earlier.add(shown);
        }
        final com.fishbowl.app.ui.ChangelogEntry now = current;
        runOnUiThread(() -> {
            settingsUi.setCurrentNotes(now);
            settingsUi.setEarlierNotes(earlier);
        });
    }

    /** Once after an update, shows what the new version changed. */
    private void showWhatsNewAfterUpdate() {
        android.content.SharedPreferences seen = getSharedPreferences("pocketfin_changelog", MODE_PRIVATE);
        android.content.pm.PackageInfo info;
        try {
            info = getPackageManager().getPackageInfo(getPackageName(), 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return;
        }
        int installed = (int) info.getLongVersionCode();
        int last = seen.getInt("seen_code", -1);
        boolean updated = last >= 0 ? installed > last : info.lastUpdateTime != info.firstInstallTime;
        if (!updated) {
            seen.edit().putInt("seen_code", installed).apply();
            return;
        }
        File cache = releaseNotesCache();
        new Thread(() -> {
            for (ReleaseNotes.Entry e : ReleaseNotes.refresh(cache)) {
                if (e.code != installed) continue;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    PocketfinDialog d = new PocketfinDialog(this).title("What's new in " + e.version)
                            .subtitle("Build " + e.code);
                    d.text(android.text.TextUtils.join("\n", e.lines), Tone.NORMAL);
                    d.button("Close").show();
                    seen.edit().putInt("seen_code", installed).apply();
                });
                return;
            }
        }, "WhatsNewThread").start();
    }

    @Override
    public void grantNextPermission() {
        com.fishbowl.app.permissions.AppPermissionManager.grantNextUngrantedPermission(this);
    }

    @Override
    public void grantStorage() {
        if (com.fishbowl.app.permissions.AppPermissionManager.isStorageGranted(this)) {
            Toast.makeText(this, "Storage access is already granted.", Toast.LENGTH_SHORT).show();
        } else {
            com.fishbowl.app.permissions.AppPermissionManager.requestStorage(this);
        }
    }

    @Override
    public void grantBattery() {
        if (com.fishbowl.app.permissions.AppPermissionManager.isBatteryOptimizationExempted(this)) {
            Toast.makeText(this, "Battery optimization exemption is already active.", Toast.LENGTH_SHORT).show();
        } else {
            requestIgnoreBatteryOptimizationsIfNeeded();
        }
    }

    @Override
    public void grantNotifications() {
        if (com.fishbowl.app.permissions.AppPermissionManager.isNotificationGranted(this)) {
            Toast.makeText(this, "Notification permission is already granted.", Toast.LENGTH_SHORT).show();
        } else {
            com.fishbowl.app.permissions.AppPermissionManager.requestNotification(this);
        }
    }

    @Override
    public void editHealthAlerts() {
        android.content.SharedPreferences health = HealthAlerts.prefs(this);
        PocketfinDialog d = new PocketfinDialog(this).title("Health alerts")
                .subtitle("Checked while the server is running");
        d.toggle("Alerts", "Server stopped by itself, low storage, long time on battery", HealthAlerts.isOn(this),
                on -> {
                    health.edit().putBoolean("on", on).apply();
                    refreshPermissionsUI();
                });
        d.heading("Warn when free storage is below");
        d.slider(1, HealthAlerts.MAX_STORAGE_GB, HealthAlerts.storageGb(this), v -> (int) v + " GB",
                value -> health.edit().putInt("storage_gb", value).apply());
        d.heading("Warn when on battery for");
        d.choice(labels(HealthAlerts.BATTERY_HOURS, " h"),
                indexOf(HealthAlerts.BATTERY_HOURS, HealthAlerts.batteryHours(this)),
                i -> health.edit().putInt("battery_hours", HealthAlerts.BATTERY_HOURS[i]).apply());
        d.button("Close");
        d.show();
    }

    private void showTemperatures() {
        java.util.List<HeatPolicy.Sample> samples = PowerRules.temperatures();
        if (samples.size() < 2) return;
        long latest = samples.get(samples.size() - 1).time;
        java.util.List<Float> minutesAgo = new java.util.ArrayList<>();
        java.util.List<Float> celsius = new java.util.ArrayList<>();
        for (HeatPolicy.Sample sample : samples) {
            minutesAgo.add((latest - sample.time) / 60_000f);
            celsius.add(sample.celsius);
        }
        homeUi.setTemperatures(new com.fishbowl.app.ui.Temperatures(minutesAgo, celsius,
                PowerRules.heatGuardOn(this) ? (float) PowerRules.limitC(this) : null));
    }

    @Override
    public void editPowerRules() {
        android.content.SharedPreferences power = PowerRules.prefs(this);
        PocketfinDialog d = new PocketfinDialog(this).title("Heat and power")
                .subtitle("Checked while the server is running");
        d.toggle("Heat guard", "Refuses new video conversions while the phone is hot. Direct play still works",
                PowerRules.heatGuardOn(this), on -> {
                    power.edit().putBoolean("heat_guard", on).apply();
                    refreshPermissionsUI();
                });
        d.heading("Hot from this battery temperature");
        d.choice(labels(PowerRules.LIMITS_C, " °C"), indexOf(PowerRules.LIMITS_C, PowerRules.limitC(this)),
                i -> power.edit().putInt("limit_c", PowerRules.LIMITS_C[i]).apply());
        d.toggle("Heavy tasks only while charging and cool",
                "Library scan, trickplay, chapter images and intro detection", PowerRules.tasksRuleOn(this),
                on -> {
                    power.edit().putBoolean("tasks_rule", on).apply();
                    refreshPermissionsUI();
                });
        com.fishbowl.app.ui.TextBlock signIn = d.text("Checking the Jellyfin sign-in…");
        com.fishbowl.app.ui.ButtonBlock add = d.action("Enter the administrator password", () -> {
            d.dismiss();
            addAdminPassword();
        });
        add.setEnabled(false);
        d.button("Close");
        d.show();
        new Thread(() -> {
            JellyfinAccountManager.JellyfinUser user =
                    JellyfinTasks.signInUser(JellyfinAccountManager.getRegisteredUsers(this));
            runOnUiThread(() -> {
                signIn.setText(user != null
                        ? "The task rule signs in to Jellyfin as " + user.username + "."
                        : "The task rule needs your Jellyfin administrator password. It is kept encrypted on this phone.");
                add.setEnabled(user == null);
            });
        }).start();
    }

    private void addAdminPassword() {
        PocketfinDialog d = new PocketfinDialog(this).title("Administrator password")
                .subtitle("Of an administrator account on this Jellyfin server");
        com.fishbowl.app.ui.FieldBlock name = d.field("User name");
        com.fishbowl.app.ui.FieldBlock password = d.field("Password");
        password.setSecret(true);
        com.fishbowl.app.ui.TextBlock result = d.text("", com.fishbowl.app.ui.Tone.BAD);
        d.action("Save", () -> new Thread(() -> {
            String owner = null;
            for (JellyfinAccountManager.JellyfinUser user : JellyfinAccountManager.getRegisteredUsers(this)) {
                if (user.isAdmin && user.username.equalsIgnoreCase(name.getValue().trim())
                        && JellyfinAccountManager.verifyPasswordHash(password.getValue(), user.passwordHash)) {
                    owner = user.username;
                }
            }
            if (owner != null) JellyfinAccountManager.storeKnownPassword(this, owner, password.getValue());
            boolean saved = owner != null;
            runOnUiThread(() -> {
                if (saved) {
                    d.dismiss();
                    editPowerRules();
                } else {
                    result.setText("That is not an administrator's name and password.");
                }
            });
        }).start());
        d.button("Cancel");
        d.show();
    }

    private static String[] labels(int[] values, String unit) {
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = values[i] + unit;
        return labels;
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) return i;
        }
        return 0;
    }

    @Override
    public void openBackgroundSettings() {
        openOemBatteryOptimization();
    }

    @Override
    public void refreshAccounts() {
        refreshSecurityUsersUI();
    }

    @Override
    public void setAccountPassword(String username) {
        showSetPasswordDialog(username);
    }

    @Override
    public void resetAccountPassword(String username) {
        AppLock.confirm(this, "Reset a password to blank", () -> showResetPasswordConfirmation(username));
    }

    @Override
    public void runDiagnostics() {
        showDiagnosticsModal();
    }

    @Override
    public void setVideoChip(boolean on) {
        if (!VideoChip.setSwitchedOn(on)) {
            Toast.makeText(this, "Could not save this setting", Toast.LENGTH_SHORT).show();
        } else if (JellyfinController.getInstance().getState() == JellyfinController.State.RUNNING) {
            Toast.makeText(this, "Restart the server to change HEVC output", Toast.LENGTH_LONG).show();
        }
        settingsUi.setVideoChip(VideoChip.isSwitchedOn());
    }

    private void refreshMemoryProfile() {
        settingsUi.setMemoryProfile(MemoryProfile.configured(this).key);
        settingsUi.setMemorySummary(MemoryProfile.describe(this));
    }

    @Override
    public void setMemoryProfile(String key) {
        MemoryProfile.setConfigured(this, MemoryProfile.Mode.of(key));
        refreshMemoryProfile();
    }

    @Override
    public void showBenchmarks() {
        showTranscodingBenchmarksDialog();
    }

    @Override
    public void setBetaChannel(boolean beta) {
        UpdateManager.getInstance(this).setUpdateChannel(beta ? UpdateManager.CHANNEL_BETA : UpdateManager.CHANNEL_STABLE);
        updateChannelSelectionUI();
        UpdateManager.getInstance(this).checkForUpdates(this, true);
    }

    @Override
    public void runUpdateAction() {
        if (updateAction != null) updateAction.run();
    }

    @Override
    public void cancelUpdate() {
        settingsUi.setUpdateDetail("Cancelling\u2026");
        UpdateManager.getInstance(this).cancelDownload();
    }

    private static final String TAILSCALE_PACKAGE = "com.tailscale.ipn";

    /** Read once: what the chip can do does not change while the app runs. */
    private void refreshVideoFormats() {
        if (!settingsUi.getVideoFormats().isEmpty()) return;
        bgExecutor.execute(() -> {
            java.util.List<VideoSupport.Format> formats = VideoSupport.read();
            runOnUiThread(() -> settingsUi.setVideoFormats(formats));
        });
    }

    private void refreshRemoteAccess() {
        boolean installed = getPackageManager().getLaunchIntentForPackage(TAILSCALE_PACKAGE) != null;
        bgExecutor.execute(() -> {
            String ip = NetworkUtils.getRawTailscaleIp();
            String url = ip == null ? null : "http://" + ip + ":8096";
            runOnUiThread(() -> settingsUi.setRemoteAccess(new RemoteAccess(installed, url)));
        });
    }

    @Override
    public void openTailscale() {
        Intent app = getPackageManager().getLaunchIntentForPackage(TAILSCALE_PACKAGE);
        if (app != null) {
            startActivity(app);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + TAILSCALE_PACKAGE)));
        } catch (ActivityNotFoundException noStore) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=" + TAILSCALE_PACKAGE)));
            } catch (ActivityNotFoundException noBrowser) {
                Toast.makeText(this, "Install Tailscale from your app store", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void copyRemoteAddress() {
        String url = settingsUi.getRemoteAccess().getUrl();
        if (url != null) copyUrlToClipboard("Remote address", url);
    }

    @Override
    public void forceDownload() {
        if (forceDownloadAction != null) forceDownloadAction.run();
    }

    @Override
    public void showCompatibility() {
        UpdateManager.JellyfinCompatibilityReport report = UpdateManager.getInstance(this).checkJellyfinCompatibility(this);
        PocketfinDialog d = new PocketfinDialog(this)
                .title("Jellyfin " + report.targetVersion + " compatibility")
                .subtitle("System requirements and architecture check");
        d.text(report.summary, Tone.NORMAL, true);
        d.button("OK", ButtonKind.PRIMARY).show();
    }

    @Override
    public void exportBackup() {
        triggerExportBackup();
    }

    @Override
    public void resetJellyfin() {
        PocketfinDialog d = new PocketfinDialog(this).title("Reset Jellyfin?").subtitle("This cannot be undone");
        d.text("Deletes all Jellyfin accounts and passwords, server settings, library setup, watch history, "
                + "plugins and the automatic database copies. The server is stopped first.\n\n"
                + "Kept: your video and music files, backups you exported, and Pocketfin's own settings.\n\n"
                + "A backup is saved to " + BackupRestoreManager.folderName(this) + " first.");
        d.button("Cancel");
        d.button("Reset", ButtonKind.DANGER, () -> AppLock.confirm(this, "Reset Jellyfin",
                () -> backUpThen("Reset without a backup", this::resetNow)));
        d.show();
    }

    private void resetNow() {
        Toast.makeText(this, "Resetting Jellyfin...", Toast.LENGTH_SHORT).show();
        triggerServerAction(JellyfinServerService.ACTION_STOP_ALL);
        controller.resetJellyfin(this, error -> runOnUiThread(() -> {
            if (error == null) {
                // The web page would otherwise keep signing in as the deleted account
                android.webkit.WebStorage.getInstance().deleteAllData();
                android.webkit.CookieManager.getInstance().removeAllCookies(null);
            }
            Toast.makeText(this, error != null ? error
                    : "Jellyfin was reset. Start the server, then open Jellyfin to set it up.",
                    Toast.LENGTH_LONG).show();
        }));
    }

    @Override
    public void restoreBackup() {
        showRestoreOptionsDialog();
    }

    @Override
    public void setDetectDownloads(boolean on) {
        com.fishbowl.app.importer.DownloadDetectionManager.getInstance(this).setDetectionEnabled(on);
        settingsUi.setDetectDownloads(on);
        Toast.makeText(this, on ? "Download detection enabled" : "Download detection disabled", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void setKeepScreenOn(boolean on) {
        com.fishbowl.app.importer.DownloadDetectionManager.getInstance(this).setKeepScreenOnEnabled(on);
        settingsUi.setKeepScreenOn(on);
        Toast.makeText(this, on ? "Screen will stay awake during imports" : "Screen wake lock disabled", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void editTmdbKey() {
        showTmdbKeyConfigDialog();
    }

    @Override
    public void retrySetup() {
        Toast.makeText(this, "Retrying Pocketfin setup...", Toast.LENGTH_SHORT).show();
        controller.reinstallRuntime(this);
    }

    @Override
    public void viewSetup() {
        showSetupOverlay(true);
    }

    @Override
    public void showLicenses() {
        showLicensesDialog();
    }

    @Override
    public void openGithub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/waadarsh/Pocketfin")));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open browser: https://github.com/waadarsh/Pocketfin", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void reportBug() {
        com.fishbowl.app.diagnostics.BugReportHelper.openBugReportFlow(this, null, null);
    }






    // -- Section 1: Fishbowl Storage with Segmented Color Bar -------------------


    private void refreshStorageBar() {
        new Thread(() -> {
            try {
                // Query connected external storage safely on background thread
                List<StorageDriveHelper.DriveInfo> extDrives = MediaStorageManager.getConnectedExternalDrives(this);

                File prefix = com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR;
                File home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR;
                File servicesDir = new File(home, "services");
                File dataDir = new File(home, ".local/share/jellyfin");
                File configDir = new File(home, ".config");
                File cacheDir = new File(home, ".cache");

                File dataAppDir = new File(getApplicationInfo().dataDir);
                long fullDataDirBytes = calculateDirSize(dataAppDir);

                long apkBytes = 0;
                try {
                    String pkgCodePath = getPackageCodePath();
                    if (pkgCodePath != null) {
                        File apkFile = new File(pkgCodePath);
                        if (apkFile.exists()) {
                            apkBytes = apkFile.length();
                        }
                    }
                } catch (Throwable ignored) {}

                long totalAppFootprint = fullDataDirBytes + apkBytes;

                // Query StorageStatsManager for system-accurate storage if available
                long systemQueryTotal = 0;
                long systemQueryCache = 0;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        android.app.usage.StorageStatsManager statsManager = (android.app.usage.StorageStatsManager) getSystemService(Context.STORAGE_STATS_SERVICE);
                        android.os.storage.StorageManager storageManager = (android.os.storage.StorageManager) getSystemService(Context.STORAGE_SERVICE);
                        if (statsManager != null && storageManager != null) {
                            java.util.UUID uuid = storageManager.getUuidForPath(dataAppDir);
                            android.app.usage.StorageStats stats = statsManager.queryStatsForUid(uuid, android.os.Process.myUid());
                            systemQueryCache = stats.getCacheBytes();
                            systemQueryTotal = stats.getAppBytes() + stats.getDataBytes() + systemQueryCache;
                        }
                    } catch (Throwable ignored) {}
                }

                // 1. Companion Runtimes & Binaries: /usr (base runtimes) + /home/services (Servarr binaries)
                long usrBytes = calculateDirSize(prefix);
                long servicesBytes = calculateDirSize(servicesDir);
                long runtimeBytes = usrBytes + servicesBytes;

                // 2. Jellyfin Server & Databases: Jellyfin data (.local), configs (.config), and base app code
                long jellyfinDataBytes = calculateDirSize(dataDir);
                long totalConfigBytes = calculateDirSize(configDir);
                long dataBytes = jellyfinDataBytes + totalConfigBytes + apkBytes;

                // 3. Cache, Transcodes & Logs: cache directory + internal cache + logs
                long systemCache = calculateDirSize(getCacheDir()) + calculateDirSize(cacheDir);
                long rawCache = Math.max(systemCache, Math.max(systemQueryCache, totalAppFootprint - runtimeBytes - dataBytes));
                final long cacheBytes = Math.max(systemCache, rawCache);

                final long totalHardwareUsed = Math.max(systemQueryTotal, Math.max(totalAppFootprint, runtimeBytes + dataBytes + cacheBytes));

                runOnUiThread(() -> {
                    updateStorageBarUI(totalHardwareUsed, dataBytes, runtimeBytes, cacheBytes);
                    updateExternalStorageUI(extDrives);
                });
            } catch (Throwable t) {
                Log.w(TAG, "Storage breakdown failed: " + t.getMessage());
            }
        }, "StorageBreakdownThread").start();
    }

    private void updateExternalStorageUI(List<StorageDriveHelper.DriveInfo> extDrives) {
        List<Drive> drives = new java.util.ArrayList<>();
        if (extDrives != null) {
            for (StorageDriveHelper.DriveInfo drive : extDrives) {
                if (drive == null) continue;
                long total = drive.totalBytes;
                long free = drive.freeBytes;
                long used = Math.max(0, total - free);
                String stats = total > 0
                        ? MediaStorageManager.formatBytes(used) + " used of " + MediaStorageManager.formatBytes(total)
                                + " (" + MediaStorageManager.formatBytes(free) + " free)"
                        : "Storage capacity: Ready \u2022 Direct mount";
                drives.add(new Drive(drive.name != null ? drive.name : "External Drive",
                        drive.rootPath != null ? drive.rootPath : "/storage",
                        Environment.MEDIA_MOUNTED_READ_ONLY.equalsIgnoreCase(drive.state), stats,
                        total > 0 ? Float.valueOf((float) used / total) : null));
            }
        }
        settingsUi.setDrives(drives);
    }

    private void updateStorageBarUI(long totalHardwareUsed, long dataBytes, long runtimeBytes, long cacheBytes) {
        settingsUi.setStorageTitle(MediaStorageManager.formatBytes(totalHardwareUsed) + " app footprint");
        settingsUi.setStorageSubtitle("Server runtime, databases and cache");
        List<StorageSlice> slices = new java.util.ArrayList<>();
        slices.add(storageSlice(SliceKind.RUNTIME, "Server runtime", "Jellyfin, .NET, FFmpeg and tools",
                runtimeBytes, totalHardwareUsed));
        slices.add(storageSlice(SliceKind.DATA, "Server data", "Databases, posters and watch history. Tap for details",
                dataBytes, totalHardwareUsed));
        slices.add(storageSlice(SliceKind.CACHE, "Cache and logs", "Transcoding buffer, cache and logs. Tap for details",
                cacheBytes, totalHardwareUsed));
        settingsUi.setStorageTotal(totalHardwareUsed);
        settingsUi.setStorage(slices);
    }

    private static StorageSlice storageSlice(SliceKind kind, String title, String detail, long bytes, long total) {
        int percent = total > 0 ? (int) Math.round((double) bytes * 100.0 / total) : 0;
        return new StorageSlice(kind, title, detail, MediaStorageManager.formatBytes(bytes), percent, bytes);
    }

    private void showStoragePage() {
        PocketfinDialog progress = showLoadingDialog("Storage", "Adding up the server's files...");
        new Thread(() -> {
            ServerStorage.Sizes sizes = ServerStorage.ofThisPhone().measure();
            runOnUiThread(() -> {
                progress.dismiss();
                if (isFinishing()) return;
                PocketfinDialog d = new PocketfinDialog(this).title("Storage")
                        .subtitle("Server files: " + MediaStorageManager.formatBytes(sizes.total()));
                d.bars(new String[] {"Database", "Metadata", "Artwork", "Trickplay", "Cache", "Logs"},
                        new float[] {sizes.database, sizes.metadata, sizes.artwork, sizes.trickplay,
                                sizes.transcodes, sizes.logs},
                        bytes -> MediaStorageManager.formatBytes((long) bytes));
                storageRow(d, "Database", "Accounts, watch history and libraries", sizes.database, sizes.total());
                storageRow(d, "Metadata", "Details about your movies and shows", sizes.metadata, sizes.total());
                storageRow(d, "Artwork", "Posters, backdrops and photos", sizes.artwork, sizes.total());
                storageRow(d, "Trickplay", "Preview pictures for seeking", sizes.trickplay, sizes.total());
                storageRow(d, "Transcode cache", "Pieces of converted videos", sizes.transcodes, sizes.total());
                storageRow(d, "Logs", "What the server did", sizes.logs, sizes.total());
                d.text("Clearing works only while nothing is playing.");
                d.action("Clear transcode cache", ButtonKind.DANGER, () -> {
                    d.dismiss();
                    whenNothingPlays(() -> ServerStorage.ofThisPhone().clearTranscodes());
                });
                d.action("Clear logs", ButtonKind.DANGER, () -> {
                    d.dismiss();
                    whenNothingPlays(() -> ServerStorage.ofThisPhone().clearLogs());
                });
                d.button("Close").show();
            });
        }, "StoragePageThread").start();
    }

    private static void storageRow(PocketfinDialog d, String title, String detail, long bytes, long total) {
        long percent = total > 0 ? Math.round(bytes * 100.0 / total) : 0;
        d.row(title, detail, MediaStorageManager.formatBytes(bytes) + "  " + percent + "%");
    }

    /** Runs a clearing job off the main thread, unless something is playing. */
    private void whenNothingPlays(java.util.function.LongSupplier clear) {
        Toast.makeText(this, "Checking that nothing is playing...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String message = ServerStorage.isPlaying()
                    ? "Something is playing. Try again when it has stopped."
                    : "Freed " + MediaStorageManager.formatBytes(clear.getAsLong());
            runOnUiThread(() -> {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                refreshStorageBar();
            });
        }, "StorageClearThread").start();
    }


    // -- Section 1: General & Startup -----------------------------------------


    // -- Section 3: Permissions & Background Survival (Drawer) -----------------

    




    private void refreshSecurityUsersUI() {
        bgExecutor.execute(() -> {
            List<com.fishbowl.app.security.FishbowlSecurityManager.JellyfinUserRecord> users =
                    com.fishbowl.app.security.FishbowlSecurityManager.getRegisteredUsers(this);
            runOnUiThread(() -> {
                List<Account> accounts = new java.util.ArrayList<>();
                for (com.fishbowl.app.security.FishbowlSecurityManager.JellyfinUserRecord u : users) {
                    accounts.add(new Account(u.getUsername(), u.isAdmin(), u.getHasPassword()));
                }
                settingsUi.setAccounts(accounts);
            });
        });
    }

    private void showSetPasswordDialog(String username) {
        PocketfinDialog d = new PocketfinDialog(this).title("Set password").subtitle("User: " + username);
        d.text("Enter the new password for '" + username + "'. It is stored hashed (PBKDF2-SHA512) in jellyfin.db.");
        FieldBlock input = d.field("New password");
        d.button("Cancel");
        d.button("Save password", ButtonKind.PRIMARY,
                () -> {
                    String newPass = input.getValue().trim();
                    if (newPass.isEmpty()) {
                        Toast.makeText(this, "Password cannot be empty. Use 'Reset to blank' if you want no password.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    boolean ok = com.fishbowl.app.security.FishbowlSecurityManager.setPassword(this, username, newPass);
                    if (ok) {
                        Toast.makeText(this, "Password for '" + username + "' saved successfully.", Toast.LENGTH_LONG).show();
                        refreshSecurityUsersUI();
                        refreshHomeAccountsUI();
                    } else {
                        Toast.makeText(this, "Failed to save password. Is database locked?", Toast.LENGTH_LONG).show();
                    }
                });
        d.show();
    }

    private void showResetPasswordConfirmation(String username) {
        PocketfinDialog d = new PocketfinDialog(this).title("Reset password to blank?").subtitle("User: " + username);
        d.text("Clear the password for '" + username + "'?\n\nThis writes to jellyfin.db. You can then log in by leaving the password blank.");
        d.button("Cancel");
        d.button("Reset to blank", ButtonKind.DANGER,
                () -> {
                    boolean ok = com.fishbowl.app.security.FishbowlSecurityManager.resetPasswordToBlank(this, username);
                    if (ok) {
                        Toast.makeText(this, "Password for '" + username + "' reset to blank.", Toast.LENGTH_LONG).show();
                        refreshSecurityUsersUI();
                        refreshHomeAccountsUI();
                    } else {
                        Toast.makeText(this, "Could not reset password. Is database locked?", Toast.LENGTH_LONG).show();
                    }
                });
        d.show();
    }


    // -- Section 4: Playback & Streaming Codecs (Drawer) ----------------------



    // -- Section 6: Software Updates (Drawer) ----------------------------------



    // -- Section 6: Backup & Restore (1-Tap Export/Import & Migration) ----------


    private void updateBackupStatusUI() {
        SharedPreferences sp = getSharedPreferences("fishbowl_settings", MODE_PRIVATE);
        long lastTime = sp.getLong(BackupRestoreManager.PREF_LAST_BACKUP_TIME, 0);
        long lastSize = sp.getLong(BackupRestoreManager.PREF_LAST_BACKUP_SIZE, 0);
        if (lastTime > 0) {
            String dateStr = new SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault()).format(new Date(lastTime));
            settingsUi.setBackupStatus("Last Exported: " + dateStr + (lastSize > 0 ? " (" + MediaStorageManager.formatBytes(lastSize) + ")" : ""));
        } else {
            List<File> existing = BackupRestoreManager.listExistingBackups(this);
            if (!existing.isEmpty()) {
                File latest = existing.get(0);
                String dateStr = new SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault()).format(new Date(latest.lastModified()));
                settingsUi.setBackupStatus("Latest Found: " + dateStr + " (" + MediaStorageManager.formatBytes(latest.length()) + ")");
            } else {
                settingsUi.setBackupStatus("No backups created yet");
            }
        }
    }


    /** Asks how to protect a backup; {@code then} gets the password, or null for none. */
    private void askBackupPassword(Consumer<String> then) {
        PocketfinDialog d = new PocketfinDialog(this).title("Protect this backup?");
        d.text("A backup holds your accounts, watch history, settings and keys. Without a password, "
                + "anyone who gets the file, and any app that can read this phone's storage, can read them.",
                Tone.WARNING);
        d.text("A forgotten password cannot be recovered. The automatic database copies Pocketfin keeps "
                + "on this phone are not encrypted.");
        FieldBlock password = d.field("Password");
        password.setSecret(true);
        FieldBlock again = d.field("Password again");
        again.setSecret(true);
        TextBlock problem = d.text("", Tone.BAD);
        d.action("Encrypt with this password", ButtonKind.PRIMARY, () -> {
            String entered = password.getValue();
            if (entered.length() < 8) {
                problem.setText("Use at least 8 characters.");
            } else if (!entered.equals(again.getValue())) {
                problem.setText("The two passwords differ.");
            } else {
                d.dismiss();
                then.accept(entered);
            }
        });
        d.button("Cancel");
        d.button("Save without password", ButtonKind.DANGER, () -> then.accept(null));
        d.show();
    }

    private void askRestorePassword(Consumer<String> then) {
        PocketfinDialog d = new PocketfinDialog(this).title("Backup password");
        d.text("This backup is encrypted.");
        FieldBlock password = d.field("Password");
        password.setSecret(true);
        d.button("Cancel");
        d.button("Restore", ButtonKind.PRIMARY, () -> then.accept(password.getValue()));
        d.show();
    }

    private void triggerExportBackup() {
        askBackupPassword(this::exportBackup);
    }

    private void exportBackup(String password) {
        PocketfinDialog progressDialog = new PocketfinDialog(this).title("Exporting backup").cancelable(false);
        progressDialog.loading();
        TextBlock progressText = progressDialog.text("Staging preferences and service configs...");
        progressDialog.show();

        BackupRestoreManager.exportBackup(this, BackupRestoreManager.LATEST_NAME, password,
                new BackupRestoreManager.BackupCallback() {
            private File kept;

            @Override
            public void onProgress(String message) {
                progressText.setText(message);
            }

            @Override
            public void onKeptOlder(File file) {
                kept = file;
            }

            @Override
            public void onSuccess(File backupFile, long fileSizeBytes, int itemsCount) {
                progressDialog.dismiss();
                updateBackupStatusUI();
                showBackupExportedModal(backupFile, fileSizeBytes, itemsCount, kept);
            }

            @Override
            public void onError(String error) {
                progressDialog.dismiss();
                PocketfinDialog d = new PocketfinDialog(FishbowlActivity.this).title("No backup was saved");
                d.text(error);
                d.button("Close");
                d.show();
            }
        });
    }

    private void showBackupExportedModal(File backupFile, long sizeBytes, int itemsCount, File kept) {
        PocketfinDialog d = new PocketfinDialog(this).title("Backup exported");
        d.text("Pocketfin configuration archive created:\n\n"
                + "File: " + backupFile.getName() + "\n"
                + "Size: " + MediaStorageManager.formatBytes(sizeBytes) + "\n"
                + "Items: " + itemsCount + " files\n"
                + "Path: " + backupFile.getAbsolutePath());
        if (kept != null) {
            d.text("The backup that was here holds accounts this server does not have. It was kept as "
                    + kept.getName() + ".", Tone.WARNING);
        }
        // Sharing leaves this dialog open behind the share sheet, as before
        d.action("Share or send", () -> BackupRestoreManager.shareBackupFile(this, backupFile));
        d.action("Save a copy to a folder or drive", () -> {
            fileToCopy = backupFile;
            saveCopyLauncher.launch(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, backupFile.getName()));
        });
        d.button("Done", ButtonKind.PRIMARY).show();
    }

    private void saveCopyTo(Uri target) {
        File source = fileToCopy;
        if (source == null || target == null) return;
        new Thread(() -> {
            String message = "Backup copied.";
            try (java.io.InputStream in = new java.io.FileInputStream(source);
                 java.io.OutputStream out = getContentResolver().openOutputStream(target, "wt")) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            } catch (Exception e) {
                message = "Could not copy the backup: " + e.getMessage();
            }
            String shown = message;
            runOnUiThread(() -> Toast.makeText(this, shown, Toast.LENGTH_LONG).show());
        }, "BackupCopy").start();
    }

    /** Saves a backup and then runs {@code then}; if the backup fails, asks before going on. */
    private void backUpThen(String goOn, Runnable then) {
        askBackupPassword(password -> backUpThen(password, goOn, then));
    }

    private void backUpThen(String password, String goOn, Runnable then) {
        PocketfinDialog progress = new PocketfinDialog(this).title("Saving a backup first").cancelable(false);
        progress.loading();
        TextBlock text = progress.text("Preparing...");
        progress.show();
        BackupRestoreManager.exportBackup(this, BackupRestoreManager.SAFETY_NAME, password,
                new BackupRestoreManager.BackupCallback() {
                    @Override
                    public void onProgress(String message) {
                        text.setText(message);
                    }

                    @Override
                    public void onSuccess(File file, long bytes, int items) {
                        progress.dismiss();
                        updateBackupStatusUI();
                        then.run();
                    }

                    @Override
                    public void onError(String error) {
                        progress.dismiss();
                        PocketfinDialog d = new PocketfinDialog(FishbowlActivity.this).title("No backup was saved");
                        d.text(error);
                        d.button("Cancel");
                        d.button(goOn, ButtonKind.DANGER, then);
                        d.show();
                    }
                });
    }

    private void refreshMissingFolders() {
        new Thread(() -> {
            List<com.fishbowl.app.ui.MissingFolder> missing = new ArrayList<>();
            for (LibraryFolders.Folder folder : LibraryFolders.missing(LibraryFolders.ofThisPhone())) {
                missing.add(new com.fishbowl.app.ui.MissingFolder(folder.library, folder.path));
            }
            runOnUiThread(() -> settingsUi.setMissingFolders(missing));
        }, "LibraryFolders").start();
    }

    @Override
    public void replaceFolder(String path) {
        folderToReplace = path;
        folderPickerLauncher.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE));
    }

    private void useFolder(Uri tree) {
        String from = folderToReplace;
        String to = StorageDriveHelper.resolveTreeUriToPath(this, tree);
        if (from == null || to == null || !new File(to).isDirectory()) {
            Toast.makeText(this, "That folder cannot be used by the server.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            LibraryFolders.replace(LibraryFolders.ofThisPhone(), from, to);
            Toast.makeText(this, "Folder changed. Restart the server, then scan the library in Jellyfin.",
                    Toast.LENGTH_LONG).show();
        } catch (java.io.IOException e) {
            Toast.makeText(this, "Could not change the folder: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        refreshMissingFolders();
    }

    private void showRestoreOptionsDialog() {
        PocketfinDialog d = new PocketfinDialog(this)
                .title("Restore configuration")
                .subtitle("Choose a backup to restore preferences and service configs");
        List<File> backups = BackupRestoreManager.listExistingBackups(this);
        if (backups.isEmpty()) {
            d.text("No backups found in " + BackupRestoreManager.folderName(this));
        }
        for (File bf : backups) {
            String dateStr = new SimpleDateFormat("MMM dd, yyyy \u2022 HH:mm", Locale.getDefault()).format(new Date(bf.lastModified()));
            String locked = BackupCrypto.isEncrypted(bf) ? " \u2022 Password" : "";
            d.row(bf.getName(), dateStr + " \u2022 " + MediaStorageManager.formatBytes(bf.length()) + locked, "", Tone.NORMAL, () -> {
                d.dismiss();
                confirmAndRestoreFromFile(bf);
            });
        }
        d.action("Choose from files...", () -> {
            d.dismiss();
            launchFilePickerForRestore();
        });
        d.button("Cancel").show();
    }

    private void launchFilePickerForRestore() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            restoreFilePickerLauncher.launch(Intent.createChooser(intent, "Select Pocketfin Backup (.zip)"));
        } catch (Throwable t) {
            Toast.makeText(this, "Cannot open file picker: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmAndRestoreFromFile(File file) {
        showConfirmRestoreDialog(file.getName(), () -> {
            if (BackupCrypto.isEncrypted(file)) {
                askRestorePassword(password -> restoreFromFile(file, password));
            } else {
                restoreFromFile(file, null);
            }
        });
    }

    private void restoreFromFile(File file, String password) {
        PocketfinDialog progressDialog = new PocketfinDialog(this).title("Restoring configuration").cancelable(false);
        StepsBlock steps = progressDialog.steps(BackupRestoreManager.RESTORE_STEPS);
        TextBlock progressText = progressDialog.text("Extracting and applying configuration files...");
        progressDialog.show();

        BackupRestoreManager.restoreBackup(this, file, password, new BackupRestoreManager.RestoreCallback() {
            @Override
            public void onStep(int step) {
                steps.setCurrent(step);
            }

            @Override
            public void onProgress(String message) {
                progressText.setText(message);
            }

            @Override
            public void onSuccess(int restoredPrefsCount, int restoredConfigsCount) {
                progressDialog.dismiss();
                showRestoreSuccessModal(restoredPrefsCount, restoredConfigsCount);
            }

            @Override
            public void onError(String error) {
                progressDialog.dismiss();
                Toast.makeText(FishbowlActivity.this, error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmAndRestoreFromUri(Uri uri) {
        showConfirmRestoreDialog("Selected File Archive", () -> {
            if (BackupRestoreManager.isEncrypted(this, uri)) {
                askRestorePassword(password -> restoreFromUri(uri, password));
            } else {
                restoreFromUri(uri, null);
            }
        });
    }

    private void restoreFromUri(Uri uri, String password) {
        PocketfinDialog progressDialog = new PocketfinDialog(this).title("Restoring configuration").cancelable(false);
        StepsBlock steps = progressDialog.steps(BackupRestoreManager.RESTORE_STEPS);
        TextBlock progressText = progressDialog.text("Extracting and applying configuration files...");
        progressDialog.show();

        BackupRestoreManager.restoreBackup(this, uri, password, new BackupRestoreManager.RestoreCallback() {
            @Override
            public void onStep(int step) {
                steps.setCurrent(step);
            }

            @Override
            public void onProgress(String message) {
                progressText.setText(message);
            }

            @Override
            public void onSuccess(int restoredPrefsCount, int restoredConfigsCount) {
                progressDialog.dismiss();
                showRestoreSuccessModal(restoredPrefsCount, restoredConfigsCount);
            }

            @Override
            public void onError(String error) {
                progressDialog.dismiss();
                Toast.makeText(FishbowlActivity.this, error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showConfirmRestoreDialog(String sourceName, Runnable onConfirmed) {
        PocketfinDialog d = new PocketfinDialog(this).title("Confirm restore");
        d.text("Restoring from:\n" + sourceName + "\n\n"
                + "This will overwrite your current Pocketfin preferences, API keys, and media service configurations with the backup archive.\n\n"
                + "Are you sure you want to proceed?", Tone.NORMAL);
        d.button("Cancel");
        d.button("Restore now", ButtonKind.DANGER, () -> AppLock.confirm(this, "Restore backup", onConfirmed));
        d.show();
    }

    private void showRestoreSuccessModal(int prefsCount, int configsCount) {
        PocketfinDialog d = new PocketfinDialog(this).title("Restored").cancelable(false);
        d.text("Settings files: " + prefsCount + "\nServer files: " + configsCount + "\n\n"
                + "Close Pocketfin and open it again, then start the server. If a library folder is not on "
                + "this phone, Settings, Library and storage lists it.");
        d.button("Close Pocketfin", ButtonKind.PRIMARY, () -> {
            finishAffinity();
            // Its saved settings are still in memory and would overwrite the restored files
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        d.show();
    }

    // -- Tools Quick-Access Actions (Home Tab) ---------------------------------


    // -- Section 7: Movie Importer (Drawer - Downloads & Folder Organizer) ------


    private void showTmdbKeyConfigDialog() {
        PocketfinDialog d = new PocketfinDialog(this).title("TMDB API key").subtitle("Movie importer details");
        d.text("Enter your own TMDB API key to fetch posters and overviews during import.\n\nLeave it blank to work from file names.");
        FieldBlock input = d.field("TMDB v3 API key (optional)",
                com.fishbowl.app.importer.TmdbMetadataProvider.getApiKey(this));
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY,
                () -> {
                    String key = input.getValue().trim();
                    com.fishbowl.app.importer.TmdbMetadataProvider.setApiKey(this, key);
                    Toast.makeText(this, key.isEmpty() ? "TMDB API key cleared" : "TMDB API key saved", Toast.LENGTH_SHORT).show();
                });
        d.show();
    }

    // -- Section 8: About Fishbowl (Drawer - Specs, Architecture & Licenses) ----


    private void showLicensesDialog() {
        String licText = "POCKETFIN OPEN SOURCE LICENSES & NOTICES\n\n"
                + "1. Pocketfin (GPL-3.0)\n"
                + "Copyright (c) 2026 Aadarsh Unni Wilson\n"
                + "github.com/waadarsh/Pocketfin\n"
                + "Based on Fishbowl, Copyright (c) 2026 Fishbowl Contributors\n"
                + "Licensed under the GNU General Public License v3.0.\n\n"
                + "2. Jellyfin Server (GPL-2.0)\n"
                + "Copyright (c) Jellyfin Contributors\n"
                + "Licensed under the GNU General Public License v2.0.\n\n"
                + "3. FFmpeg (LGPL-2.1+ / GPL-2.0+)\n"
                + "Copyright (c) FFmpeg Developers\n\n"
                + "4. Microsoft .NET Runtime (MIT)\n"
                + "Copyright (c) .NET Foundation and Contributors\n\n"
                + "5. Termux Android Environment (Apache-2.0)\n"
                + "Copyright (c) Termux Open Source Project\n\n"
                + "6. Legal & Anti-Piracy Policy\n"
                + "Pocketfin is a personal homelab management utility and does not host, index, or distribute copyrighted media. End users are solely responsible for ensuring compliance with all applicable copyright and intellectual property laws.\n\n"
                + "7. AI-Assisted Development Disclosure\n"
                + "Pocketfin is developed with the help of AI tools, as was the Fishbowl code it started from.\n";
        PocketfinDialog d = new PocketfinDialog(this)
                .title("Open source licences")
                .subtitle("Third-party components and legal notices");
        d.text(licText, Tone.NORMAL, true);
        d.button("Close").show();
    }


    private void showTranscodingBenchmarksDialog() {
        PocketfinDialog d = new PocketfinDialog(this).title("Transcoding and codec diagnostics");
        d.text("Tap a test. Each result stays under its button.");
        benchmark(d, "Benchmark software (NEON)", ButtonKind.PRIMARY, "Software benchmark", "Benchmarking...",
                () -> TranscodingDiagnostics.runTestTranscode(this, false), Tone.BAD);
        benchmark(d, "Probe hardware MediaCodec", ButtonKind.TONAL, "Hardware probe", "Probing...",
                () -> TranscodingDiagnostics.runTestTranscode(this, true), Tone.WARNING);
        benchmark(d, "Benchmark audio (AC3 to AAC)", ButtonKind.TONAL, "Audio benchmark", "Benchmarking...",
                () -> TranscodingDiagnostics.runAudioBenchmark(this), Tone.BAD);
        benchmark(d, "Check subtitle engine", ButtonKind.TONAL, "Subtitle engine", "Checking...",
                () -> TranscodingDiagnostics.runSubtitleCheck(this), Tone.WARNING);
        d.action("Audit all codecs and subtitles", this::showCodecAuditDialog);
        d.button("Close").show();
    }

    /** A button that runs one test, with the place its result is shown in under it. */
    private void benchmark(PocketfinDialog d, String label, ButtonKind kind, String name, String busy,
            java.util.function.Supplier<TranscodingDiagnostics.TranscodeTestResult> test, Tone failureTone) {
        ButtonBlock[] button = new ButtonBlock[1];
        ResultBlock[] result = new ResultBlock[1];
        button[0] = d.action(label, kind, () -> {
            button[0].setEnabled(false);
            button[0].setLabel(busy);
            new Thread(() -> {
                TranscodingDiagnostics.TranscodeTestResult tr = test.get();
                runOnUiThread(() -> {
                    button[0].setEnabled(true);
                    button[0].setLabel(label);
                    BenchmarkSummary shown = BenchmarkSummary.of(tr);
                    result[0].show(name, shown.detail, tr.success ? Tone.GOOD : failureTone,
                            shown.figures, shown.note);
                });
            }).start();
        });
        result[0] = d.result();
    }





    // -- System Permissions Card & Detection -----------------------------------



    private void refreshKillTrackerUI() {
        // LMK Kill Tracker removed per user request
    }

    private void openOemBatteryOptimization() {
        Intent[] oemIntents = new Intent[] {
            // Vivo / iQOO / OriginOS: High background power consumption & Auto-start
            new Intent().setComponent(new android.content.ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")).putExtra("packagename", getPackageName()),
            // Xiaomi MIUI / HyperOS: Autostart & Power Management
            new Intent().setComponent(new android.content.ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.miui.securitycenter", "com.miui.powercenter.PowerSettings")),
            // Samsung Device Care & Battery
            new Intent().setComponent(new android.content.ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")),
            // Oppo / Realme / OnePlus ColorOS / OxygenOS
            new Intent().setComponent(new android.content.ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")),
            // Huawei / Honor EMUI / MagicOS
            new Intent().setComponent(new android.content.ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
            new Intent().setComponent(new android.content.ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")),
            // Transsion / Infinix / Tecno
            new Intent().setComponent(new android.content.ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.AutoStartActivity")),
            // Android 6+ standard ignore battery optimization
            new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(Uri.parse("package:" + getPackageName())),
            new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:" + getPackageName()))
        };

        for (Intent intent : oemIntents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return;
            } catch (Throwable ignored) {}
        }
    }


    private void refreshPermissionsUI() {
        // 1. Storage
        boolean storageGranted = com.fishbowl.app.permissions.AppPermissionManager.isStorageGranted(this);

        // 2. Battery Optimization
        boolean batteryUnrestricted = com.fishbowl.app.permissions.AppPermissionManager.isBatteryOptimizationExempted(this);

        // 3. Notifications
        boolean notifEnabled = com.fishbowl.app.permissions.AppPermissionManager.isNotificationGranted(this);

        // 4. Update Grant All Buttons
        com.fishbowl.app.permissions.AppPermissionManager.PermissionStatus permStatus = com.fishbowl.app.permissions.AppPermissionManager.getStatus(this);
        boolean allEssentialGranted = permStatus.getAllEssentialGranted();

        String nextMissingLabel = !storageGranted ? "Grant storage access" : (!notifEnabled ? "Grant foreground notifications" : "Disable battery restrictions");

        Boolean liveUpdate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
                ? NotificationManagerCompat.from(this).canPostPromotedNotifications() : null;

        settingsUi.setPermissions(new Permissions(storageGranted, batteryUnrestricted, notifEnabled,
                allEssentialGranted, nextMissingLabel, liveUpdate, HealthAlerts.isOn(this),
                PowerRules.heatGuardOn(this) || PowerRules.tasksRuleOn(this)));
        homeUi.setBatteryPrompt(!batteryUnrestricted);
    }

    @Override
    public void openLiveUpdateSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return;
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        refreshPermissionsUI();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshPermissionsUI();
    }

    // -- Server Error Diagnoser Card -------------------------------------------


    private void updateErrorDiagnosticCard(JellyfinController.State state) {
        if (controller == null) return;

        boolean isError = (state == JellyfinController.State.CRASHED
                || state == JellyfinController.State.CRASH_LOOP
                || state == JellyfinController.State.FAILED);
        String lastErr = controller.getLastError();
        boolean hasErrorMsg = (lastErr != null && !lastErr.trim().isEmpty()
                && state != JellyfinController.State.RUNNING
                && state != JellyfinController.State.STOPPED);

        if (state == JellyfinController.State.RUNNING) {
            errorCardDismissed = false;
            homeUi.setError(null);
            return;
        }

        if ((!isError && !hasErrorMsg) || errorCardDismissed) {
            homeUi.setError(null);
            return;
        }

        String errStr = (lastErr != null) ? lastErr : "";
        long freeMb = (controller != null) ? controller.getAvailableInternalStorageMb() : 500;
        boolean isStorageFull = (freeMb < 50)
                || errStr.toLowerCase(Locale.ROOT).contains("storage is full")
                || errStr.toLowerCase(Locale.ROOT).contains("disk is full")
                || errStr.toLowerCase(Locale.ROOT).contains("sqlite_full")
                || errStr.toLowerCase(Locale.ROOT).contains("enospc");

        String cat;
        String what;
        String why;
        String fix;

        if (isStorageFull) {
            cat = "CRITICAL: STORAGE FULL";
            what = "Device internal storage is completely exhausted (< 50 MB free).";
            why = "Jellyfin SQLite databases and server logs require disk space. Server launch and auto-restarts have been halted to prevent a continuous crash loop.";
            fix = "1. Tap CLEAR CACHE & FREE SPACE below to remove temporary transcode caches.\n2. Tap OPEN STORAGE SETTINGS to delete unused applications or media files.\n3. Relaunch server once at least 100 MB free space is available.";
        } else {

            if (errStr.contains("8096") || errStr.toLowerCase(Locale.ROOT).contains("port")) {
                cat = "PORT CONFLICT";
                what = "HTTP Port 8096 is already bound or in use.";
                why = "Another instance of Jellyfin or another network server on your phone is occupying TCP port 8096.";
                fix = "1. Tap RESTART SERVER to terminate stale process sockets.\n2. Verify no secondary background media servers are running.";
            } else if (state == JellyfinController.State.CRASH_LOOP || errStr.toLowerCase(Locale.ROOT).contains("crash loop")) {
                cat = "CRASH LOOP";
                what = "Server failed repeatedly during launch sequence.";
                why = "Consecutive crashes exceeded the safety threshold (3 retries). This typically points to corrupted configuration, damaged database, or native library mismatch.";
                fix = "1. Tap RESET CRASH LOOP to unlatch the server.\n2. Inspect terminal traces in the Logs tab.\n3. If database is corrupt, perform CLEAN REINSTALL in Settings.";
            } else if (errStr.toLowerCase(Locale.ROOT).contains("bootstrap") || errStr.toLowerCase(Locale.ROOT).contains("extract") || errStr.toLowerCase(Locale.ROOT).contains("runtime")) {
                cat = "RUNTIME INIT ERROR";
                what = "Jellyfin binary package initialization failed.";
                why = "Asset decompression or binary permission setup was interrupted. Device storage may be exhausted or file access restricted.";
                fix = "1. Ensure at least 1 GB free internal storage.\n2. Confirm Storage permission is ON in Settings.\n3. Tap REINSTALL RUNTIME to unpack clean binaries.";
            } else if (errStr.contains("139") || errStr.contains("137") || errStr.toLowerCase(Locale.ROOT).contains("sigkill") || errStr.toLowerCase(Locale.ROOT).contains("sigsegv")) {
                cat = "PROCESS KILLED";
                what = "Jellyfin engine process was killed by the operating system.";
                why = "Android Low Memory Killer (LMK) stopped the background process to reclaim memory, or a native library segmentation fault occurred.";
                fix = "1. Tap START SERVER to relaunch.\n2. Set Battery Optimization to UNRESTRICTED in Settings.\n3. Close heavy background apps before scanning large media libraries.";
            } else {
                cat = "STARTUP FAILURE";
                what = "Server process exited unexpectedly (" + state.name() + ").";
                why = (errStr.isEmpty()) ? "The Jellyfin daemon stopped without completing readiness handshake." : errStr;
                fix = "1. Tap START SERVER or RESTART SERVER to retry.\n2. Review the terminal output in the Logs tab.\n3. Verify Storage and Battery permissions in Settings.";
            }
        }

        {
            String logs = controller.getLogs();
            String logSnippet = "";
            if (logs != null && !logs.isEmpty()) {
                String[] lines = logs.split("\n");
                int start = Math.max(0, lines.length - 4);
                StringBuilder sb = new StringBuilder();
                for (int i = start; i < lines.length; i++) {
                    if (lines[i].trim().isEmpty()) continue;
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(lines[i].trim());
                }
                logSnippet = sb.toString();
            }
            String raw = "State: " + state.name() + (errStr.isEmpty() ? "" : "\nError: " + errStr) +
                    (logSnippet.isEmpty() ? "" : "\nLogs:\n" + logSnippet);
            homeUi.setError(new ErrorReport(cat, what, why, fix, raw, isStorageFull));
        }
    }

    private void copyDiagnosticsToClipboard() {
        StringBuilder diag = new StringBuilder();
        diag.append("Pocketfin Jellyfin Diagnostic Report\n");
        diag.append("App Version: ").append(com.termux.BuildConfig.VERSION_NAME).append(" (Build ").append(com.termux.BuildConfig.VERSION_CODE).append(")\n");
        RuntimeVersions.Versions installed = RuntimeVersions.getCurrent();
        diag.append("Jellyfin Core: ").append(installed.getJellyfin()).append(" ARM64\n");
        diag.append(".NET: ").append(installed.getDotnet()).append(", FFmpeg: ").append(installed.getFfmpeg()).append("\n");
        diag.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
        diag.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        if (controller != null) {
            diag.append("Server State: ").append(controller.getState().name()).append("\n");
            diag.append("Last Error: ").append(controller.getLastError()).append("\n");
            diag.append("\n--- Log Tail ---\n");
            String logs = controller.getLogs();
            if (logs != null && !logs.isEmpty()) {
                String[] lines = logs.split("\n");
                int start = Math.max(0, lines.length - 20);
                for (int i = start; i < lines.length; i++) {
                    diag.append(lines[i]).append("\n");
                }
            }
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Pocketfin Error Diagnostics", diag.toString()));
            Toast.makeText(this, "Diagnostic report copied to clipboard", Toast.LENGTH_SHORT).show();
        }
    }

    private void checkAndShowErrorPopup(JellyfinController.State state, String lastError) {
        if (state == JellyfinController.State.RUNNING || state == JellyfinController.State.STOPPED || state == JellyfinController.State.UNINITIALIZED) {
            hasShownErrorPopupForIncident = false;
            lastPoppedIncident = "";
            return;
        }

        boolean isCritical = (state == JellyfinController.State.CRASHED || state == JellyfinController.State.CRASH_LOOP || state == JellyfinController.State.FAILED);
        long freeMb = (controller != null) ? controller.getAvailableInternalStorageMb() : 500;
        boolean isStorageFull = (freeMb < 50) || (lastError != null && (lastError.toLowerCase(Locale.ROOT).contains("storage is full") || lastError.toLowerCase(Locale.ROOT).contains("disk is full") || lastError.toLowerCase(Locale.ROOT).contains("sqlite_full")));

        if (!isCritical && !isStorageFull) return;

        String incidentKey = state.name() + ":" + (lastError != null ? lastError : "") + ":" + (isStorageFull ? "storage" : "normal");
        if (hasShownErrorPopupForIncident && incidentKey.equals(lastPoppedIncident)) {
            return;
        }

        hasShownErrorPopupForIncident = true;
        lastPoppedIncident = incidentKey;

        showErrorPopupDialog(state, lastError, isStorageFull);
    }

    private void showErrorPopupDialog(JellyfinController.State state, String lastError, boolean isStorageFull) {
        if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) return;

        PocketfinDialog d = new PocketfinDialog(this);
        d.button("Dismiss");
        if (isStorageFull) {
            d.title("Storage full").subtitle("The phone has run out of space");
            d.text("Internal storage has less than 50 MB free. The server cannot safely write its database or logs, so automatic restart is off to prevent a crash loop.\n\nFree some space first.");
            d.button("Clear cache", ButtonKind.DANGER, this::showClearCacheConfirmation);
        } else {
            d.title("Server crashed").subtitle("State: " + state.name());
            String msg = (lastError != null && !lastError.isEmpty()) ? lastError : "The server process exited unexpectedly.";
            d.text(msg + "\n\nYou can copy a diagnostic report or send it to GitHub.");
            d.button("Copy report", ButtonKind.PRIMARY, this::copyDiagnosticsToClipboard);
        }
        d.show();
    }

    private void openStorageSettingsScreen() {
        Intent[] storageIntents = new Intent[] {
                new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS),
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))
        };
        for (Intent intent : storageIntents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return;
            } catch (Throwable ignored) {}
        }
    }

    private void updateStorageInfoText() {
        refreshStorageBar();
    }

    private void showCodecAuditDialog() {
        String report = TranscodingDiagnostics.generateDetailedAuditReport();
        PocketfinDialog d = new PocketfinDialog(this)
                .title("Codec audit report")
                .subtitle("Hardware MediaCodec and software support");
        for (BenchmarkSummary.Entry entry : BenchmarkSummary.audit(report)) {
            if (entry.heading) d.heading(entry.title);
            else d.row(entry.title, entry.detail);
        }
        d.button("Close");
        d.button("Copy report", ButtonKind.PRIMARY, () -> {
            ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cb != null) {
                cb.setPrimaryClip(ClipData.newPlainText("Codec Report", report));
                Toast.makeText(this, "Copied SoC codec report to clipboard", Toast.LENGTH_SHORT).show();
            }
        });
        d.show();
    }

    private void showClearCacheConfirmation() {
        PocketfinDialog d = new PocketfinDialog(this).title("Clear temporary cache?").subtitle("Free storage space safely");
        d.text("This removes temporary cache and FFmpeg transcode files only.\n\nYour Jellyfin server, libraries, accounts, media and settings are not deleted.");
        d.button("Cancel");
        d.button("Clear cache", ButtonKind.DANGER, this::executeSafeClearCache);
        d.show();
    }

    private void executeSafeClearCache() {
        new Thread(() -> {
            if (ServerStorage.isPlaying()) {
                runOnUiThread(() -> Toast.makeText(this,
                        "Something is playing. Try again when it has stopped.", Toast.LENGTH_LONG).show());
                return;
            }
            boolean allSuccess = true;
            File home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR;
            File jellyfinCache = new File(home, ".cache/jellyfin");
            File appCache = getCacheDir();

            // Strict allowlist: Only these subdirectories and disposable items may be cleared
            String[] allowedJellyfinSubdirs = {
                    "transcodes", "audiodb-album", "audiodb-artist",
                    "extracted-audio-images", "fanart-movies", "images",
                    "imagesbyname", "omdb"
            };

            try {
                String canonicalCache = jellyfinCache.getCanonicalPath();

                // Clear allowlisted Jellyfin cache subdirectories
                if (jellyfinCache.exists() && jellyfinCache.isDirectory()) {
                    for (String sub : allowedJellyfinSubdirs) {
                        File targetSub = new File(jellyfinCache, sub);
                        if (targetSub.exists()) {
                            String canonicalTarget = targetSub.getCanonicalPath();
                            // Strict boundary & path traversal check
                            if (canonicalTarget.startsWith(canonicalCache) && !canonicalTarget.equals(canonicalCache)) {
                                if (!deleteDirectoryRecursively(targetSub)) {
                                    allSuccess = false;
                                }
                            }
                        }
                    }
                }

                // Clear app-level cache
                if (appCache != null && appCache.exists()) {
                    File[] appFiles = appCache.listFiles();
                    if (appFiles != null) {
                        for (File f : appFiles) {
                            if (!deleteDirectoryRecursively(f)) {
                                allSuccess = false;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error executing safe cache clear: " + e.getMessage(), e);
                allSuccess = false;
            }

            final boolean finalSuccess = allSuccess;
            runOnUiThread(() -> {
                updateStorageInfoText();
                refreshStorageBar();
                if (finalSuccess) {
                    Toast.makeText(FishbowlActivity.this, "Cache cleared successfully.", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(FishbowlActivity.this, "Cache partially cleared. Some temporary files could not be removed.", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private boolean deleteDirectoryRecursively(File fileOrDir) {
        if (fileOrDir == null || !fileOrDir.exists()) return true;
        boolean success = true;
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteDirectoryRecursively(child)) {
                        success = false;
                    }
                }
            }
        }
        return fileOrDir.delete() && success;
    }

    private long getFolderSizeMB(File dir) {
        if (dir == null || !dir.exists()) return 0;
        long bytes = calculateDirSize(dir);
        return bytes / (1024 * 1024);
    }

    private long calculateDirSize(File dir) {
        if (dir == null || !dir.exists()) return 0;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && java.nio.file.Files.isSymbolicLink(dir.toPath())) {
                return 0;
            }
        } catch (Throwable ignored) {}
        if (dir.isFile()) return dir.length();
        String absPath = dir.getAbsolutePath();
        if (absPath.startsWith("/storage") || absPath.startsWith("/mnt") || absPath.contains("/PocketfinMedia")) {
            return 0;
        }
        File[] files = dir.listFiles();
        if (files == null) return 0;
        long size = 0;
        for (File f : files) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && java.nio.file.Files.isSymbolicLink(f.toPath())) {
                    continue;
                }
            } catch (Throwable ignored) {}
            String path = f.getAbsolutePath();
            if (path.startsWith("/storage") || path.startsWith("/mnt") || path.contains("/PocketfinMedia") || f.getName().equals("storage") || f.getName().equals("PocketfinMedia")) {
                continue;
            }
            if (f.isFile()) {
                size += f.length();
            } else if (f.isDirectory()) {
                size += calculateDirSize(f);
            }
        }
        return size;
    }


    private void showServerVersions() {
        List<ServerVersion> versions = new java.util.ArrayList<>();
        for (UpdateManager.ServiceVersionInfo svc : UpdateManager.getInstance(this).getUniversalServiceVersionMatrix()) {
            String badge = "jellyfin".equalsIgnoreCase(svc.serviceId) ? "Compatible"
                    : svc.updateAvailable ? "Update" : "Up to date";
            versions.add(new ServerVersion(svc.serviceId, svc.displayName, svc.installedVersion, svc.notes, badge));
        }
        settingsUi.setVersions(versions);
    }

    private void refreshRuntimeStatusUI() {
        // Installing or reinstalling changes what there is to read
        RuntimeVersions.refresh(this::showServerVersions);
        boolean initialized = JellyfinBootstrapper.isInitialized(this);
        String lastErr = JellyfinBootstrapper.getLastError();
        JellyfinController.State state = controller != null ? controller.getState() : JellyfinController.State.UNINITIALIZED;

        if (state == JellyfinController.State.INITIALIZING) {
            String step = controller.getBootstrapProgressMessage();
            int percent = controller.getBootstrapProgressPercent();
            String now = step == null || step.isEmpty() ? "" : step + " (" + percent + "%)\n";
            settingsUi.setRuntimeTitle("Installing the runtime");
            settingsUi.setRuntimeDetail(now + "Keep Pocketfin open until it finishes.");
            settingsUi.setRuntimeTone(RuntimeTone.BUSY);
        } else if (initialized) {
            settingsUi.setRuntimeTitle("Installed");
            settingsUi.setRuntimeDetail("The files the server needs are in place.");
            settingsUi.setRuntimeTone(RuntimeTone.OK);
        } else {
            String why = lastErr != null && !lastErr.isEmpty() ? lastErr : "Parts of the runtime are missing.";
            settingsUi.setRuntimeTitle("Not installed");
            settingsUi.setRuntimeDetail(why + "\nRetry setup or reinstall the runtime.");
            settingsUi.setRuntimeTone(RuntimeTone.FAILED);
        }

        boolean failed = (!initialized && state != JellyfinController.State.INITIALIZING && state != JellyfinController.State.STARTING);
        boolean busy = (state == JellyfinController.State.INITIALIZING || state == JellyfinController.State.STARTING || state == JellyfinController.State.STOPPING);

        settingsUi.setRetryVisible(failed);
        settingsUi.setRuntimeIdle(!busy);
    }

    private void showReinstallConfirmation() {
        PocketfinDialog d = new PocketfinDialog(this).title("Reinstall Pocketfin runtime?").subtitle("Fresh copy of the runtime files");
        d.text("This unpacks a fresh copy of the Pocketfin and FFmpeg runtime files.\n\nYour media libraries, user accounts, database and settings are NOT deleted.");
        d.button("Cancel");
        d.button("Reinstall", ButtonKind.PRIMARY, () -> AppLock.confirm(this, "Reinstall runtime",
                () -> backUpThen("Reinstall without a backup", () -> {
                    Toast.makeText(this, "Beginning clean runtime extraction...", Toast.LENGTH_SHORT).show();
                    controller.reinstallRuntime(this);
                })));
        d.show();
    }

    // -- State Rendering Logic (NO EMOJIS) --------------------------------------

    @Override
    public void onServerChanged(final JellyfinController.State state) {
        runOnUiThread(() -> renderCurrentState());
    }

    @Override
    public void onBootstrapProgress(final String message, final int percent) {
        runOnUiThread(() -> updateSetupProgressUI(message, percent));
    }

    private void updateSetupProgressUI(final String message, final int percent) {
        if (setupOverlayView == null) return;
        if (setupOverlayView.getVisibility() != View.VISIBLE && !JellyfinBootstrapper.isInitialized(this)) {
            setupOverlayView.setVisibility(View.VISIBLE);
            setChromeVisibilityForSetup(true);
            setupOverlayView.bringToFront();
        }

        setupUi.setFailed(false);
        setupUi.setInstalled(percent >= 100 && JellyfinBootstrapper.isInitialized(this));
        setupUi.setPercent(percent);
        setupUi.setDetail(message);
        setupUi.setDetailTone(Tone.MUTED);
        setupUi.setLog(message);

        // A failure is reported as 0%; the stage it happened in stays shown
        if (percent > 0 || JellyfinBootstrapper.getLastError() == null) setupUi.setStep(JellyfinBootstrapper.setupStep(percent, false));

        if (percent >= 100) {
            setupOverlayView.postDelayed(() -> {
                if (setupOverlayView != null && JellyfinBootstrapper.isInitialized(this)) {
                    isSetupOverlayManuallyOpened = false;
                    setupUi.setDismissVisible(false);
                    setupOverlayView.setVisibility(View.GONE);
                    setChromeVisibilityForSetup(false);
                    renderActiveTab();
                }
                renderCurrentState();
            }, 600);
        }
    }

    private void renderCurrentState() {
        if (controller == null) return;
        renderSetupOverlayState();
        JellyfinController.State state = controller.getState();
        JellyfinController.StartupStage stage = controller.getStartupStage();

        switch (state) {
            case RUNNING:
                homeUi.setStatus(ServerStatus.RUNNING);
                homeUi.setStatusTitle("Server running");
                break;
            case STARTING:
                homeUi.setStatus(ServerStatus.STARTING);
                homeUi.setStatusTitle("Starting server");
                break;
            case INITIALIZING:
                homeUi.setStatus(ServerStatus.STARTING);
                homeUi.setStatusTitle("Setting up");
                break;
            case STOPPING:
                homeUi.setStatus(ServerStatus.STOPPING);
                homeUi.setStatusTitle("Stopping server");
                break;
            case CRASHED:
            case FAILED:
                homeUi.setStatus(ServerStatus.FAILED);
                homeUi.setStatusTitle("Server failed");
                break;
            case CRASH_LOOP:
                homeUi.setStatus(ServerStatus.FAILED);
                homeUi.setStatusTitle("Crash loop");
                break;
            default:
                homeUi.setStatus(ServerStatus.STOPPED);
                homeUi.setStatusTitle("Server stopped");
                break;
        }
        if (setupOverlayView != null && setupOverlayView.getVisibility() == View.VISIBLE) {
            setChromeVisibilityForSetup(true);
        }
        renderStartupProgress(state, stage);

        // Real-Time Server Error Diagnosis Card
        updateErrorDiagnosticCard(state);
        checkAndShowErrorPopup(state, controller.getLastError());

        // Authoritative Readiness Guard for OPEN JELLYFIN WEB UI & START SERVER
        boolean isReady = (state == JellyfinController.State.RUNNING && stage == JellyfinController.StartupStage.READY);
        boolean busy = (state == JellyfinController.State.INITIALIZING || state == JellyfinController.State.STARTING || state == JellyfinController.State.STOPPING);
        boolean crashLoop = (state == JellyfinController.State.CRASH_LOOP);
        boolean failed = (state == JellyfinController.State.FAILED || state == JellyfinController.State.CRASHED);

        boolean running = state == JellyfinController.State.RUNNING;
        homeUi.setOpenVisible(running);
        homeUi.setOpenReady(isReady);

        boolean startEnabled = false;
        String startLabel;
        if (state == JellyfinController.State.STARTING || state == JellyfinController.State.INITIALIZING) {
            startLabel = "Starting server…";
        } else if (state == JellyfinController.State.STOPPING) {
            startLabel = "Stopping server…";
        } else if (crashLoop) {
            startLabel = "Server crashed";
        } else {
            startEnabled = true;
            startLabel = failed ? "Retry start"
                    : !JellyfinBootstrapper.isInitialized(this) ? "Set up" : "Start server";
        }
        homeUi.setStartLabel(startLabel);
        homeUi.setStartEnabled(startEnabled);
        homeUi.setStopEnabled(running);
        homeUi.setRestartEnabled(running);

        if (crashLoop) {
            boolean dbCorrupt = !BackupRestoreManager.isDatabaseHealthy(
                    new File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR, ".local/share/jellyfin/data/jellyfin.db"));
            homeUi.setResetCrashLabel(dbCorrupt ? "Repair database and restart" : "Reset crash loop and restart");
        } else {
            homeUi.setResetCrashLabel(null);
        }
        homeUi.setReinstallVisible(failed || !JellyfinBootstrapper.isInitialized(this));
        homeUi.setReinstallEnabled(!busy);

        // Refresh Settings Runtime Status if visible
        refreshRuntimeStatusUI();

        // Refresh live server health & resources
        refreshServerHealthUI();

        // Broadcast state change to Home Screen Widgets and Quick Settings Tile
        com.fishbowl.app.widget.FishbowlWidgetProvider.updateAllWidgetsLater(this);
        FishbowlQuickSettingsTileService.requestTileUpdate(this);
    }

    private void renderStartupProgress(JellyfinController.State state, JellyfinController.StartupStage stage) {
        boolean running = state == JellyfinController.State.RUNNING;
        boolean isStarting = (state == JellyfinController.State.INITIALIZING || state == JellyfinController.State.STARTING);
        long readyGraceMs = 1500;
        if (!running) {
            if (!isStarting) startupCompletedTimeMs = 0;
        } else if (stage == JellyfinController.StartupStage.READY && startupCompletedTimeMs == 0) {
            startupCompletedTimeMs = System.currentTimeMillis();
        }

        boolean isJustReady = running && stage == JellyfinController.StartupStage.READY
                && startupCompletedTimeMs > 0 && (System.currentTimeMillis() - startupCompletedTimeMs < readyGraceMs);

        if (isStarting || isJustReady) {
            String bMsg = controller.getBootstrapProgressMessage();
            int bPct = controller.getBootstrapProgressPercent();
            boolean initialized = JellyfinBootstrapper.isInitialized(this);
            boolean runtimeDone = initialized || bPct == 100 || running
                    || stage.ordinal() > JellyfinController.StartupStage.STARTING_RUNTIME.ordinal();
            String runtimeLabel = (bMsg != null && !bMsg.isEmpty()) ? bMsg + " (" + bPct + "%)"
                    : (initialized ? "Runtime environment ready" : "Starting runtime environment");

            List<StartupStep> steps = new java.util.ArrayList<>();
            steps.add(new StartupStep(runtimeLabel, runtimeDone, !runtimeDone
                    && (stage == JellyfinController.StartupStage.STARTING_RUNTIME || state == JellyfinController.State.INITIALIZING)));
            steps.add(startupStep("Launching the server", JellyfinController.StartupStage.LAUNCHING_SERVER, stage, running));
            steps.add(startupStep("Waiting for port 8096", JellyfinController.StartupStage.WAITING_FOR_SERVER, stage, running));
            steps.add(startupStep("Checking the database", JellyfinController.StartupStage.CHECKING_READINESS, stage, running));
            homeUi.setStartup(new Startup(isJustReady ? "Server ready" : "Starting…", isJustReady, steps));
        } else {
            homeUi.setStartup(null);
        }

        if (isStarting) {
            mainHandler.removeCallbacks(startupProgressPoller);
            mainHandler.postDelayed(startupProgressPoller, 500);
        } else if (isJustReady) {
            long remaining = readyGraceMs - (System.currentTimeMillis() - startupCompletedTimeMs);
            mainHandler.removeCallbacks(startupProgressPoller);
            mainHandler.postDelayed(startupProgressPoller, Math.max(100, remaining + 50));
        }
    }

    private static StartupStep startupStep(String label, JellyfinController.StartupStage step,
                                           JellyfinController.StartupStage stage, boolean running) {
        boolean done = running || stage.ordinal() > step.ordinal();
        return new StartupStep(label, done, !done && stage == step);
    }


    // -- Storage & Network Helpers ----------------------------------------------

    private volatile String cachedRawLanIp = null;
    private volatile String cachedRawTailscaleIp = null;
    private volatile boolean isScanningNetwork = false;

    private void updateLanAddressViews(String rawLan, String rawTailscale) {
        renderClientStreamingEndpoints(rawLan, rawTailscale);
    }

    private void refreshLanAddress() {
        // Fast path: instant render from in-memory cache with zero UI thread block
        updateLanAddressViews(cachedRawLanIp, cachedRawTailscaleIp);

        // Background asynchronous interface traversal
        if (!isScanningNetwork) {
            isScanningNetwork = true;
            bgExecutor.execute(() -> {
                try {
                    String rawLan = getRawLanIp();
                    String rawTailscale = getRawTailscaleIp();
                    cachedRawLanIp = rawLan;
                    cachedRawTailscaleIp = rawTailscale;
                    runOnUiThread(() -> updateLanAddressViews(rawLan, rawTailscale));
                } finally {
                    isScanningNetwork = false;
                }
            });
        }
    }

    public String getRawLanIp() {
        return NetworkUtils.getRawLanIp();
    }

    private String getLanAddress() {
        return NetworkUtils.getLanAddress();
    }

    public String getRawTailscaleIp() {
        return NetworkUtils.getRawTailscaleIp();
    }

    private String getTailscaleAddress() {
        return NetworkUtils.getTailscaleAddress();
    }

    private boolean isTailscaleIp(String ip) {
        return NetworkUtils.isTailscaleIp(ip);
    }

    private void setupNetworkMonitor() {
        if (networkCallback != null || connectivityReceiver != null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(@NonNull Network n) { runOnUiThread(() -> refreshLanAddress()); }
                    @Override public void onLost(@NonNull Network n) { runOnUiThread(() -> refreshLanAddress()); }
                    @Override public void onCapabilitiesChanged(@NonNull Network n, @NonNull NetworkCapabilities c) { runOnUiThread(() -> refreshLanAddress()); }
                };
                try {
                    NetworkRequest req = new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                            .build();
                    cm.registerNetworkCallback(req, networkCallback);
                } catch (Exception ignored) {}
            }
        } else {
            connectivityReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent intent) { refreshLanAddress(); }
            };
            registerReceiver(connectivityReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        }
    }

    private void teardownNetworkMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && networkCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                try { cm.unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
            }
            networkCallback = null;
        }
        if (connectivityReceiver != null) {
            try { unregisterReceiver(connectivityReceiver); } catch (Exception ignored) {}
            connectivityReceiver = null;
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 102);
            }
        }
    }

    private void requestStoragePermissionIfNeeded() {
        MediaStorageManager sm = MediaStorageManager.getInstance(this);
        if (!sm.hasStoragePermission()) {
            sm.requestStoragePermission(this);
        }
    }

    private void requestIgnoreBatteryOptimizationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                try {
                    Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                } catch (Exception ignored) {}
            }
        }
    }

    // -- Design Utilities -------------------------------------------------------




    private void applyButtonStyle(Button btn, String text, int bgColor, int textColor, boolean enabled) {
        if (btn == null) return;
        btn.setText(text);
        btn.setTextColor(textColor);
        btn.setEnabled(enabled);
        btn.setAlpha(1.0f);
        btn.setTextSize(12);
        btn.setLetterSpacing(0.06f);
        btn.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        btn.setAllCaps(true);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(0, 0, 0, 0);
        btn.setGravity(Gravity.CENTER);
        btn.setIncludeFontPadding(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            btn.setStateListAnimator(null);
        }

        int strokeColor = (bgColor == Color.WHITE) ? Color.WHITE : Color.TRANSPARENT;
        GradientDrawable defaultShape = createBorderedRoundedDrawable(bgColor, strokeColor, 0, dp(10));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            int rippleColor = (bgColor == Color.WHITE)
                    ? Color.argb(40, 0, 0, 0)
                    : Color.argb(40, 255, 255, 255);
            android.graphics.drawable.RippleDrawable ripple = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(rippleColor),
                    defaultShape,
                    null);
            btn.setBackground(ripple);
        } else {
            btn.setBackground(defaultShape);
        }
    }

    private void applyDockButtonStyle(Button btn, String text, int bgColor, int textColor, int iconRes, boolean enabled) {
        if (btn == null) return;
        btn.setTextColor(textColor);
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1.0f : 0.65f);
        btn.setTextSize(12);
        btn.setLetterSpacing(0.06f);
        btn.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(0, 0, 0, 0);
        btn.setGravity(Gravity.CENTER);
        btn.setIncludeFontPadding(false);
        btn.setAllCaps(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            btn.setStateListAnimator(null);
        }

        btn.setText(text.toUpperCase(Locale.US));
        btn.setCompoundDrawables(null, null, null, null);

        int strokeColor = (bgColor == Color.WHITE) ? Color.WHITE : Color.TRANSPARENT;
        GradientDrawable bgShape = createBorderedRoundedDrawable(
                bgColor,
                strokeColor,
                0,
                dp(10)
        );

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            int rippleColor = (bgColor == Color.WHITE)
                    ? Color.argb(40, 0, 0, 0)
                    : Color.argb(40, 255, 255, 255);
            android.graphics.drawable.RippleDrawable ripple = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(rippleColor),
                    bgShape,
                    null);
            btn.setBackground(ripple);
        } else {
            btn.setBackground(bgShape);
        }
    }

    private static class CenteredImageSpan extends ImageSpan {
        CenteredImageSpan(Drawable drawable) {
            super(drawable);
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            Drawable b = getDrawable();
            canvas.save();
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            int transY = (y + fm.descent + y + fm.ascent) / 2 - b.getBounds().bottom / 2;
            canvas.translate(x, transY);
            b.draw(canvas);
            canvas.restore();
        }
    }


    private GradientDrawable createBorderedRoundedDrawable(int bgColor, int borderColor, int strokeWidthPx, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setStroke(strokeWidthPx, borderColor);
        gd.setCornerRadius(radiusDp);
        return gd;
    }

    private int colorWithAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private final UpdateManager.UpdateListener updateListener = new UpdateManager.UpdateListener() {
        @Override
        public void onUpdateStateChanged(UpdateManager.State state) {
            refreshUpdateUI();
        }

        @Override
        public void onDownloadProgress(long bytesDownloaded, long totalBytes) {
            refreshUpdateProgress(bytesDownloaded, totalBytes);
        }
    };

    private void updateChannelSelectionUI() {
        settingsUi.setBeta(UpdateManager.CHANNEL_BETA.equals(UpdateManager.getInstance(this).getUpdateChannel(this)));
    }

    private void refreshUpdateUI() {
        UpdateManager manager = UpdateManager.getInstance(this);
        UpdateManager.State state = manager.getCurrentState();

        int currentCode = manager.getCurrentVersionCode(this);
        String installed = "Installed " + manager.getCurrentVersionName(this);
        String latest = "Pocketfin " + manager.getLatestVersionName();
        boolean newer = manager.getLatestVersionCode() > currentCode;

        updateChannelSelectionUI();
        updateAction = null;
        forceDownloadAction = null;
        settingsUi.setForceDownloadButton(null);
        settingsUi.setUpdateButton(null);
        settingsUi.setUpdateNotes(newer ? manager.getLatestReleaseNotes() : "");

        switch (state) {
            case IDLE:
                showUpdate(UpdatePhase.IDLE, "Check for updates", installed);
                offerUpdate("Check for updates", () -> manager.checkForUpdates(this, true));
                break;
            case CHECKING:
                showUpdate(UpdatePhase.CHECKING, "Checking\u2026", installed);
                break;
            case UP_TO_DATE:
                showUpdate(UpdatePhase.IDLE, "You're up to date",
                        manager.getLatestVersionCode() > 0 && currentCode > manager.getLatestVersionCode()
                                ? installed + ", newer than the latest release" : installed);
                offerUpdate("Check for updates", () -> manager.checkForUpdates(this, true));
                if (!manager.getApkUrl().isEmpty()) {
                    settingsUi.setForceDownloadButton("Download " + manager.getLatestVersionName() + " again");
                    forceDownloadAction = () -> manager.startDownload(this);
                }
                break;
            case UPDATE_AVAILABLE:
                showUpdate(UpdatePhase.IDLE, latest, "Update available. " + installed);
                offerUpdate("Download update", () -> {
                    // The address is not kept when the app is closed, so ask GitHub for it again
                    if (manager.getApkUrl().isEmpty()) manager.checkForUpdates(this, true);
                    else manager.startDownload(this);
                });
                break;
            case DOWNLOADING:
                showUpdate(UpdatePhase.DOWNLOADING, latest, "Downloading. You can leave this screen");
                refreshUpdateProgress(manager.getDownloadedBytes(), manager.getTotalApkSize());
                break;
            case VERIFYING:
                showUpdate(UpdatePhase.VERIFYING, latest, "Checking the download");
                break;
            case DOWNLOAD_COMPLETE:
            case VERIFICATION_SUCCESSFUL:
                showUpdate(UpdatePhase.IDLE, latest, "Downloaded and checked. Ready to install");
                offerUpdate("Install update", () -> manager.installUpdate(this));
                break;
            case PERMISSION_REQUIRED:
                showUpdate(UpdatePhase.IDLE, latest, "Allow Pocketfin to install apps, then come back");
                offerUpdate("Open settings", () -> manager.openInstallPermissionSettings(this));
                break;
            case VERIFICATION_FAILED:
                showUpdate(UpdatePhase.ERROR, "Couldn't verify the update",
                        manager.getFailureReason().isEmpty()
                                ? "The downloaded file was not right" : manager.getFailureReason());
                offerUpdate("Download again", () -> manager.startDownload(this));
                break;
            case DOWNLOAD_FAILED:
                showUpdate(UpdatePhase.ERROR, "Download failed", "Check the connection and try again");
                offerUpdate("Try again", () -> manager.startDownload(this));
                break;
            case NETWORK_UNAVAILABLE:
                showUpdate(UpdatePhase.ERROR, "Couldn't reach GitHub", "Check the connection, or try again later");
                offerUpdate("Try again", () -> manager.checkForUpdates(this, true));
                break;
            case RELEASE_UNAVAILABLE:
                showUpdate(UpdatePhase.IDLE, "No releases found", "Nothing is published on this channel");
                offerUpdate("Check again", () -> manager.checkForUpdates(this, true));
                break;
        }
    }

    private void showUpdate(UpdatePhase phase, String title, String detail) {
        settingsUi.setUpdatePhase(phase);
        settingsUi.setUpdateTitle(title);
        settingsUi.setUpdateDetail(detail);
    }

    private void offerUpdate(String label, Runnable action) {
        settingsUi.setUpdateButton(label);
        updateAction = action;
    }

    private void refreshUpdateProgress(long downloaded, long total) {
        settingsUi.setUpdateProgress(total > 0 ? Math.min(1f, (float) downloaded / total) : 0f);
        long mb = 1024 * 1024;
        settingsUi.setUpdateSize(total > 0 ? downloaded / mb + " of " + total / mb + " MB" : "");
    }

    private String readFirstLine(File f) {
        if (!f.exists()) return "";
        try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f))) {
            String line = br.readLine();
            return line != null ? line.trim() : "";
        } catch (Throwable t) {
            return "";
        }
    }
}
