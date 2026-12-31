package com.fishbowl.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;
import android.widget.Toast;

import com.fishbowl.app.ui.ApiKeyRow;
import com.fishbowl.app.ui.ButtonKind;
import com.fishbowl.app.ui.FieldBlock;
import com.fishbowl.app.ui.PluginRow;
import com.fishbowl.app.ui.PocketfinDialog;
import com.fishbowl.app.ui.ServerInfoRow;
import com.fishbowl.app.ui.Tone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The Server page of "Your server" and the dialogs of first-time setup, which {@link
 * ServerAdminActivity} hands over to. The key and the threads stay with the activity.
 */
final class ServerSettingsScreen {

    /** What a first-time setup asks for, beyond the administrator. */
    static final class Setup {
        String serverName;
        String language;
        String country;
    }

    private final ServerAdminActivity activity;
    private JSONObject configuration;
    private volatile List<ServerSettings.Choice> languages = new ArrayList<>();
    private volatile List<ServerSettings.Choice> countries = new ArrayList<>();

    ServerSettingsScreen(ServerAdminActivity activity) {
        this.activity = activity;
    }

    // Reading

    /** Call off the main thread. */
    void load(ServerApi api, String ownKey) throws IOException, JSONException {
        JSONObject config = new JSONObject(api.get("/System/Configuration"));
        readLists(api);
        List<ServerSettings.ApiKey> keys = ServerSettings.apiKeys(new JSONObject(api.get("/Auth/Keys")));
        List<ServerSettings.Plugin> plugins = ServerSettings.plugins(new JSONArray(api.get("/Plugins")));

        ServerInfoRow info = new ServerInfoRow(config.optString("ServerName"),
                ServerSettings.nameOf(languages, config.optString("PreferredMetadataLanguage")),
                ServerSettings.nameOf(countries, config.optString("MetadataCountryCode")),
                config.optBoolean("QuickConnectAvailable"),
                WebClient.isOn(activity));
        List<ApiKeyRow> keyRows = new ArrayList<>();
        Instant now = Instant.now();
        for (ServerSettings.ApiKey key : keys) {
            keyRows.add(new ApiKeyRow(key.token, key.app, ServerData.ago(key.created, now), key.token.equals(ownKey)));
        }
        List<PluginRow> pluginRows = new ArrayList<>();
        for (ServerSettings.Plugin plugin : plugins) {
            pluginRows.add(new PluginRow(plugin.id, plugin.version, plugin.name, plugin.status,
                    plugin.disabled(), plugin.canUninstall));
        }
        activity.onUi(() -> {
            configuration = config;
            activity.ui.setServer(info);
            activity.ui.setApiKeys(keyRows);
            activity.ui.setPlugins(pluginRows);
        });
    }

    /** The lists seldom change, so one reading does for the visit. */
    private void readLists(ServerApi api) throws IOException, JSONException {
        if (languages.isEmpty()) {
            languages = ServerSettings.languages(new JSONArray(api.get("/Localization/Cultures")));
        }
        if (countries.isEmpty()) {
            countries = ServerSettings.countries(new JSONArray(api.get("/Localization/Countries")));
        }
    }

    // General

    void renameServer() {
        if (configuration == null) return;
        PocketfinDialog d = new PocketfinDialog(activity).title("Server name");
        d.text("Jellyfin apps show this name when they find the server.");
        FieldBlock name = d.field("Name", configuration.optString("ServerName"));
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            String chosen = name.getValue().trim();
            if (!chosen.isEmpty()) save("ServerName", chosen);
        });
        d.show();
    }

    void metadataLanguage() {
        pick("Details language", languages, code -> save("PreferredMetadataLanguage", code));
    }

    void metadataCountry() {
        pick("Details country", countries, code -> save("MetadataCountryCode", code));
    }

    /** Also the button on the Users page, where the configuration has not been read. */
    void setQuickConnect(boolean on) {
        save("QuickConnectAvailable", on);
    }

    private void save(String field, Object value) {
        // Read again, so that a change made elsewhere in the meantime is not undone
        activity.change(api -> api.send(ServerSettings.saveConfiguration(
                new JSONObject(api.get("/System/Configuration")), field, value)));
    }

    void setWebClient(boolean on) {
        if (on) {
            keepWebClient(true);
            return;
        }
        activity.confirm("Turn the web client off?",
                "From the server's next start there are no web pages, in a browser or in Pocketfin. The official "
                        + "Jellyfin app for Android and iOS, and others that show the server's pages, cannot "
                        + "connect. Apps with their own screens keep working. You can turn it on again here.",
                "Turn off", () -> keepWebClient(false));
    }

    private void keepWebClient(boolean on) {
        WebClient.setOn(activity, on);
        activity.ui.setWebClientOff(!on);
        ServerInfoRow now = activity.ui.getServer();
        if (now != null) {
            activity.ui.setServer(new ServerInfoRow(now.getName(), now.getLanguage(), now.getCountry(),
                    now.getQuickConnect(), on));
        }
        Toast.makeText(activity, "Restart the server from Home to apply", Toast.LENGTH_LONG).show();
    }

    /** A list to pick from, narrowed by what is typed. */
    private void pick(String title, List<ServerSettings.Choice> choices, Consumer<String> picked) {
        PocketfinDialog d = new PocketfinDialog(activity).title(title);
        FieldBlock filter = d.field("Search");
        int mark = d.mark();
        Runnable fill = () -> {
            d.cutTo(mark);
            String wanted = filter.getValue().trim().toLowerCase(Locale.ROOT);
            for (ServerSettings.Choice choice : choices) {
                if (!choice.name.toLowerCase(Locale.ROOT).contains(wanted)) continue;
                d.row(choice.name, "", "", Tone.NORMAL, () -> {
                    d.dismiss();
                    picked.accept(choice.code);
                });
            }
        };
        filter.setOnChange(fill);
        fill.run();
        d.button("Cancel");
        d.show();
    }

    // First-time setup

    /** Reads the lists setup offers, which the server gives without a sign-in until it is set up. */
    void askForSetup(Consumer<Setup> done) {
        Setup setup = new Setup();
        setup.serverName = Build.MODEL;
        setup.language = Locale.getDefault().getLanguage();
        setup.country = Locale.getDefault().getCountry();
        activity.background(() -> {
            try {
                readLists(new ServerApi(null));
            } catch (IOException | JSONException e) {
                // The phone's own language and country are offered as their codes
            }
            activity.onUi(() -> askForDetails(setup, done));
        });
    }

    private void askForDetails(Setup setup, Consumer<Setup> done) {
        PocketfinDialog d = new PocketfinDialog(activity).title("About your server")
                .subtitle("Titles, summaries and ratings are fetched in this language and for this country.");
        FieldBlock name = d.field("Server name", setup.serverName);
        d.row("Language", ServerSettings.nameOf(languages, setup.language), "", Tone.NORMAL, () -> {
            if (languages.isEmpty()) return;
            setup.serverName = name.getValue();
            d.dismiss();
            pick("Details language", languages, code -> {
                setup.language = code;
                askForDetails(setup, done);
            });
        });
        d.row("Country", ServerSettings.nameOf(countries, setup.country), "", Tone.NORMAL, () -> {
            if (countries.isEmpty()) return;
            setup.serverName = name.getValue();
            d.dismiss();
            pick("Details country", countries, code -> {
                setup.country = code;
                askForDetails(setup, done);
            });
        });
        d.button("Cancel");
        d.button("Create", ButtonKind.PRIMARY, () -> {
            setup.serverName = name.getValue().trim();
            done.accept(setup);
        });
        d.show();
    }

    // API keys

    void newApiKey() {
        PocketfinDialog d = new PocketfinDialog(activity).title("New API key");
        d.text("For another program that manages the server, such as Sonarr. The key can do anything "
                + "an administrator can.");
        FieldBlock app = d.field("What it is for");
        d.button("Cancel");
        d.button("Create", ButtonKind.PRIMARY, () -> {
            String name = app.getValue().trim();
            // The name these screens look for is theirs alone
            if (name.equalsIgnoreCase(ServerApi.KEY_APP)) {
                Toast.makeText(activity, "That name is Pocketfin's own, choose another", Toast.LENGTH_LONG).show();
            } else if (!name.isEmpty()) {
                AppLock.confirm(activity, "Make an API key",
                        () -> activity.change(api -> api.send(ServerSettings.createKey(name))));
            }
        });
        d.show();
    }

    void copyApiKey(String token) {
        AppLock.confirm(activity, "Copy an API key", () -> {
            ClipData clip = ClipData.newPlainText("API key", token);
            PersistableBundle extras = new PersistableBundle();
            // Keeps Android from showing the key in its copy preview
            extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extras);
            ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(clip);
            Toast.makeText(activity, "Key copied", Toast.LENGTH_SHORT).show();
        });
    }

    void revokeApiKey(String token) {
        activity.confirm("Revoke this key?", "The program that uses it loses access to the server at once.",
                "Revoke", () -> activity.change(api -> api.send(ServerSettings.revokeKey(token))));
    }

    // Plugins

    void setPluginEnabled(PluginRow plugin, boolean on) {
        activity.change(api -> api.send(ServerSettings.enablePlugin(plugin.getId(), plugin.getVersion(), on)));
    }

    void uninstallPlugin(PluginRow plugin) {
        activity.confirm("Uninstall " + plugin.getName() + "?",
                "It goes from the server when the server next restarts.", "Uninstall",
                () -> activity.change(api -> api.send(
                        ServerSettings.uninstallPlugin(plugin.getId(), plugin.getVersion()))));
    }

    // Permissions

    void userPermissions(ServerData.User user, boolean lastAdmin) {
        Map<String, Boolean> changed = new LinkedHashMap<>();
        PocketfinDialog d = new PocketfinDialog(activity).title("What " + user.name + " may do");
        if (lastAdmin) d.text("This is the only administrator, so that stays on.");
        for (ServerSettings.Permission permission : ServerSettings.PERMISSIONS) {
            // Jellyfin refuses to turn an administrator off, or to be left without one
            if (permission.key.equals("IsAdministrator") && lastAdmin) continue;
            // Wrong passwords can turn even an administrator off, so turning one on again stays possible
            if (permission.key.equals("IsDisabled") && user.admin && !user.policy.optBoolean("IsDisabled")) continue;
            if (!user.policy.has(permission.key)) continue;
            d.toggle(permission.title, permission.detail, user.policy.optBoolean(permission.key),
                    on -> changed.put(permission.key, on));
        }
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            if (changed.isEmpty()) return;
            AppLock.confirm(activity, "Change permissions", () -> activity.change(
                    api -> api.send(ServerSettings.setPermissions(user.id, ServerApi.policy(api, user.id), changed))));
        });
        d.show();
    }
}
