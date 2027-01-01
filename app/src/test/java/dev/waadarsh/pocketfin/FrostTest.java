package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.waadarsh.pocketfin.ui.Frost;

import org.junit.Test;

public class FrostTest {
    private static boolean allowed(int sdk, boolean saver, int thermal, boolean blur, boolean contrast) {
        return Frost.INSTANCE.allowed(sdk, saver, thermal, blur, contrast);
    }

    @Test
    public void glassOnlyWhenThePhoneCanBlurAndIsNotHoldingBack() {
        assertTrue(allowed(31, false, 0, true, false));
        assertTrue(allowed(37, false, 1, true, false)); // light warmth
        assertFalse(allowed(30, false, 0, true, false));
        assertFalse(allowed(37, true, 0, true, false));
        assertFalse(allowed(37, false, 2, true, false)); // moderate
        assertFalse(allowed(37, false, 0, false, false));
        assertFalse(allowed(37, false, 0, true, true));
    }
}
