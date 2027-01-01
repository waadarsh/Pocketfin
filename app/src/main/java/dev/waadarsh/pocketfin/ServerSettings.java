package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The server's own settings, API keys, plugins and user permissions: what is read from the API and
 * what is sent back. Jellyfin replaces a whole configuration or policy when it is sent one, so every
 * change starts from the one just read.
 */
final class ServerSettings {

    private ServerSettings() {}

    /** A language or country Jellyfin can fetch details in. */
    static final class Choice {
        final String code;
        final String name;

        Choice(String code, String name) {
            this.code = code;
            this.name = name;
        }
    }

    static final class ApiKey {
        String token;
        String app;
        String created;
    }

    static final class Plugin {
        String id;
        String version;
        String name;
        String status;
        boolean canUninstall;

        boolean disabled() {
            return "Disabled".equals(status);
        }
    }

    /** A yes or no in a user's policy. */
    static final class Permission {
        final String key;
        final String title;
        final String detail;

        private Permission(String key, String title, String detail) {
            this.key = key;
            this.title = title;
            this.detail = detail;
        }
    }

    static final Permission[] PERMISSIONS = {
            new Permission("IsAdministrator", "Administrator", "Can change anything on the server"),
            new Permission("IsDisabled", "Turned off", "Cannot sign in until turned on again"),
            new Permission("EnableRemoteAccess", "Connect from outside", "From beyond the home network"),
            new Permission("EnableVideoPlaybackTranscoding", "Video transcoding",
                    "Heavy work for the phone when a device cannot play a file"),
            new Permission("EnableAudioPlaybackTranscoding", "Audio transcoding", ""),
            new Permission("EnableContentDownloading", "Downloads", "Save files to watch offline"),
            new Permission("EnableContentDeletion", "Delete media", "Removes files from this phone"),
    };

    static List<Choice> languages(JSONArray cultures) throws JSONException {
        return choices(cultures, "TwoLetterISOLanguageName");
    }

    static List<Choice> countries(JSONArray countries) throws JSONException {
        return choices(countries, "TwoLetterISORegionName");
    }

    private static List<Choice> choices(JSONArray items, String codeField) throws JSONException {
        Map<String, Choice> found = new LinkedHashMap<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            String code = item.isNull(codeField) ? "" : item.optString(codeField);
            String name = item.optString("DisplayName");
            // The first of each code is kept; the rest are its variants
            if (!code.isEmpty() && !name.isEmpty() && !found.containsKey(code)) {
                found.put(code, new Choice(code, name));
            }
        }
        return new ArrayList<>(found.values());
    }

    /** The name that goes with a code, or the code itself when the list does not have it. */
    static String nameOf(List<Choice> choices, String code) {
        for (Choice choice : choices) {
            if (choice.code.equalsIgnoreCase(code)) return choice.name;
        }
        return code;
    }

    // Server configuration

    static ServerApi.Request saveConfiguration(JSONObject current, String field, Object value) throws JSONException {
        JSONObject next = new JSONObject(current.toString()).put(field, value);
        return new ServerApi.Request("POST", "/System/Configuration", next.toString());
    }

    /** The first-time settings, as read from the server, with the owner's choices put in. */
    static ServerApi.Request startupConfiguration(String current, String serverName, String language,
            String country) throws JSONException {
        JSONObject next = new JSONObject(current);
        if (!serverName.isEmpty()) next.put("ServerName", serverName);
        if (!language.isEmpty()) next.put("PreferredMetadataLanguage", language);
        if (!country.isEmpty()) next.put("MetadataCountryCode", country);
        return new ServerApi.Request("POST", "/Startup/Configuration", next.toString());
    }

    // API keys

    static List<ApiKey> apiKeys(JSONObject result) throws JSONException {
        JSONArray items = result.getJSONArray("Items");
        List<ApiKey> keys = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            ApiKey key = new ApiKey();
            key.token = item.getString("AccessToken");
            key.app = item.optString("AppName");
            key.created = item.optString("DateCreated");
            keys.add(key);
        }
        keys.sort((a, b) -> b.created.compareTo(a.created));
        return keys;
    }

    static ServerApi.Request createKey(String app) {
        return new ServerApi.Request("POST", ServerApi.query("/Auth/Keys", "app", app), null);
    }

    static ServerApi.Request revokeKey(String token) {
        return new ServerApi.Request("DELETE", "/Auth/Keys/" + token, null);
    }

    // Plugins

    static List<Plugin> plugins(JSONArray items) throws JSONException {
        List<Plugin> plugins = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            Plugin plugin = new Plugin();
            plugin.id = item.getString("Id");
            plugin.version = item.getString("Version");
            plugin.name = item.optString("Name");
            plugin.status = item.optString("Status");
            plugin.canUninstall = item.optBoolean("CanUninstall");
            plugins.add(plugin);
        }
        plugins.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return plugins;
    }

    static ServerApi.Request enablePlugin(String id, String version, boolean enable) {
        return new ServerApi.Request("POST",
                "/Plugins/" + id + "/" + version + (enable ? "/Enable" : "/Disable"), null);
    }

    static ServerApi.Request uninstallPlugin(String id, String version) {
        return new ServerApi.Request("DELETE", "/Plugins/" + id + "/" + version, null);
    }

    // Permissions

    static ServerApi.Request setPermissions(String userId, JSONObject policy, Map<String, Boolean> changed)
            throws JSONException {
        JSONObject next = new JSONObject(policy.toString());
        for (Map.Entry<String, Boolean> entry : changed.entrySet()) next.put(entry.getKey(), entry.getValue().booleanValue());
        return new ServerApi.Request("POST", "/Users/" + userId + "/Policy", next.toString());
    }
}
