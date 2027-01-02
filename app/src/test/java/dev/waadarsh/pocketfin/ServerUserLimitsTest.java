package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ServerUserLimitsTest {

    private static JSONObject policy() throws JSONException {
        return new JSONObject("{\"IsAdministrator\":false,\"EnableAllFolders\":false,\"EnabledFolders\":[\"a\"],"
                + "\"MaxActiveSessions\":2,\"MaxParentalRating\":13,\"MaxParentalSubRating\":0,"
                + "\"BlockedTags\":[\"gore\"],\"AuthenticationProviderId\":\"x\"}");
    }

    @Test
    public void onlyEditedFieldsChange() throws JSONException {
        Map<String, Object> changed = new LinkedHashMap<>();
        changed.put(ServerUserLimits.BITRATE, 2500000);
        JSONObject before = policy();
        ServerApi.Request request = ServerUserLimits.setPolicy("u1", before, changed);

        assertEquals("POST", request.method);
        assertEquals("/Users/u1/Policy", request.path);
        JSONObject sent = new JSONObject(request.body);
        assertEquals(2500000, sent.getInt("RemoteClientBitrateLimit"));
        assertEquals(before.length() + 1, sent.length());
        assertEquals(2, sent.getInt("MaxActiveSessions"));
        assertEquals("a", sent.getJSONArray("EnabledFolders").getString(0));
        assertEquals("gore", sent.getJSONArray("BlockedTags").getString(0));
        assertEquals("x", sent.getString("AuthenticationProviderId"));
        // What was read is not altered
        assertFalse(before.has("RemoteClientBitrateLimit"));
    }

    @Test
    public void megabitsAndBits() {
        assertEquals("0", ServerUserLimits.mbit(0));
        assertEquals("8", ServerUserLimits.mbit(8000000));
        assertEquals("2.5", ServerUserLimits.mbit(2500000));
        assertEquals("100", ServerUserLimits.mbit(100000000));
        assertEquals(0, ServerUserLimits.bits(""));
        assertEquals(0, ServerUserLimits.bits("0"));
        assertEquals(8000000, ServerUserLimits.bits("8"));
        assertEquals(2500000, ServerUserLimits.bits(" 2,5 "));
        assertEquals(500000, ServerUserLimits.bits(".5"));
        assertEquals(-1, ServerUserLimits.bits("-1"));
        assertEquals(-1, ServerUserLimits.bits("."));
        assertEquals(-1, ServerUserLimits.bits("1e999999"));
        assertEquals(-1, ServerUserLimits.bits("3000"));
        assertEquals(0, ServerUserLimits.sessions(""));
        assertEquals(3, ServerUserLimits.sessions("3"));
        assertEquals(-1, ServerUserLimits.sessions("1.5"));
        assertEquals(-1, ServerUserLimits.sessions("-2"));
    }

    private static List<ServerUserLimits.Rating> ratings() throws JSONException {
        // The 12.4 shape: nulls are left out, and the score's names are lower case
        return ServerUserLimits.ratings(new JSONArray("[{\"Name\":\"Unrated\"},"
                + "{\"Name\":\"G\",\"Value\":0,\"RatingScore\":{\"score\":0,\"subScore\":0}},"
                + "{\"Name\":\"TV-G\",\"RatingScore\":{\"score\":0,\"subScore\":0}},"
                + "{\"Name\":\"PG\",\"RatingScore\":{\"score\":10,\"subScore\":0}},"
                + "{\"Name\":\"TV-PG-D\",\"RatingScore\":{\"score\":10,\"subScore\":1}},"
                + "{\"Name\":\"21\",\"RatingScore\":{\"score\":21}}]"));
    }

    @Test
    public void ratingsAreGrouped() throws JSONException {
        List<ServerUserLimits.Rating> ratings = ratings();
        assertEquals(4, ratings.size());
        assertEquals("G/TV-G", ratings.get(0).name);
        assertEquals(null, ratings.get(3).subScore);
    }

    @Test
    public void ratingIsPickedByScoreAndSubScore() throws JSONException {
        List<ServerUserLimits.Rating> ratings = ratings();
        assertEquals(-1, ServerUserLimits.ratingIndex(ratings, null, null));
        assertEquals(1, ServerUserLimits.ratingIndex(ratings, 10, 0));
        assertEquals(2, ServerUserLimits.ratingIndex(ratings, 10, 1));
        assertEquals(3, ServerUserLimits.ratingIndex(ratings, 21, null));
        // No exact step: the highest within the score
        assertEquals(2, ServerUserLimits.ratingIndex(ratings, 13, 0));
        assertEquals(-1, ServerUserLimits.ratingIndex(ratings, -1, null));
    }

    @Test
    public void ratingIsSetAndLifted() throws JSONException {
        Map<String, Object> changed = new LinkedHashMap<>();
        ServerUserLimits.putRating(changed, ratings().get(2));
        JSONObject sent = new JSONObject(ServerUserLimits.setPolicy("u", policy(), changed).body);
        assertEquals(10, sent.getInt("MaxParentalRating"));
        assertEquals(1, sent.getInt("MaxParentalSubRating"));

        ServerUserLimits.putRating(changed, null);
        sent = new JSONObject(ServerUserLimits.setPolicy("u", policy(), changed).body);
        assertTrue(sent.isNull("MaxParentalRating"));
        assertTrue(sent.isNull("MaxParentalSubRating"));
        assertEquals(null, ServerUserLimits.number(sent, "MaxParentalRating"));
    }

    @Test
    public void tagsAreNotRepeated() {
        List<String> tags = new ArrayList<>(Arrays.asList("Gore"));
        assertFalse(ServerUserLimits.addTag(tags, " gore "));
        assertFalse(ServerUserLimits.addTag(tags, "  "));
        assertTrue(ServerUserLimits.addTag(tags, " war "));
        assertEquals(Arrays.asList("Gore", "war"), tags);
    }

    @Test
    public void schedulesAreReadAndWritten() throws JSONException {
        JSONObject policy = new JSONObject("{\"AccessSchedules\":[{\"Id\":3,\"UserId\":\"u\","
                + "\"DayOfWeek\":\"Weekday\",\"StartHour\":8,\"EndHour\":20.5}]}");
        List<ServerUserLimits.Schedule> schedules = ServerUserLimits.schedules(policy);
        assertEquals("Weekdays", schedules.get(0).dayName());
        assertEquals("08:00 to 20:30", schedules.get(0).hours());

        schedules.add(new ServerUserLimits.Schedule("Sunday", 0, 24));
        JSONArray sent = ServerUserLimits.json(schedules);
        assertEquals(2, sent.length());
        assertEquals("Weekday", sent.getJSONObject(0).getString("DayOfWeek"));
        assertEquals(20.5, sent.getJSONObject(0).getDouble("EndHour"), 0);
        assertEquals("00:00 to 24:00", schedules.get(1).hours());
        assertTrue(ServerUserLimits.schedules(new JSONObject()).isEmpty());
    }

    @Test
    public void scheduleMustEndAfterItStarts() {
        assertTrue(new ServerUserLimits.Schedule("Everyday", 8, 8.5).valid());
        assertFalse(new ServerUserLimits.Schedule("Everyday", 8, 8).valid());
        assertFalse(new ServerUserLimits.Schedule("Everyday", 20, 8).valid());
        assertFalse(new ServerUserLimits.Schedule("Everyday", 0, 24.5).valid());
    }
}
