package dev.waadarsh.pocketfin;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Stops and restarts Jellyfin's heavy scheduled tasks through the server's own API. It signs in with
 * an administrator password the app already keeps encrypted. Call off the main thread.
 */
public final class JellyfinTasks {

    private static final String TAG = "JellyfinTasks";
    private static final String SERVER = "http://127.0.0.1:8096";
    private static final String CLIENT = "MediaBrowser Client=\"Pocketfin\", Device=\"Server phone\", "
            + "DeviceId=\"pocketfin-server\", Version=\"1\"";

    static final class Task {
        final String id;
        final String key;
        final boolean running;

        Task(String id, String key, boolean running) {
            this.id = id;
            this.key = key;
            this.running = running;
        }
    }

    private String token;

    /** Library scan, trickplay, chapter images and intro or credits detection. */
    static boolean isHeavy(String key) {
        if (key == null) return false;
        return key.equals("RefreshLibrary") || key.equals("RefreshTrickplayImages")
                || key.equals("RefreshChapterImages") || key.equals("TaskExtractMediaSegments")
                || key.equals("KeyframeExtraction") || key.equals("AudioNormalization")
                || key.contains("Intro");
    }

    static List<Task> parse(String json) throws JSONException {
        JSONArray array = new JSONArray(json);
        List<Task> tasks = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject task = array.getJSONObject(i);
            tasks.add(new Task(task.getString("Id"), task.optString("Key"),
                    "Running".equals(task.optString("State"))));
        }
        return tasks;
    }

    /** An administrator whose password is known, or who has none. Null if there is none. */
    static JellyfinAccountManager.JellyfinUser signInUser(List<JellyfinAccountManager.JellyfinUser> users) {
        for (JellyfinAccountManager.JellyfinUser user : users) {
            if (user.isAdmin && (!user.hasPassword || !user.knownPlaintextPassword.isEmpty())) return user;
        }
        return null;
    }

    /**
     * While heavy work is not allowed, stops heavy tasks and notes them in {@code stopped}. Once it
     * is allowed, starts those again. Returns false if the server could not be asked.
     */
    boolean apply(Context context, boolean allowed, Set<String> stopped) {
        if (allowed && stopped.isEmpty()) return true;
        try {
            for (Task task : parse(call(context, "GET", "/ScheduledTasks"))) {
                if (!allowed && task.running && isHeavy(task.key)) {
                    call(context, "DELETE", "/ScheduledTasks/Running/" + task.id);
                    stopped.add(task.id);
                    Log.i(TAG, "Stopped " + task.key + " until the phone is charging and cool");
                } else if (allowed && stopped.contains(task.id) && !task.running) {
                    call(context, "POST", "/ScheduledTasks/Running/" + task.id);
                    Log.i(TAG, "Started " + task.key + " again");
                }
            }
            if (allowed) stopped.clear();
            return true;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Could not manage Jellyfin tasks: " + e.getMessage());
            return false;
        }
    }

    /** Starts or stops the library scan. Returns false if the server could not be asked. */
    boolean setScan(Context context, boolean run) {
        try {
            for (Task task : parse(call(context, "GET", "/ScheduledTasks"))) {
                if ("RefreshLibrary".equals(task.key) && task.running != run) {
                    call(context, run ? "POST" : "DELETE", "/ScheduledTasks/Running/" + task.id);
                }
            }
            return true;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Could not manage the library scan: " + e.getMessage());
            return false;
        }
    }

    /** One request to the server, signed in. */
    interface Sender {
        void send(ServerApi.Request request) throws IOException, JSONException;
    }

    /** Asks the server to scan every library, signed in as above. */
    public static boolean refreshLibraries(Context context) {
        JellyfinTasks server = new JellyfinTasks();
        return scan(request -> server.call(context, request.method, request.path, request.body));
    }

    /**
     * Tries twice: a refused saved key is forgotten by the first try, so the second signs in with
     * the password.
     */
    static boolean scan(Sender sender) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                sender.send(ServerApi.scanLibraries());
                return true;
            } catch (IOException | JSONException e) {
                Log.w(TAG, "Could not ask for a library scan: " + e.getMessage());
            }
        }
        return false;
    }

    private String call(Context context, String method, String path) throws IOException, JSONException {
        return call(context, method, path, null);
    }

    /** A request as the signed-in administrator, with a JSON body if one is given. */
    String call(Context context, String method, String path, String body) throws IOException, JSONException {
        if (token == null) signIn(context);
        HttpURLConnection connection = open(method, path, CLIENT + ", Token=\"" + token + "\"");
        try {
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            if (code == 401) {
                // A revoked key is forgotten; either way the next check signs in again
                if (token.equals(AdminKey.load(context))) AdminKey.clear(context);
                token = null;
            }
            if (code >= 300) throw new IOException(method + " " + path + " answered " + code);
            return code == 204 ? "" : read(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private void signIn(Context context) throws IOException, JSONException {
        token = AdminKey.load(context);
        if (token != null) return;
        JellyfinAccountManager.JellyfinUser user = signInUser(JellyfinAccountManager.getRegisteredUsers(context));
        if (user == null) throw new IOException("No administrator password is known");
        HttpURLConnection connection = open("POST", "/Users/AuthenticateByName", CLIENT);
        try {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            JSONObject body = new JSONObject()
                    .put("Username", user.username).put("Pw", user.knownPlaintextPassword);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("Sign-in answered " + code);
            token = new JSONObject(read(connection.getInputStream())).getString("AccessToken");
            Log.i(TAG, "Signed in to Jellyfin");
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String method, String path, String authorization) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(SERVER + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Authorization", authorization);
        return connection;
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = stream.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }
}
