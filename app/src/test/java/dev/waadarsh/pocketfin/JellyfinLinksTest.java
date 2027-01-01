package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class JellyfinLinksTest {

    @Test
    public void anItemOpensOnItsDetailsPage() {
        assertEquals("http://127.0.0.1:8096/web/#/details?id=abc&serverId=s1", JellyfinLinks.itemPage("abc", "s1"));
        assertEquals("http://127.0.0.1:8096/web/#/details?id=abc", JellyfinLinks.itemPage("abc", ""));
    }
}
