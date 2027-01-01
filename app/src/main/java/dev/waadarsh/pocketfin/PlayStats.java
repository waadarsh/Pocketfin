package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Adds up what the dashboard charts: plays from the activity log, and the formats of the videos. */
final class PlayStats {

    static final int DAYS = 30;
    private static final int WEEK = 7;

    static final class Plays {
        /** One count for each of the last {@link #DAYS} days, today last. */
        final int[] perDay = new int[DAYS];
        final Map<String, Integer> byItem = new LinkedHashMap<>();
        int total;
        /** The oldest day the log has any entry for, to tell how far back it really goes. */
        LocalDate oldest;
    }

    static final class Formats {
        final Map<String, Integer> resolutions = new LinkedHashMap<>();
        final Map<String, Integer> codecs = new LinkedHashMap<>();
    }

    /** The start of the oldest day counted. */
    static Instant since(LocalDate today, ZoneId zone) {
        return today.minusDays(DAYS - 1).atStartOfDay(zone).toInstant();
    }

    /** Counts the entries that say something started playing. */
    static void add(Plays plays, JSONArray entries, LocalDate today, ZoneId zone) throws JSONException {
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            LocalDate day = Instant.parse(entry.getString("Date")).atZone(zone).toLocalDate();
            if (plays.oldest == null || day.isBefore(plays.oldest)) plays.oldest = day;
            String type = entry.optString("Type");
            if (!type.equals("VideoPlayback") && !type.equals("AudioPlayback")) continue;
            long age = ChronoUnit.DAYS.between(day, today);
            if (age < 0 || age >= DAYS) continue;
            plays.perDay[DAYS - 1 - (int) age]++;
            plays.total++;
            if (!entry.isNull("ItemId")) plays.byItem.merge(entry.getString("ItemId"), 1, Integer::sum);
        }
    }

    /** Plays in the last seven days, today included. */
    static int lastWeek(Plays plays) {
        return sum(plays, DAYS - WEEK);
    }

    /**
     * Plays in the seven days before those, or null when the log does not reach back past them:
     * a count over part of a week would make the change look bigger than it is.
     */
    static Integer weekBefore(Plays plays, LocalDate today) {
        if (plays.oldest == null || !plays.oldest.isBefore(today.minusDays(2 * WEEK - 1))) return null;
        return sum(plays, DAYS - 2 * WEEK);
    }

    private static int sum(Plays plays, int from) {
        int sum = 0;
        for (int i = from; i < from + WEEK; i++) sum += plays.perDay[i];
        return sum;
    }

    /**
     * The same plays counted by title, a series' episodes together. Items the server no longer has
     * are left out.
     */
    static Map<String, Integer> byTitle(Plays plays, JSONArray items) throws JSONException {
        Map<String, Integer> titles = new LinkedHashMap<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            Integer count = plays.byItem.get(item.getString("Id"));
            if (count == null) continue;
            String series = item.isNull("SeriesName") ? "" : item.optString("SeriesName");
            titles.merge(series.isEmpty() ? item.optString("Name") : series, count, Integer::sum);
        }
        return titles;
    }

    /** The largest counts first. */
    static List<Map.Entry<String, Integer>> top(Map<String, Integer> counts, int limit) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        return sorted.subList(0, Math.min(limit, sorted.size()));
    }

    /** Adds the first video stream of each item. */
    static void addVideos(Formats formats, JSONArray items) throws JSONException {
        for (int i = 0; i < items.length(); i++) {
            JSONArray streams = items.getJSONObject(i).optJSONArray("MediaStreams");
            if (streams == null) continue;
            for (int s = 0; s < streams.length(); s++) {
                JSONObject stream = streams.getJSONObject(s);
                if (!"Video".equals(stream.optString("Type"))) continue;
                formats.resolutions.merge(resolution(stream.optInt("Width"), stream.optInt("Height")), 1, Integer::sum);
                formats.codecs.merge(codec(stream.optString("Codec")), 1, Integer::sum);
                break;
            }
        }
    }

    /** By either side, so that a wide film with its bars cut off still counts as what it was made in. */
    static String resolution(int width, int height) {
        if (width <= 0 && height <= 0) return "Unknown";
        if (width >= 3200 || height >= 1800) return "4K";
        if (width >= 2400 || height >= 1300) return "1440p";
        if (width >= 1800 || height >= 1000) return "1080p";
        if (width >= 1200 || height >= 700) return "720p";
        return "SD";
    }

    static String codec(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "h264": return "H.264";
            case "mpeg2video": return "MPEG-2";
            case "mpeg4": return "MPEG-4";
            case "": return "Unknown";
            default: return name.toUpperCase(Locale.ROOT);
        }
    }
}
