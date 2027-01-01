package dev.waadarsh.pocketfin.widget;

/** The widget's wording and thresholds, kept apart from Android so they can be tested. */
final class WidgetFormat {

    enum Size { SMALL, MEDIUM, LARGE, FULL }

    enum Storage { NORMAL, LOW, CRITICAL }

    static final int MEDIUM_WIDTH_DP = 250;
    static final int LARGE_HEIGHT_DP = 256;
    /** From here the large widget also has its row of server screens. */
    static final int FULL_HEIGHT_DP = 318;

    private WidgetFormat() {}

    /** "9h 35m", or "35m" within the first hour. The small size has room for "9h" only. */
    static String uptime(long seconds, boolean small) {
        long minutes = Math.max(0, seconds) / 60;
        if (minutes < 60) return minutes + "m";
        return small ? (minutes / 60) + "h" : (minutes / 60) + "h " + (minutes % 60) + "m";
    }

    /** Orange under 10% free, red under 2%. */
    static Storage storage(long freeBytes, long totalBytes) {
        if (totalBytes <= 0) return Storage.NORMAL;
        if (freeBytes < totalBytes / 50) return Storage.CRITICAL;
        return freeBytes < totalBytes / 10 ? Storage.LOW : Storage.NORMAL;
    }

    static Size size(int widthDp, int heightDp) {
        if (widthDp < MEDIUM_WIDTH_DP) return Size.SMALL;
        if (heightDp < LARGE_HEIGHT_DP) return Size.MEDIUM;
        return heightDp < FULL_HEIGHT_DP ? Size.LARGE : Size.FULL;
    }

    /** What the Stop question says; {@code streams} is below zero when the server was not asked. */
    static String stopWarning(int streams) {
        if (streams < 0) return "Anyone watching will be cut off";
        if (streams == 0) return "Nothing is playing";
        return streams == 1 ? "1 stream will be cut off" : streams + " streams will be cut off";
    }
}
