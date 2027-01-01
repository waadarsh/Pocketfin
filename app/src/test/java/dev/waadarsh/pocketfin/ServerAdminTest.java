package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

public class ServerAdminTest {

    @Test
    public void foldersTravelInTheBodySoACommaStaysInTheName() throws Exception {
        ServerApi.Request add = ServerApi.addLibrary("Kids & family", "movies", "/storage/A1/Films, old");
        assertEquals("POST", add.method);
        assertEquals("/Library/VirtualFolders?name=Kids%20%26%20family&collectionType=movies&refreshLibrary=true", add.path);
        assertEquals("/storage/A1/Films, old", new JSONObject(add.body).getJSONObject("LibraryOptions")
                .getJSONArray("PathInfos").getJSONObject(0).getString("Path"));
        ServerApi.Request remove = ServerApi.removeFolder("Shows", "/storage/emulated/0/TV");
        assertEquals("DELETE", remove.method);
        assertEquals("/Library/VirtualFolders/Paths?name=Shows&path=%2Fstorage%2Femulated%2F0%2FTV&refreshLibrary=true",
                remove.path);
        assertNull(remove.body);
    }

    @Test
    public void quickConnectNamesTheCodeAndTheUser() {
        ServerApi.Request request = ServerApi.quickConnect("123456", "u1");
        assertEquals("POST", request.method);
        assertEquals("/QuickConnect/Authorize?code=123456&userId=u1", request.path);
        assertNull(request.body);
    }

    @Test
    public void devicesComeLastSeenFirstAndOwnOnesAreMarked() throws Exception {
        List<ServerData.Device> devices = ServerData.devices(new JSONObject("{\"Items\":["
                + "{\"Id\":\"tv\",\"Name\":\"TV\",\"AppName\":\"Jellyfin Web\",\"DateLastActivity\":\"2026-01-01T00:00:00Z\"},"
                + "{\"Id\":\"pocketfin-server\",\"Name\":\"Server phone\",\"AppName\":\"Pocketfin\","
                + "\"DateLastActivity\":\"2026-02-01T00:00:00Z\"}]}"));
        assertEquals("pocketfin-server", devices.get(0).id);
        assertTrue(devices.get(0).own);
        assertFalse(devices.get(1).own);
        assertTrue(devices.get(1).web);
        assertEquals("/Devices?id=a+b", ServerApi.signOutDevice("a b").path.replace("%20", "+"));
    }

    @Test
    public void accessKeepsTheRestOfThePolicy() throws Exception {
        JSONObject policy = new JSONObject().put("IsAdministrator", false)
                .put("AuthenticationProviderId", "x").put("EnableAllFolders", true);
        JSONObject sent = new JSONObject(ServerApi.setAccess("u1", policy, false, Arrays.asList("a", "b")).body);
        assertEquals("x", sent.getString("AuthenticationProviderId"));
        assertFalse(sent.getBoolean("EnableAllFolders"));
        assertEquals(2, sent.getJSONArray("EnabledFolders").length());
        assertTrue(policy.getBoolean("EnableAllFolders"));
    }

    @Test
    public void takesTheNewestPocketfinKeyOnly() throws Exception {
        String keys = "{\"Items\":["
                + "{\"AppName\":\"Pocketfin\",\"AccessToken\":\"old\",\"DateCreated\":\"2026-01-01\"},"
                + "{\"AppName\":\"Sonarr\",\"AccessToken\":\"other\",\"DateCreated\":\"2026-12-01\"},"
                + "{\"AppName\":\"Pocketfin\",\"AccessToken\":\"new\",\"DateCreated\":\"2026-06-01\"}]}";
        assertEquals("new", ServerApi.pocketfinKey(keys));
        assertNull(ServerApi.pocketfinKey("{\"Items\":[]}"));
        assertEquals("MediaBrowser Client=\"Pocketfin\", Device=\"Server phone\", DeviceId=\"pocketfin-admin\", "
                + "Version=\"1\", Token=\"k\"", ServerApi.authorization("k"));
        assertFalse(ServerApi.setupDone("{\"StartupWizardCompleted\":false}"));
    }

    @Test
    public void readsWhatIsPlayingAndWhyItIsTranscoded() throws Exception {
        JSONArray sessions = new JSONArray("[{\"UserName\":\"a\",\"DeviceName\":\"TV\",\"Client\":\"Web\"},"
                + "{\"UserName\":\"b\",\"DeviceName\":\"Phone\",\"Client\":\"Android\","
                + "\"NowPlayingItem\":{\"Name\":\"Pilot\",\"SeriesName\":\"Show\",\"ParentIndexNumber\":1,"
                + "\"IndexNumber\":2,\"RunTimeTicks\":200},"
                + "\"PlayState\":{\"PositionTicks\":50,\"PlayMethod\":\"Transcode\"},"
                + "\"TranscodingInfo\":{\"TranscodeReasons\":[\"ContainerNotSupported\",\"AudioCodecNotSupported\"]}}]");
        List<ServerData.Playing> playing = ServerData.playing(sessions);
        assertEquals(1, playing.size());
        assertEquals("Show S1 E2 · Pilot", playing.get(0).title);
        assertEquals(0.25f, playing.get(0).progress, 0.001f);
        assertEquals("Transcoding", playing.get(0).method);
        assertEquals("container not supported, audio codec not supported", playing.get(0).reasons);
    }

    @Test
    public void runningTasksComeFirstAndHiddenOnesAreLeftOut() throws Exception {
        List<ServerData.Job> jobs = ServerData.jobs(new JSONArray("["
                + "{\"Id\":\"1\",\"Name\":\"Clean\",\"State\":\"Idle\"},"
                + "{\"Id\":\"2\",\"Name\":\"Secret\",\"State\":\"Idle\",\"IsHidden\":true},"
                + "{\"Id\":\"3\",\"Name\":\"Scan\",\"State\":\"Running\",\"CurrentProgressPercentage\":40}]"));
        assertEquals(2, jobs.size());
        assertEquals("Scan", jobs.get(0).name);
        assertEquals(0.4f, jobs.get(0).progress, 0.001f);
    }

    @Test
    public void readsUsersAndTimes() throws Exception {
        ServerData.User user = ServerData.users(new JSONArray("[{\"Id\":\"u\",\"Name\":\"Ann\",\"HasPassword\":true,"
                + "\"Policy\":{\"IsAdministrator\":true,\"EnabledFolders\":[\"f\"]}}]")).get(0);
        assertTrue(user.admin);
        assertEquals(Arrays.asList("f"), user.libraryIds);
        Instant now = Instant.parse("2026-12-29T12:00:00Z");
        assertEquals("never", ServerData.ago(user.lastActivity, now));
        assertEquals("5 min ago", ServerData.ago("2026-12-29T11:55:00.1234567Z", now));
        assertEquals("yesterday", ServerData.ago("2026-12-28T11:00:00Z", now));
    }

    @Test
    public void anAdministratorWhoIsTurnedOffDoesNotCountAsAnother() throws Exception {
        List<ServerData.User> users = ServerData.users(new JSONArray("["
                + "{\"Id\":\"a\",\"Policy\":{\"IsAdministrator\":true}},"
                + "{\"Id\":\"b\",\"Policy\":{\"IsAdministrator\":true,\"IsDisabled\":true}},"
                + "{\"Id\":\"c\",\"Policy\":{}}]"));
        assertTrue(ServerData.lastAdmin(users, users.get(0)));
        assertFalse(ServerData.lastAdmin(users, users.get(1)));
        assertFalse(ServerData.lastAdmin(users, users.get(2)));
    }
}
