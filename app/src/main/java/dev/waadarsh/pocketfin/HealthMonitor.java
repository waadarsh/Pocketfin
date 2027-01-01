package dev.waadarsh.pocketfin;

import java.util.EnumSet;
import java.util.Set;

/**
 * Decides which health alerts to show and which to take away. Each alert is raised once when its
 * trouble starts and cleared once it is over. No Android code, so it can be tested.
 */
final class HealthMonitor {

    enum Alert { SERVER_DOWN, LOW_STORAGE, ON_BATTERY }

    static final class Change {
        final Set<Alert> raise = EnumSet.noneOf(Alert.class);
        final Set<Alert> clear = EnumSet.noneOf(Alert.class);
    }

    private final Set<Alert> showing = EnumSet.noneOf(Alert.class);
    private long batterySince = -1;

    /**
     * @param serverDown the server stopped by itself or keeps crashing
     * @param serverUp the server is running again, which ends a server alert
     * @param freeBytes free phone storage, or negative if unknown
     * @param onBattery not connected to power
     * @param now a clock that only goes forward, in milliseconds
     */
    Change check(boolean serverDown, boolean serverUp, long freeBytes, long lowBytes,
            boolean onBattery, long batteryLimitMs, long now) {
        Change change = new Change();
        if (serverDown) set(change, Alert.SERVER_DOWN, true);
        else if (serverUp) set(change, Alert.SERVER_DOWN, false);
        if (freeBytes >= 0) set(change, Alert.LOW_STORAGE, freeBytes < lowBytes);
        if (!onBattery) batterySince = -1;
        else if (batterySince < 0) batterySince = now;
        set(change, Alert.ON_BATTERY, onBattery && now - batterySince >= batteryLimitMs);
        return change;
    }

    private void set(Change change, Alert alert, boolean on) {
        if (on && showing.add(alert)) change.raise.add(alert);
        else if (!on && showing.remove(alert)) change.clear.add(alert);
    }
}
