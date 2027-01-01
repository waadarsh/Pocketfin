package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class ServerExtrasTest {

    private static final String NETWORK = "{\"InternalHttpPort\":8096,\"EnableRemoteAccess\":true,\"BaseUrl\":\"\","
            + "\"LocalNetworkAddresses\":[\"127.0.0.1\"],\"RemoteIPFilter\":[\"\",\"10.0.0.1\"],"
            + "\"PublishedServerUriBySubnet\":[\"external=https://a.example\",\"192.168.1.0/24=http://b\"]}";

    @Test
    public void catalogTakesTheNewestVersionAndKnowsThirdParties() throws Exception {
        List<ServerPackages.Package> found = ServerPackages.catalog(new JSONArray("["
                + "{\"name\":\"Zed Skipper\",\"guid\":\"AB-CD\",\"versions\":["
                + "{\"version\":\"9.1.0.0\",\"repositoryUrl\":\"https://other.example/m.json\"},"
                + "{\"version\":\"10.0.0.0\",\"repositoryUrl\":\"https://other.example/m.json\"}]},"
                + "{\"name\":\"Art\",\"guid\":\"1\",\"overview\":null,\"versions\":["
                + "{\"version\":\"1.0.0.0\",\"repositoryUrl\":\"https://repo.jellyfin.org/files/m.json\"}]},"
                + "{\"name\":\"Nothing to install\",\"guid\":\"2\",\"versions\":[]}]"));
        assertEquals(2, found.size());
        assertEquals("Art", found.get(0).name);
        assertFalse(found.get(0).thirdParty());
        assertEquals("", found.get(0).overview);
        assertEquals("10.0.0.0", found.get(1).version);
        assertEquals("abcd", found.get(1).id);
        assertTrue(found.get(1).thirdParty());
        ServerApi.Request install = ServerPackages.install(found.get(1));
        assertEquals("POST", install.method);
        assertEquals("/Packages/Installed/Zed%20Skipper?assemblyGuid=abcd&version=10.0.0.0"
                + "&repositoryUrl=https%3A%2F%2Fother.example%2Fm.json", install.path);
    }

    @Test
    public void repositoriesGoBackWholeWithOneAddedOrRemoved() throws Exception {
        JSONArray current = new JSONArray("[{\"Name\":\"A\",\"Url\":\"https://a\",\"Enabled\":false,\"Extra\":1}]");
        ServerApi.Request add = ServerPackages.addRepository(current, "B", "https://b");
        assertEquals("/Repositories", add.path);
        JSONArray sent = new JSONArray(add.body);
        assertEquals(2, sent.length());
        assertEquals(1, sent.getJSONObject(0).getInt("Extra"));
        assertFalse(sent.getJSONObject(0).getBoolean("Enabled"));
        assertNull(ServerPackages.addRepository(current, "Again", "https://A"));
        assertEquals("[]", ServerPackages.removeRepository(current, "https://a").body);
        assertTrue(ServerPackages.isAddress("https://example.com/manifest.json"));
        assertFalse(ServerPackages.isAddress("example.com/manifest.json"));
        assertFalse(ServerPackages.isAddress("https://"));
    }

    @Test
    public void networkChangesTouchOneSettingAndKeepTheRest() throws Exception {
        assertTrue(ServerNetwork.remoteAccess(NETWORK));
        assertEquals(1, ServerNetwork.filtered(NETWORK));
        assertEquals("Devices from outside", ServerNetwork.published(NETWORK).get(0).label());
        assertEquals("Devices on 192.168.1.0/24", ServerNetwork.published(NETWORK).get(1).label());

        ServerApi.Request off = ServerNetwork.setRemoteAccess(NETWORK, false);
        assertEquals("/System/Configuration/network", off.path);
        JSONObject sent = new JSONObject(off.body);
        assertFalse(sent.getBoolean("EnableRemoteAccess"));
        assertEquals(8096, sent.getInt("InternalHttpPort"));
        assertEquals("127.0.0.1", sent.getJSONArray("LocalNetworkAddresses").getString(0));
        assertEquals(2, sent.getJSONArray("PublishedServerUriBySubnet").length());

        JSONArray added = new JSONObject(ServerNetwork.publish(NETWORK, "external", "https://c.example").body)
                .getJSONArray("PublishedServerUriBySubnet");
        assertEquals(2, added.length());
        assertEquals("192.168.1.0/24=http://b", added.getString(0));
        assertEquals("external=https://c.example", added.getString(1));
        assertEquals(1, new JSONObject(ServerNetwork.unpublish(NETWORK, "external=https://a.example").body)
                .getJSONArray("PublishedServerUriBySubnet").length());
    }

    @Test
    public void networkRefusesWhatWouldBreakIt() {
        // A partial answer sent back would put every other setting to its default
        assertThrows(JSONException.class, () -> ServerNetwork.setRemoteAccess("{}", false));
        assertThrows(JSONException.class, () -> ServerNetwork.publish(NETWORK, "all", "https://x/?a=b"));
        assertNotNull(ServerNetwork.problem("media.example.com"));
        assertNotNull(ServerNetwork.problem("ftp://example.com"));
        assertNull(ServerNetwork.problem("http://192.168.1.5:8096"));
    }

    @Test
    public void logsComeNewestFirstAndOnlyTheirEndIsRead() throws Exception {
        List<ServerLogFiles.LogFile> files = ServerLogFiles.files(new JSONArray("["
                + "{\"Name\":\"old.log\",\"DateModified\":\"2026-01-01T00:00:00Z\",\"Size\":1},"
                + "{\"Name\":\"new.log\",\"DateModified\":\"2026-02-01T00:00:00Z\",\"Size\":2}]"));
        assertEquals("new.log", files.get(0).name);
        assertEquals("/System/Logs/Log?name=a%20b%26c.log", ServerLogFiles.read("a b&c.log").path);

        ServerLogFiles.Tail whole = tail("one\r\ntwo\n", 100);
        assertFalse(whole.cut);
        assertArrayEquals(new String[] {"one", "two"}, whole.lines.toArray());
        ServerLogFiles.Tail end = tail("first line\nsecond\nthird\n", 16);
        assertTrue(end.cut);
        assertEquals("third", end.lines.get(end.lines.size() - 1));
        assertFalse(end.lines.contains("first line"));
        // Longer than the reading buffer, so the ring wraps more than once
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) big.append("line ").append(i).append('\n');
        ServerLogFiles.Tail last = tail(big.toString(), 10_000);
        assertEquals("line 4999", last.lines.get(last.lines.size() - 1));
        assertTrue(last.lines.get(0).startsWith("line "));
        assertEquals(2500, String.join("", tail(new String(new char[2500]).replace('\0', 'x'), 5000).lines).length());
    }

    private static ServerLogFiles.Tail tail(String text, int max) throws Exception {
        return ServerLogFiles.tail(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), max);
    }

    @Test
    public void schedulesAreReadAndDescribed() throws Exception {
        List<ServerSchedules.Task> tasks = ServerSchedules.tasks(new JSONArray("["
                + "{\"Id\":\"2\",\"Name\":\"Scan\",\"Triggers\":[{\"Type\":\"IntervalTrigger\",\"IntervalTicks\":432000000000}]},"
                + "{\"Id\":\"1\",\"Name\":\"Clean\"},{\"Id\":\"3\",\"Name\":\"Secret\",\"IsHidden\":true}]"));
        assertEquals(2, tasks.size());
        assertEquals("Clean", tasks.get(0).name);
        assertEquals("Every 12 hours", ServerSchedules.describe(tasks.get(1).triggers.getJSONObject(0)));
        assertEquals("Every Monday at 03:05, for at most hour", ServerSchedules.describe(ServerSchedules.trigger(
                ServerSchedules.WEEKLY, ServerSchedules.timeTicks("3:05"), "Monday", 36_000_000_000L)));
        assertNull(ServerSchedules.timeTicks("24:00"));
        assertNull(ServerSchedules.timeTicks("3"));
        assertNull(ServerSchedules.hoursTicks("0.1"));
        assertNull(ServerSchedules.hoursTicks("NaN"));
        assertEquals(Long.valueOf(18_000_000_000L), ServerSchedules.hoursTicks("0,5"));
        assertEquals("0.5", ServerSchedules.hours(18_000_000_000L));
    }

    @Test
    public void changingOneTriggerKeepsTheOthersAndRefusesAStaleList() throws Exception {
        ServerSchedules.Task task = ServerSchedules.task(new JSONObject("{\"Id\":\"t\",\"Triggers\":["
                + "{\"Type\":\"StartupTrigger\",\"MaxRuntimeTicks\":5},"
                + "{\"Type\":\"DailyTrigger\",\"TimeOfDayTicks\":0}]}"));
        JSONObject shown = new JSONObject("{\"Type\":\"DailyTrigger\",\"TimeOfDayTicks\":0}");
        JSONObject next = ServerSchedules.trigger(ServerSchedules.INTERVAL, 100, null, null);
        ServerApi.Request replace = ServerSchedules.change(task, 1, shown, next);
        assertEquals("POST", replace.method);
        assertEquals("/ScheduledTasks/t/Triggers", replace.path);
        JSONArray sent = new JSONArray(replace.body);
        assertEquals(5, sent.getJSONObject(0).getLong("MaxRuntimeTicks"));
        assertEquals(100, sent.getJSONObject(1).getLong("IntervalTicks"));
        assertFalse(sent.getJSONObject(1).has("TimeOfDayTicks"));
        assertEquals(1, new JSONArray(ServerSchedules.change(task, 1, shown, null).body).length());
        assertEquals(3, new JSONArray(ServerSchedules.change(task, -1, null, next).body).length());
        assertNull(ServerSchedules.change(task, 0, shown, null));
        assertNull(ServerSchedules.change(task, 2, shown, null));
    }
}
