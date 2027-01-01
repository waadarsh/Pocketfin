package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Jellyfin's API on this phone, as used to run the server from Pocketfin. Shapes follow the API
 * description Jellyfin 12.4 serves. Nothing here logs a request, so no password or key reaches the
 * log. Call off the main thread.
 */
final class ServerApi {

    static final String HOST = "127.0.0.1";
    static final int PORT = 8096;
    private static final String CLIENT = "MediaBrowser Client=\"Pocketfin\", Device=\"Server phone\", "
            + "DeviceId=\"pocketfin-admin\", Version=\"1\"";
    static final String KEY_APP = "Pocketfin";

    /** A request the server turned down. */
    static final class Refused extends IOException {
        final int code;

        Refused(String method, String path, int code, String detail) {
            super(method + " " + path + " answered " + code + (detail.isEmpty() ? "" : ": " + detail));
            this.code = code;
        }
    }

    /** One call to make: what {@link #send} takes. */
    static final class Request {
        final String method;
        final String path;
        final String body;

        Request(String method, String path, String body) {
            this.method = method;
            this.path = path;
            this.body = body;
        }
    }

    private final String token;
    private int readTimeout = 30000;

    /** A null token is for the calls Jellyfin answers without one. */
    ServerApi(String token) {
        this.token = token;
    }

    /** Waits longer for an answer, for a call that asks the online databases or deletes folders. */
    void patient() {
        readTimeout = 120000;
    }

    static String authorization(String token) {
        return token == null ? CLIENT : CLIENT + ", Token=\"" + token + "\"";
    }

    String get(String path) throws IOException {
        return send(new Request("GET", path, null));
    }

    String send(Request request) throws IOException {
        String path = request.path;
        HttpURLConnection connection = (HttpURLConnection) new URL("http://" + HOST + ":" + PORT + path).openConnection();
        try {
            connection.setRequestMethod(request.method);
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(readTimeout);
            connection.setRequestProperty("Authorization", authorization(token));
            if (request.body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(request.body.getBytes(StandardCharsets.UTF_8));
                }
            } else if (request.method.equals("POST")) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(0);
                connection.getOutputStream().close();
            }
            int code = connection.getResponseCode();
            if (code >= 300) {
                String detail = read(connection.getErrorStream()).trim();
                // A short plain sentence from the server is worth showing; a page of HTML is not
                if (detail.length() > 200 || detail.startsWith("<")) detail = "";
                throw new Refused(request.method, shownPath(path), code, detail);
            }
            return code == 204 ? "" : read(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = stream.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }

    /** {@code path} with the pairs of names and values that follow as its query. */
    static String query(String path, String... pairs) {
        StringBuilder full = new StringBuilder(path);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            full.append(i == 0 ? '?' : '&').append(pairs[i]).append('=').append(encode(pairs[i + 1]));
        }
        return full.toString();
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    // Signing in and the key

    static Request signIn(String username, String password) throws JSONException {
        return new Request("POST", "/Users/AuthenticateByName",
                new JSONObject().put("Username", username).put("Pw", password).toString());
    }

    /** The newest key made for Pocketfin in an answer to {@code GET /Auth/Keys}, or null. */
    static String pocketfinKey(String keys) throws JSONException {
        JSONArray items = new JSONObject(keys).getJSONArray("Items");
        String key = null;
        String newest = "";
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            String created = item.optString("DateCreated");
            if (KEY_APP.equals(item.optString("AppName")) && created.compareTo(newest) >= 0) {
                key = item.getString("AccessToken");
                newest = created;
            }
        }
        return key;
    }

    /**
     * Signs an administrator in, takes the server's Pocketfin key (making it the first time) and
     * signs out again. Only the key is returned; the password is not kept.
     */
    static String fetchKey(String username, String password) throws IOException, JSONException {
        JSONObject answer = new JSONObject(new ServerApi(null).send(signIn(username, password)));
        ServerApi session = new ServerApi(answer.getString("AccessToken"));
        try {
            if (!answer.getJSONObject("User").getJSONObject("Policy").optBoolean("IsAdministrator")) {
                throw new IOException(username + " is not an administrator");
            }
            String key = pocketfinKey(session.get("/Auth/Keys"));
            if (key == null) {
                session.send(new Request("POST", query("/Auth/Keys", "app", KEY_APP), null));
                key = pocketfinKey(session.get("/Auth/Keys"));
            }
            if (key == null) throw new IOException("The server did not make a key");
            return key;
        } finally {
            try {
                session.send(new Request("POST", "/Sessions/Logout", null));
            } catch (IOException ignored) {
                // The session ends with the server anyway
            }
        }
    }

    // First-time setup

    static boolean setupDone(String publicInfo) throws JSONException {
        return new JSONObject(publicInfo).optBoolean("StartupWizardCompleted", true);
    }

    static Request startupUser(String name, String password) throws JSONException {
        return new Request("POST", "/Startup/User",
                new JSONObject().put("Name", name).put("Password", password).toString());
    }

    /** Something that can make a call: the server, or a stand-in for it in a test. */
    interface Sender {
        String send(Request request) throws IOException;
    }

    /**
     * What the web wizard does. An empty server name, language or country leaves the server's own.
     * An account that already has a password, from a setup that stopped half way, is left as it is.
     */
    static void finishSetup(Sender api, String name, String password, String serverName, String language,
            String country) throws IOException, JSONException {
        String current = api.send(new Request("GET", "/Startup/Configuration", null));
        api.send(ServerSettings.startupConfiguration(current, serverName, language, country));
        // Reading the first user creates it; writing names it
        api.send(new Request("GET", "/Startup/User", null));
        try {
            api.send(startupUser(name, password));
        } catch (Refused e) {
            if (e.code != 403) throw e;
        }
        api.send(new Request("POST", "/Startup/Complete", null));
    }

    /** The path as it may be shown: a key being revoked is part of its own address. */
    static String shownPath(String path) {
        String plain = path.split("\\?")[0];
        return plain.startsWith("/Auth/Keys/") ? "/Auth/Keys/…" : plain;
    }

    // Libraries. None of these touches a media file: a library is only a list of folders.

    static Request addLibrary(String name, String type, String path) throws JSONException {
        // The folder goes in the body: in the query, a comma in its name would split it in two
        JSONObject options = new JSONObject()
                .put("PathInfos", new JSONArray().put(new JSONObject().put("Path", path)));
        return new Request("POST",
                query("/Library/VirtualFolders", "name", name, "collectionType", type, "refreshLibrary", "true"),
                new JSONObject().put("LibraryOptions", options).toString());
    }

    static Request addFolder(String library, String path) throws JSONException {
        return new Request("POST", query("/Library/VirtualFolders/Paths", "refreshLibrary", "true"),
                new JSONObject().put("Name", library).put("PathInfo", new JSONObject().put("Path", path)).toString());
    }

    static Request removeFolder(String library, String path) {
        return new Request("DELETE",
                query("/Library/VirtualFolders/Paths", "name", library, "path", path, "refreshLibrary", "true"), null);
    }

    static Request renameLibrary(String name, String newName) {
        return new Request("POST",
                query("/Library/VirtualFolders/Name", "name", name, "newName", newName, "refreshLibrary", "true"), null);
    }

    static Request removeLibrary(String name) {
        return new Request("DELETE", query("/Library/VirtualFolders", "name", name, "refreshLibrary", "true"), null);
    }

    static Request libraryOptions(String itemId, JSONObject options) throws JSONException {
        return new Request("POST", "/Library/VirtualFolders/LibraryOptions",
                new JSONObject().put("Id", itemId).put("LibraryOptions", options).toString());
    }

    static Request scanLibraries() {
        return new Request("POST", "/Library/Refresh", null);
    }

    // Users

    static Request addUser(String name, String password) throws JSONException {
        return new Request("POST", "/Users/New",
                new JSONObject().put("Name", name).put("Password", password).toString());
    }

    static Request deleteUser(String id) {
        return new Request("DELETE", "/Users/" + id, null);
    }

    static Request setPassword(String id, String password) throws JSONException {
        return new Request("POST", query("/Users/Password", "userId", id),
                new JSONObject().put("NewPw", password).toString());
    }

    static Request removePassword(String id) throws JSONException {
        return new Request("POST", query("/Users/Password", "userId", id),
                new JSONObject().put("ResetPassword", true).toString());
    }

    /**
     * The user's policy with the libraries they see changed. The server replaces the whole policy, so
     * it has to be the one just read from it.
     */
    static Request setAccess(String id, JSONObject policy, boolean all, Iterable<String> libraryIds)
            throws JSONException {
        JSONObject next = new JSONObject(policy.toString()).put("EnableAllFolders", all);
        JSONArray folders = new JSONArray();
        if (!all) for (String library : libraryIds) folders.put(library);
        return new Request("POST", "/Users/" + id + "/Policy", next.put("EnabledFolders", folders).toString());
    }

    /**
     * The user's policy as it is now. The server replaces the whole of it when sent one, so a change
     * made from what a screen read earlier would undo whatever changed since.
     */
    static JSONObject policy(ServerApi api, String id) throws IOException, JSONException {
        return new JSONObject(api.get("/Users/" + id)).getJSONObject("Policy");
    }

    // Quick Connect

    /** Signs the device that shows {@code code} in as that user. */
    static Request quickConnect(String code, String userId) {
        return new Request("POST", query("/QuickConnect/Authorize", "code", code, "userId", userId), null);
    }

    /** Ends that device's sign-in; it has to sign in again. */
    static Request signOutDevice(String id) {
        return new Request("DELETE", query("/Devices", "id", id), null);
    }

    // Tasks

    static Request runTask(String id, boolean run) {
        return new Request(run ? "POST" : "DELETE", "/ScheduledTasks/Running/" + id, null);
    }
}
