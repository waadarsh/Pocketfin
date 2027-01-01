package dev.waadarsh.pocketfin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;

/** How many streams the server is playing, for the home screen widget. */
public final class PlayingCount {

    private PlayingCount() {}

    /** Below zero when there is no key yet or the server does not answer. Not for the main thread. */
    public static int read(Context context) {
        String key = AdminKey.load(context);
        if (key == null) return -1;
        try {
            return ServerData.playing(new JSONArray(
                    new ServerApi(key).get("/Sessions?activeWithinSeconds=960"))).size();
        } catch (IOException | JSONException e) {
            return -1;
        }
    }
}
