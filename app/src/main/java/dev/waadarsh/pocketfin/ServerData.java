package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Reads the answers the dashboard, the libraries and the users are drawn from. */
final class ServerData {

    private ServerData() {}

    static final class Playing {
        String who;
        String device;
        String title;
        float progress;
        boolean paused;
        String method;
        String reasons;
        String sessionId;
        String deviceName;
        boolean controllable;
        boolean takesMessages;
    }

    static final class Job {
        String id;
        String key;
        String name;
        boolean running;
        float progress;
        String lastResult;
    }

    static final class Entry {
        String text;
        String date;
        boolean bad;
    }

    static final class Library {
        String name;
        String id;
        String type;
        final List<String> folders = new ArrayList<>();
        JSONObject options;
    }

    static final class User {
        String id;
        String name;
        boolean admin;
        boolean hasPassword;
        String lastActivity;
        boolean allLibraries;
        final List<String> libraryIds = new ArrayList<>();
        JSONObject policy;
    }

    /** Something signed in to the server. Its access token is in the answer too, and is never read. */
    static final class Device {
        String id;
        String name;
        String app;
        String user;
        String lastActivity;
        /** One of Pocketfin's own, which signs the server in from this phone. */
        boolean own;
        /** A web page, which may be the Jellyfin screen inside Pocketfin. */
        boolean web;
    }

    static final class Disk {
        String library;
        String path;
        long used;
        long free;
    }

    private static String text(JSONObject object, String name) {
        return object.isNull(name) ? "" : object.optString(name);
    }

    /** An episode by its series and number, anything else by its name. */
    static String title(JSONObject item) {
        String name = text(item, "Name");
        String series = text(item, "SeriesName");
        if (series.isEmpty()) {
            int year = item.optInt("ProductionYear");
            return year > 0 ? name + " (" + year + ")" : name;
        }
        if (item.has("ParentIndexNumber") && item.has("IndexNumber")) {
            return series + " S" + item.optInt("ParentIndexNumber") + " E" + item.optInt("IndexNumber") + " · " + name;
        }
        return series + " · " + name;
    }

    /** "ContainerNotSupported" as "container not supported". */
    static String words(String reason) {
        return reason.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(java.util.Locale.ROOT);
    }

    /** The sessions that are playing something. */
    static List<Playing> playing(JSONArray sessions) throws JSONException {
        List<Playing> playing = new ArrayList<>();
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject session = sessions.getJSONObject(i);
            JSONObject item = session.optJSONObject("NowPlayingItem");
            if (item == null) continue;
            JSONObject state = session.optJSONObject("PlayState");
            if (state == null) state = new JSONObject();
            Playing now = new Playing();
            now.who = text(session, "UserName");
            now.device = text(session, "DeviceName") + " · " + text(session, "Client");
            now.title = title(item);
            long length = item.optLong("RunTimeTicks");
            now.progress = length > 0 ? Math.min(1f, (float) state.optLong("PositionTicks") / length) : 0f;
            now.paused = state.optBoolean("IsPaused");
            now.reasons = "";
            String method = text(state, "PlayMethod");
            now.method = "Transcode".equals(method) ? "Transcoding"
                    : "DirectStream".equals(method) ? "Direct stream" : "Direct play";
            JSONObject transcoding = session.optJSONObject("TranscodingInfo");
            if ("Transcode".equals(method) && transcoding != null) {
                List<String> reasons = new ArrayList<>();
                JSONArray list = transcoding.optJSONArray("TranscodeReasons");
                for (int r = 0; list != null && r < list.length(); r++) reasons.add(words(list.getString(r)));
                now.reasons = String.join(", ", reasons);
            }
            now.sessionId = text(session, "Id");
            now.deviceName = text(session, "DeviceName");
            now.controllable = PlayControl.controllable(session);
            now.takesMessages = PlayControl.takesMessages(session);
            playing.add(now);
        }
        return playing;
    }

    /** The tasks Jellyfin does not hide, the running ones first. */
    static List<Job> jobs(JSONArray tasks) throws JSONException {
        List<Job> jobs = new ArrayList<>();
        int running = 0;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject task = tasks.getJSONObject(i);
            if (task.optBoolean("IsHidden")) continue;
            Job job = new Job();
            job.id = task.getString("Id");
            job.key = task.optString("Key");
            job.name = text(task, "Name");
            job.running = !"Idle".equals(task.optString("State"));
            job.progress = (float) (task.optDouble("CurrentProgressPercentage", 0) / 100);
            JSONObject last = task.optJSONObject("LastExecutionResult");
            job.lastResult = last == null ? "" : text(last, "Status");
            if (job.running) jobs.add(running++, job);
            else jobs.add(job);
        }
        return jobs;
    }

    static List<Entry> log(JSONObject result) throws JSONException {
        JSONArray items = result.getJSONArray("Items");
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            Entry entry = new Entry();
            entry.text = text(item, "Name");
            entry.date = text(item, "Date");
            String severity = item.optString("Severity");
            entry.bad = severity.equals("Error") || severity.equals("Critical") || severity.equals("Warning");
            entries.add(entry);
        }
        return entries;
    }

    static List<Library> libraries(JSONArray folders) throws JSONException {
        List<Library> libraries = new ArrayList<>();
        for (int i = 0; i < folders.length(); i++) {
            JSONObject folder = folders.getJSONObject(i);
            Library library = new Library();
            library.name = text(folder, "Name");
            library.id = text(folder, "ItemId");
            library.type = text(folder, "CollectionType");
            JSONArray paths = folder.optJSONArray("Locations");
            for (int p = 0; paths != null && p < paths.length(); p++) library.folders.add(paths.getString(p));
            library.options = folder.optJSONObject("LibraryOptions");
            libraries.add(library);
        }
        return libraries;
    }

    static List<User> users(JSONArray array) throws JSONException {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject json = array.getJSONObject(i);
            JSONObject policy = json.getJSONObject("Policy");
            User user = new User();
            user.id = json.getString("Id");
            user.name = text(json, "Name");
            user.admin = policy.optBoolean("IsAdministrator");
            user.hasPassword = json.optBoolean("HasPassword");
            user.lastActivity = text(json, "LastActivityDate");
            user.allLibraries = policy.optBoolean("EnableAllFolders");
            JSONArray folders = policy.optJSONArray("EnabledFolders");
            for (int f = 0; folders != null && f < folders.length(); f++) user.libraryIds.add(folders.getString(f));
            user.policy = policy;
            users.add(user);
        }
        return users;
    }

    /**
     * Whether no other administrator could run the server without this one. One that is turned off
     * does not count.
     */
    static boolean lastAdmin(List<User> users, User user) {
        if (!user.admin) return false;
        for (User other : users) {
            if (other != user && other.admin && !other.policy.optBoolean("IsDisabled")) return false;
        }
        return true;
    }

    /** The signed-in devices, the one seen last first. */
    static List<Device> devices(JSONObject result) throws JSONException {
        JSONArray items = result.getJSONArray("Items");
        List<Device> devices = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            Device device = new Device();
            device.id = item.getString("Id");
            String given = text(item, "CustomName");
            device.name = given.isEmpty() ? text(item, "Name") : given;
            String app = text(item, "AppName");
            device.app = (app + " " + text(item, "AppVersion")).trim();
            device.user = text(item, "LastUserName");
            device.lastActivity = text(item, "DateLastActivity");
            device.own = device.id.startsWith("pocketfin-") || "Pocketfin".equals(app);
            device.web = "Jellyfin Web".equals(app);
            devices.add(device);
        }
        devices.sort((a, b) -> b.lastActivity.compareTo(a.lastActivity));
        return devices;
    }

    /** The drive under each folder of each library: how full it is. */
    static List<Disk> disks(JSONObject storage) throws JSONException {
        List<Disk> disks = new ArrayList<>();
        JSONArray libraries = storage.optJSONArray("Libraries");
        for (int i = 0; libraries != null && i < libraries.length(); i++) {
            JSONObject library = libraries.getJSONObject(i);
            JSONArray folders = library.optJSONArray("Folders");
            for (int f = 0; folders != null && f < folders.length(); f++) {
                JSONObject folder = folders.getJSONObject(f);
                Disk disk = new Disk();
                disk.library = text(library, "Name");
                disk.path = text(folder, "Path");
                disk.used = folder.optLong("UsedSpace");
                disk.free = folder.optLong("FreeSpace");
                disks.add(disk);
            }
        }
        return disks;
    }

    /** Whole minutes from the server's time to {@code now}, or null when there is no readable time. */
    static Long minutesAgo(String date, Instant now) {
        if (date == null || date.isEmpty()) return null;
        try {
            return (now.getEpochSecond() - Instant.parse(date).getEpochSecond()) / 60;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** How long before {@code now} the server's time was. */
    static String ago(String date, Instant now) {
        if (date == null || date.isEmpty()) return "never";
        Long since = minutesAgo(date, now);
        if (since == null) return "";
        long minutes = since;
        if (minutes < 1) return "just now";
        if (minutes < 60) return minutes + " min ago";
        if (minutes < 60 * 24) return minutes / 60 + " h ago";
        long days = minutes / (60 * 24);
        return days == 1 ? "yesterday" : days + " days ago";
    }
}
