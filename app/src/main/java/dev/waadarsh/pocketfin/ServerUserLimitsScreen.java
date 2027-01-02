package dev.waadarsh.pocketfin;

import android.widget.Toast;

import dev.waadarsh.pocketfin.ui.ButtonKind;
import dev.waadarsh.pocketfin.ui.ChoicePicker;
import dev.waadarsh.pocketfin.ui.FieldBlock;
import dev.waadarsh.pocketfin.ui.PocketfinDialog;
import dev.waadarsh.pocketfin.ui.Tone;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Limits and Parental dialogs of the Users page. */
final class ServerUserLimitsScreen {

    private final ServerAdminActivity activity;
    private final ServerAsk asker;

    ServerUserLimitsScreen(ServerAdminActivity activity, ServerAsk asker) {
        this.activity = activity;
        this.asker = asker;
    }

    private void failed(String why) {
        Toast.makeText(activity, why, Toast.LENGTH_LONG).show();
    }

    // Limits

    void limits(ServerData.User user) {
        asker.ask(api -> {
            JSONObject policy = ServerApi.policy(api, user.id);
            int sessions = policy.optInt(ServerUserLimits.SESSIONS);
            int bits = policy.optInt(ServerUserLimits.BITRATE);
            activity.onUi(() -> showLimits(user, sessions, bits,
                    Integer.toString(sessions), ServerUserLimits.mbit(bits), null));
        }, this::failed, () -> {});
    }

    private void showLimits(ServerData.User user, int sessions, int bits, String typedSessions, String typedMbit,
            String problem) {
        PocketfinDialog d = new PocketfinDialog(activity).title("Limits for " + user.name);
        if (problem != null) d.text(problem, Tone.BAD);
        d.text("Sessions are signed-in apps that are connected, playing or not. At the limit a new sign-in is "
                + "refused. 0 means no limit.");
        FieldBlock most = d.field("Sessions at once", typedSessions);
        most.setNumeric(true);
        d.text("The bitrate limit is for each stream from outside the home network. 0 leaves the server's own "
                + "limit.");
        FieldBlock rate = d.field("Internet bitrate limit (Mbit/s)", typedMbit);
        rate.setDecimal(true);
        d.button("Cancel");
        d.button("Save", ButtonKind.PRIMARY, () -> {
            int newSessions = ServerUserLimits.sessions(most.getValue());
            int newBits = ServerUserLimits.bits(rate.getValue());
            if (newSessions < 0 || newBits < 0) {
                showLimits(user, sessions, bits, most.getValue(), rate.getValue(),
                        newSessions < 0 ? "Sessions must be a whole number." : "Enter a bitrate such as 8 or 2.5.");
                return;
            }
            Map<String, Object> changed = new LinkedHashMap<>();
            if (newSessions != sessions) changed.put(ServerUserLimits.SESSIONS, newSessions);
            if (newBits != bits) changed.put(ServerUserLimits.BITRATE, newBits);
            String warning = user.admin && newSessions > 0 && newSessions != sessions
                    ? user.name + " is an administrator. At the limit they cannot sign in on another device, "
                            + "even to manage the server."
                    : null;
            save(user, "Change limits", warning, changed);
        });
        d.show();
    }

    private void save(ServerData.User user, String title, String warning, Map<String, Object> changed) {
        if (changed.isEmpty()) return;
        Runnable send = () -> activity.change(api -> api.send(
                ServerUserLimits.setPolicy(user.id, ServerApi.policy(api, user.id), changed)));
        // confirm() asks for the app lock itself
        if (warning != null) activity.confirm("Limit an administrator?", warning, "Apply", send);
        else AppLock.confirm(activity, title, send);
    }

    // Parental controls

    /** What the dialog holds while it is open. */
    private static final class Parental {
        final Map<String, Object> changed = new LinkedHashMap<>();
        List<ServerUserLimits.Rating> ratings;
        String rating;
        Set<String> unrated;
        List<String> allowed;
        List<String> blocked;
        List<ServerUserLimits.Schedule> schedules;
        PocketfinDialog dialog;
    }

    void parental(ServerData.User user) {
        asker.ask(api -> {
            Parental now = new Parental();
            now.ratings = ServerUserLimits.ratings(new JSONArray(api.get("/Localization/ParentalRatings")));
            JSONObject policy = ServerApi.policy(api, user.id);
            Integer score = ServerUserLimits.number(policy, ServerUserLimits.RATING);
            int at = ServerUserLimits.ratingIndex(now.ratings, score,
                    ServerUserLimits.number(policy, ServerUserLimits.SUB_RATING));
            now.rating = at >= 0 ? now.ratings.get(at).name : score == null ? "No limit" : "Score " + score;
            now.unrated = new LinkedHashSet<>(ServerUserLimits.strings(policy, ServerUserLimits.UNRATED));
            now.allowed = ServerUserLimits.strings(policy, ServerUserLimits.ALLOWED_TAGS);
            now.blocked = ServerUserLimits.strings(policy, ServerUserLimits.BLOCKED_TAGS);
            now.schedules = ServerUserLimits.schedules(policy);
            activity.onUi(() -> showParental(user, now));
        }, this::failed, () -> {});
    }

    private void showParental(ServerData.User user, Parental now) {
        now.dialog = new PocketfinDialog(activity).title("Parental controls for " + user.name);
        fill(user, now);
        now.dialog.button("Cancel");
        now.dialog.button("Save", ButtonKind.PRIMARY, () -> {
            String warning = user.admin && restricts(now.changed)
                    ? user.name + " is an administrator. These limits hide media from them too."
                    : null;
            save(user, "Change parental controls", warning, now.changed);
        });
        now.dialog.show();
    }

    /** Whether any edited field hides something, as opposed to only lifting a limit. */
    private static boolean restricts(Map<String, Object> changed) {
        for (Object value : changed.values()) {
            if (value instanceof Integer) return true;
            if (value instanceof JSONArray && ((JSONArray) value).length() > 0) return true;
        }
        return false;
    }

    /** Draws the whole of the dialog, and again after a change to what it lists. */
    private void fill(ServerData.User user, Parental now) {
        PocketfinDialog d = now.dialog;
        d.cutTo(0);
        d.row("Maximum rating", "Anything rated higher is hidden", now.rating, Tone.NORMAL, () -> pickRating(user, now));

        d.heading("Block items with no rating");
        for (String[] kind : ServerUserLimits.UNRATED_KINDS) {
            d.toggle(kind[1], "", now.unrated.contains(kind[0]), on -> {
                if (on) now.unrated.add(kind[0]);
                else now.unrated.remove(kind[0]);
                now.changed.put(ServerUserLimits.UNRATED, new JSONArray(now.unrated));
            });
        }

        tags(user, now, "Allowed tags", "Only media with one of these is shown", "Add allowed tag",
                ServerUserLimits.ALLOWED_TAGS, now.allowed);
        tags(user, now, "Blocked tags", "Media with one of these is hidden", "Add blocked tag",
                ServerUserLimits.BLOCKED_TAGS, now.blocked);

        d.heading("Access hours");
        // Jellyfin lets an administrator in at any hour
        if (user.admin) {
            d.text("Access hours do not apply to administrators.");
            return;
        }
        d.text(now.schedules.isEmpty()
                ? "Any time. Add hours to allow use only then, by the server's clock."
                : "Use is allowed only in these hours, by the server's clock. Tap one to remove it.");
        for (ServerUserLimits.Schedule schedule : now.schedules) {
            d.row(schedule.dayName(), schedule.hours(), "Remove", Tone.BAD, () -> {
                now.schedules.remove(schedule);
                schedulesChanged(user, now);
            });
        }
        d.action("Add hours", ButtonKind.TONAL, () -> addHours(user, now, 0));
    }

    private void tags(ServerData.User user, Parental now, String heading, String help, String add, String field,
            List<String> tags) {
        PocketfinDialog d = now.dialog;
        d.heading(heading);
        d.text(help + (tags.isEmpty() ? "." : ". Tap one to remove it."));
        for (String tag : tags) {
            d.row(tag, "", "Remove", Tone.BAD, () -> {
                tags.remove(tag);
                now.changed.put(field, new JSONArray(tags));
                fill(user, now);
            });
        }
        d.action(add, ButtonKind.TONAL, () -> {
            PocketfinDialog ask = new PocketfinDialog(activity).title(add);
            FieldBlock tag = ask.field("Tag");
            ask.button("Cancel");
            ask.button("Add", ButtonKind.PRIMARY, () -> {
                if (!ServerUserLimits.addTag(tags, tag.getValue())) return;
                now.changed.put(field, new JSONArray(tags));
                fill(user, now);
            });
            ask.show();
        });
    }

    private void pickRating(ServerData.User user, Parental now) {
        String[] names = new String[now.ratings.size() + 1];
        names[0] = "No limit";
        int selected = now.rating.equals(names[0]) ? 0 : -1;
        for (int i = 1; i < names.length; i++) {
            names[i] = now.ratings.get(i - 1).name;
            if (names[i].equals(now.rating)) selected = i;
        }
        ChoicePicker.show(activity, "Maximum rating", names, selected, index -> {
            ServerUserLimits.putRating(now.changed, index == 0 ? null : now.ratings.get(index - 1));
            now.rating = names[index];
            fill(user, now);
        });
    }

    private void schedulesChanged(ServerData.User user, Parental now) {
        try {
            now.changed.put(ServerUserLimits.SCHEDULES, ServerUserLimits.json(now.schedules));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        fill(user, now);
    }

    private void addHours(ServerData.User user, Parental now, int day) {
        String[] names = new String[ServerUserLimits.DAYS.length];
        for (int i = 0; i < names.length; i++) names[i] = ServerUserLimits.DAYS[i][1];
        int[] picked = {day};
        // In half hours
        int[] from = {16};
        int[] to = {40};
        PocketfinDialog d = new PocketfinDialog(activity).title("Add access hours");
        d.choice(names, day, index -> picked[0] = index);
        d.heading("From");
        d.slider(0, 48, from[0], value -> ServerUserLimits.time(Math.round(value) / 2.0), value -> from[0] = value);
        d.heading("To");
        d.slider(0, 48, to[0], value -> ServerUserLimits.time(Math.round(value) / 2.0), value -> to[0] = value);
        d.button("Cancel");
        d.button("Add", ButtonKind.PRIMARY, () -> {
            ServerUserLimits.Schedule schedule = new ServerUserLimits.Schedule(
                    ServerUserLimits.DAYS[picked[0]][0], from[0] / 2.0, to[0] / 2.0);
            if (!schedule.valid()) {
                failed("The end must be after the start");
                addHours(user, now, picked[0]);
                return;
            }
            now.schedules.add(schedule);
            schedulesChanged(user, now);
        });
        d.show();
    }
}
