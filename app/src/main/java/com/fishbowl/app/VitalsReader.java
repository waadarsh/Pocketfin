package com.fishbowl.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.os.Process;
import android.os.StatFs;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;

import com.fishbowl.app.ui.Conversion;
import com.fishbowl.app.ui.Traffic;
import com.fishbowl.app.ui.VitalCard;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The numbers behind the Vitals cards on the Home screen: battery, temperature, memory, storage,
 * network, the server's own processor use, and the video transcodes that are running.
 *
 * Android does not let an app read the whole phone's processor use, so the CPU card shows the
 * server's own. Transcodes are found by looking at the app's own FFmpeg processes, so no Jellyfin
 * login is needed. Direct play does not start FFmpeg, so it is not counted there; the Network card
 * shows it as traffic.
 *
 * Call {@link #sample} from a background thread, and only while the Home screen is visible.
 */
final class VitalsReader {

    private static final String SERVER_HOST = "libdotnethost.so";
    private static final String TRANSCODE_DIR = "/transcodes/";
    /** Network ring is full at about 100 Mbit/s. */
    private static final double NETWORK_FULL_BYTES_PER_SECOND = 12_500_000d;

    /** Kept while the app lives, so the lines are still there after a look at another tab. */
    private static final List<Float> CPU_TREND = new ArrayList<>();
    private static final List<Float> MEMORY_TREND = new ArrayList<>();
    static final int TREND_SAMPLES = 60;
    private static final List<Float> DOWN_TREND = new ArrayList<>();
    private static final List<Float> UP_TREND = new ArrayList<>();
    /** The charts place readings two seconds apart, so a longer break starts them again. */
    private static final long TREND_GAP_MS = 10_000;
    private static volatile long lastSampleMs;

    private final Context context;
    private java.util.Map<Integer, Long> lastProcessTicks;
    private long lastTicksAtMs;
    private long lastRx = -1;
    private long lastTx = -1;
    private long lastNetAtMs;

    VitalsReader(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Reads everything once and returns the cards in display order. */
    List<VitalCard> sample(File mediaDir, boolean chipSwitchOn) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSampleMs > TREND_GAP_MS) {
            for (List<Float> trend : java.util.Arrays.asList(CPU_TREND, MEMORY_TREND)) {
                synchronized (trend) { trend.clear(); }
            }
            synchronized (DOWN_TREND) {
                DOWN_TREND.clear();
                UP_TREND.clear();
            }
        }
        lastSampleMs = now;
        List<VitalCard> cards = new ArrayList<>();
        cards.addAll(battery());
        cards.add(withTrend(cpu(now), CPU_TREND));
        cards.add(withTrend(memory(), MEMORY_TREND));
        cards.add(storage(mediaDir));
        cards.add(network(now));
        int[] t = transcodes();
        cards.add(streams(t[0]));
        VitalCard chip = videoChip(t[0], t[1], chipSwitchOn);
        cards.add(t[1] == 0 ? forgetSpeed(chip) : conversion(chip, now));
        return cards;
    }

    private List<VitalCard> battery() {
        Intent b = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        List<VitalCard> out = new ArrayList<>();
        if (b == null) {
            out.add(batteryCard(-1, 0));
            out.add(temperatureCard(Integer.MIN_VALUE));
            return out;
        }
        int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        int percent = level < 0 || scale <= 0 ? -1 : Math.round(level * 100f / scale);
        out.add(batteryCard(percent, status));
        out.add(temperatureCard(b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE)));
        return out;
    }

    /** Adds the card's reading to its history. A stopped server or a missing reading ends the line. */
    static VitalCard withTrend(VitalCard card, List<Float> history) {
        synchronized (history) {
            Float reading = card.getProgress();
            if (reading == null) {
                if (!"Measuring".equals(card.getSub())) history.clear();
            } else {
                history.add(reading);
                if (history.size() > TREND_SAMPLES) history.remove(0);
            }
            return new VitalCard(card.getId(), card.getLabel(), card.getValue(), card.getSub(), reading,
                    new ArrayList<>(history), null, card.getFull());
        }
    }

    private VitalCard cpu(long now) {
        int cores = Runtime.getRuntime().availableProcessors();
        // The server, plus the FFmpeg and ffprobe programs it starts: that is where a transcode's work is done.
        java.util.Map<Integer, Long> ticksNow = new java.util.HashMap<>();
        boolean serverRunning = false;
        File[] entries = new File("/proc").listFiles();
        if (entries != null) {
            for (File entry : entries) {
                if (!isNumber(entry.getName())) continue;
                String cmd = read(new File(entry, "cmdline"));
                if (cmd == null) continue;
                boolean server = isServer(cmd);
                if (!server && !isFfmpegProgram(cmd)) continue;
                long ticks = cpuTicks(read(new File(entry, "stat")));
                if (ticks < 0) continue;
                ticksNow.put(Integer.parseInt(entry.getName()), ticks);
                serverRunning |= server;
            }
        }
        if (!serverRunning) {
            lastProcessTicks = null;
            return cpuCard(-1);
        }
        double percent = -2; // first reading: nothing to compare with yet
        if (lastProcessTicks != null) {
            percent = cpuPercent(busyTicks(lastProcessTicks, ticksNow), now - lastTicksAtMs, clockTicksPerSecond(), cores);
            if (percent < 0) percent = -2;
        }
        lastProcessTicks = ticksNow;
        lastTicksAtMs = now;
        return cpuCard(percent);
    }

    private VitalCard memory() {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (am == null) return memoryCard(-1, -1);
        am.getMemoryInfo(info);
        return memoryCard(info.availMem, info.totalMem);
    }

    private VitalCard storage(File dir) {
        File target = dir;
        while (target != null && !target.exists()) target = target.getParentFile();
        if (target == null) target = android.os.Environment.getExternalStorageDirectory();
        try {
            StatFs fs = new StatFs(target.getAbsolutePath());
            return storageCard(fs.getAvailableBytes(), fs.getTotalBytes());
        } catch (IllegalArgumentException e) {
            return storageCard(-1, -1);
        }
    }

    private VitalCard network(long now) {
        int uid = Process.myUid();
        long rx = TrafficStats.getUidRxBytes(uid);
        long tx = TrafficStats.getUidTxBytes(uid);
        if (rx == TrafficStats.UNSUPPORTED || tx == TrafficStats.UNSUPPORTED) return networkCard(-1, -1);
        double down = -1;
        double up = -1;
        if (lastRx >= 0 && now > lastNetAtMs) {
            double seconds = (now - lastNetAtMs) / 1000d;
            down = Math.max(0, rx - lastRx) / seconds;
            up = Math.max(0, tx - lastTx) / seconds;
        }
        lastRx = rx;
        lastTx = tx;
        lastNetAtMs = now;
        return withTraffic(networkCard(down, up), down, up);
    }

    /** Adds the readings to the traffic history the chart draws. */
    static VitalCard withTraffic(VitalCard card, double down, double up) {
        synchronized (DOWN_TREND) {
            if (down >= 0 && up >= 0) {
                DOWN_TREND.add((float) down);
                UP_TREND.add((float) up);
                if (DOWN_TREND.size() > TREND_SAMPLES) {
                    DOWN_TREND.remove(0);
                    UP_TREND.remove(0);
                }
            }
            return new VitalCard(card.getId(), card.getLabel(), card.getValue(), card.getSub(), null,
                    java.util.Collections.emptyList(), null, null,
                    new Traffic(new ArrayList<>(DOWN_TREND), new ArrayList<>(UP_TREND)));
        }
    }

    /** Whether any FFmpeg program of this app is converting a video right now. */
    static boolean transcodeRunning() {
        File[] entries = new File("/proc").listFiles();
        if (entries == null) return false;
        for (File entry : entries) {
            if (!isNumber(entry.getName())) continue;
            String cmd = read(new File(entry, "cmdline"));
            if (cmd != null && isTranscode(cmd)) return true;
        }
        return false;
    }

    /** Kept while the app lives, like the other trends. */
    private static final List<Float> SPEED_TREND = new ArrayList<>();
    private static int speedPid = -1;
    private static long speedOutUs = -1;
    private static long speedAtMs;
    private static int restingSamples;

    private static VitalCard forgetSpeed(VitalCard card) {
        synchronized (SPEED_TREND) {
            SPEED_TREND.clear();
            speedPid = -1;
        }
        return card;
    }

    /** The chip card with the speed of the newest conversion on the chip, read from FFmpeg's progress. */
    private VitalCard conversion(VitalCard card, long now) {
        int pid = -1;
        String command = null;
        File[] entries = new File("/proc").listFiles();
        if (entries == null) return card;
        for (File entry : entries) {
            if (!isNumber(entry.getName())) continue;
            String cmd = read(new File(entry, "cmdline"));
            int id = Integer.parseInt(entry.getName());
            if (cmd != null && id > pid && isTranscode(cmd) && usesChip(cmd)) {
                pid = id;
                command = cmd;
            }
        }
        File progress = new File(TermuxConstants.TERMUX_PREFIX_DIR, "opt/jellyfin/progress");
        File report = new File(progress, String.valueOf(pid));
        if (pid < 0 || !report.isFile()) return card;
        long outUs = lastOutTime(tail(report));
        synchronized (SPEED_TREND) {
            Float speed = SPEED_TREND.isEmpty() ? null : SPEED_TREND.get(SPEED_TREND.size() - 1);
            if (pid != speedPid) {
                SPEED_TREND.clear();
                speed = null;
                speedPid = pid;
                speedOutUs = -1;
                restingSamples = 0;
            }
            if (outUs >= 0 && speedOutUs >= 0 && outUs > speedOutUs && now > speedAtMs) {
                speed = (outUs - speedOutUs) / 1000f / (now - speedAtMs);
                SPEED_TREND.add(speed);
                if (SPEED_TREND.size() > TREND_SAMPLES / 2) SPEED_TREND.remove(0);
                restingSamples = 0;
            } else if (speedOutUs >= 0) {
                restingSamples++;
            }
            // The first reading counts FFmpeg's start-up, so the speed is taken from the next one on
            if (outUs > 0) {
                speedOutUs = outUs;
                speedAtMs = now;
            }
            String info = tail(new File(progress, pid + ".info"));
            String source = sourceLabel(info);
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int tenths = battery == null ? Integer.MIN_VALUE
                    : battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            Conversion live = new Conversion(speed, new ArrayList<>(SPEED_TREND), restingSamples >= 3, source,
                    outputLabel(info, command), tenths == Integer.MIN_VALUE ? null : tenths / 10f);
            return new VitalCard(card.getId(), card.getLabel(),
                    speed == null ? "—" : String.format(java.util.Locale.US, "%.1f×", speed),
                    card.getSub(), card.getProgress(), java.util.Collections.emptyList(), live);
        }
    }

    /** The end of a small text file; FFmpeg keeps adding to its progress file while it runs. */
    private static String tail(File file) {
        try (java.io.RandomAccessFile in = new java.io.RandomAccessFile(file, "r")) {
            byte[] buffer = new byte[(int) Math.min(2048, in.length())];
            in.seek(in.length() - buffer.length);
            in.readFully(buffer);
            return new String(buffer, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException e) {
            return "";
        }
    }

    /** The newest finished out_time_us of an FFmpeg -progress report, or -1. */
    static long lastOutTime(String report) {
        long last = -1;
        for (String line : report.split("\n", -1)) {
            if (!line.startsWith("out_time_us=")) continue;
            try {
                last = Long.parseLong(line.substring(12).trim());
            } catch (NumberFormatException ignored) {
                // N/A before the first frame
            }
        }
        return last;
    }

    private static String value(String info, String name) {
        for (String line : info.split("\n")) {
            if (line.startsWith(name + "=")) return line.substring(name.length() + 1).trim();
        }
        return null;
    }

    private static int[] size(String text) {
        if (text == null) return null;
        String[] parts = text.split("x");
        try {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** "4K HDR" and the like, from what the launcher noted about the file. */
    static String sourceLabel(String info) {
        int[] s = size(value(info, "source"));
        if (s == null) return "—";
        return sizeName(s[0], s[1]) + ("1".equals(value(info, "hdr")) ? " HDR" : "");
    }

    /** What is being sent: noted by the converter, or worked out from FFmpeg's scale filter. */
    static String outputLabel(String info, String command) {
        int[] out = size(value(info, "out"));
        int[] source = size(value(info, "source"));
        if (out == null && source != null) {
            String[] args = command.split("\0");
            for (int i = 0; i + 1 < args.length; i++) {
                if (!args[i].equals("-vf")) continue;
                out = VideoPipe.outputSize(args[i + 1].replace("scale_opencl=w=", "scale=").replace(":h=", ":"),
                        source[0], source[1]);
            }
        }
        return out == null ? "—" : sizeName(out[0], out[1]);
    }

    private static String sizeName(int width, int height) {
        int longer = Math.max(width, height);
        if (longer >= 3800) return "4K";
        if (longer >= 2500) return "1440p";
        if (longer >= 1900) return "1080p";
        if (longer >= 1200) return "720p";
        return Math.min(width, height) + "p";
    }

    /** {transcodes, how many of them use the video chip} */
    private int[] transcodes() {
        int total = 0;
        int chip = 0;
        File[] entries = new File("/proc").listFiles();
        if (entries == null) return new int[] {0, 0};
        for (File entry : entries) {
            if (!isNumber(entry.getName())) continue;
            String cmd = read(new File(entry, "cmdline"));
            if (cmd == null || !isTranscode(cmd)) continue;
            total++;
            if (usesChip(cmd)) chip++;
        }
        return new int[] {total, chip};
    }

    private int serverPid() {
        File[] entries = new File("/proc").listFiles();
        if (entries == null) return -1;
        for (File entry : entries) {
            if (!isNumber(entry.getName())) continue;
            String cmd = read(new File(entry, "cmdline"));
            if (cmd != null && isServer(cmd)) return Integer.parseInt(entry.getName());
        }
        return -1;
    }

    private static long clockTicksPerSecond() {
        try {
            long t = Os.sysconf(OsConstants._SC_CLK_TCK);
            return t > 0 ? t : 100;
        } catch (Throwable e) {
            return 100;
        }
    }

    private static String read(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[4096];
            int n = in.read(buffer);
            return n <= 0 ? "" : new String(buffer, 0, n, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    // ---- Pure helpers (unit tested) ----

    static boolean isNumber(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    /** The first argument of a /proc/PID/cmdline text, where arguments are separated by NUL. */
    static String firstArgument(String cmdline) {
        int end = cmdline.indexOf('\0');
        return end < 0 ? cmdline : cmdline.substring(0, end);
    }

    static boolean isServer(String cmdline) {
        return firstArgument(cmdline).endsWith(SERVER_HOST);
    }

    /** An FFmpeg that writes into Jellyfin's transcode folder. A wrapper shell script does not count twice. */
    static boolean isTranscode(String cmdline) {
        String first = firstArgument(cmdline);
        String name = first.substring(first.lastIndexOf('/') + 1);
        if (name.equals("sh") || name.equals("bash") || name.equals("dash") || name.equals("mksh")) return false;
        return name.contains("ffmpeg") && cmdline.contains(TRANSCODE_DIR);
    }

    static boolean usesChip(String cmdline) {
        // Converted by VideoPipe, FFmpeg only copies the finished video out of the pipe
        return cmdline.contains("_mediacodec") || cmdline.contains("/pf-video.");
    }

    /** utime plus stime, in clock ticks, from the text of /proc/PID/stat. -1 when it cannot be read. */
    static long cpuTicks(String stat) {
        if (stat == null) return -1;
        int close = stat.lastIndexOf(')');
        if (close < 0) return -1;
        String[] rest = stat.substring(close + 1).trim().split("\\s+");
        // rest[0] is field 3 (state), so utime (field 14) is rest[11] and stime (field 15) is rest[12].
        if (rest.length < 13) return -1;
        try {
            return Long.parseLong(rest[11]) + Long.parseLong(rest[12]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** An FFmpeg or ffprobe program, not a shell script that starts one. */
    static boolean isFfmpegProgram(String cmdline) {
        String first = firstArgument(cmdline);
        String name = first.substring(first.lastIndexOf('/') + 1);
        return name.contains("ffmpeg") || name.contains("ffprobe");
    }

    /**
     * Ticks used between two readings by a changing set of processes. A process that was not there
     * before counts in full, since it started after the last reading; one that has ended is not counted.
     */
    static long busyTicks(java.util.Map<Integer, Long> before, java.util.Map<Integer, Long> after) {
        long total = 0;
        for (java.util.Map.Entry<Integer, Long> e : after.entrySet()) {
            Long old = before.get(e.getKey());
            long delta = e.getValue() - (old == null ? 0 : old);
            if (delta > 0) total += delta;
        }
        return total;
    }

    /** Share of the whole processor (all cores) used by {@code busyTicks} over the time, 0 to 100. */
    static double cpuPercent(long busyTicks, long elapsedMs, long ticksPerSecond, int cores) {
        if (elapsedMs <= 0 || ticksPerSecond <= 0 || cores <= 0 || busyTicks < 0) return -1;
        double busySeconds = busyTicks / (double) ticksPerSecond;
        double percent = busySeconds / (elapsedMs / 1000d * cores) * 100d;
        return Math.max(0, Math.min(100, percent));
    }

    static String bytes(long value) {
        double v = value;
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int unit = 0;
        while (v >= 1000 && unit < units.length - 1) {
            v /= 1000;
            unit++;
        }
        if (unit == 0) return String.format(Locale.US, "%d B", value);
        return String.format(Locale.US, v >= 100 ? "%.0f %s" : "%.1f %s", v, units[unit]);
    }

    static String rate(double bytesPerSecond) {
        return bytes(Math.round(bytesPerSecond)) + "/s";
    }

    private static float fraction(double part, double whole) {
        if (whole <= 0) return 0f;
        return (float) Math.max(0, Math.min(1, part / whole));
    }

    static VitalCard batteryCard(int percent, int status) {
        if (percent < 0) return new VitalCard("battery", "Battery", "—", "Unknown", null);
        String sub;
        if (status == BatteryManager.BATTERY_STATUS_CHARGING) sub = "Charging";
        else if (status == BatteryManager.BATTERY_STATUS_FULL) sub = "Full";
        else sub = "On battery";
        return new VitalCard("battery", "Battery", percent + "%", sub, percent / 100f);
    }

    /** tenths is the battery's own unit, tenths of a degree Celsius. */
    static VitalCard temperatureCard(int tenths) {
        if (tenths == Integer.MIN_VALUE) return new VitalCard("temperature", "Temp", "—", "Battery", null);
        double c = tenths / 10d;
        // The ring runs from a cool 20 degrees to a hot 50.
        return new VitalCard("temperature", "Temp", String.format(Locale.US, "%.1f °C", c), "Battery",
                fraction(c - 20, 30));
    }

    static VitalCard cpuCard(double percent) {
        String sub = "Server + FFmpeg";
        if (percent == -1) return new VitalCard("cpu", "CPU", "—", "Server not running", null);
        if (percent < 0) return new VitalCard("cpu", "CPU", "…", "Measuring", null);
        return new VitalCard("cpu", "CPU", Math.round(percent) + "%", sub, (float) (percent / 100d),
                java.util.Collections.emptyList(), null, 100f);
    }

    static VitalCard memoryCard(long free, long total) {
        if (total <= 0 || free < 0) return new VitalCard("memory", "Memory", "—", "Unknown", null);
        return new VitalCard("memory", "Memory", bytes(free), "free of " + bytes(total),
                fraction(total - free, total), java.util.Collections.emptyList(), null, total / 1e9f);
    }

    static VitalCard storageCard(long free, long total) {
        if (total <= 0 || free < 0) return new VitalCard("storage", "Storage", "—", "Unknown", null);
        return new VitalCard("storage", "Storage", bytes(free), "free of " + bytes(total),
                fraction(total - free, total));
    }

    static VitalCard networkCard(double down, double up) {
        if (down < 0 || up < 0) return new VitalCard("network", "Network", "…", "Measuring", null);
        return new VitalCard("network", "Network", "↓ " + rate(down), "↑ " + rate(up),
                fraction(down + up, NETWORK_FULL_BYTES_PER_SECOND));
    }

    static VitalCard streams(int transcodes) {
        if (transcodes == 0) return new VitalCard("streams", "Transcoding", "0", "None running", 0f);
        return new VitalCard("streams", "Transcoding", String.valueOf(transcodes),
                transcodes == 1 ? "video converting" : "videos converting", fraction(transcodes, 4));
    }

    static VitalCard videoChip(int transcodes, int onChip, boolean switchOn) {
        if (transcodes == 0) {
            return new VitalCard("chip", "Video chip", switchOn ? "Ready" : "Off", "No transcode now", null);
        }
        if (onChip == transcodes) return new VitalCard("chip", "Video chip", "In use", "Hardware", 1f);
        if (onChip == 0) return new VitalCard("chip", "Video chip", "Not used", "Software", 0f);
        return new VitalCard("chip", "Video chip", onChip + " of " + transcodes, "Rest in software",
                fraction(onChip, transcodes));
    }
}
