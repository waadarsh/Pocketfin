package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ServerSettingsTest {

    /** Answers the setup calls, refusing the first user's password with {@code userAnswer} if set. */
    private static ServerApi.Sender server(List<String> calls, List<String> bodies, int userAnswer) {
        return request -> {
            calls.add(request.method + " " + request.path);
            bodies.add(request.body);
            if (userAnswer != 0 && request.method.equals("POST") && request.path.equals("/Startup/User")) {
                throw new ServerApi.Refused(request.method, request.path, userAnswer, "");
            }
            return request.path.equals("/Startup/Configuration") && request.method.equals("GET")
                    ? "{\"ServerName\":\"old\",\"UICulture\":\"en-US\",\"MetadataCountryCode\":\"US\","
                    + "\"PreferredMetadataLanguage\":\"en\"}" : "";
        };
    }

    @Test
    public void setupNeedsNoWebPageAndKeepsWhatWasNotChosen() throws Exception {
        List<String> calls = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        ServerApi.finishSetup(server(calls, bodies, 0), "ann", "secret", "Den", "de", "");
        assertEquals(Arrays.asList("GET /Startup/Configuration", "POST /Startup/Configuration",
                "GET /Startup/User", "POST /Startup/User", "POST /Startup/Complete"), calls);
        JSONObject sent = new JSONObject(bodies.get(1));
        assertEquals("Den", sent.getString("ServerName"));
        assertEquals("de", sent.getString("PreferredMetadataLanguage"));
        assertEquals("US", sent.getString("MetadataCountryCode"));
        assertEquals("en-US", sent.getString("UICulture"));
    }

    @Test
    public void setupThatStoppedHalfWayCanBeFinished() throws Exception {
        List<String> calls = new ArrayList<>();
        ServerApi.finishSetup(server(calls, new ArrayList<>(), 403), "ann", "secret", "", "", "");
        assertEquals("POST /Startup/Complete", calls.get(calls.size() - 1));
    }

    @Test(expected = IOException.class)
    public void setupStopsWhenTheAccountIsRefused() throws Exception {
        ServerApi.finishSetup(server(new ArrayList<>(), new ArrayList<>(), 400), "ann", "", "", "", "");
    }

    @Test
    public void aSavedSettingKeepsTheRestOfTheConfiguration() throws Exception {
        JSONObject current = new JSONObject().put("ServerName", "a").put("CachePath", "/c");
        ServerApi.Request request = ServerSettings.saveConfiguration(current, "ServerName", "b");
        assertEquals("/System/Configuration", request.path);
        assertEquals("b", new JSONObject(request.body).getString("ServerName"));
        assertEquals("/c", new JSONObject(request.body).getString("CachePath"));
        assertEquals("a", current.getString("ServerName"));
    }

    @Test
    public void eachLanguageIsOfferedOnce() throws Exception {
        List<ServerSettings.Choice> found = ServerSettings.languages(new JSONArray("["
                + "{\"DisplayName\":\"English\",\"TwoLetterISOLanguageName\":\"en\"},"
                + "{\"DisplayName\":\"English (old)\",\"TwoLetterISOLanguageName\":\"en\"},"
                + "{\"DisplayName\":\"Nameless\",\"TwoLetterISOLanguageName\":null}]"));
        assertEquals(1, found.size());
        assertEquals("English", ServerSettings.nameOf(found, "EN"));
        assertEquals("xx", ServerSettings.nameOf(found, "xx"));
    }

    @Test
    public void aKeyBeingRevokedIsNotNamedInAnError() {
        ServerApi.Request request = ServerSettings.revokeKey("abc123");
        assertEquals("DELETE", request.method);
        assertEquals("/Auth/Keys/abc123", request.path);
        assertFalse(ServerApi.shownPath(request.path).contains("abc123"));
        assertEquals("/Auth/Keys", ServerApi.shownPath(ServerSettings.createKey("Sonarr").path));
        assertNull(request.body);
    }

    @Test
    public void readsPluginsAndNamesTheirCalls() throws Exception {
        ServerSettings.Plugin plugin = ServerSettings.plugins(new JSONArray(
                "[{\"Id\":\"p\",\"Version\":\"1.0\",\"Name\":\"A\",\"Status\":\"Disabled\",\"CanUninstall\":true}]"))
                .get(0);
        assertTrue(plugin.disabled());
        assertEquals("/Plugins/p/1.0/Enable", ServerSettings.enablePlugin("p", "1.0", true).path);
        assertEquals("DELETE", ServerSettings.uninstallPlugin("p", "1.0").method);
    }

    @Test
    public void permissionsChangeOnlyWhatWasSwitched() throws Exception {
        JSONObject policy = new JSONObject().put("IsAdministrator", false).put("AuthenticationProviderId", "x");
        ServerApi.Request request = ServerSettings.setPermissions("u", policy,
                Collections.singletonMap("IsAdministrator", true));
        assertEquals("/Users/u/Policy", request.path);
        assertTrue(new JSONObject(request.body).getBoolean("IsAdministrator"));
        assertEquals("x", new JSONObject(request.body).getString("AuthenticationProviderId"));
        assertFalse(policy.getBoolean("IsAdministrator"));
    }
}
