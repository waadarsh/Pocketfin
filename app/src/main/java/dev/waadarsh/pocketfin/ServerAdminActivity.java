package dev.waadarsh.pocketfin;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import dev.waadarsh.pocketfin.ui.AdminActions;
import dev.waadarsh.pocketfin.ui.AdminPage;
import dev.waadarsh.pocketfin.ui.AdminStage;
import dev.waadarsh.pocketfin.ui.AdminUi;
import dev.waadarsh.pocketfin.ui.AdminViews;
import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.CountRow;
import dev.waadarsh.pocketfin.ui.DeviceRow;
import dev.waadarsh.pocketfin.ui.FormatsChart;
import dev.waadarsh.pocketfin.ui.PlayAction;
import dev.waadarsh.pocketfin.ui.PlaysChart;
import dev.waadarsh.pocketfin.ui.DiskRow;
import dev.waadarsh.pocketfin.ui.FieldBlock;
import dev.waadarsh.pocketfin.ui.FolderRow;
import dev.waadarsh.pocketfin.ui.JobRow;
import dev.waadarsh.pocketfin.ui.LibraryRow;
import dev.waadarsh.pocketfin.ui.LogRow;
import dev.waadarsh.pocketfin.ui.PlayingRow;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;
import dev.waadarsh.pocketfin.ui.PocketfinDialogKt;
import dev.waadarsh.pocketfin.ui.SeenRow;
import dev.waadarsh.pocketfin.ui.Tone;
import dev.waadarsh.pocketfin.ui.UserRow;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Runs the server from Pocketfin: first-time setup, libraries, the dashboard and users, all through
 * the server's own API.
 */
public final class ServerAdminActivity extends AppCompatActivity implements AdminActions {

    private static final String[] TYPE_NAMES = {"Movies", "Shows", "Music", "Videos", "Mixed"};
    private static final String[] TYPES = {"movies", "tvshows", "music", "homevideos", "mixed"};
    private static final String[][] OPTIONS = {
            {"Enabled", "Show this library", "Off hides it and stops scanning it"},
            {"EnableRealtimeMonitor", "Watch for new files", "Adds files as they arrive"},
            {"SaveLocalMetadata", "Save artwork beside the files", "Writes into your media folders"},
            {"EnableEmbeddedTitles", "Use titles inside the files", ""},
            {"EnableChapterImageExtraction", "Chapter images", "Heavy work for the phone"},
            {"EnableTrickplayImageExtraction", "Seek preview images", "Heavy work for the phone"},
    };
    private static final long TICK_MS = 5000;
    private static final String EXTRA_PAGE = "page";

    /** Opens these screens at a tab, from which back leaves them. */
    public static Intent open(Context context, AdminPage page) {
        return new Intent(context, ServerAdminActivity.class).putExtra(EXTRA_PAGE, page.name());
    }

    final AdminUi ui = new AdminUi();
    private final ServerSettingsScreen settings = new ServerSettingsScreen(this);
    private RecentPosters posters;
    private final ServerAsk asker = new ServerAsk(this);
    private final ServerItemsScreen itemsScreen = new ServerItemsScreen(this, asker);
    private final ServerSourcesScreen sourcesScreen = new ServerSourcesScreen(this, asker);
    private final ServerPlayControl playControl = new ServerPlayControl(this);
    private final ServerUserLimitsScreen userLimitsScreen = new ServerUserLimitsScreen(this, asker);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile LiveSocket socket;
    private volatile boolean resumed;
    private int ticks;

    private List<ServerData.Library> libraries = new ArrayList<>();
    private List<ServerData.User> users = new ArrayList<>();
    private List<ServerData.Device> devices = new ArrayList<>();
    private static final int PAGE = 500;
    /** Kept between visits to this screen. */
    private static volatile FormatsChart formats;
    private static volatile String formatsFor;

    /** What the folder being picked is for: kept in case Android ends the activity meanwhile. */
    private Bundle picking = new Bundle();

    private final ActivityResultLauncher<Intent> folderPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                Uri tree = result.getData().getData();
                if (tree != null) folderPicked(tree);
            });

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            ticks++;
            LiveSocket live = socket;
            if (ui.getStage() == AdminStage.READY) {
                if (live == null) {
                    listen();
                    reload();
                } else if (ticks % 6 == 0) {
                    sender.execute(() -> keepAlive(live));
                    reload();
                }
            }
            main.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null && state.getBundle("picking") != null) picking = state.getBundle("picking");
        String asked = getIntent().getStringExtra(EXTRA_PAGE);
        if (asked != null) ui.setStart(AdminPage.valueOf(asked));
        ui.setPage(state == null ? ui.getStart()
                : AdminPage.valueOf(state.getString("page", ui.getStart().name())));
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(!PocketfinDialogKt.systemIsDark());
        bars.setAppearanceLightNavigationBars(!PocketfinDialogKt.systemIsDark());
        posters = RecentPosters.create(this);
        ui.setWebClientOff(!WebClient.isOn(this));
        setContentView(AdminViews.admin(this, ui, this));
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBundle("picking", picking);
        state.putString("page", ui.getPage().name());
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        refresh();
        main.postDelayed(tick, TICK_MS);
    }

    @Override
    protected void onPause() {
        resumed = false;
        main.removeCallbacks(tick);
        LiveSocket live = socket;
        socket = null;
        ui.setLive(false);
        if (live != null) sender.execute(live::close);
        super.onPause();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (posters != null && level >= TRIM_MEMORY_UI_HIDDEN) posters.trim();
    }

    @Override
    protected void onDestroy() {
        posters.close();
        itemsScreen.dismiss();
        sourcesScreen.dismiss();
        asker.close();
        playControl.close();
        worker.shutdown();
        sender.shutdown();
        super.onDestroy();
    }

    /** Runs on the screen's reading thread. */
    void background(Runnable action) {
        worker.execute(action);
    }

    /** Runs on the main thread, unless the screen has gone. */
    void onUi(Runnable action) {
        main.post(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    // Where the server stands

    private void refresh() {
        worker.execute(() -> {
            AdminStage stage;
            try {
                if (!ServerApi.setupDone(new ServerApi(null).get("/System/Info/Public"))) {
                    stage = AdminStage.SETUP;
                } else {
                    stage = AdminKey.load(this) == null ? AdminStage.SIGN_IN : AdminStage.READY;
                }
            } catch (IOException | JSONException e) {
                stage = AdminStage.OFF;
            }
            AdminStage found = stage;
            onUi(() -> {
                ui.setStage(found);
                // A server that stopped, or wants signing in to again, shows nothing of what it had
                if (found != AdminStage.READY) posters.update(false, false, ui::setPosters);
                if (found == AdminStage.READY) {
                    reload();
                    if (socket == null && resumed) listen();
                }
            });
        });
    }

    interface Work {
        void run(ServerApi api) throws IOException, JSONException;
    }

    /** Asks the server with the stored key; a key it no longer takes is forgotten. */
    private void withKey(Work work, Consumer<String> failed) {
        worker.execute(() -> {
            String key = AdminKey.load(this);
            if (key == null) return;
            try {
                work.run(new ServerApi(key));
            } catch (ServerApi.Refused e) {
                if (e.code == 401) {
                    AdminKey.clear(this);
                    onUi(() -> ui.setStage(AdminStage.SIGN_IN));
                } else if (failed != null) {
                    onUi(() -> failed.accept(e.getMessage()));
                }
            } catch (IOException | JSONException e) {
                if (failed != null) onUi(() -> failed.accept(e.getMessage()));
            }
        });
    }

    /** Makes one change and shows the page again as the server now has it. */
    void change(Work work) {
        withKey(api -> {
            work.run(api);
            formats = null;
            onUi(() -> {
                Toast.makeText(this, "Done", Toast.LENGTH_SHORT).show();
                reload();
            });
        }, message -> {
            notice("The server did not do that", message);
            reload();
        });
    }

    void notice(String title, String text) {
        PocketfinDialog d = new PocketfinDialog(this).title(title);
        d.text(text == null ? "" : text);
        d.button("Close", ButtonKind.PRIMARY, null);
        d.show();
    }

    /** Asks "are you sure"; for what can be set up again. */
    void confirm(String title, String text, String button, Runnable action) {
        ask(title, text, button, action);
    }

    /** As {@link #confirm}, then the screen lock: for what erases something or lets someone in. */
    void confirmLocked(String title, String text, String button, Runnable action) {
        ask(title, text, button, () -> AppLock.confirm(this, title, action));
    }

    private void ask(String title, String text, String button, Runnable action) {
        PocketfinDialog d = new PocketfinDialog(this).title(title);
        d.text(text);
        d.button("Cancel");
        d.button(button, ButtonKind.DANGER, action);
        d.show();
    }

    // Reading

    private void reload() {
        switch (ui.getPage()) {
            case DASHBOARD:
                loadDashboard();
                break;
            case LIBRARIES:
                withKey(api -> {
                    List<ServerData.Library> found = readLibraries(api);
                    List<LibraryRow> rows = libraryRows(found);
                    onUi(() -> {
                        libraries = found;
                        ui.setLibraries(rows);
                    });
                }, null);
                break;
            case USERS:
                withKey(api -> {
                    List<ServerData.Library> found = readLibraries(api);
                    List<ServerData.User> people = ServerData.users(new JSONArray(api.get("/Users")));
                    boolean codes = "true".equals(api.get("/QuickConnect/Enabled").trim());
                    List<ServerData.Device> signedIn = ServerData.devices(new JSONObject(api.get("/Devices")));
                    onUi(() -> {
                        libraries = found;
                        users = people;
                        devices = signedIn;
                        ui.setUsers(userRows(people, found));
                        ui.setQuickConnect(codes);
                        ui.setDevices(deviceRows(signedIn));
                    });
                }, null);
                break;
            case SERVER:
                withKey(api -> settings.load(api, AdminKey.load(this)), null);
                break;
        }
    }

    private static List<ServerData.Library> readLibraries(ServerApi api) throws IOException, JSONException {
        return ServerData.libraries(new JSONArray(api.get("/Library/VirtualFolders")));
    }

    private static List<LibraryRow> libraryRows(List<ServerData.Library> libraries) {
        List<LibraryRow> rows = new ArrayList<>();
        for (ServerData.Library library : libraries) {
            List<FolderRow> folders = new ArrayList<>();
            for (String path : library.folders) {
                folders.add(new FolderRow(path, !new File(path).isDirectory(),
                        path.startsWith("/storage/") && !path.startsWith("/storage/emulated/")));
            }
            rows.add(new LibraryRow(library.name, typeName(library.type), folders));
        }
        return rows;
    }

    private static String typeName(String type) {
        for (int i = 0; i < TYPES.length; i++) {
            if (TYPES[i].equals(type)) return TYPE_NAMES[i];
        }
        return type.isEmpty() ? "Mixed" : type;
    }

    private static List<UserRow> userRows(List<ServerData.User> users, List<ServerData.Library> libraries) {
        List<UserRow> rows = new ArrayList<>();
        Instant now = Instant.now();
        for (ServerData.User user : users) {
            String sees = user.allLibraries ? "all libraries"
                    : user.libraryIds.size() + " of " + libraries.size() + " libraries";
            String detail = (user.admin ? "Administrator, " : "") + "sees " + sees
                    + (user.hasPassword ? "" : ", no password")
                    + (user.policy.optBoolean("IsDisabled") ? ", turned off" : "")
                    + "\nLast active " + ServerData.ago(user.lastActivity, now);
            // The server keeps at least one administrator
            rows.add(new UserRow(user.id, user.name, detail, !ServerData.lastAdmin(users, user)));
        }
        return rows;
    }

    private static List<DeviceRow> deviceRows(List<ServerData.Device> devices) {
        List<DeviceRow> rows = new ArrayList<>();
        Instant now = Instant.now();
        for (ServerData.Device device : devices) {
            rows.add(new DeviceRow(device.id, device.name, device.app, device.user,
                    ServerData.minutesAgo(device.lastActivity, now),
                    ServerData.ago(device.lastActivity, now), device.own));
        }
        return rows;
    }

    private void loadDashboard() {
        posters.update(true, true, ui::setPosters);
        withKey(api -> {
            try {
                readDashboard(api);
                onUi(() -> ui.setUnread(false));
            } catch (IOException | JSONException e) {
                // A refusal is still an answer
                boolean answered = !(e instanceof IOException) || e instanceof ServerApi.Refused;
                onUi(() -> {
                    ui.setAnswering(answered);
                    ui.setUnread(true);
                });
                throw e;
            }
        }, null);
    }

    private void readDashboard(ServerApi api) throws IOException, JSONException {
        showPlaying(new JSONArray(api.get("/Sessions?activeWithinSeconds=960")));
        onUi(() -> ui.setAnswering(true));
        showJobs(new JSONArray(api.get("/ScheduledTasks")));
        showLog(api);
        List<ServerData.User> people = ServerData.users(new JSONArray(api.get("/Users")));
        List<SeenRow> seen = new ArrayList<>();
        Instant now = Instant.now();
        String admin = null;
        for (ServerData.User user : people) {
            seen.add(new SeenRow(user.name, ServerData.ago(user.lastActivity, now)));
            if (admin == null && user.admin) admin = user.id;
        }
        onUi(() -> ui.setSeen(seen));

        JSONObject totals = new JSONObject(api.get("/Items/Counts"));
        List<CountRow> counts = new ArrayList<>();
        String[][] kinds = {{"MovieCount", "Movies"}, {"SeriesCount", "Series"}, {"EpisodeCount", "Episodes"},
                {"SongCount", "Songs"}, {"AlbumCount", "Albums"}, {"BookCount", "Books"}};
        for (String[] kind : kinds) {
            if (totals.optInt(kind[0]) > 0) counts.add(new CountRow(kind[1], totals.optInt(kind[0])));
        }
        onUi(() -> ui.setCounts(counts));

        List<DiskRow> disks = new ArrayList<>();
        for (ServerData.Disk disk : ServerData.disks(new JSONObject(api.get("/System/Info/Storage")))) {
            long size = disk.used + disk.free;
            boolean known = disk.used >= 0 && disk.free >= 0 && size > 0;
            disks.add(new DiskRow(disk.library + ": " + disk.path,
                    known ? MediaStorageManager.formatBytes(disk.free) + " free of "
                            + MediaStorageManager.formatBytes(size) : "Size not known",
                    known ? (float) disk.used / size : null));
        }
        onUi(() -> ui.setDisks(disks));

        // Last, as these two read the most
        if (admin != null) {
            showPlays(api, admin);
            showFormats(api, admin, totals.toString());
        }
    }

    private void showPlays(ServerApi api, String admin) throws IOException, JSONException {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        String since = PlayStats.since(today, zone).toString();
        PlayStats.Plays plays = new PlayStats.Plays();
        for (int start = 0; ; start += PAGE) {
            JSONArray entries = new JSONObject(api.get(ServerApi.query("/System/ActivityLog/Entries",
                    "startIndex", String.valueOf(start), "limit", String.valueOf(PAGE), "minDate", since)))
                    .getJSONArray("Items");
            PlayStats.add(plays, entries, today, zone);
            if (entries.length() < PAGE) break;
        }
        List<String> ids = new ArrayList<>(plays.byItem.keySet());
        JSONArray items = new JSONArray();
        for (int start = 0; start < ids.size(); start += 100) {
            JSONArray found = new JSONObject(api.get(ServerApi.query("/Items", "userId", admin, "ids",
                    String.join(",", ids.subList(start, Math.min(start + 100, ids.size()))))))
                    .getJSONArray("Items");
            for (int i = 0; i < found.length(); i++) items.put(found.getJSONObject(i));
        }

        DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault());
        List<String> days = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (int i = 0; i < PlayStats.DAYS; i++) {
            days.add(today.minusDays(PlayStats.DAYS - 1 - i).format(format));
            counts.add(plays.perDay[i]);
        }
        PlaysChart chart = new PlaysChart(days, counts, chartRows(PlayStats.byTitle(plays, items), 8),
                PlayStats.lastWeek(plays), PlayStats.weekBefore(plays, today));
        onUi(() -> ui.setPlays(chart));
    }

    /** Reading every video's streams is heavy, so it is kept until the library's totals change. */
    private void showFormats(ServerApi api, String admin, String totals) throws IOException, JSONException {
        FormatsChart chart = formats;
        if (chart == null || !totals.equals(formatsFor)) {
            PlayStats.Formats found = new PlayStats.Formats();
            for (int start = 0; ; start += PAGE) {
                JSONArray items = new JSONObject(api.get(ServerApi.query("/Items", "userId", admin,
                        "recursive", "true", "includeItemTypes", "Movie,Episode,Video,MusicVideo",
                        "fields", "MediaStreams", "enableImages", "false",
                        "startIndex", String.valueOf(start), "limit", String.valueOf(PAGE))))
                        .getJSONArray("Items");
                PlayStats.addVideos(found, items);
                if (items.length() < PAGE) break;
            }
            chart = new FormatsChart(chartRows(found.resolutions, 6), chartRows(found.codecs, 6));
            formats = chart;
            formatsFor = totals;
        }
        FormatsChart shown = chart;
        onUi(() -> ui.setFormats(shown));
    }

    private static List<CountRow> chartRows(Map<String, Integer> counts, int limit) {
        List<CountRow> rows = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : PlayStats.top(counts, limit)) {
            rows.add(new CountRow(entry.getKey(), entry.getValue()));
        }
        return rows;
    }

    void showPlaying(JSONArray sessions) throws JSONException {
        List<PlayingRow> rows = new ArrayList<>();
        for (ServerData.Playing now : ServerData.playing(sessions)) {
            rows.add(new PlayingRow(now.title, now.who + " on " + now.device + (now.paused ? ", paused" : ""),
                    now.progress, now.method, now.reasons, now.sessionId, now.deviceName, now.paused,
                    now.controllable, now.takesMessages));
        }
        onUi(() -> ui.setPlaying(rows));
        DeviceChecks.record(this, sessions);
    }

    private void showJobs(JSONArray tasks) throws JSONException {
        List<JobRow> rows = new ArrayList<>();
        for (ServerData.Job job : ServerData.jobs(tasks)) {
            rows.add(new JobRow(job.id, job.name, job.running, job.progress, job.lastResult,
                    "RefreshLibrary".equals(job.key)));
        }
        onUi(() -> ui.setJobs(rows));
    }

    private void showLog(ServerApi api) throws IOException, JSONException {
        List<LogRow> rows = new ArrayList<>();
        Instant now = Instant.now();
        for (ServerData.Entry entry : ServerData.log(new JSONObject(api.get("/System/ActivityLog/Entries?limit=20")))) {
            rows.add(new LogRow(entry.text, ServerData.ago(entry.date, now), entry.bad));
        }
        onUi(() -> ui.setLog(rows));
    }

    // Live updates

    private void listen() {
        String key = AdminKey.load(this);
        if (key == null) return;
        LiveSocket live = new LiveSocket();
        socket = live;
        new Thread(() -> {
            try {
                String[] start = {
                        LiveSocket.message("SessionsStart", "0,1500"),
                        LiveSocket.message("ScheduledTasksInfoStart", "0,1500"),
                        LiveSocket.message("ActivityLogEntryStart", "0,1500"),
                };
                live.listen(key, start, message -> received(live, message));
            } catch (IOException | JSONException e) {
                // The next tick reads the pages the ordinary way and connects again
            } finally {
                main.post(() -> {
                    if (socket == live) {
                        socket = null;
                        ui.setLive(false);
                    }
                });
            }
        }, "pocketfin-live").start();
    }

    private void received(LiveSocket live, JSONObject message) {
        onUi(() -> {
            if (socket == live) ui.setLive(true);
        });
        try {
            switch (message.optString("MessageType")) {
                case "Sessions":
                    showPlaying(message.getJSONArray("Data"));
                    break;
                case "ScheduledTasksInfo":
                    showJobs(message.getJSONArray("Data"));
                    break;
                case "ActivityLogEntry":
                    onUi(() -> withKey(this::showLog, null));
                    break;
                case "ForceKeepAlive":
                    keepAlive(live);
                    break;
                default:
                    break;
            }
        } catch (JSONException e) {
            // A message in another shape is skipped; the pages are read again shortly
        }
    }

    private void keepAlive(LiveSocket live) {
        try {
            live.send(LiveSocket.message("KeepAlive", null));
        } catch (IOException | JSONException e) {
            live.close();
        }
    }

    // Actions

    @Override
    public void close() {
        finish();
    }

    @Override
    public void retry() {
        ui.setStage(AdminStage.LOADING);
        refresh();
    }

    @Override
    public void openPage(AdminPage page) {
        ui.setPage(page);
        reload();
    }

    @Override
    public void controlPlaying(PlayingRow row, PlayAction action) {
        playControl.run(row, action);
    }

    @Override
    public void runTask(String id, boolean run) {
        withKey(api -> api.send(ServerApi.runTask(id, run)), message -> notice("Task not changed", message));
    }

    @Override
    public void signIn() {
        worker.execute(() -> {
            String name = "";
            for (JellyfinAccountManager.JellyfinUser user : JellyfinAccountManager.getRegisteredUsers(this)) {
                if (user.isAdmin) {
                    name = user.username;
                    break;
                }
            }
            String known = name;
            onUi(() -> askToSignIn(known, null));
        });
    }

    private void askToSignIn(String name, String problem) {
        PocketfinDialog d = new PocketfinDialog(this).title("Sign in to your server");
        if (problem != null) d.text(problem, Tone.BAD);
        FieldBlock user = d.field("Administrator name", name);
        FieldBlock password = d.field("Password");
        password.setSecret(true);
        d.button("Cancel");
        d.button("Sign in", ButtonKind.PRIMARY, () -> takeKey(user.getValue().trim(), password.getValue()));
        d.show();
    }

    private void takeKey(String name, String password) {
        ui.setStage(AdminStage.LOADING);
        worker.execute(() -> {
            String problem = null;
            try {
                if (!AdminKey.save(this, ServerApi.fetchKey(name, password))) {
                    problem = "This phone could not store the key.";
                }
            } catch (ServerApi.Refused e) {
                problem = e.code == 401 ? "Wrong name or password." : e.getMessage();
            } catch (IOException | JSONException e) {
                problem = e.getMessage();
            }
            String failed = problem;
            onUi(() -> {
                refresh();
                if (failed != null) askToSignIn(name, failed);
            });
        });
    }

    @Override
    public void setUpServer() {
        askToSetUp("", null);
    }

    private void askToSetUp(String name, String problem) {
        PocketfinDialog d = new PocketfinDialog(this).title("Set up your server")
                .subtitle("The administrator account. Write the password down: it is not kept by Pocketfin.");
        if (problem != null) d.text(problem, Tone.BAD);
        FieldBlock user = d.field("Name", name);
        FieldBlock password = d.field("Password");
        password.setSecret(true);
        FieldBlock again = d.field("Password again");
        again.setSecret(true);
        d.button("Cancel");
        d.button("Create", ButtonKind.PRIMARY, () -> {
            String chosen = user.getValue().trim();
            if (chosen.isEmpty() || password.getValue().trim().isEmpty()) {
                askToSetUp(chosen, "Enter a name and a password.");
            } else if (!password.getValue().equals(again.getValue())) {
                askToSetUp(chosen, "The passwords differ.");
            } else {
                String secret = password.getValue();
                settings.askForSetup(setup -> finishSetup(chosen, secret, setup));
            }
        });
        d.show();
    }

    private void finishSetup(String name, String password, ServerSettingsScreen.Setup setup) {
        ui.setStage(AdminStage.LOADING);
        worker.execute(() -> {
            String problem = null;
            try {
                ServerApi api = new ServerApi(null);
                ServerApi.finishSetup(api::send, name, password, setup.serverName, setup.language, setup.country);
                if (!AdminKey.save(this, ServerApi.fetchKey(name, password))) {
                    problem = "This phone could not store the key.";
                }
            } catch (ServerApi.Refused e) {
                problem = e.code == 401
                        ? "An earlier try had already set a password. Sign in with that one." : e.getMessage();
            } catch (IOException | JSONException e) {
                problem = e.getMessage();
            }
            String failed = problem;
            onUi(() -> {
                ui.setPage(AdminPage.LIBRARIES);
                refresh();
                if (failed != null) notice("Setup did not finish", failed);
                // A new server has nothing to show until it has a library
                else addLibrary();
            });
        });
    }

    // The Server page

    @Override
    public void renameServer() {
        settings.renameServer();
    }

    @Override
    public void metadataLanguage() {
        settings.metadataLanguage();
    }

    @Override
    public void metadataCountry() {
        settings.metadataCountry();
    }

    @Override
    public void setQuickConnect(boolean on) {
        settings.setQuickConnect(on);
    }

    @Override
    public void setWebClient(boolean on) {
        settings.setWebClient(on);
    }

    @Override
    public void newApiKey() {
        settings.newApiKey();
    }

    @Override
    public void copyApiKey(String token) {
        settings.copyApiKey(token);
    }

    @Override
    public void revokeApiKey(String token) {
        settings.revokeApiKey(token);
    }

    @Override
    public void userPermissions(String id) {
        ServerData.User user = user(id);
        if (user == null) return;
        settings.userPermissions(user, ServerData.lastAdmin(users, user));
    }

    @Override
    public void userLimits(String id) {
        ServerData.User user = user(id);
        if (user != null) userLimitsScreen.limits(user);
    }

    @Override
    public void userParental(String id) {
        ServerData.User user = user(id);
        if (user != null) userLimitsScreen.parental(user);
    }

    // Libraries

    @Override
    public void addLibrary() {
        PocketfinDialog d = new PocketfinDialog(this).title("Add library");
        FieldBlock name = d.field("Name");
        int[] type = {0};
        d.choice(TYPE_NAMES, 0, picked -> type[0] = picked);
        d.button("Cancel");
        d.button("Choose folder", ButtonKind.PRIMARY, () -> {
            String chosen = name.getValue().trim();
            if (chosen.isEmpty()) chosen = TYPE_NAMES[type[0]];
            Bundle wanted = new Bundle();
            wanted.putString("new", chosen);
            wanted.putString("type", TYPES[type[0]]);
            pick(wanted);
        });
        d.show();
    }

    @Override
    public void addFolder(String library) {
        Bundle wanted = new Bundle();
        wanted.putString("add", library);
        pick(wanted);
    }

    @Override
    public void moveFolder(String library, String path) {
        confirm("Replace this folder?", path + "\n\nIf its drive is only unplugged, cancel and plug it back in. "
                        + "Once you choose another folder, " + library + " stops using this one. "
                        + "No files are deleted.",
                "Choose folder", () -> {
                    Bundle wanted = new Bundle();
                    wanted.putString("add", library);
                    wanted.putString("replacing", path);
                    pick(wanted);
                });
    }

    private void pick(Bundle wanted) {
        picking = wanted;
        folderPicker.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE));
    }

    private void folderPicked(Uri tree) {
        String resolved = StorageDriveHelper.resolveTreeUriToPath(this, tree);
        String[] files = resolved == null ? null : new File(resolved).list();
        if (files == null) {
            notice("That folder cannot be used", "Jellyfin reads folders on this phone or on a drive plugged "
                    + "into it, and Pocketfin needs access to all files. Cloud folders do not work.");
            return;
        }
        String path = StorageDriveHelper.normalizeStoragePath(resolved);
        String library = picking.getString("add");
        String replacing = picking.getString("replacing");
        String newName = picking.getString("new");
        String type = picking.getString("type");
        if (newName != null) {
            change(api -> api.send(ServerApi.addLibrary(newName, type, path)));
        } else if (library != null) {
            change(api -> {
                if (path.equals(replacing)) return;
                api.send(ServerApi.addFolder(library, path));
                if (replacing != null) api.send(ServerApi.removeFolder(library, replacing));
            });
        }
    }

    @Override
    public void scanLibraries() {
        change(api -> api.send(ServerApi.scanLibraries()));
    }

    @Override
    public void renameLibrary(String library) {
        PocketfinDialog d = new PocketfinDialog(this).title("Rename library");
        FieldBlock name = d.field("Name", library);
        // Jellyfin works a library's id out from its name, and users are limited by id
        d.text("Users who see only chosen libraries lose this one when it is renamed. "
                + "Tick it for them again under Users, Libraries.");
        d.button("Cancel");
        d.button("Rename", ButtonKind.PRIMARY, () -> {
            String chosen = name.getValue().trim();
            if (!chosen.isEmpty() && !chosen.equals(library)) {
                change(api -> api.send(ServerApi.renameLibrary(library, chosen)));
            }
        });
        d.show();
    }

    private ServerData.Library library(String name) {
        for (ServerData.Library library : libraries) {
            if (library.name.equals(name)) return library;
        }
        return null;
    }

    @Override
    public void libraryOptions(String name) {
        ServerData.Library library = library(name);
        if (library == null || library.options == null) return;
        JSONObject options = library.options;
        Map<String, Boolean> changed = new LinkedHashMap<>();
        PocketfinDialog d = new PocketfinDialog(this).title("Options").subtitle(name);
        for (String[] option : OPTIONS) {
            if (!options.has(option[0])) continue;
            d.toggle(option[1], option[2], options.optBoolean(option[0]), on -> changed.put(option[0], on));
        }
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            if (!changed.isEmpty()) change(api -> saveLibraryOptions(api, library.id, changed));
        });
        d.show();
    }

    /** The options hold the library's folders too, so they are read again before being sent back. */
    private static void saveLibraryOptions(ServerApi api, String id, Map<String, Boolean> changed)
            throws IOException, JSONException {
        for (ServerData.Library library : readLibraries(api)) {
            if (!library.id.equals(id) || library.options == null) continue;
            for (Map.Entry<String, Boolean> entry : changed.entrySet()) {
                library.options.put(entry.getKey(), entry.getValue().booleanValue());
            }
            api.send(ServerApi.libraryOptions(id, library.options));
            return;
        }
        throw new IOException("That library is no longer on the server");
    }

    @Override
    public void removeLibrary(String library) {
        confirm("Remove " + library + "?", "The library goes from Jellyfin. The files in its folders are not deleted.",
                "Remove library", () -> change(api -> api.send(ServerApi.removeLibrary(library))));
    }

    @Override
    public void removeFolder(String library, String path) {
        confirm("Remove this folder?", path + "\n\n" + library + " stops showing what is in it. "
                        + "The files are not deleted.",
                "Remove folder", () -> change(api -> api.send(ServerApi.removeFolder(library, path))));
    }

    // Items and each library's sources, on screens of their own

    @Override
    public void browseItems() {
        itemsScreen.show();
    }

    @Override
    public void librarySources(String library) {
        sourcesScreen.show(library);
    }

    // Users

    private ServerData.User user(String id) {
        for (ServerData.User user : users) {
            if (user.id.equals(id)) return user;
        }
        return null;
    }

    @Override
    public void quickConnect(String id) {
        ServerData.User user = user(id);
        if (user == null) return;
        PocketfinDialog d = new PocketfinDialog(this).title("Quick Connect");
        d.text("Enter the code the other device is showing. It will be signed in as " + user.name + ".");
        FieldBlock field = d.field("Code");
        d.button("Cancel");
        d.button("Continue", ButtonKind.PRIMARY, () -> {
            String code = field.getValue().replace(" ", "");
            if (code.isEmpty()) return;
            confirmLocked("Sign in a device as " + user.name + "?",
                    "The device showing " + code + " gets everything " + user.name + " can do, until it signs out.",
                    "Sign it in", () -> authorize(code, id));
        });
        d.show();
    }

    private void authorize(String code, String userId) {
        withKey(api -> {
            boolean signedIn = "true".equals(api.send(ServerApi.quickConnect(code, userId)).trim());
            onUi(() -> {
                if (signedIn) Toast.makeText(this, "Device signed in", Toast.LENGTH_SHORT).show();
                else notice("Not signed in", "The server did not accept that code.");
            });
        }, message -> notice("Not signed in",
                "Check that the code is still showing on the device.\n\n" + message));
    }

    @Override
    public void chooseDeviceToSignOut() {
        PocketfinDialog d = new PocketfinDialog(this).title("Sign out a device");
        Instant now = Instant.now();
        for (ServerData.Device device : devices) {
            // Pocketfin's own session is how this screen reaches the server
            if (device.own) continue;
            String who = device.user.isEmpty() ? device.app : device.app + " · " + device.user;
            d.row(device.name, who + "\nLast seen " + ServerData.ago(device.lastActivity, now), "", Tone.NORMAL, () -> {
                d.dismiss();
                signOutDevice(device.id);
            });
        }
        d.button("Cancel");
        d.show();
    }

    private void signOutDevice(String id) {
        for (ServerData.Device device : devices) {
            if (!device.id.equals(id) || device.own) continue;
            String warning = device.web
                    ? "\n\nThis may be the Jellyfin screen inside Pocketfin, which would ask you to sign in again."
                    : "";
            confirm("Sign out " + device.name + "?",
                    device.app + " has to sign in again before it can play anything." + warning,
                    "Sign out", () -> change(api -> api.send(ServerApi.signOutDevice(id))));
            return;
        }
    }

    @Override
    public void showDeviceChecks() {
        List<DeviceChecks.Report> reports = DeviceChecks.read(this);
        PocketfinDialog d = new PocketfinDialog(this).title("What each device plays");
        d.text(reports.isEmpty()
                ? "Nothing noted yet. Play something on a device while the server runs."
                : "Noted from what has been played. A format not listed may still work.");
        Instant now = Instant.now();
        for (DeviceChecks.Report report : reports) {
            String last = report.lastSeen.isEmpty() ? "nothing played yet"
                    : "played " + ServerData.ago(report.lastSeen, now);
            String converted = report.conversions == 0 ? "" : "\nSome things are converted for it";
            d.row(report.name, report.app + " · " + last + converted, "", Tone.NORMAL, () -> {
                d.dismiss();
                showDeviceCheck(report);
            });
        }
        d.button("Close");
        d.show();
    }

    private void showDeviceCheck(DeviceChecks.Report report) {
        PocketfinDialog d = new PocketfinDialog(this).title(report.name).subtitle(report.app);
        d.text(report.detail);
        // To start afresh, after the app or the device has changed
        d.button("Forget", ButtonKind.DANGER, () -> {
            DeviceChecks.forget(this, report.id);
            showDeviceChecks();
        });
        d.button("Close", ButtonKind.PRIMARY, null);
        d.show();
    }

    @Override
    public void addUser() {
        PocketfinDialog d = new PocketfinDialog(this).title("Add user");
        FieldBlock name = d.field("Name");
        FieldBlock password = d.field("Password (may be empty)");
        password.setSecret(true);
        d.button("Cancel");
        d.button("Add", ButtonKind.PRIMARY, () -> {
            String chosen = name.getValue().trim();
            if (!chosen.isEmpty()) change(api -> api.send(ServerApi.addUser(chosen, password.getValue())));
        });
        d.show();
    }

    @Override
    public void userLibraries(String id) {
        ServerData.User user = user(id);
        if (user == null) return;
        boolean[] all = {user.allLibraries};
        Set<String> chosen = new LinkedHashSet<>(user.libraryIds);
        PocketfinDialog d = new PocketfinDialog(this).title("Libraries " + user.name + " sees");
        d.toggle("All libraries", "Including ones added later", all[0], on -> all[0] = on);
        for (ServerData.Library library : libraries) {
            d.toggle(library.name, "Used when All libraries is off", user.allLibraries || chosen.contains(library.id), on -> {
                if (on) chosen.add(library.id);
                else chosen.remove(library.id);
            });
        }
        // Turning "All libraries" off starts from everything the switches show as on
        if (user.allLibraries) for (ServerData.Library library : libraries) chosen.add(library.id);
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY,
                () -> change(api -> api.send(ServerApi.setAccess(id, ServerApi.policy(api, id), all[0], chosen))));
        d.show();
    }

    @Override
    public void userPassword(String id) {
        ServerData.User user = user(id);
        if (user != null) askForPassword(user, null);
    }

    private void askForPassword(ServerData.User user, String problem) {
        PocketfinDialog d = new PocketfinDialog(this).title("Password for " + user.name);
        if (problem != null) d.text(problem, Tone.BAD);
        FieldBlock password = d.field("New password");
        password.setSecret(true);
        FieldBlock again = d.field("New password again");
        again.setSecret(true);
        if (user.hasPassword) {
            d.action("Remove password", ButtonKind.DANGER, () -> {
                d.dismiss();
                confirmLocked("Remove the password?", "Anyone who can reach the server can then sign in as "
                        + user.name + ".", "Remove password", () -> changePassword(user, ServerApi::removePassword));
            });
        }
        d.button("Cancel");
        d.button("Set password", ButtonKind.PRIMARY, () -> {
            String chosen = password.getValue();
            if (chosen.isEmpty()) {
                askForPassword(user, "Enter a password.");
            } else if (!chosen.equals(again.getValue())) {
                askForPassword(user, "The passwords differ.");
            } else {
                AppLock.confirm(this, "Set a password", () -> changePassword(user, id -> ServerApi.setPassword(id, chosen)));
            }
        });
        d.show();
    }

    private interface PasswordChange {
        ServerApi.Request of(String id) throws JSONException;
    }

    private void changePassword(ServerData.User user, PasswordChange request) {
        change(api -> {
            api.send(request.of(user.id));
            // A password the app remembered from before is now wrong
            JellyfinAccountManager.removeKnownPassword(this, user.name);
        });
    }

    @Override
    public void deleteUser(String id) {
        ServerData.User user = user(id);
        if (user == null) return;
        confirmLocked("Delete " + user.name + "?", "Their watch history and settings on the server are deleted. "
                + "No media file is touched.", "Delete user", () -> change(api -> {
            api.send(ServerApi.deleteUser(id));
            JellyfinAccountManager.removeKnownPassword(this, user.name);
        }));
    }
}
