package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ServerItemsTest {

    @Test
    public void listsOneLibraryByNameAndEncodesTheSearch() {
        ServerApi.Request request = ServerItems.list("lib1", "Movie", " Tom & Jerry ", 50);
        assertEquals("GET", request.method);
        assertTrue(request.path, request.path.startsWith("/Items?recursive=true&includeItemTypes=Movie"));
        assertTrue(request.path.contains("&parentId=lib1"));
        assertTrue(request.path.contains("&searchTerm=Tom%20%26%20Jerry"));
        assertTrue(request.path.contains("&startIndex=50&limit=50"));
        assertTrue(request.path.contains("&sortBy=SortName"));
        ServerApi.Request all = ServerItems.list(null, ServerItems.typesIn(null), "", 0);
        assertFalse(all.path.contains("parentId"));
        assertFalse(all.path.contains("searchTerm"));
        assertTrue(ServerItems.list("s", "Episode", "", 0).path.contains("sortBy=ParentIndexNumber%2CIndexNumber"));
    }

    @Test
    public void readsAPage() throws Exception {
        ServerItems.Page page = ServerItems.page(new JSONObject("{\"TotalRecordCount\":7,\"Items\":[{\"Id\":\"a\","
                + "\"Type\":\"Movie\",\"Name\":\"Heat\",\"ProductionYear\":1995,\"Path\":\"/m/Heat.mkv\","
                + "\"Overview\":null}]}"));
        assertEquals(7, page.total);
        assertEquals("Heat (1995)", page.items.get(0).title);
        assertEquals("", page.items.get(0).overview);
        assertEquals("Clip (2020)", ServerItems.page(new JSONObject("{\"Items\":[{\"Id\":\"b\",\"Type\":\"Movie\","
                + "\"Name\":\"Clip (2020)\",\"ProductionYear\":2020}]}")).items.get(0).title);
        assertEquals("Music album", ServerItems.typeName("MusicAlbum"));
    }

    @Test
    public void guessesTheNameFromTheFileNotTheWrongMatch() {
        assertArrayEquals(new String[] {"Heat", "1995"},
                ServerItems.guess("/s/Films/Heat (1995)/Heat (1995).mkv", "Movie", "Wrong", 2001));
        assertArrayEquals(new String[] {"The Big Sleep", "1946"},
                ServerItems.guess("/s/The.Big.Sleep.1946.1080p.BluRay.mp4", "Movie", "x", 0));
        assertArrayEquals(new String[] {"Blade Runner 2049", "2017"},
                ServerItems.guess("/s/Blade Runner 2049 [2017].mkv", "Movie", "x", 0));
        assertArrayEquals(new String[] {"Severance", ""}, ServerItems.guess("/s/Shows/Severance", "Series", "x", 0));
        assertArrayEquals(new String[] {"Mine", "2000"}, ServerItems.guess("", "Movie", "Mine", 2000));
    }

    @Test
    public void searchSendsTheNameYearAndOnlyTheIdsTyped() throws Exception {
        ServerApi.Request request = ServerItems.search("Movie", "i1", " Heat ", "1995", "Imdb", " tt0113277 ",
                "Tmdb", "");
        assertEquals("POST", request.method);
        assertEquals("/Items/RemoteSearch/Movie", request.path);
        JSONObject body = new JSONObject(request.body);
        assertEquals("i1", body.getString("ItemId"));
        JSONObject info = body.getJSONObject("SearchInfo");
        assertEquals("Heat", info.getString("Name"));
        assertEquals(1995, info.getInt("Year"));
        assertEquals("tt0113277", info.getJSONObject("ProviderIds").getString("Imdb"));
        assertFalse(info.getJSONObject("ProviderIds").has("Tmdb"));
        assertFalse(new JSONObject(ServerItems.search("Movie", "i1", "Heat", "soon").body)
                .getJSONObject("SearchInfo").has("Year"));
        assertNull(ServerItems.searchKind("Episode"));
    }

    @Test
    public void appliesTheMatchAsItCame() throws Exception {
        List<ServerItems.Match> matches = ServerItems.matches(new JSONArray("[{\"Name\":\"Heat\",\"ProductionYear\":1995,"
                + "\"SearchProviderName\":\"TheMovieDb\",\"ProviderIds\":{\"Tmdb\":\"949\",\"Imdb\":\"tt1\"},"
                + "\"Extra\":true}]"));
        assertEquals("Imdb tt1, Tmdb 949", matches.get(0).ids);
        ServerApi.Request request = ServerItems.apply("i1", matches.get(0).json, false);
        assertEquals("/Items/RemoteSearch/Apply/i1?replaceAllImages=false", request.path);
        assertTrue(new JSONObject(request.body).getBoolean("Extra"));
    }

    @Test
    public void refreshesInThreeStrengths() {
        assertEquals("/Items/i/Refresh?metadataRefreshMode=Default&imageRefreshMode=Default"
                        + "&replaceAllMetadata=false&replaceAllImages=false",
                ServerItems.refresh("i", ServerItems.Refresh.SCAN, true).path);
        assertEquals("/Items/i/Refresh?metadataRefreshMode=FullRefresh&imageRefreshMode=FullRefresh"
                        + "&replaceAllMetadata=true&replaceAllImages=true",
                ServerItems.refresh("i", ServerItems.Refresh.ALL, true).path);
        assertTrue(ServerItems.refresh("i", ServerItems.Refresh.ALL, false).path.endsWith("replaceAllImages=false"));
    }

    @Test
    public void deletesOnlyItemsOfFilesAndNeverALibrarysFolder() {
        List<String> folders = Arrays.asList("/s/Music", "/s/Films/");
        assertTrue(ServerItems.canDelete("Movie", "/s/Films/Heat.mkv", folders));
        assertTrue(ServerItems.canDelete("MusicAlbum", "/s/Music/Album", folders));
        assertFalse(ServerItems.canDelete("MusicAlbum", "/s/Music", folders));
        assertFalse(ServerItems.canDelete("Series", "/s", folders));
        assertFalse(ServerItems.canDelete("BoxSet", "/data/collections/x", folders));
        assertFalse(ServerItems.canDelete("MusicArtist", "/s/Music/A", folders));
        assertFalse(ServerItems.canDelete("Movie", "", folders));
        ServerApi.Request request = ServerItems.delete("i1");
        assertEquals("DELETE", request.method);
        assertEquals("/Items/i1", request.path);
    }

    @Test
    public void deleteWarningNamesTheItemAndSaysTheFileIsErased() {
        String warning = ServerItems.deleteWarning("Movie", "Heat (1995)", "/s/Films/Heat/Heat.mkv");
        assertTrue(warning.contains("Heat (1995)"));
        assertTrue(warning.contains("/s/Films/Heat/Heat.mkv"));
        assertTrue(warning.contains("erased"));
        assertTrue(warning.contains("whole folder"));
        assertTrue(ServerItems.deleteWarning("Series", "S", "/p").contains("every season and episode"));
    }
}
