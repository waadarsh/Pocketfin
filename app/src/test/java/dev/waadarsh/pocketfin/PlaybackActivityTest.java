package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlaybackActivityTest {

    private static final long BURST = 10_000_000L;

    @Test
    public void quietServerIsNotPlaying() {
        PlaybackActivity activity = new PlaybackActivity();
        assertFalse(activity.update(false, 0, 0));
        assertFalse(activity.update(false, 1000, 10_000));
    }

    @Test
    public void theFirstReadingHasNothingToCompareWith() {
        assertFalse(new PlaybackActivity().update(false, BURST, 10_000));
    }

    @Test
    public void sendingCountsAndOutlastsShortGaps() {
        PlaybackActivity activity = new PlaybackActivity();
        activity.update(false, 0, 0);
        assertTrue(activity.update(false, BURST, 10_000));
        assertTrue(activity.update(false, BURST, 10_000 + PlaybackActivity.QUIET_MS - 1));
        assertFalse(activity.update(false, BURST, 10_000 + PlaybackActivity.QUIET_MS));
    }

    @Test
    public void transcodingCountsWithoutTraffic() {
        assertTrue(new PlaybackActivity().update(true, -1, 0));
    }

    @Test
    public void resetForgetsPlayback() {
        PlaybackActivity activity = new PlaybackActivity();
        activity.update(true, 0, 0);
        activity.reset();
        assertFalse(activity.update(false, BURST, 10_000));
    }
}
