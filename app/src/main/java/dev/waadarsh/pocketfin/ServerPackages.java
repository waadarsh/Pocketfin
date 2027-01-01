package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The server's plugin catalog and the repositories it is read from. */
final class ServerPackages {

    private static final String OFFICIAL = "https://repo.jellyfin.org/";

    private ServerPackages() {}

    /** A plugin the repositories offer, at its newest version the server can run. */
    static final class Package {
        String name;
        /** The plugin's id without dashes, to match it with what is installed. */
        String id;
        String overview;
        String description;
        String owner;
        String category;
        String version;
        String repositoryName;
        String repositoryUrl;

        /** Whether it comes from somewhere other than Jellyfin's own repository. */
        boolean thirdParty() {
            return !repositoryUrl.toLowerCase(Locale.ROOT).startsWith(OFFICIAL);
        }
    }

    static final class Repository {
        String name;
        String url;
        boolean enabled;
    }

    static List<Package> catalog(JSONArray items) throws JSONException {
        List<Package> packages = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            JSONArray versions = item.optJSONArray("versions");
            JSONObject newest = null;
            for (int v = 0; versions != null && v < versions.length(); v++) {
                JSONObject version = versions.getJSONObject(v);
                if (newest == null || compare(text(version, "version"), text(newest, "version")) > 0) newest = version;
            }
            if (newest == null) continue;
            Package found = new Package();
            found.name = text(item, "name");
            found.id = plainId(text(item, "guid"));
            found.overview = text(item, "overview");
            found.description = text(item, "description");
            found.owner = text(item, "owner");
            found.category = text(item, "category");
            found.version = text(newest, "version");
            found.repositoryName = text(newest, "repositoryName");
            found.repositoryUrl = text(newest, "repositoryUrl");
            packages.add(found);
        }
        packages.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return packages;
    }

    private static String text(JSONObject item, String name) {
        return item.isNull(name) ? "" : item.optString(name);
    }

    static String plainId(String id) {
        return id.replace("-", "").toLowerCase(Locale.ROOT);
    }

    /** Version numbers part by part, so that 10.0 comes after 9.1. */
    static int compare(String a, String b) {
        String[] left = a.split("\\.");
        String[] right = b.split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int order = Long.compare(number(left, i), number(right, i));
            if (order != 0) return order;
        }
        return 0;
    }

    private static long number(String[] parts, int i) {
        if (i >= parts.length) return 0;
        try {
            return Long.parseLong(parts[i]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static ServerApi.Request install(Package wanted) {
        return new ServerApi.Request("POST", ServerApi.query("/Packages/Installed/" + segment(wanted.name),
                "assemblyGuid", wanted.id, "version", wanted.version, "repositoryUrl", wanted.repositoryUrl), null);
    }

    /** A name as one part of a path. */
    private static String segment(String name) {
        return ServerApi.query("", "n", name).substring(3);
    }

    static List<Repository> repositories(JSONArray items) throws JSONException {
        List<Repository> repositories = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            Repository repository = new Repository();
            repository.name = text(item, "Name");
            repository.url = text(item, "Url");
            repository.enabled = item.optBoolean("Enabled", true);
            repositories.add(repository);
        }
        return repositories;
    }

    /** Whether an address can be a repository's. */
    static boolean isAddress(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return (lower.startsWith("https://") && url.length() > 8 || lower.startsWith("http://") && url.length() > 7)
                && url.indexOf(' ') < 0;
    }

    /**
     * The list with this repository added, or null if it is there already. The server replaces its
     * whole list, so every entry goes back as it was read.
     */
    static ServerApi.Request addRepository(JSONArray current, String name, String url) throws JSONException {
        JSONArray next = PluginStarter.withRepository(current, name, url);
        return next == null ? null : new ServerApi.Request("POST", "/Repositories", next.toString());
    }

    static ServerApi.Request removeRepository(JSONArray current, String url) throws JSONException {
        JSONArray next = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject repository = current.getJSONObject(i);
            if (!url.equals(text(repository, "Url"))) next.put(repository);
        }
        return new ServerApi.Request("POST", "/Repositories", next.toString());
    }
}
