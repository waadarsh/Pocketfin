package dev.waadarsh.pocketfin;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import androidx.core.content.FileProvider;


import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UpdateManager {

    private static final String TAG = "UpdateManager";
    private static final String REPO_OWNER = "waadarsh";
    private static final String REPO_NAME = "Pocketfin";
    private static final String LATEST_RELEASE_URL = "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";
    private static final String ALL_RELEASES_URL = "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases?per_page=50";
    private static final String PREFS_NAME = "pocketfin_updates";
    private static final String KEY_LAST_CHECK = "last_check_timestamp";
    private static final String KEY_LATEST_VER_CODE = "latest_version_code";
    private static final String KEY_LATEST_VER_NAME = "latest_version_name";
    private static final String KEY_READY_CODE = "ready_version_code";
    private static final String KEY_READY_SIZE = "ready_apk_size";
    private static final String KEY_READY_INSTALL = "ready_for_install_time";
    private static final String KEY_UPDATE_CHANNEL = "update_channel";
    public static final String CHANNEL_STABLE = "stable";
    public static final String CHANNEL_BETA = "beta";
    private static final Pattern VERSION_TAG =
            Pattern.compile("v?(\\d{1,3})\\.(\\d{1,2})\\.(\\d{1,2})(?:-beta\\.(\\d{1,2}))?");
    private static final long CACHE_DURATION_MS = 24 * 60 * 60 * 1000L; // 24 hours

    public enum State {
        IDLE,
        CHECKING,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        DOWNLOADING,
        DOWNLOAD_COMPLETE,
        VERIFYING,
        VERIFICATION_SUCCESSFUL,
        VERIFICATION_FAILED,
        PERMISSION_REQUIRED,
        DOWNLOAD_FAILED,
        NETWORK_UNAVAILABLE,
        RELEASE_UNAVAILABLE
    }

    public interface UpdateListener {
        void onUpdateStateChanged(State state);
        void onDownloadProgress(long bytesDownloaded, long totalBytes);
    }

    private static UpdateManager instance;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private void postOnMainThread(Runnable r) {
        if (r == null) return;
        try {
            if (Looper.getMainLooper() != null) {
                new Handler(Looper.getMainLooper()).post(r);
                return;
            }
        } catch (Throwable ignored) {}
        r.run();
    }

    private final CopyOnWriteArrayList<UpdateListener> listeners = new CopyOnWriteArrayList<>();
    private final SharedPreferences prefs;

    private State currentState = State.IDLE;
    private String latestVersionName = "";
    private int latestVersionCode = -1;
    private String latestReleaseNotes = "";
    private String apkUrl = "";
    private String sha256Url = "";
    private String patchUrl = "";
    private volatile String failureReason = "";
    private long totalApkSize = 0;
    private long downloadedBytes = 0;
    private File downloadedApkFile;
    private boolean isDownloading = false;
    private volatile boolean cancelRequested;

    private UpdateManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.latestVersionCode = prefs.getInt(KEY_LATEST_VER_CODE, -1);
        this.latestVersionName = prefs.getString(KEY_LATEST_VER_NAME, "");
        restoreReadyDownload(context.getApplicationContext());
    }

    /** A checked download outlives the app being closed, until something is installed. */
    private void restoreReadyDownload(Context context) {
        if (context == null || prefs.getInt(KEY_READY_CODE, -1) <= 0) return;
        File apk = readyApk(context);
        if (apk == null) return;
        downloadedApkFile = apk;
        currentState = State.VERIFICATION_SUCCESSFUL;
    }

    /** The checked download that is still waiting to be installed, or null. */
    private File readyApk(Context context) {
        File apk = new File(new File(context.getCacheDir(), "updates"), "Pocketfin-update.apk");
        boolean waiting = isStillWaiting(apk.length(), prefs.getLong(KEY_READY_SIZE, -1),
                installTime(context), prefs.getLong(KEY_READY_INSTALL, -1));
        return waiting ? apk : null;
    }

    /** The file must be whole, and the app not installed again since it was downloaded. */
    static boolean isStillWaiting(long fileSize, long readySize, long installTime, long readyInstallTime) {
        return fileSize > 0 && fileSize == readySize && installTime == readyInstallTime;
    }

    private static long installTime(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** What a finished check should show for a release with this version code. */
    static State stateAfterCheck(int latest, int current, int ready) {
        if (ready > 0 && ready == latest) return State.VERIFICATION_SUCCESSFUL;
        return latest > current ? State.UPDATE_AVAILABLE : State.UP_TO_DATE;
    }

    /** Offers the install again where the release found is the one already downloaded. */
    private void showCheckResult(Context context) {
        int ready = prefs.getInt(KEY_READY_CODE, -1);
        File apk = ready > 0 ? readyApk(context) : null;
        State state = stateAfterCheck(latestVersionCode, getCurrentVersionCode(context), apk == null ? -1 : ready);
        if (state == State.VERIFICATION_SUCCESSFUL) downloadedApkFile = apk;
        notifyStateChanged(state);
    }

    public static synchronized UpdateManager getInstance(Context context) {
        if (instance == null) {
            instance = new UpdateManager(context);
        }
        return instance;
    }

    public synchronized State getCurrentState() {
        return currentState;
    }

    public synchronized String getLatestVersionName() {
        return latestVersionName;
    }

    public synchronized int getLatestVersionCode() {
        return latestVersionCode;
    }

    public synchronized String getLatestReleaseNotes() {
        return latestReleaseNotes;
    }

    public synchronized long getDownloadedBytes() {
        return downloadedBytes;
    }

    public synchronized long getTotalApkSize() {
        return totalApkSize;
    }

    /** Why the last download was refused or failed, or empty. */
    public String getFailureReason() {
        return failureReason;
    }

    public synchronized String getApkUrl() {
        return apkUrl;
    }

    public void addListener(UpdateListener l) {
        listeners.add(l);
    }

    public void removeListener(UpdateListener l) {
        listeners.remove(l);
    }

    private void notifyStateChanged(State state) {
        synchronized (this) {
            currentState = state;
        }
        postOnMainThread(() -> {
            for (UpdateListener l : listeners) {
                l.onUpdateStateChanged(state);
            }
        });
    }

    private void notifyProgress(long downloaded, long total) {
        synchronized (this) {
            downloadedBytes = downloaded;
            totalApkSize = total;
        }
        postOnMainThread(() -> {
            for (UpdateListener l : listeners) {
                l.onDownloadProgress(downloaded, total);
            }
        });
    }

    public int getCurrentVersionCode(Context context) {
        try {
            PackageInfo pInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pInfo.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Cannot get version code", e);
            return 1;
        }
    }

    public String getCurrentVersionName(Context context) {
        try {
            PackageInfo pInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pInfo.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Cannot get version name", e);
            return "1.0.0";
        }
    }

    public String getUpdateChannel() {
        return prefs.getString(KEY_UPDATE_CHANNEL, CHANNEL_BETA);
    }

    public String getUpdateChannel(Context context) {
        String defaultChannel = (context != null && getCurrentVersionName(context).toLowerCase(Locale.ROOT).contains("beta"))
                ? CHANNEL_BETA : CHANNEL_STABLE;
        return prefs.getString(KEY_UPDATE_CHANNEL, defaultChannel);
    }

    public void setUpdateChannel(String channel) {
        if (channel != null) {
            prefs.edit().putString(KEY_UPDATE_CHANNEL, channel).apply();
        }
    }

    /** Whether a check must leave a download that is running, or ready to install, as it is. */
    static boolean keepsDownload(boolean downloading, State state, boolean forced) {
        return downloading || (!forced
                && (state == State.VERIFICATION_SUCCESSFUL || state == State.PERMISSION_REQUIRED));
    }

    public void checkForUpdates(Context context, boolean forceCheck) {
        if (keepsDownload(isDownloading, getCurrentState(), forceCheck)) {
            // Back from allowing installs: offer the install again
            if (getCurrentState() == State.PERMISSION_REQUIRED) {
                notifyStateChanged(State.VERIFICATION_SUCCESSFUL);
            }
            return;
        }
        long lastCheck = prefs.getLong(KEY_LAST_CHECK, 0);
        long now = System.currentTimeMillis();

        if (!forceCheck && (now - lastCheck < CACHE_DURATION_MS) && latestVersionCode > 0) {
            showCheckResult(context);
            return;
        }

        notifyStateChanged(State.CHECKING);
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String channel = getUpdateChannel(context);
                String fetchUrl = CHANNEL_BETA.equalsIgnoreCase(channel) ? ALL_RELEASES_URL : LATEST_RELEASE_URL;

                URL url = new URL(fetchUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", "Pocketfin-Updater");
                conn.setRequestProperty("Accept", "application/vnd.github.v3+json");

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = in.readLine()) != null) {
                        sb.append(line);
                    }
                    in.close();

                    String rawJson = sb.toString().trim();
                    JSONObject bestRelease = null;
                    int highestVerCode = -1;

                    if (rawJson.startsWith("[")) {
                        JSONArray releases = new JSONArray(rawJson);
                        for (int i = 0; i < releases.length(); i++) {
                            JSONObject rel = releases.getJSONObject(i);
                            boolean isPrerelease = rel.optBoolean("prerelease", false);
                            if (CHANNEL_STABLE.equalsIgnoreCase(channel) && isPrerelease) {
                                continue;
                            }
                            int code = extractVersionCode(rel);
                            if (code > highestVerCode) {
                                highestVerCode = code;
                                bestRelease = rel;
                            }
                        }
                    } else if (rawJson.startsWith("{")) {
                        bestRelease = new JSONObject(rawJson);
                        highestVerCode = extractVersionCode(bestRelease);
                    }

                    if (bestRelease == null || highestVerCode <= 0) {
                        notifyStateChanged(State.RELEASE_UNAVAILABLE);
                        return;
                    }

                    String tagName = bestRelease.optString("tag_name", "");
                    String body = bestRelease.optString("body", "");
                    JSONArray assets = bestRelease.optJSONArray("assets");

                    String downloadUrl = "";
                    String checksumUrl = "";
                    String smallUrl = "";
                    if (assets != null) {
                        String bestApkName = "";

                        // Pass 1: Look for arm64-v8a specific APK first
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject asset = assets.getJSONObject(i);
                            String name = asset.optString("name", "");
                            if (name.contains("arm64") && name.endsWith(".apk")) {
                                downloadUrl = asset.optString("browser_download_url", "");
                                bestApkName = name;
                                break;
                            }
                        }

                        // Pass 2: Fallback to universal APK
                        if (downloadUrl.isEmpty()) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject asset = assets.getJSONObject(i);
                                String name = asset.optString("name", "");
                                if (name.endsWith("-universal.apk")) {
                                    downloadUrl = asset.optString("browser_download_url", "");
                                    bestApkName = name;
                                    break;
                                }
                            }
                        }

                        // Pass 3: Fallback to any Pocketfin release .apk asset
                        if (downloadUrl.isEmpty()) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject asset = assets.getJSONObject(i);
                                String name = asset.optString("name", "");
                                if (name.startsWith("Pocketfin") && name.endsWith(".apk") && !name.contains("indices")) {
                                    downloadUrl = asset.optString("browser_download_url", "");
                                    bestApkName = name;
                                    break;
                                }
                            }
                        }

                        // Only this APK's own checksum counts, and only a patch made from this version
                        if (!bestApkName.isEmpty()) {
                            checksumUrl = assetUrl(assets, bestApkName + ".sha256");
                            smallUrl = assetUrl(assets, patchName(bestApkName, getCurrentVersionName(context)));
                        }
                    }

                    if (downloadUrl.isEmpty() || !downloadUrl.toLowerCase(Locale.ROOT).startsWith("https://")) {
                        Log.e(TAG, "Invalid or unencrypted download URL: " + downloadUrl);
                        notifyStateChanged(State.RELEASE_UNAVAILABLE);
                        return;
                    }

                    // A phone that skipped releases is shown what each of them changed
                    String notes = cleanReleaseNotes(body);
                    int installedCode = getCurrentVersionCode(context);
                    if (highestVerCode > installedCode) {
                        notes = notesSince(rawJson.startsWith("[") ? rawJson : null, installedCode,
                                highestVerCode, CHANNEL_BETA.equalsIgnoreCase(channel), notes);
                    }

                    synchronized (this) {
                        latestVersionCode = highestVerCode;
                        latestVersionName = tagName.startsWith("v") ? tagName.substring(1) : tagName;
                        latestReleaseNotes = notes;
                        apkUrl = downloadUrl;
                        sha256Url = checksumUrl;
                        patchUrl = smallUrl;
                    }

                    prefs.edit()
                            .putLong(KEY_LAST_CHECK, now)
                            .putInt(KEY_LATEST_VER_CODE, latestVersionCode)
                            .putString(KEY_LATEST_VER_NAME, latestVersionName)
                            .apply();

                    showCheckResult(context);
                } else if (responseCode == 404 || responseCode == 403) {
                    notifyStateChanged(State.RELEASE_UNAVAILABLE);
                } else {
                    notifyStateChanged(State.NETWORK_UNAVAILABLE);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error checking for updates", e);
                notifyStateChanged(State.NETWORK_UNAVAILABLE);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    /**
     * The notes of all the skipped releases, or {@code single} if the list cannot be had. The Stable
     * check reads only the latest release, so it asks for the list here. Call off the main thread.
     */
    private String notesSince(String releases, int installedCode, int offeredCode, boolean betas, String single) {
        HttpURLConnection connection = null;
        try {
            if (releases == null) {
                connection = (HttpURLConnection) new URL(ALL_RELEASES_URL).openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.setRequestProperty("User-Agent", "Pocketfin-Updater");
                connection.setRequestProperty("Accept", "application/vnd.github.v3+json");
                if (connection.getResponseCode() != 200) return single;
                StringBuilder text = new StringBuilder();
                try (BufferedReader in = new BufferedReader(new InputStreamReader(
                        connection.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String line; (line = in.readLine()) != null; ) text.append(line);
                }
                releases = text.toString();
            }
            String all = ReleaseNotes.since(releases, installedCode, offeredCode, betas);
            return all.isEmpty() ? single : all;
        } catch (IOException | org.json.JSONException e) {
            Log.w(TAG, "Could not read the notes of skipped releases: " + e.getMessage());
            return single;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** The HTTPS address of the release asset with exactly this name, or empty. */
    static String assetUrl(JSONArray assets, String name) {
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset != null && name.equals(asset.optString("name", ""))) {
                String url = asset.optString("browser_download_url", "");
                return url.toLowerCase(Locale.ROOT).startsWith("https://") ? url : "";
            }
        }
        return "";
    }

    /** The name tools/make-patch.sh gives the patch from {@code installedVersion} to this APK. */
    static String patchName(String apkName, String installedVersion) {
        return apkName.substring(0, apkName.length() - ".apk".length()) + "-from-" + installedVersion + ".patch";
    }

    /** The checksum on the first line of a .sha256 file, or empty where there is none. */
    static String parseChecksum(String line) {
        if (line == null) return "";
        String first = line.trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        return first.matches("[0-9a-f]{64}") ? first : "";
    }

    private int extractVersionCode(JSONObject releaseJson) {
        if (releaseJson == null) return -1;
        String body = releaseJson.optString("body", "");
        if (!body.isEmpty()) {
            for (String bLine : body.split("\n")) {
                String trimmed = bLine.trim();
                if (trimmed.startsWith("versionCode")) {
                    String rest = trimmed.substring("versionCode".length()).trim();
                    if (rest.startsWith(":") || rest.startsWith("=")) {
                        rest = rest.substring(1).trim();
                    }
                    try {
                        return Integer.parseInt(rest);
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        String tagName = releaseJson.optString("tag_name", "");
        return parseVersionCodeFromTag(tagName);
    }

    /**
     * Version code for a Pocketfin release tag: MAJOR.MINOR.PATCH followed by two digits for the
     * build, 01 to 98 for betas and 99 for the stable release. "v1.0.0-beta.1" is 1000001 and
     * "v1.0.0" is 1000099. app/build.gradle must use the same numbers. Returns -1 for any other tag.
     */
    public static int parseVersionCodeFromTag(String tagName) {
        if (tagName == null) return -1;
        Matcher m = VERSION_TAG.matcher(tagName.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) return -1;
        int major = Integer.parseInt(m.group(1));
        int minor = Integer.parseInt(m.group(2));
        int patch = Integer.parseInt(m.group(3));
        int build = m.group(4) == null ? 99 : Integer.parseInt(m.group(4));
        if (major < 1 || (m.group(4) != null && (build < 1 || build > 98))) return -1;
        return major * 1000000 + minor * 10000 + patch * 100 + build;
    }

    private static String extractDigits(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    private String cleanReleaseNotes(String body) {
        if (body == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : body.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("versionCode")) {
                String rest = trimmed.substring("versionCode".length()).trim();
                if (rest.startsWith(":") || rest.startsWith("=")) {
                    rest = rest.substring(1).trim();
                }
                boolean isAllDigits = !rest.isEmpty();
                for (int i = 0; i < rest.length(); i++) {
                    if (!Character.isDigit(rest.charAt(i))) {
                        isAllDigits = false;
                        break;
                    }
                }
                if (isAllDigits) {
                    continue;
                }
            }
            sb.append(line).append("\n");
        }
        return sb.toString().trim();
    }

    public synchronized void startDownload(Context context) {
        if (isDownloading) return;

        if (apkUrl == null || !apkUrl.toLowerCase(Locale.ROOT).startsWith("https://")) {
            Log.e(TAG, "Refusing download: non-HTTPS or invalid URL: " + apkUrl);
            notifyStateChanged(State.DOWNLOAD_FAILED);
            return;
        }

        long usableCache = context.getCacheDir().getUsableSpace();
        long requiredSpace = (totalApkSize > 0) ? (totalApkSize + 50 * 1024 * 1024L) : (150 * 1024 * 1024L);
        if (usableCache < requiredSpace) {
            Log.e(TAG, "Insufficient storage for update: " + (usableCache / (1024 * 1024)) + " MB available");
            notifyStateChanged(State.DOWNLOAD_FAILED);
            return;
        }

        isDownloading = true;
        cancelRequested = false;
        failureReason = "";
        prefs.edit().remove(KEY_READY_CODE).remove(KEY_READY_SIZE).remove(KEY_READY_INSTALL).apply();
        synchronized (this) {
            downloadedBytes = 0;
        }
        try {
            UpdateService.track(context, this);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start the download notification: " + e.getMessage());
        }
        notifyStateChanged(State.DOWNLOADING);

        executor.execute(() -> {
            try {
                File dir = new File(context.getCacheDir(), "updates");
                if (dir.exists()) {
                    deleteRecursive(dir);
                }
                dir.mkdirs();

                downloadedApkFile = new File(dir, "Pocketfin-update.apk");

                // Without a published checksum there is nothing to compare with, so nothing is fetched
                String expected = fetchChecksum(sha256Url);
                if (expected.isEmpty()) {
                    fail(State.VERIFICATION_FAILED,
                            "This release has no checksum file, so the update was refused");
                    return;
                }

                boolean patched = !patchUrl.isEmpty() && buildFromPatch(context, dir, expected);
                if (!patched && !cancelRequested) {
                    notifyStateChanged(State.DOWNLOADING);
                    if (!download(apkUrl, downloadedApkFile) && !cancelRequested) {
                        fail(State.DOWNLOAD_FAILED, "");
                        return;
                    }
                }

                if (cancelRequested) discardCancelled(context);
                else verifyAndInstall(context, expected);
            } catch (Exception e) {
                if (cancelRequested) {
                    discardCancelled(context);
                } else {
                    Log.e(TAG, "Error downloading update", e);
                    fail(State.DOWNLOAD_FAILED, "");
                }
            } finally {
                isDownloading = false;
            }
        });
    }

    /**
     * Fetches the small patch and rebuilds the new APK from the installed one. False means the full
     * APK has to be downloaded instead, whatever went wrong.
     */
    private boolean buildFromPatch(Context context, File dir, String expected) {
        File patch = new File(dir, "update.patch");
        try {
            if (!download(patchUrl, patch)) return false;
            if (!expected.equals(BsPatch.info(patch).newSha)) {
                throw new IOException("The patch is for a different build");
            }
            notifyStateChanged(State.VERIFYING);
            BsPatch.apply(new File(context.getApplicationInfo().sourceDir), patch, downloadedApkFile,
                    () -> cancelRequested);
            Log.i(TAG, "Update rebuilt from a patch of " + patch.length() + " bytes");
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Could not use the patch, downloading the full update: " + e.getMessage());
            downloadedApkFile.delete();
            return false;
        } finally {
            patch.delete();
        }
    }

    /** True once the whole file is there. False if the server refused it or it was cancelled. */
    private boolean download(String address, File target) throws IOException {
        if (cancelRequested) return false;
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        try {
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            if (conn.getResponseCode() != 200) return false;
            long totalSize = conn.getContentLength();
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 OutputStream out = new FileOutputStream(target)) {
                return copyUnlessCancelled(in, out, () -> cancelRequested,
                        downloaded -> notifyProgress(downloaded, totalSize));
            }
        } finally {
            conn.disconnect();
        }
    }

    /** Empty if the release has no usable checksum file. Throws if it could not be asked for. */
    private String fetchChecksum(String address) throws IOException {
        if (address.isEmpty()) return "";
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        try {
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("GET");
            int code = conn.getResponseCode();
            if (code == 404) return "";
            if (code != 200) throw new IOException("Checksum file answered " + code);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                return parseChecksum(reader.readLine());
            }
        } finally {
            conn.disconnect();
        }
    }

    private void fail(State state, String reason) {
        failureReason = reason;
        notifyStateChanged(state);
    }

    /** Stops the download that is running. The part already fetched is thrown away. */
    public synchronized void cancelDownload() {
        if (isDownloading) cancelRequested = true;
    }

    boolean wasCancelled() {
        return cancelRequested;
    }

    /** Copies the download, returning false as soon as it is cancelled. */
    static boolean copyUnlessCancelled(InputStream in, OutputStream out, BooleanSupplier cancelled,
            LongConsumer progress) throws IOException {
        byte[] buffer = new byte[8192];
        int read;
        long copied = 0;
        while (!cancelled.getAsBoolean()) {
            read = in.read(buffer);
            if (read == -1) {
                out.flush();
                return true;
            }
            out.write(buffer, 0, read);
            copied += read;
            progress.accept(copied);
        }
        return false;
    }

    private void discardCancelled(Context context) {
        cleanCachedApk(context);
        isDownloading = false;
        notifyStateChanged(latestVersionCode > getCurrentVersionCode(context)
                ? State.UPDATE_AVAILABLE : State.UP_TO_DATE);
    }

    private void verifyAndInstall(Context context, String expectedHash) {
        notifyStateChanged(State.VERIFYING);

        if (downloadedApkFile == null || !downloadedApkFile.exists() || downloadedApkFile.length() <= 0) {
            Log.e(TAG, "Update verification failed: APK file missing or empty");
            notifyStateChanged(State.VERIFICATION_FAILED);
            return;
        }

        // 1. SHA-256 Checksum Verification
        String calculatedHash = calculateSHA256(downloadedApkFile);
        if (calculatedHash == null || !calculatedHash.equalsIgnoreCase(expectedHash)) {
            Log.e(TAG, "Checksum verification failed: expected=" + expectedHash + ", got=" + calculatedHash);
            downloadedApkFile.delete();
            notifyStateChanged(State.VERIFICATION_FAILED);
            return;
        }
        Log.i(TAG, "Checksum SHA-256 verification succeeded.");

        // 2. Structural & Cryptographic Package Verification
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo archiveInfo = pm.getPackageArchiveInfo(
                    downloadedApkFile.getAbsolutePath(),
                    SIGNER_FLAGS | PackageManager.GET_ACTIVITIES);

            if (archiveInfo == null || archiveInfo.packageName == null) {
                Log.e(TAG, "Package archive info could not be parsed from downloaded APK");
                if (downloadedApkFile.exists()) downloadedApkFile.delete();
                notifyStateChanged(State.VERIFICATION_FAILED);
                return;
            }

            // Verify expected package name
            String currentPkg = context.getPackageName();
            if (!currentPkg.equals(archiveInfo.packageName)) {
                Log.e(TAG, "Package ID mismatch: expected " + currentPkg + ", got " + archiveInfo.packageName);
                if (downloadedApkFile.exists()) downloadedApkFile.delete();
                notifyStateChanged(State.VERIFICATION_FAILED);
                return;
            }

            // Verify version code compatibility
            int currentVerCode = getCurrentVersionCode(context);
            if (archiveInfo.versionCode < currentVerCode) {
                Log.e(TAG, "Rejecting downgrade attempt: current=" + currentVerCode + ", update=" + archiveInfo.versionCode);
                if (downloadedApkFile.exists()) downloadedApkFile.delete();
                notifyStateChanged(State.VERIFICATION_FAILED);
                return;
            }

            // The update must be signed, and by the key that signed the installed app
            PackageInfo currentInfo = pm.getPackageInfo(currentPkg, SIGNER_FLAGS);
            if (!sameSigner(signers(currentInfo), signers(archiveInfo))) {
                Log.e(TAG, "APK signature is missing or differs from the installed certificate");
                downloadedApkFile.delete();
                fail(State.VERIFICATION_FAILED,
                        "The update's signature is missing or not ours, so it was refused");
                return;
            }

            Log.i(TAG, "Package archive structural, identity, and signature verification succeeded for " + archiveInfo.packageName);
            prefs.edit().putInt(KEY_READY_CODE, archiveInfo.versionCode)
                    .putLong(KEY_READY_SIZE, downloadedApkFile.length())
                    .putLong(KEY_READY_INSTALL, installTime(context)).apply();
            notifyStateChanged(State.VERIFICATION_SUCCESSFUL);

        } catch (Throwable t) {
            Log.e(TAG, "Package verification exception", t);
            if (downloadedApkFile != null && downloadedApkFile.exists()) {
                downloadedApkFile.delete();
            }
            notifyStateChanged(State.VERIFICATION_FAILED);
        }
    }

    @SuppressWarnings("deprecation")
    private static final int SIGNER_FLAGS =
            PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES;

    /** Some Android versions leave signingInfo empty for a file that is not installed. */
    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info) {
        if (info.signingInfo != null) {
            Signature[] current = info.signingInfo.getApkContentsSigners();
            if (current != null && current.length > 0) return current;
        }
        return info.signatures;
    }

    /** False whenever either side has no signature to compare. */
    static boolean sameSigner(Signature[] installed, Signature[] update) {
        if (installed == null || update == null) return false;
        for (Signature one : installed) {
            for (Signature other : update) {
                if (one != null && one.equals(other)) return true;
            }
        }
        return false;
    }

    public static String calculateSHA256(File file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            InputStream is = new FileInputStream(file);
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            is.close();
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            Log.e(TAG, "Failed to calculate SHA-256", e);
            return null;
        }
    }

    public void installUpdate(Activity activity) {
        if (downloadedApkFile == null || !downloadedApkFile.exists()) {
            notifyStateChanged(State.DOWNLOAD_FAILED);
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                notifyStateChanged(State.PERMISSION_REQUIRED);
                return;
            }
        }

        try {
            Uri apkUri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", downloadedApkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to start installation activity", e);
            notifyStateChanged(State.DOWNLOAD_FAILED);
        }
    }

    public void openInstallPermissionSettings(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            intent.setData(Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        }
    }

    public void cleanCachedApk(Context context) {
        File dir = new File(context.getCacheDir(), "updates");
        if (dir.exists()) {
            deleteRecursive(dir);
        }
        notifyStateChanged(State.IDLE);
    }

    public static class ServiceVersionInfo {
        public final String serviceId;
        public final String displayName;
        public final String installedVersion;
        public final String upstreamVersion;
        public final boolean updateAvailable;
        public final String notes;

        public ServiceVersionInfo(String serviceId, String displayName, String installedVersion,
                                  String upstreamVersion, boolean updateAvailable, String notes) {
            this.serviceId = serviceId;
            this.displayName = displayName;
            this.installedVersion = installedVersion;
            this.upstreamVersion = upstreamVersion;
            this.updateAvailable = updateAvailable;
            this.notes = notes;
        }
    }

    public java.util.List<ServiceVersionInfo> getUniversalServiceVersionMatrix() {
        java.util.List<ServiceVersionInfo> list = new java.util.ArrayList<>();
        RuntimeVersions.Versions installed = RuntimeVersions.getCurrent();
        list.add(new ServiceVersionInfo("jellyfin", "Jellyfin Server", installed.getJellyfin(),
                installed.getJellyfin(), false,
                "Bundled Jellyfin server (.NET " + installed.getDotnet() + " ARM64, FFmpeg " + installed.getFfmpeg() + ")."));
        return list;
    }

    public static class JellyfinCompatibilityReport {
        public final boolean compatible;
        public final String targetVersion;
        public final String osArchitecture;
        public final boolean archSupported;
        public final int androidApiLevel;
        public final boolean apiSupported;
        public final long freeStorageBytes;
        public final boolean storageAdequate;
        public final boolean dotnetReady;
        public final boolean ffmpegReady;
        public final String summary;

        public JellyfinCompatibilityReport(boolean compatible, String targetVersion, String osArchitecture,
                                          boolean archSupported, int androidApiLevel, boolean apiSupported,
                                          long freeStorageBytes, boolean storageAdequate, boolean dotnetReady,
                                          boolean ffmpegReady, String summary) {
            this.compatible = compatible;
            this.targetVersion = targetVersion;
            this.osArchitecture = osArchitecture;
            this.archSupported = archSupported;
            this.androidApiLevel = androidApiLevel;
            this.apiSupported = apiSupported;
            this.freeStorageBytes = freeStorageBytes;
            this.storageAdequate = storageAdequate;
            this.dotnetReady = dotnetReady;
            this.ffmpegReady = ffmpegReady;
            this.summary = summary;
        }
    }

    public JellyfinCompatibilityReport checkJellyfinCompatibility(Context context) {
        RuntimeVersions.Versions installed = RuntimeVersions.getCurrent();
        String targetVer = installed.getJellyfin();
        String arch = System.getProperty("os.arch", "unknown");
        boolean isArm64 = false;
        for (String abi : android.os.Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equalsIgnoreCase(abi)) { isArm64 = true; break; }
        }
        if (!isArm64 && arch.contains("aarch64")) isArm64 = true;

        int apiLevel = android.os.Build.VERSION.SDK_INT;
        boolean apiOk = apiLevel >= 24;

        File filesDir = context != null ? context.getFilesDir() : new File("/data/data/dev.waadarsh.pocketfin/files");
        long freeBytes = filesDir.getUsableSpace();
        boolean storageOk = freeBytes >= 1000L * 1024L * 1024L;

        File dotnetBin = new File(AppPaths.PREFIX_DIR, "lib/dotnet/dotnet");
        boolean dotnetOk = dotnetBin.exists();

        File ffmpegBin = new File(AppPaths.PREFIX_DIR, "opt/jellyfin/bin/ffmpeg");
        boolean ffmpegOk = ffmpegBin.exists();

        boolean allOk = isArm64 && apiOk && storageOk && dotnetOk && ffmpegOk;
        StringBuilder sb = new StringBuilder();
        sb.append("Jellyfin ").append(targetVer).append(" System Requirements & Compatibility:\n");
        sb.append("• Architecture: ARM64/aarch64 -> ").append(isArm64 ? "SUPPORTED" : "UNSUPPORTED (" + arch + ")").append("\n");
        sb.append("• Android OS: API 24+ (Android 7.0+) -> ").append(apiOk ? "SUPPORTED (API " + apiLevel + ")" : "UNSUPPORTED").append("\n");
        sb.append("• Storage Free Space: >= 1.0 GB -> ").append(storageOk ? "ADEQUATE (" + (freeBytes / (1024 * 1024)) + " MB free)" : "INSUFFICIENT").append("\n");
        sb.append("• .NET Runtime ").append(installed.getDotnet()).append(": ").append(dotnetOk ? "READY ($PREFIX/lib/dotnet/dotnet)" : "MISSING").append("\n");
        sb.append("• FFmpeg ").append(installed.getFfmpeg()).append(" Transcoding Engine: ").append(ffmpegOk ? "READY ($PREFIX/opt/jellyfin/bin/ffmpeg)" : "MISSING").append("\n");
        sb.append("Compatibility Verdict: ").append(allOk ? "100% Fully Compatible" : "Requirements Check Incomplete");

        return new JellyfinCompatibilityReport(allOk, targetVer, arch, isArm64, apiLevel, apiOk,
                freeBytes, storageOk, dotnetOk, ffmpegOk, sb.toString());
    }

    private void deleteRecursive(File fileOrDirectory) {
        if (fileOrDirectory.isDirectory()) {
            for (File child : fileOrDirectory.listFiles()) {
                deleteRecursive(child);
            }
        }
        fileOrDirectory.delete();
    }
}
