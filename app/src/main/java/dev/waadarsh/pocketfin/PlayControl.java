package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import dev.waadarsh.pocketfin.ui.PlayAction;

/** What can be asked of a device that is playing, and how Jellyfin 12.4 is asked it. */
final class PlayControl {

    static final int MESSAGE_MAX = 200;
    private static final String MESSAGE_HEADER = "Message from server";

    private PlayControl() {}

    /** Whether the session says it takes pause and stop. The server itself does not check. */
    static boolean controllable(JSONObject session) {
        return !session.optString("Id").isEmpty()
                && (session.optBoolean("SupportsRemoteControl") || session.optBoolean("SupportsMediaControl"));
    }

    /** Whether a message can be shown there: one that takes commands, or says it displays messages. */
    static boolean takesMessages(JSONObject session) {
        if (controllable(session)) return true;
        JSONArray commands = session.optJSONArray("SupportedCommands");
        for (int i = 0; commands != null && i < commands.length(); i++) {
            if ("DisplayMessage".equals(commands.optString(i))) return !session.optString("Id").isEmpty();
        }
        return false;
    }

    static ServerApi.Request playstate(String sessionId, PlayAction action) {
        String command = action == PlayAction.STOP ? "Stop" : action == PlayAction.PAUSE ? "Pause" : "Unpause";
        return new ServerApi.Request("POST", "/Sessions/" + sessionId + "/Playing/" + command, null);
    }

    /** Without a timeout, so that the device keeps it up until it is dismissed. */
    static ServerApi.Request message(String sessionId, String text) throws JSONException {
        return new ServerApi.Request("POST", "/Sessions/" + sessionId + "/Message",
                new JSONObject().put("Header", MESSAGE_HEADER).put("Text", text).toString());
    }

    /** The message as it is sent: trimmed and no longer than allowed. Null when nothing is left. */
    static String cleanMessage(String typed) {
        String text = typed.trim();
        if (text.length() > MESSAGE_MAX) text = shorten(text).trim();
        return text.isEmpty() ? null : text;
    }

    /** The first {@link #MESSAGE_MAX} characters, without cutting a pair such as an emoji in two. */
    static String shorten(String text) {
        if (text.length() <= MESSAGE_MAX) return text;
        int end = Character.isHighSurrogate(text.charAt(MESSAGE_MAX - 1)) ? MESSAGE_MAX - 1 : MESSAGE_MAX;
        return text.substring(0, end);
    }

    /** Why the server did not pass it on, in words. */
    static String problem(ServerApi.Refused refused) {
        return refused.code == 404 ? "That device is no longer connected." : refused.getMessage();
    }
}
