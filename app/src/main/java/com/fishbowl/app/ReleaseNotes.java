package com.fishbowl.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The notes of every published version, from the GitHub releases, kept on the phone for offline reading. */
final class ReleaseNotes {

    private static final String URL_ALL = "https://api.github.com/repos/waadarsh/Pocketfin/releases?per_page=50";
    private static final Pattern TAG = Pattern.compile("v(\\d+)\\.(\\d+)\\.(\\d+)(?:-beta\\.(\\d+))?");
    private static final Pattern CODE = Pattern.compile("(?m)^\\s*versionCode:\\s*(\\d+)\\s*$");

    static final class Entry {
        final String version;
        /** yyyy-MM-dd, or empty. */
        final String date;
        final int code;
        final List<String> lines;

        Entry(String version, String date, int code, List<String> lines) {
            this.version = version;
            this.date = date;
            this.code = code;
            this.lines = lines;
        }
    }

    private ReleaseNotes() {
    }

    /** The app versions in a GitHub release list, newest first. Drafts and other releases are left out. */
    static List<Entry> parse(String json) throws JSONException {
        JSONArray releases = new JSONArray(json);
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            String tag = release.optString("tag_name", "");
            Matcher version = TAG.matcher(tag);
            if (release.optBoolean("draft") || !version.matches()) continue;
            String body = release.isNull("body") ? "" : release.optString("body", "");
            Matcher code = CODE.matcher(body);
            String date = release.isNull("published_at") ? "" : release.optString("published_at", "");
            entries.add(new Entry(tag.substring(1), date.length() >= 10 ? date.substring(0, 10) : "",
                    code.find() ? Integer.parseInt(code.group(1)) : codeOf(version), lines(body)));
        }
        entries.sort((a, b) -> Integer.compare(b.code, a.code));
        return entries;
    }

    /** MAJOR*1000000 + MINOR*10000 + PATCH*100 + build, where a stable build is 99. */
    private static int codeOf(Matcher version) {
        return Integer.parseInt(version.group(1)) * 1_000_000 + Integer.parseInt(version.group(2)) * 10_000
                + Integer.parseInt(version.group(3)) * 100
                + (version.group(4) == null ? 99 : Integer.parseInt(version.group(4)));
    }

    /** Release notes as plain lines: markdown marks and the version code line removed. */
    static List<String> lines(String body) {
        List<String> lines = new ArrayList<>();
        for (String raw : body.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("versionCode:")) continue;
            boolean bullet = line.startsWith("- ") || line.startsWith("* ");
            line = line.replaceFirst("^(#+|[-*])\\s+", "").replace("**", "").replace("`", "");
            lines.add(bullet ? "\u2022 " + line : line);
        }
        return lines;
    }

    static List<Entry> saved(File cache) {
        try {
            return parse(new String(Files.readAllBytes(cache.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new ArrayList<>();
        }
    }

    /** Downloads the list and saves it; returns the saved one if that fails. Call off the main thread. */
    static List<Entry> refresh(File cache) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(URL_ALL).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("User-Agent", "Pocketfin");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            if (connection.getResponseCode() != 200) return saved(cache);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) >= 0; ) bytes.write(buffer, 0, n);
            }
            List<Entry> entries = parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            Files.write(cache.toPath(), bytes.toByteArray());
            return entries;
        } catch (IOException | JSONException e) {
            return saved(cache);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
