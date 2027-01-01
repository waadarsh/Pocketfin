package dev.waadarsh.pocketfin;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import dev.waadarsh.pocketfin.ui.Poster;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Keeps the recently added posters of the dashboard under "Your server". It reads only when asked to
 * with the server ready, and then at most once a minute: it has no timer of its own. Nothing here is logged, so no key reaches the
 * log. Call on the main thread.
 */
final class RecentPosters {

    static final long FRESH_MS = 60_000;

    /** The server, asked off the main thread. */
    interface Source {
        String get(String path) throws IOException;

        /** Null when the server has no such picture. */
        Bitmap image(String path);
    }

    /** Null while nobody has signed the app in to the server. */
    private final Supplier<Source> connect;
    private final Executor worker;
    private final Executor main;
    private final LongSupplier clock;
    private Consumer<List<Poster>> screen;

    private List<Poster> posters = Collections.emptyList();
    private long readAt;
    private boolean read;
    private boolean reading;
    /** Goes up when the server stops, so an answer still on its way is dropped. */
    private int generation;
    /** Only the worker touches this. */
    private final Map<String, Bitmap> pictures = new HashMap<>();

    RecentPosters(Supplier<Source> connect, Executor worker, Executor main, LongSupplier clock) {
        this.connect = connect;
        this.worker = worker;
        this.main = main;
        this.clock = clock;
    }

    /** Ends the reading thread. {@link #update} must not be called afterwards. */
    void close() {
        if (worker instanceof ExecutorService) ((ExecutorService) worker).shutdown();
    }

    static RecentPosters create(Context context) {
        Context app = context.getApplicationContext();
        Handler handler = new Handler(Looper.getMainLooper());
        return new RecentPosters(() -> {
            String key = AdminKey.load(app);
            return key == null ? null : server(key);
        }, Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "pocketfin-posters");
            thread.setDaemon(true);
            return thread;
        }), handler::post, SystemClock::elapsedRealtime);
    }

    /** Lets go of the pictures to free memory. The next {@link #update} reads them again. */
    void trim() {
        generation++;
        read = false;
        reading = false;
        posters = Collections.emptyList();
        if (screen != null) screen.accept(posters);
        // After any read still running, which would otherwise fill the cache again
        worker.execute(pictures::clear);
    }

    /**
     * @param visible whether the posters are on screen
     * @param ready whether the server answers
     * @param show takes the posters to draw; an empty list hides the section
     */
    void update(boolean visible, boolean ready, Consumer<List<Poster>> show) {
        screen = show;
        if (!ready) {
            generation++;
            read = false;
            reading = false;
            posters = Collections.emptyList();
            show.accept(posters);
            return;
        }
        show.accept(posters);
        if (!visible || reading || (read && clock.getAsLong() - readAt < FRESH_MS)) return;
        reading = true;
        int asked = generation;
        worker.execute(() -> read(asked));
    }

    private void read(int asked) {
        List<Poster> found = null;
        boolean signedIn = true;
        try {
            Source source = connect.get();
            if (source == null) {
                signedIn = false;
                found = Collections.emptyList();
            } else {
                found = fetch(source);
            }
        } catch (ServerApi.Refused e) {
            // A key the server no longer takes shows nothing; the dashboard asks to sign in again
            if (e.code == 401) found = Collections.emptyList();
        } catch (IOException | JSONException ignored) {
            // What was last read stays
        }
        List<Poster> answer = found;
        // Signing in costs no request to notice, so it is looked for again at once
        boolean keep = signedIn;
        main.execute(() -> {
            if (asked != generation) return;
            reading = false;
            read = keep;
            readAt = clock.getAsLong();
            if (answer == null) return;
            posters = answer;
            screen.accept(posters);
        });
    }

    private List<Poster> fetch(Source source) throws IOException, JSONException {
        String admin = LibraryPosters.admin(new JSONArray(source.get("/Users")));
        if (admin == null) return Collections.emptyList();
        List<Poster> found = new ArrayList<>();
        Map<String, Bitmap> kept = new HashMap<>();
        for (LibraryPosters.Item item : LibraryPosters.items(new JSONArray(source.get(LibraryPosters.latest(admin))))) {
            Bitmap picture = null;
            if (!item.imageTag.isEmpty()) {
                String path = LibraryPosters.image(item);
                picture = pictures.get(path);
                if (picture == null) picture = source.image(path);
                if (picture != null) kept.put(path, picture);
            }
            found.add(new Poster(item.id, item.serverId, item.title, item.subtitle, picture));
        }
        // Only what is still shown is held on to
        pictures.clear();
        pictures.putAll(kept);
        return found;
    }

    private static Source server(String key) {
        ServerApi api = new ServerApi(key);
        return new Source() {
            @Override
            public String get(String path) throws IOException {
                return api.get(path);
            }

            @Override
            public Bitmap image(String path) {
                try {
                    HttpURLConnection connection = (HttpURLConnection)
                            new URL("http://" + ServerApi.HOST + ":" + ServerApi.PORT + path).openConnection();
                    try {
                        connection.setConnectTimeout(3000);
                        connection.setReadTimeout(15000);
                        connection.setRequestProperty("Authorization", ServerApi.authorization(key));
                        if (connection.getResponseCode() != 200) return null;
                        try (InputStream in = connection.getInputStream()) {
                            BitmapFactory.Options options = new BitmapFactory.Options();
                            options.inPreferredConfig = Bitmap.Config.RGB_565;
                            return BitmapFactory.decodeStream(in, null, options);
                        }
                    } finally {
                        connection.disconnect();
                    }
                } catch (IOException e) {
                    return null;
                }
            }
        };
    }
}
