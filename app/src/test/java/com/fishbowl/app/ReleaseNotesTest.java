package com.fishbowl.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ReleaseNotesTest {

    private static String release(String tag, String body, boolean draft) {
        return "{\"tag_name\":\"" + tag + "\",\"draft\":" + draft
                + ",\"published_at\":\"2026-12-29T09:55:59Z\",\"body\":\"" + body + "\"}";
    }

    @Test
    public void keepsAppVersionsNewestFirstWithTheirBuild() throws Exception {
        List<ReleaseNotes.Entry> entries = ReleaseNotes.parse("["
                + release("v1.0.1-beta.2", "", false) + ","
                + release("runtime-12.4.0-1", "", false) + ","
                + release("v1.3.1", "Intro\\r\\n\\r\\n**Patch updates**\\r\\n- Small `patch`\\r\\n\\r\\nversionCode: 1030199", false) + ","
                + release("v9.0.0", "", true) + "]");

        assertEquals(2, entries.size());
        assertEquals("1.3.1", entries.get(0).version);
        assertEquals(1030199, entries.get(0).code);
        assertEquals("2026-12-29", entries.get(0).date);
        assertEquals(Arrays.asList("Intro", "Patch updates", "\u2022 Small patch"), entries.get(0).lines);
        assertEquals(1000102, entries.get(1).code);
    }
}
