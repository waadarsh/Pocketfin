package dev.waadarsh.pocketfin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Reads the recently added movies and episodes shown as posters. */
final class LibraryPosters {

    static final int LIMIT = 16;
    /** The size asked of the server, about what a poster covers on a phone's screen. */
    private static final int WIDTH = 300;
    private static final int HEIGHT = 450;

    static final class Item {
        String id;
        String serverId;
        String title;
        String subtitle;
        /** Whose picture to show; empty when there is none. */
        String imageId = "";
        String imageTag = "";
    }

    private LibraryPosters() {}

    static String latest(String userId) {
        return ServerApi.query("/Items/Latest", "userId", userId, "includeItemTypes", "Movie,Episode",
                "limit", String.valueOf(LIMIT));
    }

    static String image(Item item) {
        return ServerApi.query("/Items/" + item.imageId + "/Images/Primary", "tag", item.imageTag,
                "fillWidth", String.valueOf(WIDTH), "fillHeight", String.valueOf(HEIGHT), "quality", "85");
    }

    /** The first administrator in an answer to {@code GET /Users}, or null. */
    static String admin(JSONArray users) throws JSONException {
        for (ServerData.User user : ServerData.users(users)) {
            if (user.admin) return user.id;
        }
        return null;
    }

    /** Several new episodes of one series arrive as the series itself. */
    static List<Item> items(JSONArray latest) throws JSONException {
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < latest.length(); i++) {
            JSONObject json = latest.getJSONObject(i);
            Item item = new Item();
            item.id = json.getString("Id");
            item.serverId = json.optString("ServerId");
            String type = json.optString("Type");
            String name = json.optString("Name");
            String series = json.optString("SeriesName");
            if (type.equals("Episode") && !series.isEmpty()) {
                item.title = series;
                item.subtitle = json.has("ParentIndexNumber") && json.has("IndexNumber")
                        ? "S" + json.optInt("ParentIndexNumber") + " E" + json.optInt("IndexNumber") + " · " + name
                        : name;
                // The episode's own picture is a wide still, so the series poster comes first
                picture(item, json.optString("SeriesId"), json.optString("SeriesPrimaryImageTag"));
            } else {
                item.title = name;
                int count = json.optInt("ChildCount");
                int year = json.optInt("ProductionYear");
                if (type.equals("Series") && count > 0) {
                    item.subtitle = count == 1 ? "1 new episode" : count + " new episodes";
                } else {
                    item.subtitle = year > 0 ? String.valueOf(year) : "";
                }
            }
            JSONObject tags = json.optJSONObject("ImageTags");
            if (item.imageTag.isEmpty() && tags != null) picture(item, item.id, tags.optString("Primary"));
            items.add(item);
        }
        return items;
    }

    private static void picture(Item item, String id, String tag) {
        if (id.isEmpty() || tag.isEmpty()) return;
        item.imageId = id;
        item.imageTag = tag;
    }
}
