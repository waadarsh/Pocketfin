package dev.waadarsh.pocketfin;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public class WebThemeTest {

    @Test
    public void onlyJellyfinWebPagesAreThemed() {
        Assert.assertTrue(WebTheme.appliesTo("http://127.0.0.1:8096/web/"));
        Assert.assertTrue(WebTheme.appliesTo("http://127.0.0.1:8096/web/index.html#/home"));
        Assert.assertFalse(WebTheme.appliesTo("http://127.0.0.1:7878/web/"));
        Assert.assertFalse(WebTheme.appliesTo("http://127.0.0.1:8096/System/Info"));
        Assert.assertFalse(WebTheme.appliesTo("about:blank"));
        Assert.assertFalse(WebTheme.appliesTo(null));
    }

    @Test
    public void theStyleSheetCannotBreakOutOfTheScript() {
        Assert.assertEquals("\"a\\\"b\\\\c\\nd\"", WebTheme.literal("a\"b\\c\nd"));
        Assert.assertEquals("\"\\u000d\\u2028\"", WebTheme.literal("\r "));
    }

    @Test
    public void switchingOffOnlyRemovesTheStyle() {
        Assert.assertTrue(WebTheme.script(false, "body{}").contains("s.remove()"));
        Assert.assertFalse(WebTheme.script(false, "body{}").contains("body{}"));
        Assert.assertTrue(WebTheme.script(true, "body{}").contains("s.textContent=\"body{}\""));
    }

    @Test
    public void oledLeavesNoNavyAndGoesAfterTheServersStyle() throws IOException {
        String css = WebTheme.oled(new String(Files.readAllBytes(Paths.get("src/main/assets/pocketfin-web.css")),
                StandardCharsets.UTF_8));
        for (String navy : new String[]{"#101526", "#181d2f", "#1c2134", "#272c3f", "#32374a", "16, 21, 38", "28 33 52"}) {
            Assert.assertFalse(navy, css.contains(navy));
        }
        Assert.assertTrue(css.contains("--jf-palette-background-default: #000000"));
        Assert.assertTrue(WebTheme.script(true, "body{}", true).contains("document.documentElement.appendChild(s)"));
        Assert.assertTrue(WebTheme.script(true, "body{}").contains("(document.head||document.documentElement)"));
    }

    @Test
    public void theStyleSheetLoadsNothingFromOutside() throws IOException {
        String css = new String(Files.readAllBytes(Paths.get("src/main/assets/pocketfin-web.css")),
                StandardCharsets.UTF_8);
        Assert.assertFalse(css.contains("@import"));
        Assert.assertFalse(css.contains("url("));
        Assert.assertEquals(css.chars().filter(c -> c == '{').count(), css.chars().filter(c -> c == '}').count());
    }
}
