package dev.waadarsh.pocketfin;

/**
 * Whether something is playing, from readings taken while the server runs: a transcode is running,
 * or the app has been sending data. Players fetch in bursts, so one quiet reading does not end it.
 */
final class PlaybackActivity {

    static final long QUIET_MS = 2 * 60 * 1000L;

    private long sentBefore = -1;
    private long readAt;
    private long busyAt = -1;

    /**
     * @param sentBytes all the app has sent so far; below zero when the phone does not count it
     * @param now       milliseconds that only go forward
     */
    boolean update(boolean transcoding, long sentBytes, long now) {
        boolean sending = sentBefore >= 0 && sentBytes >= 0
                && ServerStorage.isStreaming(sentBytes - sentBefore, now - readAt);
        sentBefore = sentBytes;
        readAt = now;
        if (transcoding || sending) busyAt = now;
        return busyAt >= 0 && now - busyAt < QUIET_MS;
    }

    void reset() {
        sentBefore = -1;
        busyAt = -1;
    }
}
