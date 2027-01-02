package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A user's limits and parental controls, as Jellyfin 12.4 keeps them in the user's policy. Only the
 * fields that were edited are put into the policy just read, so nothing else is undone.
 */
final class ServerUserLimits {

    private ServerUserLimits() {}

    static final String SESSIONS = "MaxActiveSessions";
    static final String BITRATE = "RemoteClientBitrateLimit";
    static final String RATING = "MaxParentalRating";
    static final String SUB_RATING = "MaxParentalSubRating";
    static final String UNRATED = "BlockUnratedItems";
    static final String ALLOWED_TAGS = "AllowedTags";
    static final String BLOCKED_TAGS = "BlockedTags";
    static final String SCHEDULES = "AccessSchedules";

    /** The kinds of unrated item the web's Parental Control tab offers: value, then name. */
    static final String[][] UNRATED_KINDS = {
            {"Movie", "Movies"},
            {"Series", "Shows"},
            {"Trailer", "Trailers"},
            {"Music", "Music"},
            {"Book", "Books"},
            {"ChannelContent", "Channels"},
            {"LiveTvChannel", "Live TV"},
    };

    /** Jellyfin's DynamicDayOfWeek: value, then name. */
    static final String[][] DAYS = {
            {"Everyday", "Every day"},
            {"Weekday", "Weekdays"},
            {"Weekend", "Weekends"},
            {"Monday", "Monday"},
            {"Tuesday", "Tuesday"},
            {"Wednesday", "Wednesday"},
            {"Thursday", "Thursday"},
            {"Friday", "Friday"},
            {"Saturday", "Saturday"},
            {"Sunday", "Sunday"},
    };

    /** The policy as it was just read, with the edited fields put in. */
    static ServerApi.Request setPolicy(String userId, JSONObject policy, Map<String, Object> changed)
            throws JSONException {
        JSONObject next = new JSONObject(policy.toString());
        for (Map.Entry<String, Object> entry : changed.entrySet()) next.put(entry.getKey(), entry.getValue());
        return new ServerApi.Request("POST", "/Users/" + userId + "/Policy", next.toString());
    }

    // Limits

    /** Bits a second as the number of Mbit/s, without needless zeros. */
    static String mbit(long bits) {
        if (bits <= 0) return "0";
        return BigDecimal.valueOf(bits, 6).stripTrailingZeros().toPlainString();
    }

    /** A typed number of Mbit/s in bits a second; empty is no limit, and -1 is not a usable number. */
    static int bits(String mbit) {
        String text = mbit.trim().replace(',', '.');
        if (text.isEmpty()) return 0;
        // Plain digits only: an exponent could ask for a number too big to work out
        if (!text.matches("\\d{0,6}(\\.\\d{0,6})?") || text.equals(".")) return -1;
        BigDecimal bits = new BigDecimal(text).movePointRight(6).setScale(0, RoundingMode.HALF_UP);
        if (bits.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) return -1;
        return bits.intValue();
    }

    /** A typed number of sessions; empty is no limit, and -1 is not a usable number. */
    static int sessions(String typed) {
        String text = typed.trim();
        if (text.isEmpty()) return 0;
        return text.matches("\\d{1,4}") ? Integer.parseInt(text) : -1;
    }

    // Ratings

    /** One step of the rating scale. Ratings that score the same share it. */
    static final class Rating {
        String name;
        final int score;
        final Integer subScore;

        Rating(String name, int score, Integer subScore) {
            this.name = name;
            this.score = score;
            this.subScore = subScore;
        }
    }

    /** From {@code GET /Localization/ParentalRatings}, which comes lowest first. */
    static List<Rating> ratings(JSONArray items) throws JSONException {
        List<Rating> ratings = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            JSONObject score = item.optJSONObject("RatingScore");
            // "Unrated" has no score, and cannot be the most that is allowed
            if (score == null) continue;
            Rating rating = new Rating(item.optString("Name"), score.getInt("score"), number(score, "subScore"));
            Rating last = ratings.isEmpty() ? null : ratings.get(ratings.size() - 1);
            if (last != null && last.score == rating.score && same(last.subScore, rating.subScore)) {
                last.name += "/" + rating.name;
            } else {
                ratings.add(rating);
            }
        }
        return ratings;
    }

    /** The field's number, or null when it is absent or null: Jellyfin leaves nulls out. */
    static Integer number(JSONObject object, String field) {
        return object.isNull(field) ? null : object.optInt(field);
    }

    private static boolean same(Integer a, Integer b) {
        return a == null ? b == null : a.equals(b);
    }

    /**
     * Which step a policy's limit is, the way the web picks it: the exact one, otherwise the highest
     * whose score is within it. -1 for no limit, or a limit below every step.
     */
    static int ratingIndex(List<Rating> ratings, Integer score, Integer subScore) {
        if (score == null) return -1;
        int within = -1;
        for (int i = 0; i < ratings.size(); i++) {
            Rating rating = ratings.get(i);
            if (rating.score == score && same(rating.subScore, subScore)) return i;
            if (rating.score <= score) within = i;
        }
        return within;
    }

    /** The two fields for a picked step; a null rating takes the limit away. */
    static void putRating(Map<String, Object> changed, Rating rating) {
        changed.put(RATING, rating == null ? JSONObject.NULL : (Object) rating.score);
        changed.put(SUB_RATING, rating == null || rating.subScore == null ? JSONObject.NULL : (Object) rating.subScore);
    }

    // Lists

    static List<String> strings(JSONObject policy, String field) {
        List<String> found = new ArrayList<>();
        JSONArray items = policy.optJSONArray(field);
        for (int i = 0; items != null && i < items.length(); i++) found.add(items.optString(i));
        return found;
    }

    /** Adds a tag unless it is empty or there already. Jellyfin matches tags whatever their case. */
    static boolean addTag(List<String> tags, String typed) {
        String tag = typed.trim();
        if (tag.isEmpty()) return false;
        for (String other : tags) {
            if (other.equalsIgnoreCase(tag)) return false;
        }
        tags.add(tag);
        return true;
    }

    // Access hours

    /** Hours in which a user may use the server, by the server's clock. Hours run from 0 to 24. */
    static final class Schedule {
        final String day;
        final double start;
        final double end;

        Schedule(String day, double start, double end) {
            this.day = day;
            this.start = start;
            this.end = end;
        }

        boolean valid() {
            return start >= 0 && end <= 24 && start < end;
        }

        String dayName() {
            for (String[] known : DAYS) {
                if (known[0].equals(day)) return known[1];
            }
            return day;
        }

        String hours() {
            return time(start) + " to " + time(end);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("DayOfWeek", day).put("StartHour", start).put("EndHour", end);
        }
    }

    static String time(double hour) {
        int minutes = (int) Math.round(hour * 60);
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    static List<Schedule> schedules(JSONObject policy) throws JSONException {
        List<Schedule> found = new ArrayList<>();
        JSONArray items = policy.optJSONArray(SCHEDULES);
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            found.add(new Schedule(item.getString("DayOfWeek"), item.getDouble("StartHour"), item.getDouble("EndHour")));
        }
        return found;
    }

    static JSONArray json(List<Schedule> schedules) throws JSONException {
        JSONArray items = new JSONArray();
        for (Schedule schedule : schedules) items.put(schedule.json());
        return items;
    }
}
