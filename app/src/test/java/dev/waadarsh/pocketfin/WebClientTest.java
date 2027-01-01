package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;

public class WebClientTest {

    @Test
    public void theWebClientIsLeftOutOnlyWhenTurnedOff() {
        assertTrue(WebClient.arguments(true).isEmpty());
        assertEquals(Collections.singletonList("--nowebclient"), WebClient.arguments(false));
    }
}
