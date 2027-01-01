package dev.waadarsh.pocketfin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What each device that watches from this server has played as it is, what had to be converted for
 * it and why, and what its app says it can play. All of it comes from the server's own list of
 * sessions; nothing is asked of the device, and no titles or users are kept. A format missing here
 * has only not been seen yet.
 */
final class DeviceChecks {

    private static final String PREFS = "pocketfin_devices";
    private static final String KEY = "seen";
    private static final int DEVICES = 30;
    private static final int CONVERSIONS = 6;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean SAMPLING = new AtomicBoolean();

    private DeviceChecks() {}

    static final class Report {
        String id;
        String name;
        String app;
        String lastSeen;
        /** Lines to read, one fact each. */
        String detail;
        /** How many different conversions were seen. */
        int conversions;
    }

    // Keeping

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONObject stored(Context context) {
        try {
            return new JSONObject(prefs(context).getString(KEY, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Asks the server what is playing and notes it, off the calling thread. Does nothing without a key. */
    static void sample(Context context) {
        Context app = context.getApplicationContext();
        if (!SAMPLING.compareAndSet(false, true)) return;
        WORKER.execute(() -> {
            try {
                String key = AdminKey.load(app);
                if (key == null) return;
                record(app, new JSONArray(new ServerApi(key).get("/Sessions?activeWithinSeconds=60")));
            } catch (IOException | JSONException e) {
                // The next sample asks again
            } finally {
                SAMPLING.set(false);
            }
        });
    }

    static synchronized void record(Context context, JSONArray sessions) throws JSONException {
        JSONObject store = stored(context);
        String before = store.toString();
        observe(store, sessions, Instant.now());
        String after = store.toString();
        if (!after.equals(before)) prefs(context).edit().putString(KEY, after).apply();
    }

    static synchronized List<Report> read(Context context) {
        try {
            return reports(stored(context));
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    static synchronized void forget(Context context, String id) {
        JSONObject store = stored(context);
        store.remove(id);
        prefs(context).edit().putString(KEY, store.toString()).apply();
    }

    // Noting

    private static String text(JSONObject object, String name) {
        return object == null || object.isNull(name) ? "" : object.optString(name);
    }

    /** Adds what the sessions show to what was noted before. */
    static void observe(JSONObject store, JSONArray sessions, Instant now) throws JSONException {
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject session = sessions.getJSONObject(i);
            String id = text(session, "DeviceId");
            // Pocketfin's own sign-in is how the server is run, not something that watches
            if (id.isEmpty() || id.startsWith("pocketfin-")) continue;
            JSONObject item = session.optJSONObject("NowPlayingItem");
            JSONObject capabilities = session.optJSONObject("Capabilities");
            JSONObject says = declared(capabilities == null ? null : capabilities.optJSONObject("DeviceProfile"));
            if (item == null && says == null) continue;

            JSONObject device = store.optJSONObject(id);
            if (device == null) {
                device = new JSONObject();
                store.put(id, device);
            }
            device.put("name", text(session, "DeviceName"));
            device.put("app", (text(session, "Client") + " " + text(session, "ApplicationVersion")).trim());
            if (says != null) device.put("says", says);
            if (item != null) {
                device.put("seen", now.truncatedTo(ChronoUnit.MINUTES).toString());
                played(device, session, item);
            }
        }
        while (store.length() > DEVICES) store.remove(oldest(store));
    }

    private static String oldest(JSONObject store) {
        String found = null;
        String when = null;
        for (Iterator<String> ids = store.keys(); ids.hasNext(); ) {
            String id = ids.next();
            String seen = text(store.optJSONObject(id), "seen");
            if (when == null || seen.compareTo(when) < 0) {
                found = id;
                when = seen;
            }
        }
        return found;
    }

    private static void played(JSONObject device, JSONObject session, JSONObject item) throws JSONException {
        JSONObject state = session.optJSONObject("PlayState");
        String method = text(state, "PlayMethod");
        JSONObject info = session.optJSONObject("TranscodingInfo");
        boolean direct = "DirectPlay".equals(method);
        // Until the server says what it is doing, there is nothing to tell apart
        if (!direct && info == null) return;
        if (!direct && !"Transcode".equals(method) && !"DirectStream".equals(method)) return;

        JSONObject video = null;
        JSONObject audio = null;
        int chosen = state == null ? -1 : state.optInt("AudioStreamIndex", -1);
        JSONArray streams = item.optJSONArray("MediaStreams");
        for (int i = 0; streams != null && i < streams.length(); i++) {
            JSONObject stream = streams.getJSONObject(i);
            String type = text(stream, "Type");
            if ("Video".equals(type) && video == null) video = stream;
            if ("Audio".equals(type) && (audio == null || stream.optInt("Index", -2) == chosen)) audio = stream;
        }

        boolean videoKept = direct || info.optBoolean("IsVideoDirect");
        boolean audioKept = direct || info.optBoolean("IsAudioDirect");
        if (video != null && videoKept) {
            add(device, "videos", codec(video));
            add(device, "ranges", range(video));
            int width = video.optInt("Width");
            int height = video.optInt("Height");
            if ((long) width * height > (long) device.optInt("width") * device.optInt("height")) {
                device.put("width", width).put("height", height);
            }
        }
        if (audio != null && audioKept) add(device, "audios", codec(audio));
        if (direct) {
            add(device, "containers", text(item, "Container").toUpperCase(Locale.ROOT));
            return;
        }

        // What the server sends instead is something the device takes too
        String sentVideo = text(info, "VideoCodec").toUpperCase(Locale.ROOT);
        String sentAudio = text(info, "AudioCodec").toUpperCase(Locale.ROOT);
        List<String> changes = new ArrayList<>();
        if (video != null && !videoKept) {
            add(device, "videos", sentVideo);
            String from = (codec(video) + " " + resolution(video.optInt("Width"), video.optInt("Height"))
                    + " " + range(video)).trim().replaceAll(" +", " ");
            changes.add("Video " + from + (sentVideo.isEmpty() ? "" : " to " + sentVideo));
        }
        if (audio != null && !audioKept) {
            add(device, "audios", sentAudio);
            changes.add("Audio " + codec(audio) + (sentAudio.isEmpty() ? "" : " to " + sentAudio));
        }
        List<String> reasons = new ArrayList<>();
        JSONArray list = info.optJSONArray("TranscodeReasons");
        for (int r = 0; list != null && r < list.length(); r++) reasons.add(why(list.getString(r)));
        String what = changes.isEmpty() ? "Repackaged, picture and sound unchanged" : String.join(", ", changes);
        converted(device, what, String.join("; ", reasons));
    }

    /** Puts this conversion first, once. */
    private static void converted(JSONObject device, String what, String why) throws JSONException {
        JSONArray before = device.optJSONArray("converted");
        JSONArray next = new JSONArray().put(new JSONObject().put("what", what).put("why", why));
        for (int i = 0; before != null && i < before.length() && next.length() < CONVERSIONS; i++) {
            JSONObject old = before.getJSONObject(i);
            if (!what.equals(text(old, "what")) || !why.equals(text(old, "why"))) next.put(old);
        }
        device.put("converted", next);
    }

    /** What the app told the server it plays without conversion, or null when it told nothing. */
    private static JSONObject declared(JSONObject profile) throws JSONException {
        if (profile == null) return null;
        JSONObject says = new JSONObject();
        JSONArray direct = profile.optJSONArray("DirectPlayProfiles");
        for (int i = 0; direct != null && i < direct.length(); i++) {
            JSONObject entry = direct.getJSONObject(i);
            // The entries for music alone say nothing about watching
            if (!"Video".equals(text(entry, "Type"))) continue;
            addAll(says, "videos", text(entry, "VideoCodec"));
            addAll(says, "containers", text(entry, "Container"));
            addAll(says, "audios", text(entry, "AudioCodec"));
        }
        return says.length() == 0 ? null : says;
    }

    private static void addAll(JSONObject to, String name, String list) throws JSONException {
        // A list that starts with a minus names what is left out, which says nothing about the rest
        if (list.startsWith("-")) return;
        for (String value : list.split(",")) add(to, name, value.trim().toUpperCase(Locale.ROOT));
    }

    private static void add(JSONObject to, String name, String value) throws JSONException {
        if (value.isEmpty()) return;
        JSONArray values = to.optJSONArray(name);
        if (values == null) {
            values = new JSONArray();
            to.put(name, values);
        }
        for (int i = 0; i < values.length(); i++) {
            if (value.equals(values.getString(i))) return;
        }
        values.put(value);
    }

    private static String codec(JSONObject stream) {
        return text(stream, "Codec").toUpperCase(Locale.ROOT);
    }

    private static String range(JSONObject video) {
        String type = text(video, "VideoRangeType");
        if (type.isEmpty() || "Unknown".equals(type)) type = text(video, "VideoRange");
        if ("Unknown".equals(type)) return "";
        if (type.startsWith("DOVI")) return "Dolby Vision";
        return "HDR10Plus".equals(type) ? "HDR10+" : type;
    }

    static String resolution(int width, int height) {
        if (width <= 0 || height <= 0) return "";
        if (width >= 3200 || height >= 1800) return "4K";
        if (width >= 1800 || height >= 1000) return "1080p";
        if (width >= 1200 || height >= 700) return "720p";
        return height + "p";
    }

    /** One of Jellyfin's transcode reasons in everyday words. */
    static String why(String reason) {
        switch (reason) {
            case "ContainerNotSupported":
                return "the app cannot open this kind of file";
            case "VideoCodecNotSupported":
                return "the app cannot play this video format";
            case "AudioCodecNotSupported":
                return "the app cannot play this sound format";
            case "SubtitleCodecNotSupported":
                return "the app cannot show these subtitles itself";
            case "VideoRangeTypeNotSupported":
                return "the app cannot show this HDR format";
            case "VideoResolutionNotSupported":
                return "the picture is larger than the app takes";
            case "AudioChannelsNotSupported":
                return "the app takes fewer sound channels";
            case "ContainerBitrateExceedsLimit":
                return "the file is over the quality limit set in the app";
            default:
                return ServerData.words(reason);
        }
    }

    // Reading back

    private static String joined(JSONObject device, String name) throws JSONException {
        JSONArray values = device == null ? null : device.optJSONArray(name);
        List<String> found = new ArrayList<>();
        for (int i = 0; values != null && i < values.length(); i++) found.add(values.getString(i));
        return String.join(", ", found);
    }

    private static void line(StringBuilder to, String label, String value) {
        if (value.isEmpty()) return;
        if (to.length() > 0 && to.charAt(to.length() - 1) != '\n') to.append('\n');
        to.append(label).append(": ").append(value);
    }

    /** The noted devices, the one that played last first. */
    static List<Report> reports(JSONObject store) throws JSONException {
        List<Report> reports = new ArrayList<>();
        for (Iterator<String> ids = store.keys(); ids.hasNext(); ) {
            String id = ids.next();
            JSONObject device = store.getJSONObject(id);
            Report report = new Report();
            report.id = id;
            report.name = text(device, "name");
            report.app = text(device, "app");
            report.lastSeen = text(device, "seen");

            StringBuilder played = new StringBuilder();
            line(played, "Video", joined(device, "videos"));
            line(played, "Sound", joined(device, "audios"));
            line(played, "Largest picture", resolution(device.optInt("width"), device.optInt("height")));
            line(played, "Picture range", joined(device, "ranges"));
            line(played, "Files", joined(device, "containers"));

            StringBuilder says = new StringBuilder();
            JSONObject declared = device.optJSONObject("says");
            line(says, "Video", joined(declared, "videos"));
            line(says, "Sound", joined(declared, "audios"));
            line(says, "Files", joined(declared, "containers"));

            StringBuilder converted = new StringBuilder();
            JSONArray conversions = device.optJSONArray("converted");
            report.conversions = conversions == null ? 0 : conversions.length();
            for (int i = 0; i < report.conversions; i++) {
                JSONObject one = conversions.getJSONObject(i);
                if (i > 0) converted.append('\n');
                converted.append(text(one, "what"));
                String why = text(one, "why");
                if (!why.isEmpty()) converted.append("\nBecause ").append(why);
            }

            List<String> parts = new ArrayList<>();
            if (played.length() > 0) parts.add("Has played\n" + played);
            if (says.length() > 0) parts.add("The app says it plays\n" + says);
            parts.add(converted.length() > 0 ? "Converted for it\n" + converted : "No conversion seen");
            report.detail = String.join("\n\n", parts);
            reports.add(report);
        }
        reports.sort((a, b) -> b.lastSeen.compareTo(a.lastSeen));
        return reports;
    }
}
