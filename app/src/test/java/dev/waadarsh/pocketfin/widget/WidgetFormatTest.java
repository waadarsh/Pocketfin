package dev.waadarsh.pocketfin.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WidgetFormatTest {

    private static final long GB = 1_000_000_000L;

    @Test
    public void showsMinutesThenHoursAndKeepsTheSmallSizeShort() {
        assertEquals("0m", WidgetFormat.uptime(59, false));
        assertEquals("35m", WidgetFormat.uptime(35 * 60, true));
        assertEquals("9h 35m", WidgetFormat.uptime(9 * 3600 + 35 * 60 + 29, false));
        assertEquals("9h", WidgetFormat.uptime(9 * 3600 + 35 * 60, true));
    }

    @Test
    public void warnsUnderTenPercentAndAgainUnderTwo() {
        assertEquals(WidgetFormat.Storage.NORMAL, WidgetFormat.storage(42 * GB, 128 * GB));
        assertEquals(WidgetFormat.Storage.LOW, WidgetFormat.storage(4_800_000_000L, 128 * GB));
        assertEquals(WidgetFormat.Storage.CRITICAL, WidgetFormat.storage(1_600_000_000L, 128 * GB));
        assertEquals(WidgetFormat.Storage.NORMAL, WidgetFormat.storage(0, 0));
    }

    @Test
    public void picksTheSizeFromTheSpace() {
        assertEquals(WidgetFormat.Size.SMALL, WidgetFormat.size(150, 169));
        assertEquals(WidgetFormat.Size.MEDIUM, WidgetFormat.size(317, 169));
        assertEquals(WidgetFormat.Size.LARGE, WidgetFormat.size(317, 270));
        assertEquals(WidgetFormat.Size.FULL, WidgetFormat.size(317, 370));
        assertEquals(WidgetFormat.Size.SMALL, WidgetFormat.size(150, 370));
    }

    @Test
    public void saysWhoStoppingWouldCutOff() {
        assertEquals("Anyone watching will be cut off", WidgetFormat.stopWarning(-1));
        assertEquals("Nothing is playing", WidgetFormat.stopWarning(0));
        assertEquals("1 stream will be cut off", WidgetFormat.stopWarning(1));
        assertEquals("2 streams will be cut off", WidgetFormat.stopWarning(2));
    }
}
