package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ScheduledBackupTest {

    private static final String A = ScheduledBackup.PREFIX + "1.zip";
    private static final String B = ScheduledBackup.PREFIX + "2.zip";
    private static final String C = ScheduledBackup.PREFIX + "3.zip";

    @Test
    public void removesOnlyTheOldestBeyondTheNumberKept() {
        assertEquals(Collections.singletonList(A), ScheduledBackup.expired(Arrays.asList(A, B, C), 2));
        assertEquals(Collections.emptyList(), ScheduledBackup.expired(Arrays.asList(A, B), 2));
        // The one just made stays whatever the number says, and other files are never touched
        assertEquals(Collections.singletonList(A), ScheduledBackup.expired(Arrays.asList(A, B), 0));
        assertEquals(Collections.emptyList(),
                ScheduledBackup.expired(Arrays.asList("pocketfin_backup_latest.zip", B), 1));
    }

    @Test
    public void offersEncryptionUnlessItWasSavedOff() {
        assertTrue(ScheduledBackup.offerEncryption(Collections.emptyMap()));
        assertTrue(ScheduledBackup.offerEncryption(Collections.singletonMap("encrypt", true)));
        assertFalse(ScheduledBackup.offerEncryption(Collections.singletonMap("encrypt", false)));
    }

    @Test
    public void saysWhatIsScheduled() {
        assertEquals("Off", ScheduledBackup.summary(0, 7, true));
        assertEquals("Daily, keeps 3, encrypted", ScheduledBackup.summary(1, 3, true));
        assertEquals("Weekly, keeps 7, not encrypted", ScheduledBackup.summary(7, 7, false));
    }
}
