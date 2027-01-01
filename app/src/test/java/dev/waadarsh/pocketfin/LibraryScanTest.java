package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class LibraryScanTest {

    @Test
    public void asksForAScanOnce() {
        List<String> sent = new ArrayList<>();
        assertTrue(JellyfinTasks.scan(request -> sent.add(request.method + " " + request.path)));
        assertEquals("[POST /Library/Refresh]", sent.toString());
    }

    @Test
    public void triesAgainAfterARefusedKey() {
        int[] calls = {0};
        assertTrue(JellyfinTasks.scan(request -> {
            if (++calls[0] == 1) throw new IOException("answered 401");
        }));
        assertEquals(2, calls[0]);
    }

    @Test
    public void givesUpWhenTheServerCannotBeAsked() {
        int[] calls = {0};
        assertFalse(JellyfinTasks.scan(request -> {
            calls[0]++;
            throw new IOException("No administrator password is known");
        }));
        assertEquals(2, calls[0]);
    }
}
