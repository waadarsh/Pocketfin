package dev.waadarsh.pocketfin;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/**
 * Where an item of the library opens. Everything that leads to one comes through here, so a build
 * without Jellyfin's web client has one place to change.
 */
public final class JellyfinLinks {

    private JellyfinLinks() {}

    static String itemPage(String itemId, String serverId) {
        String page = "http://" + ServerApi.HOST + ":" + ServerApi.PORT + "/web/#/details?id=" + Uri.encode(itemId);
        return serverId.isEmpty() ? page : page + "&serverId=" + Uri.encode(serverId);
    }

    public static void openItem(Context context, String itemId, String serverId) {
        context.startActivity(new Intent(context, JellyfinWebActivity.class)
                .putExtra(JellyfinWebActivity.EXTRA_URL, itemPage(itemId, serverId)));
    }
}
