package dev.waadarsh.pocketfin;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Asks Jellyfin to install the plugins the owner ticked, through the server's own API. Call off the
 * main thread.
 */
final class PluginStarter {

    private static final String TAG = "PluginStarter";

    static final class Plugin {
        final String name;
        final String detail;
        /** The third-party repository it comes from; null for Jellyfin's own. */
        final String repositoryName;
        final String repositoryUrl;

        private Plugin(String name, String detail, String repositoryName, String repositoryUrl) {
            this.name = name;
            this.detail = detail;
            this.repositoryName = repositoryName;
            this.repositoryUrl = repositoryUrl;
        }
    }

    static final Plugin[] PACK = {
            new Plugin("Playback Reporting", "What was watched, and for how long. From Jellyfin.", null, null),
            new Plugin("Intro Skipper",
                    "Skips intros and credits. Third party: not made by Jellyfin. Adds the repository "
                            + "intro-skipper.org to the server.",
                    "Intro Skipper", "https://intro-skipper.org/manifest.json"),
    };

    /**
     * The server's repositories with this one added at the end, or null if it is there already.
     * The server replaces its whole list when it is sent one, so every entry has to go back.
     */
    static JSONArray withRepository(JSONArray current, String name, String url) throws JSONException {
        JSONArray next = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject repository = current.getJSONObject(i);
            if (url.equalsIgnoreCase(repository.optString("Url"))) return null;
            next.put(repository);
        }
        return next.put(new JSONObject().put("Name", name).put("Url", url).put("Enabled", true));
    }

    static boolean isInstalled(JSONArray plugins, String name) throws JSONException {
        for (int i = 0; i < plugins.length(); i++) {
            if (name.equalsIgnoreCase(plugins.getJSONObject(i).optString("Name"))) return true;
        }
        return false;
    }

    static String installPath(Plugin plugin) throws UnsupportedEncodingException {
        String path = "/Packages/Installed/" + URLEncoder.encode(plugin.name, "UTF-8").replace("+", "%20");
        if (plugin.repositoryUrl == null) return path;
        return path + "?repositoryUrl=" + URLEncoder.encode(plugin.repositoryUrl, "UTF-8");
    }

    /** A signed-in call to the server, or a stand-in for it in a test. */
    interface Server {
        String call(String method, String path, String body) throws IOException;
    }

    /** One line for each ticked plugin saying what happened. */
    static String install(Server server, boolean[] ticked) {
        StringBuilder report = new StringBuilder();
        for (int i = 0; i < PACK.length; i++) {
            if (!ticked[i]) continue;
            Plugin plugin = PACK[i];
            String line;
            try {
                if (isInstalled(new JSONArray(server.call("GET", "/Plugins", null)), plugin.name)) {
                    line = "already installed";
                } else {
                    if (plugin.repositoryUrl != null) {
                        JSONArray repositories = withRepository(
                                new JSONArray(server.call("GET", "/Repositories", null)),
                                plugin.repositoryName, plugin.repositoryUrl);
                        if (repositories != null) {
                            server.call("POST", "/Repositories", repositories.toString());
                        }
                    }
                    server.call("POST", installPath(plugin), null);
                    line = "installing. Restart the server in a minute to load it.";
                }
            } catch (IOException | JSONException e) {
                Log.w(TAG, "Could not install " + plugin.name + ": " + e.getMessage());
                line = "not installed: " + e.getMessage();
            }
            if (report.length() > 0) report.append('\n');
            report.append(plugin.name).append(": ").append(line);
        }
        return report.length() == 0 ? "Nothing is ticked." : report.toString();
    }
}
