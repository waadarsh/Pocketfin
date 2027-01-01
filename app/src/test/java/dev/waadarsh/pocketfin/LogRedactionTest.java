package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.waadarsh.pocketfin.diagnostics.BugReportHelper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** API keys stay out of the logs the app shows, copies and reports. */
@RunWith(RobolectricTestRunner.class)
public class LogRedactionTest {

    private static final String KEY = "0123456789abcdef0123456789abcdef";

    @Test
    public void serverLogLinesAreRedacted() {
        JellyfinController controller = JellyfinController.getInstance();
        controller.appendLog("[ERR] GET /Items?ApiKey=shortkey failed, Token=\"" + KEY + "\"");

        for (String logs : new String[] {controller.getLogs(), controller.getPreservedErrorLogs()}) {
            assertTrue(logs.contains("/Items?ApiKey=***"));
            assertFalse(logs.contains("shortkey"));
            assertFalse(logs.contains(KEY));
        }
    }

    @Test
    public void bugReportExcerptIsRedacted() {
        String report = BugReportHelper.buildBugReportMarkdown(null, null, "api_key=" + KEY);
        assertFalse(report.contains(KEY));
    }
}
