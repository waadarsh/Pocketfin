package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** An item's subtitles: the tracks it has, those a provider offers, and removing external ones. */
final class ServerSubtitles {

    private ServerSubtitles() {}

    static final class Track {
        int index;
        String language;
        String format;
        String title;
        String path;
        boolean external;
        boolean isDefault;
        boolean forced;
        boolean hearingImpaired;

        /** Only a file beside the video can go; a track inside it is part of it. */
        boolean removable() {
            return external && !path.isEmpty();
        }
    }

    static final class Found {
        String id;
        String name;
        String provider;
        String format;
        int downloads;
        boolean exact;
        boolean forced;
        boolean hearingImpaired;
        boolean machine;
    }

    /** The server's languages, by their three letter codes. */
    static final class Languages {
        final List<ServerSettings.Choice> choices = new ArrayList<>();
        /** Every code a language goes by, to its name: German is both "ger" and "deu". */
        private final Map<String, String> names = new HashMap<>();
        private final Map<String, String> twoLetter = new HashMap<>();

        String name(String code) {
            if (code.isEmpty()) return "Unknown language";
            String name = names.get(code.toLowerCase(Locale.ROOT));
            return name == null ? code : name;
        }

        /** The three letter code of the server's details language, or English when it has none. */
        String preferred(String configured) {
            String code = configured.toLowerCase(Locale.ROOT);
            int region = code.indexOf('-');
            if (region > 0) code = code.substring(0, region);
            String three = twoLetter.get(code);
            if (three != null) return three;
            return code.length() == 3 && names.containsKey(code) ? code : "eng";
        }
    }

    private static String text(JSONObject object, String name) {
        return object.isNull(name) ? "" : object.optString(name);
    }

    static Languages languages(JSONArray cultures) throws JSONException {
        Languages languages = new Languages();
        Map<String, ServerSettings.Choice> choices = new LinkedHashMap<>();
        for (int i = 0; i < cultures.length(); i++) {
            JSONObject culture = cultures.getJSONObject(i);
            String three = text(culture, "ThreeLetterISOLanguageName");
            String name = text(culture, "DisplayName");
            if (three.isEmpty() || name.isEmpty() || choices.containsKey(three)) continue;
            choices.put(three, new ServerSettings.Choice(three, name));
            languages.names.put(three, name);
            JSONArray all = culture.optJSONArray("ThreeLetterISOLanguageNames");
            for (int n = 0; all != null && n < all.length(); n++) languages.names.put(all.getString(n), name);
            String two = text(culture, "TwoLetterISOLanguageName");
            if (!two.isEmpty() && !languages.twoLetter.containsKey(two)) languages.twoLetter.put(two, three);
        }
        languages.choices.addAll(choices.values());
        return languages;
    }

    static ServerApi.Request item(String itemId) {
        return new ServerApi.Request("GET", ServerApi.query("/Items",
                "ids", itemId, "fields", "MediaSources,MediaStreams", "enableImages", "false"), null);
    }

    /**
     * The subtitle tracks in an answer to {@link #item}. An item with several versions is read from
     * its own, which is the one the server removes files from.
     */
    static List<Track> tracks(JSONObject result, String itemId) throws JSONException {
        JSONArray items = result.getJSONArray("Items");
        if (items.length() == 0) throw new JSONException("The server no longer has this item");
        JSONObject item = items.getJSONObject(0);
        JSONArray streams = item.optJSONArray("MediaStreams");
        JSONArray sources = item.optJSONArray("MediaSources");
        for (int i = 0; sources != null && i < sources.length(); i++) {
            JSONObject source = sources.getJSONObject(i);
            if (i == 0 || itemId.equalsIgnoreCase(text(source, "Id"))) streams = source.optJSONArray("MediaStreams");
        }
        List<Track> tracks = new ArrayList<>();
        for (int i = 0; streams != null && i < streams.length(); i++) {
            JSONObject stream = streams.getJSONObject(i);
            if (!"Subtitle".equals(text(stream, "Type"))) continue;
            Track track = new Track();
            track.index = stream.getInt("Index");
            track.language = text(stream, "Language");
            track.format = text(stream, "Codec");
            track.title = text(stream, "Title");
            track.path = text(stream, "Path");
            track.external = stream.optBoolean("IsExternal");
            track.isDefault = stream.optBoolean("IsDefault");
            track.forced = stream.optBoolean("IsForced");
            track.hearingImpaired = stream.optBoolean("IsHearingImpaired");
            tracks.add(track);
        }
        return tracks;
    }

    /** "SRT · separate file · default · forced". */
    static String detail(Track track) {
        List<String> parts = new ArrayList<>();
        if (!track.format.isEmpty()) parts.add(track.format.toUpperCase(Locale.ROOT));
        parts.add(track.external ? "Separate file" : "Inside the video");
        if (track.isDefault) parts.add("Default");
        if (track.forced) parts.add("Forced");
        if (track.hearingImpaired) parts.add("For hard of hearing");
        if (!track.title.isEmpty()) parts.add(track.title);
        String detail = String.join(" · ", parts);
        return track.external && !track.path.isEmpty()
                ? detail + "\n" + track.path.substring(track.path.lastIndexOf('/') + 1) : detail;
    }

    /**
     * The same file in a list read just now, or null when it has gone. The server removes by number,
     * and numbers move when files come and go, so the one on screen is not to be trusted.
     */
    static Track sameFile(List<Track> now, Track shown) {
        for (Track track : now) {
            if (track.removable() && track.path.equals(shown.path)) return track;
        }
        return null;
    }

    /** Whether a subtitle file is listed that was not in {@code before}. */
    static boolean added(Set<String> before, List<Track> now) {
        for (Track track : now) {
            if (track.removable() && !before.contains(track.path)) return true;
        }
        return false;
    }

    static ServerApi.Request remove(String itemId, int index) {
        return new ServerApi.Request("DELETE", "/Videos/" + itemId + "/Subtitles/" + index, null);
    }

    /** Which subtitle sources the server has: plugins such as Open Subtitles. */
    static ServerApi.Request options() {
        return new ServerApi.Request("GET", "/Libraries/AvailableOptions", null);
    }

    static List<String> providers(JSONObject options) throws JSONException {
        List<String> names = new ArrayList<>();
        JSONArray fetchers = options.getJSONArray("SubtitleFetchers");
        for (int i = 0; i < fetchers.length(); i++) names.add(text(fetchers.getJSONObject(i), "Name"));
        return names;
    }

    static ServerApi.Request search(String itemId, String language) {
        return new ServerApi.Request("GET",
                "/Items/" + itemId + "/RemoteSearch/Subtitles/" + segment(language), null);
    }

    static ServerApi.Request download(String itemId, String subtitleId) {
        return new ServerApi.Request("POST",
                "/Items/" + itemId + "/RemoteSearch/Subtitles/" + segment(subtitleId), null);
    }

    private static String segment(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Found> found(JSONArray results) throws JSONException {
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject json = results.getJSONObject(i);
            Found one = new Found();
            one.id = json.getString("Id");
            one.name = text(json, "Name");
            one.provider = text(json, "ProviderName");
            one.format = text(json, "Format");
            one.downloads = json.optInt("DownloadCount");
            one.exact = json.optBoolean("IsHashMatch");
            one.forced = json.optBoolean("Forced");
            one.hearingImpaired = json.optBoolean("HearingImpaired");
            one.machine = json.optBoolean("MachineTranslated") || json.optBoolean("AiTranslated");
            found.add(one);
        }
        return found;
    }

    static String detail(Found found) {
        List<String> parts = new ArrayList<>();
        if (found.exact) parts.add("Made for this file");
        if (!found.provider.isEmpty()) parts.add(found.provider);
        if (!found.format.isEmpty()) parts.add(found.format.toUpperCase(Locale.ROOT));
        if (found.forced) parts.add("Forced");
        if (found.hearingImpaired) parts.add("For hard of hearing");
        if (found.machine) parts.add("Machine translated");
        if (found.downloads > 0) parts.add(found.downloads + " downloads");
        return String.join(" · ", parts);
    }
}
