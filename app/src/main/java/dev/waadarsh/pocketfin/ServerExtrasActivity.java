package dev.waadarsh.pocketfin;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import dev.waadarsh.pocketfin.services.ApiKeyRedactor;
import dev.waadarsh.pocketfin.ui.AddressRow;
import dev.waadarsh.pocketfin.ui.AdminPage;
import dev.waadarsh.pocketfin.ui.PluginRow;
import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.CatalogRow;
import dev.waadarsh.pocketfin.ui.ExtrasActions;
import dev.waadarsh.pocketfin.ui.ExtrasPage;
import dev.waadarsh.pocketfin.ui.ExtrasUi;
import dev.waadarsh.pocketfin.ui.ExtrasViews;
import dev.waadarsh.pocketfin.ui.FieldBlock;
import dev.waadarsh.pocketfin.ui.LogFileRow;
import dev.waadarsh.pocketfin.ui.LogText;
import dev.waadarsh.pocketfin.ui.NetworkRow;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;
import dev.waadarsh.pocketfin.ui.PocketfinDialogKt;
import dev.waadarsh.pocketfin.ui.RepositoryRow;
import dev.waadarsh.pocketfin.ui.ScheduleRow;
import dev.waadarsh.pocketfin.ui.Tone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The server's plugin catalog, networking, task schedules and log files, through its API. Reached
 * from the Server page of "Your server", which has signed in and stored the key.
 */
public final class ServerExtrasActivity extends AppCompatActivity implements ExtrasActions {

    /** The extra that names the {@link ExtrasPage} to show. */
    public static final String PAGE = "page";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExtrasUi ui;

    private List<ServerPackages.Package> packages = new ArrayList<>();
    private List<ServerSchedules.Task> tasks = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String page = getIntent().getStringExtra(PAGE);
        ui = new ExtrasUi(page == null ? ExtrasPage.CATALOG : ExtrasPage.valueOf(page));
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(!PocketfinDialogKt.systemIsDark());
        bars.setAppearanceLightNavigationBars(!PocketfinDialogKt.systemIsDark());
        setContentView(ExtrasViews.extras(this, ui, this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private interface Work {
        void run(ServerApi api, String key) throws IOException, JSONException;
    }

    private interface Failed {
        void say(String message);
    }

    private void onUi(Runnable action) {
        main.post(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    /** Asks the server with the stored key; without one, "Your server" asks for the sign-in again. */
    private void withKey(Work work, Failed failed) {
        worker.execute(() -> {
            String key = AdminKey.load(this);
            if (key == null) {
                onUi(this::signInAgain);
                return;
            }
            try {
                work.run(new ServerApi(key), key);
            } catch (ServerApi.Refused e) {
                if (e.code == 401) {
                    AdminKey.clear(this);
                    onUi(this::signInAgain);
                } else {
                    onUi(() -> failed.say(e.getMessage()));
                }
            } catch (IOException | JSONException e) {
                onUi(() -> failed.say(e.getMessage()));
            }
        });
    }

    /** "Your server" asks for the sign-in; it is not always underneath, as Home opens these pages too. */
    private void signInAgain() {
        startActivity(ServerAdminActivity.open(this, AdminPage.SERVER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    private void load() {
        ui.setProblem(null);
        withKey((api, key) -> read(api), message -> ui.setProblem("Could not read this from the server. " + message));
    }

    private void read(ServerApi api) throws IOException, JSONException {
        switch (ui.getPage()) {
            case CATALOG:
                readCatalog(api);
                break;
            case NETWORK:
                readNetwork(api);
                break;
            case SCHEDULES:
                readSchedules(api);
                break;
            case LOGS:
                readLogs(api);
                break;
        }
    }

    /** Makes one change and shows the page again as the server now has it. */
    private void change(Work work) {
        withKey((api, key) -> {
            work.run(api, key);
            onUi(() -> {
                Toast.makeText(this, "Done", Toast.LENGTH_SHORT).show();
                load();
            });
        }, message -> {
            notice("The server did not do that", message);
            load();
        });
    }

    private void notice(String title, String text) {
        PocketfinDialog d = new PocketfinDialog(this).title(title);
        d.text(text == null ? "" : text);
        d.button("Close", ButtonKind.PRIMARY, null);
        d.show();
    }

    /** Asks "are you sure"; the screen lock is added where something new gets to run or to connect. */
    private void confirm(String title, String text, String button, Runnable action) {
        PocketfinDialog d = new PocketfinDialog(this).title(title);
        d.text(text);
        d.button("Cancel");
        d.button(button, ButtonKind.DANGER, action);
        d.show();
    }

    @Override
    public void close() {
        finish();
    }

    @Override
    public void retry() {
        load();
    }

    // Plugin catalog

    private void readCatalog(ServerApi api) throws IOException, JSONException {
        List<ServerPackages.Repository> repositories =
                ServerPackages.repositories(new JSONArray(api.get("/Repositories")));
        List<RepositoryRow> sources = new ArrayList<>();
        for (ServerPackages.Repository repository : repositories) {
            sources.add(new RepositoryRow(repository.name, repository.url, repository.enabled));
        }
        onUi(() -> ui.setRepositories(sources));

        boolean restart = new JSONObject(api.get("/System/Info")).optBoolean("HasPendingRestart");
        List<ServerSettings.Plugin> installed = ServerSettings.plugins(new JSONArray(api.get("/Plugins")));
        List<PluginRow> plugins = new ArrayList<>();
        for (ServerSettings.Plugin plugin : installed) {
            plugins.add(new PluginRow(plugin.id, plugin.version, plugin.name, plugin.status,
                    plugin.disabled(), plugin.canUninstall));
        }
        // Shown before the catalog is asked for, which the server fetches from the internet
        onUi(() -> {
            ui.setRestartNeeded(restart);
            ui.setInstalled(plugins);
        });
        // The server gives each repository up to 100 seconds, so the app has to wait longer than that
        api.patient();
        List<ServerPackages.Package> found = ServerPackages.catalog(new JSONArray(api.get("/Packages")));
        List<CatalogRow> rows = new ArrayList<>();
        for (ServerPackages.Package offered : found) {
            String have = installedVersion(installed, offered);
            String detail = (offered.thirdParty() ? "Third party" : "From Jellyfin")
                    + (have == null ? "" : ", installed " + have)
                    + (offered.overview.isEmpty() ? "" : "\n" + offered.overview);
            rows.add(new CatalogRow(offered.id, offered.name, detail, offered.category));
        }
        onUi(() -> {
            packages = found;
            ui.setCatalog(rows);
        });
    }

    /** The newest version of a plugin the server has, or null. */
    private static String installedVersion(List<ServerSettings.Plugin> installed, ServerPackages.Package offered) {
        String version = null;
        for (ServerSettings.Plugin plugin : installed) {
            if (!ServerPackages.plainId(plugin.id).equals(offered.id)) continue;
            if (version == null || ServerPackages.compare(plugin.version, version) > 0) version = plugin.version;
        }
        return version;
    }

    @Override
    public void showPackage(String id) {
        for (ServerPackages.Package offered : packages) {
            if (!offered.id.equals(id)) continue;
            PocketfinDialog d = new PocketfinDialog(this).title(offered.name).subtitle("Version " + offered.version);
            d.text(offered.description.isEmpty() ? offered.overview : offered.description);
            d.specs(new String[] {"By", offered.owner, "Repository", offered.repositoryName});
            if (offered.thirdParty()) {
                d.text("Third party: not made or checked by Jellyfin.", Tone.WARNING);
            }
            d.button("Cancel");
            d.button("Install", ButtonKind.PRIMARY, () -> askToInstall(offered));
            d.show();
            return;
        }
    }

    private void askToInstall(ServerPackages.Package wanted) {
        confirm("Install " + wanted.name + "?",
                (wanted.thirdParty()
                        ? "This is a third-party plugin from " + wanted.repositoryName + ". " : "")
                        + "A plugin runs code on your server and can reach everything the server can, "
                        + "including your media and accounts. It loads when the server is restarted.",
                "Install", () -> AppLock.confirm(this, "Install " + wanted.name, () -> install(wanted)));
    }

    private void install(ServerPackages.Package wanted) {
        if (ui.getBusy() != null) return;
        ui.setBusy("Downloading " + wanted.name + "…");
        withKey((api, key) -> {
            ServerExtrasCall.install(key, ServerPackages.install(wanted));
            onUi(() -> {
                ui.setBusy(null);
                notice(wanted.name + " installed", "Restart the server from Home to load it.");
                load();
            });
        }, message -> {
            ui.setBusy(null);
            notice("Not installed", message);
        });
    }

    @Override
    public void setPluginEnabled(PluginRow plugin, boolean on) {
        change((api, key) -> api.send(ServerSettings.enablePlugin(plugin.getId(), plugin.getVersion(), on)));
    }

    @Override
    public void uninstallPlugin(PluginRow plugin) {
        confirm("Uninstall " + plugin.getName() + "?",
                "It goes from the server when the server next restarts.", "Uninstall",
                () -> change((api, key) -> api.send(
                        ServerSettings.uninstallPlugin(plugin.getId(), plugin.getVersion()))));
    }

    @Override
    public void showStarterPack() {
        PocketfinDialog d = new PocketfinDialog(this).title("Plugin starter pack")
                .subtitle("Jellyfin downloads what you tick, over the internet. Restart the server afterwards.");
        boolean[] ticked = new boolean[PluginStarter.PACK.length];
        for (int i = 0; i < PluginStarter.PACK.length; i++) {
            final int index = i;
            d.toggle(PluginStarter.PACK[i].name, PluginStarter.PACK[i].detail, false, on -> ticked[index] = on);
        }
        d.button("Cancel");
        d.button("Install", ButtonKind.PRIMARY, () -> {
            boolean[] chosen = ticked.clone();
            boolean any = false;
            for (boolean one : chosen) any |= one;
            if (any) AppLock.confirm(this, "Install plugins", () -> installPack(chosen));
        });
        d.show();
    }

    private void installPack(boolean[] chosen) {
        if (ui.getBusy() != null) return;
        ui.setBusy("Asking Jellyfin…");
        withKey((api, key) -> {
            api.patient();
            String report = PluginStarter.install(
                    (method, path, body) -> api.send(new ServerApi.Request(method, path, body)), chosen);
            onUi(() -> {
                ui.setBusy(null);
                notice("Starter pack", report);
                load();
            });
        }, message -> {
            ui.setBusy(null);
            notice("Not installed", message);
        });
    }

    @Override
    public void addRepository() {
        askForRepository("", "", null);
    }

    private void askForRepository(String name, String url, String problem) {
        PocketfinDialog d = new PocketfinDialog(this).title("Add repository");
        if (problem != null) d.text(problem, Tone.BAD);
        d.text("Whoever runs a repository decides what code its plugins run on your server. Add only one you trust.",
                Tone.WARNING);
        FieldBlock title = d.field("Name", name);
        FieldBlock address = d.field("Address of its manifest", url);
        d.button("Cancel");
        d.button("Add", ButtonKind.PRIMARY, () -> {
            String chosen = title.getValue().trim();
            String at = address.getValue().trim();
            if (chosen.isEmpty() || !ServerPackages.isAddress(at)) {
                askForRepository(chosen, at, "Enter a name and an address that starts with https://");
                return;
            }
            AppLock.confirm(this, "Add a repository", () -> change((api, key) -> {
                ServerApi.Request request =
                        ServerPackages.addRepository(new JSONArray(api.get("/Repositories")), chosen, at);
                if (request != null) api.send(request);
            }));
        });
        d.show();
    }

    @Override
    public void removeRepository(RepositoryRow repository) {
        confirm("Remove " + repository.getName() + "?",
                "Its plugins leave the catalog and get no more updates. Those installed stay installed.",
                "Remove", () -> change((api, key) -> api.send(ServerPackages.removeRepository(
                        new JSONArray(api.get("/Repositories")), repository.getUrl()))));
    }

    // Networking

    private void readNetwork(ServerApi api) throws IOException, JSONException {
        String config = api.get(ServerNetwork.PATH);
        List<AddressRow> addresses = new ArrayList<>();
        for (ServerNetwork.Published published : ServerNetwork.published(config)) {
            addresses.add(new AddressRow(published.entry, published.label(), published.address));
        }
        NetworkRow row = new NetworkRow(ServerNetwork.remoteAccess(config), addresses,
                ServerNetwork.filtered(config));
        onUi(() -> ui.setNetwork(row));
    }

    @Override
    public void setRemoteAccess(boolean on) {
        confirm(on ? "Turn remote access on?" : "Turn remote access off?",
                on ? "Devices outside the home network that can reach this phone may then connect and sign in."
                        : "Only devices on the home network can connect. Others are refused at once, including "
                        + "over Tailscale or other VPNs whose addresses are not home network ones. These screens "
                        + "keep working.",
                on ? "Turn on" : "Turn off",
                () -> {
                    Runnable apply = () -> change((api, key) -> api.send(
                            ServerNetwork.setRemoteAccess(api.get(ServerNetwork.PATH), on)));
                    // Opening the server to other networks is the one to guard
                    if (on) AppLock.confirm(this, "Turn remote access on", apply);
                    else apply.run();
                });
    }

    @Override
    public void addAddress() {
        askForAddress(0, "", null);
    }

    private void askForAddress(int picked, String address, String problem) {
        String[] labels = {"Everyone", "Home", "Outside"};
        String[] values = {"all", "internal", "external"};
        PocketfinDialog d = new PocketfinDialog(this).title("Published address");
        if (problem != null) d.text(problem, Tone.BAD);
        int[] who = {picked};
        d.choice(labels, picked, chosen -> who[0] = chosen);
        FieldBlock field = d.field("Address", address);
        d.text("Replaces the address already set for the same devices. One set for everyone overrides the others. "
                + "A wrong address can stop apps from playing.");
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            String typed = field.getValue().trim();
            String wrong = ServerNetwork.problem(typed);
            if (wrong != null) {
                askForAddress(who[0], typed, wrong);
                return;
            }
            confirm("Publish this address?", typed, "Publish", () -> change((api, key) -> api.send(
                    ServerNetwork.publish(api.get(ServerNetwork.PATH), values[who[0]], typed))));
        });
        d.show();
    }

    @Override
    public void removeAddress(AddressRow address) {
        confirm("Remove this address?", address.getWho() + ": " + address.getAddress()
                        + "\n\nApps are then given the server's own address.",
                "Remove", () -> change((api, key) -> api.send(
                        ServerNetwork.unpublish(api.get(ServerNetwork.PATH), address.getEntry()))));
    }

    // Task schedules

    private void readSchedules(ServerApi api) throws IOException, JSONException {
        List<ServerSchedules.Task> found = ServerSchedules.tasks(new JSONArray(api.get("/ScheduledTasks")));
        List<ScheduleRow> rows = new ArrayList<>();
        for (ServerSchedules.Task task : found) {
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < task.triggers.length(); i++) {
                if (i > 0) detail.append('\n');
                detail.append(ServerSchedules.describe(task.triggers.getJSONObject(i)));
            }
            rows.add(new ScheduleRow(task.id, task.name,
                    detail.length() == 0 ? "Only when run by hand" : detail.toString()));
        }
        onUi(() -> {
            tasks = found;
            ui.setSchedules(rows);
        });
    }

    @Override
    public void showSchedule(String id) {
        for (ServerSchedules.Task task : tasks) {
            if (!task.id.equals(id)) continue;
            PocketfinDialog d = new PocketfinDialog(this).title(task.name);
            d.text(task.description);
            for (int i = 0; i < task.triggers.length(); i++) {
                JSONObject trigger = task.triggers.optJSONObject(i);
                if (trigger == null) continue;
                int index = i;
                d.row(ServerSchedules.describe(trigger), "Tap to change or remove", "", Tone.NORMAL, () -> {
                    d.dismiss();
                    changeTrigger(task, index, trigger);
                });
            }
            d.action("Add a time", ButtonKind.TONAL, () -> {
                d.dismiss();
                chooseKind(task, -1, null);
            });
            d.button("Close");
            d.show();
            return;
        }
    }

    private void changeTrigger(ServerSchedules.Task task, int index, JSONObject shown) {
        PocketfinDialog d = new PocketfinDialog(this).title(task.name);
        d.text(ServerSchedules.describe(shown));
        d.action("Change", ButtonKind.TONAL, () -> {
            d.dismiss();
            chooseKind(task, index, shown);
        });
        d.action("Remove", ButtonKind.DANGER, () -> {
            d.dismiss();
            confirm("Remove this time?", task.name + " no longer runs: " + ServerSchedules.describe(shown),
                    "Remove", () -> saveTrigger(task.id, index, shown, null));
        });
        d.button("Cancel");
        d.show();
    }

    private void chooseKind(ServerSchedules.Task task, int index, JSONObject shown) {
        String[][] kinds = {{ServerSchedules.DAILY, "Every day"}, {ServerSchedules.WEEKLY, "Every week"},
                {ServerSchedules.INTERVAL, "Every few hours"}, {ServerSchedules.STARTUP, "When the server starts"}};
        PocketfinDialog d = new PocketfinDialog(this).title("How often");
        for (String[] kind : kinds) {
            d.row(kind[1], "", "", Tone.NORMAL, () -> {
                d.dismiss();
                if (kind[0].equals(ServerSchedules.WEEKLY)) chooseDay(task, index, shown);
                else askForTrigger(task, index, shown, kind[0], null, null);
            });
        }
        d.button("Cancel");
        d.show();
    }

    private void chooseDay(ServerSchedules.Task task, int index, JSONObject shown) {
        PocketfinDialog d = new PocketfinDialog(this).title("Which day");
        for (String day : ServerSchedules.DAYS) {
            d.row(day, "", "", Tone.NORMAL, () -> {
                d.dismiss();
                askForTrigger(task, index, shown, ServerSchedules.WEEKLY, day, null);
            });
        }
        d.button("Cancel");
        d.show();
    }

    private void askForTrigger(ServerSchedules.Task task, int index, JSONObject shown, String type, String day,
            String problem) {
        boolean timed = type.equals(ServerSchedules.DAILY) || type.equals(ServerSchedules.WEEKLY);
        boolean repeated = type.equals(ServerSchedules.INTERVAL);
        PocketfinDialog d = new PocketfinDialog(this).title(task.name);
        if (day != null) d.subtitle("Every " + day);
        if (problem != null) d.text(problem, Tone.BAD);
        FieldBlock at = null;
        if (timed) {
            at = d.field("Time, such as 03:00", shown == null || shown.isNull("TimeOfDayTicks") ? "03:00"
                    : ServerSchedules.time(shown.optLong("TimeOfDayTicks")));
        } else if (repeated) {
            at = d.field("Every how many hours", shown == null || shown.isNull("IntervalTicks") ? "24"
                    : ServerSchedules.hours(shown.optLong("IntervalTicks")));
        }
        FieldBlock limit = d.field("Stop after this many hours (may be empty)",
                shown == null || shown.isNull("MaxRuntimeTicks") ? ""
                        : ServerSchedules.hours(shown.optLong("MaxRuntimeTicks")));
        FieldBlock when = at;
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            Long ticks = when == null ? Long.valueOf(0)
                    : timed ? ServerSchedules.timeTicks(when.getValue()) : ServerSchedules.hoursTicks(when.getValue());
            String typed = limit.getValue().trim();
            // A limit left as it was goes back as it was, however finely the server holds it
            Long most = typed.isEmpty() ? null : ServerSchedules.hoursTicks(typed);
            if (shown != null && !shown.isNull("MaxRuntimeTicks")
                    && typed.equals(ServerSchedules.hours(shown.optLong("MaxRuntimeTicks")))) {
                most = shown.optLong("MaxRuntimeTicks");
            }
            if (ticks == null || !typed.isEmpty() && most == null) {
                askForTrigger(task, index, shown, type, day,
                        "Enter a time as 03:00, and hours as a number of at least 0.25.");
                return;
            }
            try {
                saveTrigger(task.id, index, shown, ServerSchedules.trigger(type, ticks, day, most));
            } catch (JSONException e) {
                notice("Not saved", e.getMessage());
            }
        });
        d.show();
    }

    private void saveTrigger(String id, int index, JSONObject shown, JSONObject next) {
        change((api, key) -> {
            ServerSchedules.Task current =
                    ServerSchedules.task(new JSONObject(api.get("/ScheduledTasks/" + id)));
            ServerApi.Request request = ServerSchedules.change(current, index, shown, next);
            if (request == null) throw new IOException("The schedule changed meanwhile. Try again.");
            api.send(request);
        });
    }

    // Log files

    private void readLogs(ServerApi api) throws IOException, JSONException {
        Instant now = Instant.now();
        List<LogFileRow> rows = new ArrayList<>();
        for (ServerLogFiles.LogFile file : ServerLogFiles.files(new JSONArray(api.get("/System/Logs")))) {
            // The server's own log is on Activity; these are the ones it writes for each conversion
            if (!file.name.startsWith("FFmpeg")) continue;
            rows.add(new LogFileRow(file.name, MediaStorageManager.formatBytes(file.size) + ", changed "
                    + ServerData.ago(file.modified, now)));
        }
        onUi(() -> ui.setLogs(rows));
    }

    @Override
    public void openLog(String name) {
        if (ui.getBusy() != null) return;
        ui.setBusy("Reading " + name + "…");
        withKey((api, key) -> {
            ServerLogFiles.Tail tail = ServerExtrasCall.log(key, name);
            List<String> lines = new ArrayList<>();
            for (String line : tail.lines) lines.add(ApiKeyRedactor.redact(line));
            onUi(() -> {
                ui.setBusy(null);
                ui.setLog(new LogText(name, lines, tail.cut));
            });
        }, message -> {
            ui.setBusy(null);
            notice("The log could not be read", message);
        });
    }

    @Override
    public void closeLog() {
        ui.setLog(null);
    }
}
