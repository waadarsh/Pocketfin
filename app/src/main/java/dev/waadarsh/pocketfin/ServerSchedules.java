package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** When the server's scheduled tasks run by themselves. */
final class ServerSchedules {

    static final String DAILY = "DailyTrigger";
    static final String WEEKLY = "WeeklyTrigger";
    static final String INTERVAL = "IntervalTrigger";
    static final String STARTUP = "StartupTrigger";
    static final String[] DAYS = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};

    private static final long SECOND = 10_000_000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;

    private ServerSchedules() {}

    static final class Task {
        String id;
        String name;
        String description;
        /** As the server gave them, so that the ones not edited go back unchanged. */
        JSONArray triggers;
    }

    static List<Task> tasks(JSONArray items) throws JSONException {
        List<Task> tasks = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (!item.optBoolean("IsHidden")) tasks.add(task(item));
        }
        tasks.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return tasks;
    }

    static Task task(JSONObject item) throws JSONException {
        Task task = new Task();
        task.id = item.getString("Id");
        task.name = item.optString("Name");
        task.description = item.optString("Description");
        JSONArray triggers = item.optJSONArray("Triggers");
        task.triggers = triggers == null ? new JSONArray() : triggers;
        return task;
    }

    static String describe(JSONObject trigger) {
        String text;
        String time = time(trigger.optLong("TimeOfDayTicks"));
        switch (trigger.optString("Type")) {
            case DAILY:
                text = "Every day at " + time;
                break;
            case WEEKLY:
                text = "Every " + trigger.optString("DayOfWeek") + " at " + time;
                break;
            case INTERVAL:
                text = "Every " + span(trigger.optLong("IntervalTicks"));
                break;
            case STARTUP:
                text = "When the server starts";
                break;
            default:
                text = trigger.optString("Type");
        }
        long limit = trigger.isNull("MaxRuntimeTicks") ? 0 : trigger.optLong("MaxRuntimeTicks");
        return limit > 0 ? text + ", for at most " + span(limit) : text;
    }

    static String time(long ticks) {
        long minutes = ticks / MINUTE;
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    private static String span(long ticks) {
        long minutes = ticks / MINUTE;
        if (minutes % 60 != 0) return minutes + (minutes == 1 ? " minute" : " minutes");
        return minutes == 60 ? "hour" : minutes / 60 + " hours";
    }

    /** The ticks of a time of day written as 3:05 or 23:00, or null. */
    static Long timeTicks(String text) {
        String[] parts = text.trim().split(":");
        if (parts.length != 2 || !parts[0].matches("\\d{1,2}") || !parts[1].matches("\\d{2}")) return null;
        int hour = Integer.parseInt(parts[0]);
        int minute = Integer.parseInt(parts[1]);
        return hour > 23 || minute > 59 ? null : hour * HOUR + minute * MINUTE;
    }

    /** The ticks of a number of hours, such as 12 or 0.5: a quarter of an hour to a year. Or null. */
    static Long hoursTicks(String text) {
        try {
            double hours = Double.parseDouble(text.trim().replace(',', '.'));
            if (!(hours >= 0.25 && hours <= 8760)) return null;
            return Math.round(hours * 60) * MINUTE;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The number of hours in a span of ticks, as it is typed. */
    static String hours(long ticks) {
        double hours = (double) ticks / HOUR;
        return hours == Math.rint(hours) ? String.valueOf((long) hours) : String.valueOf(hours);
    }

    /**
     * A trigger of one of the four kinds. {@code at} is the time of day or the interval in ticks,
     * whichever the kind has; {@code limit} may be null for none.
     */
    static JSONObject trigger(String type, long at, String day, Long limit) throws JSONException {
        JSONObject trigger = new JSONObject().put("Type", type);
        if (type.equals(DAILY) || type.equals(WEEKLY)) trigger.put("TimeOfDayTicks", at);
        if (type.equals(WEEKLY)) trigger.put("DayOfWeek", day);
        if (type.equals(INTERVAL)) trigger.put("IntervalTicks", at);
        if (limit != null) trigger.put("MaxRuntimeTicks", limit.longValue());
        return trigger;
    }

    /**
     * The task's triggers with the one that was shown at {@code index} replaced, or removed when
     * {@code next} is null; an index below zero adds. Null when the server's list is no longer the
     * one the owner saw there, so that nothing else is overwritten.
     */
    static ServerApi.Request change(Task current, int index, JSONObject shown, JSONObject next)
            throws JSONException {
        if (index >= 0 && (index >= current.triggers.length()
                || !same(current.triggers.getJSONObject(index), shown))) return null;
        JSONArray triggers = new JSONArray();
        for (int i = 0; i < current.triggers.length(); i++) {
            if (i != index) triggers.put(current.triggers.getJSONObject(i));
            else if (next != null) triggers.put(next);
        }
        if (index < 0) triggers.put(next);
        return new ServerApi.Request("POST", "/ScheduledTasks/" + current.id + "/Triggers", triggers.toString());
    }

    private static boolean same(JSONObject a, JSONObject b) {
        for (String field : new String[] {"Type", "TimeOfDayTicks", "IntervalTicks", "DayOfWeek", "MaxRuntimeTicks"}) {
            if (!Objects.equals(a.isNull(field) ? "" : a.optString(field), b.isNull(field) ? "" : b.optString(field))) {
                return false;
            }
        }
        return true;
    }
}
