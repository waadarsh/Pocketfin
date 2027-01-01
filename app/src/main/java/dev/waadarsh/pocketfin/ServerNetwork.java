package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The part of Jellyfin's network configuration these screens change: remote access and the
 * addresses the server gives out. Ports, listening addresses, HTTPS and the base URL are never
 * written: Pocketfin itself reaches the server at http://127.0.0.1:8096. The server replaces the
 * whole configuration it is sent, so every change starts from the one just read.
 */
final class ServerNetwork {

    static final String PATH = "/System/Configuration/network";
    private static final String REMOTE = "EnableRemoteAccess";
    private static final String PUBLISHED = "PublishedServerUriBySubnet";

    private ServerNetwork() {}

    /** An address the server gives to the devices {@code who} names, as stored: {@code who=address}. */
    static final class Published {
        final String entry;
        final String who;
        final String address;

        Published(String entry) {
            this.entry = entry;
            int split = entry.indexOf('=');
            who = split < 0 ? "" : entry.substring(0, split).trim();
            address = split < 0 ? entry : entry.substring(split + 1).trim();
        }

        String label() {
            switch (who.toLowerCase(Locale.ROOT)) {
                case "all":
                    return "Every device";
                case "internal":
                    return "Devices on the home network";
                case "external":
                    return "Devices from outside";
                default:
                    return who.isEmpty() ? "Not readable" : "Devices on " + who;
            }
        }
    }

    /** Whether this is a whole network configuration, and so safe to send back. */
    private static JSONObject checked(String configuration) throws JSONException {
        JSONObject config = new JSONObject(configuration);
        if (!config.has(REMOTE) || !config.has("InternalHttpPort")) {
            throw new JSONException("The server did not give its network settings");
        }
        return config;
    }

    static boolean remoteAccess(String configuration) throws JSONException {
        return checked(configuration).getBoolean(REMOTE);
    }

    static List<Published> published(String configuration) throws JSONException {
        JSONArray entries = checked(configuration).optJSONArray(PUBLISHED);
        List<Published> found = new ArrayList<>();
        for (int i = 0; entries != null && i < entries.length(); i++) found.add(new Published(entries.getString(i)));
        return found;
    }

    /** How many addresses the list of allowed or blocked outside devices holds. */
    static int filtered(String configuration) throws JSONException {
        JSONArray entries = checked(configuration).optJSONArray("RemoteIPFilter");
        int count = 0;
        for (int i = 0; entries != null && i < entries.length(); i++) {
            if (!entries.getString(i).trim().isEmpty()) count++;
        }
        return count;
    }

    static ServerApi.Request setRemoteAccess(String configuration, boolean on) throws JSONException {
        return save(checked(configuration).put(REMOTE, on));
    }

    /** What is wrong with an address to give out, or null. */
    static String problem(String address) {
        // The server splits an entry at "=", so one in the address would break every entry
        if (address.indexOf('=') >= 0) return "The address cannot contain \"=\".";
        try {
            URI uri = new URI(address);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null) return null;
        } catch (URISyntaxException e) {
            // Said below
        }
        return "Enter a full address, such as https://media.example.com";
    }

    /** Adds an address for {@code who}, in place of one already given to them. */
    static ServerApi.Request publish(String configuration, String who, String address) throws JSONException {
        if (problem(address) != null) throw new JSONException(problem(address));
        JSONObject config = checked(configuration);
        JSONArray next = new JSONArray();
        for (Published old : published(configuration)) {
            if (!old.who.equalsIgnoreCase(who)) next.put(old.entry);
        }
        return save(config.put(PUBLISHED, next.put(who + "=" + address)));
    }

    static ServerApi.Request unpublish(String configuration, String entry) throws JSONException {
        JSONObject config = checked(configuration);
        JSONArray next = new JSONArray();
        for (Published old : published(configuration)) {
            if (!old.entry.equals(entry)) next.put(old.entry);
        }
        return save(config.put(PUBLISHED, next));
    }

    private static ServerApi.Request save(JSONObject config) {
        return new ServerApi.Request("POST", PATH, config.toString());
    }
}
