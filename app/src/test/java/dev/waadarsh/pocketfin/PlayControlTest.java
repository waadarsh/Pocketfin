package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import dev.waadarsh.pocketfin.ui.PlayAction;

public class PlayControlTest {

    private static JSONObject session(String json) throws Exception {
        return new JSONObject(json);
    }

    @Test
    public void commandsGoToTheSessionWithNoBody() {
        ServerApi.Request stop = PlayControl.playstate("s1", PlayAction.STOP);
        assertEquals("POST", stop.method);
        assertEquals("/Sessions/s1/Playing/Stop", stop.path);
        assertNull(stop.body);
        assertEquals("/Sessions/s1/Playing/Pause", PlayControl.playstate("s1", PlayAction.PAUSE).path);
        assertEquals("/Sessions/s1/Playing/Unpause", PlayControl.playstate("s1", PlayAction.RESUME).path);
    }

    @Test
    public void aMessageCarriesItsTextAndNoTimeout() throws Exception {
        ServerApi.Request request = PlayControl.message("s1", "Dinner is \"ready\"");
        assertEquals("POST", request.method);
        assertEquals("/Sessions/s1/Message", request.path);
        JSONObject body = new JSONObject(request.body);
        assertEquals("Dinner is \"ready\"", body.getString("Text"));
        assertEquals("Message from server", body.getString("Header"));
        assertFalse(body.has("TimeoutMs"));
    }

    @Test
    public void messagesAreTrimmedNeverEmptyAndLimited() {
        assertEquals("hello", PlayControl.cleanMessage("  hello \n"));
        assertNull(PlayControl.cleanMessage("   "));
        String long300 = new String(new char[300]).replace('\0', 'a');
        assertEquals(PlayControl.MESSAGE_MAX, PlayControl.cleanMessage(long300).length());
        // An emoji across the limit is dropped whole
        String across = long300.substring(0, PlayControl.MESSAGE_MAX - 1) + "\uD83D\uDE00";
        assertEquals(PlayControl.MESSAGE_MAX - 1, PlayControl.shorten(across).length());
    }

    @Test
    public void onlyADeviceThatSaysSoCanBeControlled() throws Exception {
        assertTrue(PlayControl.controllable(session("{\"Id\":\"a\",\"SupportsRemoteControl\":true}")));
        assertTrue(PlayControl.controllable(session("{\"Id\":\"a\",\"SupportsMediaControl\":true}")));
        assertFalse(PlayControl.controllable(session("{\"Id\":\"a\",\"SupportsRemoteControl\":false}")));
        assertFalse(PlayControl.controllable(session("{\"SupportsRemoteControl\":true}")));
        assertFalse(PlayControl.takesMessages(session("{\"Id\":\"a\"}")));
        assertTrue(PlayControl.takesMessages(session("{\"Id\":\"a\",\"SupportedCommands\":[\"DisplayMessage\"]}")));
        assertFalse(PlayControl.takesMessages(session("{\"Id\":\"a\",\"SupportedCommands\":[\"GoHome\"]}")));
    }

    @Test
    public void playingSessionsCarryWhatCanBeAskedOfThem() throws Exception {
        ServerData.Playing now = ServerData.playing(new JSONArray("[{\"Id\":\"s1\",\"DeviceName\":\"TV\","
                + "\"SupportsRemoteControl\":true,\"NowPlayingItem\":{\"Name\":\"Film\"},"
                + "\"PlayState\":{\"IsPaused\":true}}]")).get(0);
        assertEquals("s1", now.sessionId);
        assertEquals("TV", now.deviceName);
        assertTrue(now.controllable);
        assertTrue(now.takesMessages);
        assertTrue(now.paused);
    }

    @Test
    public void aDeviceThatHasLeftIsSaidPlainly() {
        assertEquals("That device is no longer connected.",
                PlayControl.problem(new ServerApi.Refused("POST", "/Sessions/s1/Message", 404, "")));
    }
}
