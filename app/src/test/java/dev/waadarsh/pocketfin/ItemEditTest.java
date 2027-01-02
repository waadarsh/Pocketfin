package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import dev.waadarsh.pocketfin.ui.ItemForm;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

public class ItemEditTest {

    private static JSONObject item() throws Exception {
        return new JSONObject("{\"Id\":\"i\",\"Name\":\"Heat\",\"ForcedSortName\":\"heat\",\"OriginalTitle\":null,"
                + "\"Overview\":\"A heist.\",\"Taglines\":[\"One\"],\"ProductionYear\":1995,"
                + "\"PremiereDate\":\"1995-12-14T18:30:00.0000000Z\",\"OfficialRating\":\"R\",\"CommunityRating\":7.9,"
                + "\"Genres\":[\"Crime\",\"Drama\"],\"Tags\":[\"la\"],\"Studios\":[{\"Name\":\"Warner\",\"Id\":\"s\"}],"
                + "\"ProviderIds\":{\"Imdb\":\"tt0113277\",\"Other\":\"5\"},\"LockedFields\":[\"Name\"],"
                + "\"LockData\":false,\"People\":[{\"Name\":\"Pacino\"}],\"ArtistItems\":[],\"AlbumArtists\":[],"
                + "\"CriticRating\":83,\"CustomRating\":\"x\",\"PreferredMetadataLanguage\":\"en\","
                + "\"IndexNumber\":2,\"DateCreated\":\"2020-01-01T00:00:00Z\",\"RunTimeTicks\":5}");
    }

    private static List<ServerItems.ExternalId> offered() throws Exception {
        return ServerItems.externalIds(new JSONArray("[{\"Key\":\"Imdb\",\"Name\":\"IMDb\"},"
                + "{\"Key\":\"Tmdb\",\"Name\":\"TheMovieDb\"}]"));
    }

    private static ItemForm form(JSONObject item) throws Exception {
        return ItemEdit.form(item, offered());
    }

    @Test
    public void readsTheForm() throws Exception {
        ItemForm form = form(item());
        assertEquals("Heat", form.getName());
        assertEquals("", form.getOriginalTitle());
        assertEquals("heat", form.getSortTitle());
        assertEquals("One", form.getTagline());
        assertEquals("1995", form.getYear());
        assertEquals("1995-12-14", form.getPremiered());
        assertEquals("7.9", form.getCommunityRating());
        assertEquals("Crime\nDrama", form.getGenres());
        assertEquals("Warner", form.getStudios());
        assertEquals(3, form.getIds().size());
        assertEquals("", form.getIds().get(1).getValue());
        assertEquals("Other", form.getIds().get(2).getKey());
        assertEquals(Arrays.asList("Name"), form.getLockedFields());
        assertFalse(form.getLockItem());
    }

    @Test
    public void anUnchangedSaveKeepsEveryField() throws Exception {
        JSONObject item = item();
        JSONObject saved = ItemEdit.changed(item, form(item), form(item));
        JSONObject expected = item();
        // Left out so that the server does not touch them
        expected.remove("People");
        expected.remove("ArtistItems");
        expected.remove("AlbumArtists");
        assertEquals(expected.length(), saved.length());
        for (java.util.Iterator<String> keys = expected.keys(); keys.hasNext(); ) {
            String key = keys.next();
            assertEquals(key, String.valueOf(expected.get(key)), String.valueOf(saved.opt(key)));
        }
        // The item given is not changed
        assertTrue(item.has("People"));
    }

    @Test
    public void writesOnlyWhatWasChanged() throws Exception {
        JSONObject edited = item()
                .put("Name", "Heat 2").put("Taglines", new JSONArray()).put("ProductionYear", 1996)
                .put("PremiereDate", "1996-01-02T00:00:00Z").put("Genres", new JSONArray().put("Crime"))
                .put("Studios", new JSONArray().put(new JSONObject().put("Name", "A, Inc.")))
                .put("ProviderIds", new JSONObject().put("Tmdb", "949").put("Other", "5"))
                .put("LockData", true).put("LockedFields", new JSONArray());
        // Changed on the server since the form was read: it is not undone
        JSONObject fresh = item().put("Overview", "New overview");
        JSONObject saved = ItemEdit.changed(fresh, form(item()), form(edited));
        assertEquals("Heat 2", saved.getString("Name"));
        assertEquals("New overview", saved.getString("Overview"));
        assertEquals(0, saved.getJSONArray("Taglines").length());
        assertEquals(1996, saved.getInt("ProductionYear"));
        assertEquals("1996-01-02T00:00:00.000Z", saved.getString("PremiereDate"));
        assertEquals("[\"Crime\"]", saved.getJSONArray("Genres").toString());
        assertEquals("A, Inc.", saved.getJSONArray("Studios").getJSONObject(0).getString("Name"));
        JSONObject ids = saved.getJSONObject("ProviderIds");
        assertFalse(ids.has("Imdb"));
        assertEquals("949", ids.getString("Tmdb"));
        assertEquals("5", ids.getString("Other"));
        assertTrue(saved.getBoolean("LockData"));
        assertEquals(0, saved.getJSONArray("LockedFields").length());
        assertEquals(83, saved.getInt("CriticRating"));
        assertEquals("en", saved.getString("PreferredMetadataLanguage"));
    }

    @Test
    public void emptyFieldsAreCleared() throws Exception {
        JSONObject edited = item().put("ProductionYear", "").put("PremiereDate", "").put("CommunityRating", "");
        JSONObject saved = ItemEdit.changed(item(), form(item()), form(edited));
        assertFalse(saved.has("ProductionYear"));
        assertFalse(saved.has("PremiereDate"));
        assertFalse(saved.has("CommunityRating"));
    }

    @Test
    public void parsesDatesAndLists() {
        assertEquals("2001-02-03T00:00:00.000Z", ItemEdit.date(" 2001-02-03 "));
        assertNull(ItemEdit.date("  "));
        assertThrows(DateTimeParseException.class, () -> ItemEdit.date("2001-02-30"));
        assertThrows(DateTimeParseException.class, () -> ItemEdit.date("3/2/2001"));
        assertEquals(Arrays.asList("Sci-Fi", "Drama"), ItemEdit.names(" Sci-Fi \n\nDrama\nsci-fi\n"));
        assertEquals(new ArrayList<>(), ItemEdit.names(""));
    }

    @Test
    public void refusesWhatTheServerCannotTake() throws Exception {
        assertEquals("", ItemEdit.check(form(item())));
        for (JSONObject bad : Arrays.asList(item().put("Name", " "), item().put("ProductionYear", "soon"),
                item().put("PremiereDate", "1995"), item().put("CommunityRating", "11"),
                item().put("CommunityRating", "NaN"))) {
            assertNotEquals(bad.toString(), "", ItemEdit.check(form(bad)));
        }
    }

    @Test
    public void readsAndSavesAtTheItem() throws Exception {
        assertEquals("/Items/i?userId=u", ItemEdit.read("i", "u").path);
        ServerApi.Request save = ItemEdit.save("i", item());
        assertEquals("POST", save.method);
        assertEquals("/Items/i", save.path);
    }

    @Test
    public void asksForImages() throws Exception {
        assertEquals("/Items/i/Images", ItemImages.list("i").path);
        List<ItemImages.Image> images = ItemImages.images(new JSONArray("[{\"ImageType\":\"Primary\","
                + "\"ImageTag\":\"t\",\"Width\":10,\"Height\":20},{\"ImageType\":\"Backdrop\",\"ImageIndex\":1,"
                + "\"ImageTag\":\"b\"}]"));
        assertNull(images.get(0).index);
        assertTrue(ItemImages.preview("i", images.get(0)).startsWith("/Items/i/Images/Primary?tag=t&"));
        assertTrue(ItemImages.preview("i", images.get(1)).startsWith("/Items/i/Images/Backdrop/1?tag=b&"));
        assertEquals("/Items/i/Images/Primary", ItemImages.delete("i", "Primary", null).path);
        assertEquals("/Items/i/Images/Backdrop/1", ItemImages.delete("i", "Backdrop", 1).path);
        assertEquals("DELETE", ItemImages.delete("i", "Logo", null).method);
        assertEquals("/Items/i/RemoteImages?type=Logo&limit=30", ItemImages.online("i", "Logo").path);
        ServerApi.Request download = ItemImages.download("i", "Primary", "https://a.b/c d.jpg?x=1&y=2");
        assertEquals("POST", download.method);
        assertEquals("/Items/i/RemoteImages/Download?type=Primary&imageUrl="
                + "https%3A%2F%2Fa.b%2Fc%20d.jpg%3Fx%3D1%26y%3D2", download.path);
        List<ItemImages.Online> online = ItemImages.online(new JSONObject("{\"Images\":[{\"Url\":\"u\","
                + "\"ProviderName\":\"TMDb\"},{\"ThumbnailUrl\":\"x\"}]}"));
        assertEquals(1, online.size());
        assertEquals("u", online.get(0).preview);
    }

    @Test
    public void uploadsBase64UnderThePicturesType() throws Exception {
        byte[] picture = {1, 2, 3, 4};
        ItemImages.Upload upload = ItemImages.upload("i", "Backdrop", "image/PNG", picture);
        assertEquals("/Items/i/Images/Backdrop", upload.path);
        assertEquals("image/png", upload.contentType);
        assertArrayEquals(picture, Base64.getDecoder().decode(upload.body));
        assertThrows(IOException.class, () -> ItemImages.upload("i", "Primary", "image/heic", picture));
        assertThrows(IOException.class, () -> ItemImages.upload("i", "Primary", null, picture));
        assertThrows(IOException.class,
                () -> ItemImages.upload("i", "Primary", "image/png", new byte[ItemImages.MAX_UPLOAD + 1]));
        assertNull(ItemImages.read(new ByteArrayInputStream(picture), 3));
        assertArrayEquals(picture, ItemImages.read(new ByteArrayInputStream(picture), 4));
    }
}
