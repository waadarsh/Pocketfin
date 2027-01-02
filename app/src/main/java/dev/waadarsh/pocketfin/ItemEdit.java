package dev.waadarsh.pocketfin;

import dev.waadarsh.pocketfin.ui.IdField;
import dev.waadarsh.pocketfin.ui.ItemForm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Editing an item's details. The server takes the whole item back and clears many of the fields that
 * are missing from it, so a save starts from the item as just read and changes only what was typed.
 */
final class ItemEdit {

    private ItemEdit() {}

    /** The item with every field, as that user sees it. */
    static ServerApi.Request read(String itemId, String userId) {
        return new ServerApi.Request("GET", ServerApi.query("/Items/" + itemId, "userId", userId), null);
    }

    static ServerApi.Request save(String itemId, JSONObject item) {
        return new ServerApi.Request("POST", "/Items/" + itemId, item.toString());
    }

    private static String text(JSONObject object, String name) {
        return object.isNull(name) ? "" : object.optString(name);
    }

    /**
     * @param item    as {@code GET /Items/{id}} answers
     * @param offered the ids the item can have, typed in or not
     */
    static ItemForm form(JSONObject item, List<ServerItems.ExternalId> offered) throws JSONException {
        JSONArray taglines = item.optJSONArray("Taglines");
        String premiered = text(item, "PremiereDate");
        JSONArray studioList = item.optJSONArray("Studios");
        List<String> studios = new ArrayList<>();
        for (int i = 0; studioList != null && i < studioList.length(); i++) {
            studios.add(text(studioList.getJSONObject(i), "Name"));
        }
        Map<String, IdField> ids = new LinkedHashMap<>();
        JSONObject providers = item.optJSONObject("ProviderIds");
        for (ServerItems.ExternalId id : offered) {
            ids.put(id.key, new IdField(id.key, id.name, providers == null ? "" : text(providers, id.key)));
        }
        if (providers != null) {
            List<String> others = new ArrayList<>();
            for (Iterator<String> keys = providers.keys(); keys.hasNext(); ) others.add(keys.next());
            java.util.Collections.sort(others);
            for (String key : others) {
                if (!ids.containsKey(key)) ids.put(key, new IdField(key, key + " id", text(providers, key)));
            }
        }
        return new ItemForm(
                text(item, "Name"),
                text(item, "OriginalTitle"),
                text(item, "ForcedSortName"),
                text(item, "Overview"),
                taglines == null ? "" : taglines.optString(0),
                text(item, "ProductionYear"),
                premiered.length() > 10 ? premiered.substring(0, 10) : premiered,
                text(item, "OfficialRating"),
                text(item, "CommunityRating"),
                lines(strings(item.optJSONArray("Genres"))),
                lines(strings(item.optJSONArray("Tags"))),
                lines(studios),
                new ArrayList<>(ids.values()),
                strings(item.optJSONArray("LockedFields")),
                item.optBoolean("LockData"));
    }

    private static List<String> strings(JSONArray array) {
        List<String> found = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) found.add(array.optString(i));
        return found;
    }

    private static String lines(List<String> values) {
        return String.join("\n", values);
    }

    /** One name to a line: trimmed, without empty ones or repeats. */
    static List<String> names(String typed) {
        Map<String, String> found = new LinkedHashMap<>();
        for (String line : typed.split("\n")) {
            String name = line.trim();
            if (!name.isEmpty()) found.putIfAbsent(name.toLowerCase(java.util.Locale.ROOT), name);
        }
        return new ArrayList<>(found.values());
    }

    /** The date as the server takes it, null for none. */
    static String date(String typed) throws DateTimeParseException {
        String date = typed.trim();
        return date.isEmpty() ? null : LocalDate.parse(date) + "T00:00:00.000Z";
    }

    private static Integer year(String typed) throws NumberFormatException {
        if (typed.trim().isEmpty()) return null;
        int year = Integer.parseInt(typed.trim());
        if (year < 1 || year > 9999) throw new NumberFormatException();
        return year;
    }

    private static Double rating(String typed) throws NumberFormatException {
        if (typed.trim().isEmpty()) return null;
        double rating = Double.parseDouble(typed.trim().replace(',', '.'));
        if (!(rating >= 0 && rating <= 10)) throw new NumberFormatException();
        return rating;
    }

    /** What is wrong with what was typed, or an empty string. */
    static String check(ItemForm form) {
        if (form.getName().trim().isEmpty()) return "The title cannot be empty.";
        try {
            year(form.getYear());
        } catch (NumberFormatException e) {
            return "The year must be a number, such as 1999.";
        }
        try {
            date(form.getPremiered());
        } catch (DateTimeParseException e) {
            return "Write the premiere date as YYYY-MM-DD, such as 1999-03-31.";
        }
        try {
            rating(form.getCommunityRating());
        } catch (NumberFormatException e) {
            return "The community rating must be from 0 to 10.";
        }
        return "";
    }

    /**
     * {@code item} with what differs between {@code before} and {@code after} written into it. Call
     * {@link #check} first.
     */
    static JSONObject changed(JSONObject item, ItemForm before, ItemForm after) throws JSONException {
        JSONObject next = new JSONObject(item.toString());
        // The server leaves these alone when they are absent. Sent back, it would drop the artists
        // that are not in the library, which the item it gave does not list
        next.remove("People");
        next.remove("ArtistItems");
        next.remove("AlbumArtists");
        if (!after.getName().equals(before.getName())) next.put("Name", after.getName().trim());
        if (!after.getOriginalTitle().equals(before.getOriginalTitle())) {
            next.put("OriginalTitle", after.getOriginalTitle().trim());
        }
        if (!after.getSortTitle().equals(before.getSortTitle())) {
            next.put("ForcedSortName", after.getSortTitle().trim());
        }
        if (!after.getOverview().equals(before.getOverview())) next.put("Overview", after.getOverview());
        if (!after.getTagline().equals(before.getTagline())) {
            // An empty list clears it; a missing one leaves it
            JSONArray taglines = new JSONArray();
            if (!after.getTagline().trim().isEmpty()) taglines.put(after.getTagline().trim());
            next.put("Taglines", taglines);
        }
        // put() with null removes the name, which the server reads as none
        if (!after.getYear().equals(before.getYear())) next.put("ProductionYear", (Object) year(after.getYear()));
        if (!after.getPremiered().equals(before.getPremiered())) {
            next.put("PremiereDate", (Object) date(after.getPremiered()));
        }
        if (!after.getOfficialRating().equals(before.getOfficialRating())) {
            next.put("OfficialRating", after.getOfficialRating().trim());
        }
        if (!after.getCommunityRating().equals(before.getCommunityRating())) {
            next.put("CommunityRating", (Object) rating(after.getCommunityRating()));
        }
        if (!after.getGenres().equals(before.getGenres())) {
            next.put("Genres", new JSONArray(names(after.getGenres())));
        }
        if (!after.getTags().equals(before.getTags())) next.put("Tags", new JSONArray(names(after.getTags())));
        if (!after.getStudios().equals(before.getStudios())) {
            JSONArray studios = new JSONArray();
            for (String name : names(after.getStudios())) studios.put(new JSONObject().put("Name", name));
            next.put("Studios", studios);
        }
        if (!after.getIds().equals(before.getIds())) {
            // The server replaces all the ids with these
            JSONObject providers = next.optJSONObject("ProviderIds");
            if (providers == null) providers = new JSONObject();
            for (IdField id : after.getIds()) {
                String value = id.getValue().trim();
                if (value.isEmpty()) providers.remove(id.getKey());
                else providers.put(id.getKey(), value);
            }
            next.put("ProviderIds", providers);
        }
        if (!after.getLockedFields().equals(before.getLockedFields())) {
            next.put("LockedFields", new JSONArray(after.getLockedFields()));
        }
        if (after.getLockItem() != before.getLockItem()) next.put("LockData", after.getLockItem());
        return next;
    }
}
