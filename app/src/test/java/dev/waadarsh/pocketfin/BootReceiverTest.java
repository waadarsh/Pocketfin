package dev.waadarsh.pocketfin;

import org.junit.Assert;
import org.junit.Test;

public class BootReceiverTest {

    @Test
    public void startsOnlyWhenAskedAndTheServerWasRunning() {
        Assert.assertTrue(BootReceiver.shouldStart(true, true, true));
        Assert.assertFalse(BootReceiver.shouldStart(false, true, true));
        Assert.assertFalse(BootReceiver.shouldStart(true, false, true));
        Assert.assertFalse(BootReceiver.shouldStart(true, true, false));
    }
}
