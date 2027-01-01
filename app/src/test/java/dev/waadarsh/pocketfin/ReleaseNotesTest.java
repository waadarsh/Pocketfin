package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ReleaseNotesTest {

    private static String release(String tag, String body, boolean draft) {
        return "{\"tag_name\":\"" + tag + "\",\"draft\":" + draft
                + ",\"published_at\":\"2026-12-29T09:55:59Z\",\"body\":\"" + body + "\"}";
    }

    private static final String SKIPPED = "["
            + release("v1.16.0", "Sixteen\\r\\n\\r\\nversionCode: 1160099", false) + ","
            + release("v1.18.0", "Eighteen", false) + ","
            + release("v1.17.0-beta.1", "Beta", false) + ","
            + release("runtime-12.4.0-1", "Runtime", false) + ","
            + release("v1.17.0", "", false) + ","
            + release("v1.19.0", "Not offered yet", false) + ","
            + release("v1.18.1", "Draft", true) + ","
            + release("v1.15.1", "Installed", false) + "]";

    @Test
    public void showsEveryReleaseSinceTheInstalledOne() throws Exception {
        assertEquals("## Version 1.18.0\nEighteen\n\n## Version 1.17.0\nNo release notes.\n\n## Version 1.16.0\nSixteen",
                ReleaseNotes.since(SKIPPED, 1150199, 1180099, false));
    }

    @Test
    public void includesBetasOnlyOnTheBetaChannel() throws Exception {
        String all = ReleaseNotes.since(SKIPPED, 1150199, 1180099, true);
        assertTrue(all, all.contains("## Version 1.17.0\nNo release notes.\n\n## Version 1.17.0-beta.1\nBeta"));
    }

    @Test
    public void leavesASingleReleaseToItsOwnNotes() throws Exception {
        assertEquals("", ReleaseNotes.since(SKIPPED, 1170099, 1180099, false));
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
