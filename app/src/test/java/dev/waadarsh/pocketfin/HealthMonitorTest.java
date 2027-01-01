package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.waadarsh.pocketfin.HealthMonitor.Alert;
import dev.waadarsh.pocketfin.HealthMonitor.Change;

import org.junit.Test;

import java.util.EnumSet;

public class HealthMonitorTest {

    private static final long GB = 1024L * 1024 * 1024;
    private static final long HOUR = 60L * 60 * 1000;

    private final HealthMonitor monitor = new HealthMonitor();

    private Change check(boolean down, boolean up, long free, boolean onBattery, long now) {
        return monitor.check(down, up, free, 2 * GB, onBattery, 2 * HOUR, now);
    }

    @Test
    public void serverAlertFiresOnceAndClearsWhenRunningAgain() {
        assertEquals(EnumSet.of(Alert.SERVER_DOWN), check(true, false, 10 * GB, false, 0).raise);
        assertTrue(check(true, false, 10 * GB, false, 1).raise.isEmpty());
        // Restarting is not yet recovered
        assertTrue(check(false, false, 10 * GB, false, 2).clear.isEmpty());
        assertEquals(EnumSet.of(Alert.SERVER_DOWN), check(false, true, 10 * GB, false, 3).clear);
        assertEquals(EnumSet.of(Alert.SERVER_DOWN), check(true, false, 10 * GB, false, 4).raise);
    }

    @Test
    public void lowStorageFollowsTheLimitAndIgnoresUnknown() {
        assertEquals(EnumSet.of(Alert.LOW_STORAGE), check(false, true, GB, false, 0).raise);
        assertTrue(check(false, true, -1, false, 1).clear.isEmpty());
        assertEquals(EnumSet.of(Alert.LOW_STORAGE), check(false, true, 3 * GB, false, 2).clear);
    }

    @Test
    public void batteryAlertWaitsForTheLimitAndStartsOverAfterCharging() {
        assertTrue(check(false, true, 10 * GB, true, 0).raise.isEmpty());
        assertTrue(check(false, true, 10 * GB, true, 2 * HOUR - 1).raise.isEmpty());
        assertEquals(EnumSet.of(Alert.ON_BATTERY), check(false, true, 10 * GB, true, 2 * HOUR).raise);
        assertEquals(EnumSet.of(Alert.ON_BATTERY), check(false, true, 10 * GB, false, 3 * HOUR).clear);
        assertTrue(check(false, true, 10 * GB, true, 4 * HOUR).raise.isEmpty());
    }
}
