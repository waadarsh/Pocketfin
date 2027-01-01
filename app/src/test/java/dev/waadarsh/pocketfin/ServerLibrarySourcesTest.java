package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ServerLibrarySourcesTest {

    private static final String AVAILABLE = "{\"TypeOptions\":[{\"Type\":\"Movie\","
            + "\"MetadataFetchers\":[{\"Name\":\"A\",\"DefaultEnabled\":true},{\"Name\":\"B\",\"DefaultEnabled\":false}],"
            + "\"ImageFetchers\":[{\"Name\":\"P\",\"DefaultEnabled\":true},{\"Name\":\"Q\",\"DefaultEnabled\":true}]}]}";
    private static final String SERVER =
            "{\"MetadataOptions\":[{\"ItemType\":\"Movie\",\"MetadataFetcherOrder\":[\"B\",\"A\"]}]}";

    private static String names(List<ServerLibrarySources.Source> sources) {
        StringBuilder all = new StringBuilder();
        for (ServerLibrarySources.Source source : sources) all.append(source.name).append(source.on ? "+" : "-");
        return all.toString();
    }

    @Test
    public void asksForTheLibrarysType() {
        assertEquals("/Libraries/AvailableOptions?libraryContentType=movies",
                ServerLibrarySources.available("movies").path);
        assertEquals("/Libraries/AvailableOptions", ServerLibrarySources.available("mixed").path);
        assertEquals("/Libraries/AvailableOptions", ServerLibrarySources.available("").path);
    }

    @Test
    public void listsFollowTheServerWhereTheLibrarySetsNothing() throws Exception {
        List<ServerLibrarySources.SourceList> lists = ServerLibrarySources.lists(new JSONObject("{}"),
                new JSONObject(AVAILABLE), new JSONObject(SERVER));
        assertEquals("B-A+", names(lists.get(0).sources));
        assertEquals("P+Q+", names(lists.get(1).sources));
    }

    @Test
    public void listsFollowTheLibrarysOwnChoices() throws Exception {
        JSONObject options = new JSONObject("{\"TypeOptions\":[{\"Type\":\"movie\",\"MetadataFetchers\":[\"B\"],"
                + "\"MetadataFetcherOrder\":[\"Gone\",\"B\"],\"ImageFetchers\":[],\"ImageFetcherOrder\":[\"Q\"]}]}");
        List<ServerLibrarySources.SourceList> lists =
                ServerLibrarySources.lists(options, new JSONObject(AVAILABLE), new JSONObject(SERVER));
        assertEquals("B+A-", names(lists.get(0).sources));
        assertEquals("Q-P-", names(lists.get(1).sources));
    }

    @Test
    public void savingKeepsEverythingNotChanged() throws Exception {
        String read = "{\"Enabled\":true,\"SeasonZeroDisplayName\":\"Extras\",\"PreferredMetadataLanguage\":\"de\","
                + "\"PathInfos\":[{\"Path\":\"/m\"}],\"LocalMetadataReaderOrder\":[\"Nfo\"],\"TypeOptions\":["
                + "{\"Type\":\"Movie\",\"MetadataFetchers\":[\"A\",\"Gone\"],\"MetadataFetcherOrder\":[\"Gone\",\"A\",\"B\"],"
                + "\"ImageFetchers\":[\"P\"],\"ImageFetcherOrder\":[\"P\",\"Q\"],\"ImageOptions\":[{\"Type\":\"Art\"}]},"
                + "{\"Type\":\"Other\",\"MetadataFetchers\":[\"Z\"]}]}";
        JSONObject options = new JSONObject(read);
        List<ServerLibrarySources.SourceList> before =
                ServerLibrarySources.lists(options, new JSONObject(AVAILABLE), new JSONObject(SERVER));
        // Nothing changed: what is sent is what was read
        assertEquals(options.toString(), ServerLibrarySources.changed(options, null, null, before, before).toString());

        List<ServerLibrarySources.SourceList> after = new ArrayList<>(before);
        after.set(0, new ServerLibrarySources.SourceList("Movie", ServerLibrarySources.Kind.DETAILS,
                ServerLibrarySources.moved(before.get(0).sources, 1, -1)));
        JSONObject sent = ServerLibrarySources.changed(options, null, "IN", before, after);
        assertEquals("de", sent.getString("PreferredMetadataLanguage"));
        assertEquals("IN", sent.getString("MetadataCountryCode"));
        assertEquals("Extras", sent.getString("SeasonZeroDisplayName"));
        assertEquals("/m", sent.getJSONArray("PathInfos").getJSONObject(0).getString("Path"));
        JSONObject movie = sent.getJSONArray("TypeOptions").getJSONObject(0);
        assertEquals("[\"B\",\"A\",\"Gone\"]", movie.getJSONArray("MetadataFetcherOrder").toString());
        assertEquals("[\"A\",\"Gone\"]", movie.getJSONArray("MetadataFetchers").toString());
        assertEquals("[\"P\"]", movie.getJSONArray("ImageFetchers").toString());
        assertEquals("Art", movie.getJSONArray("ImageOptions").getJSONObject(0).getString("Type"));
        assertEquals("Z", sent.getJSONArray("TypeOptions").getJSONObject(1).getJSONArray("MetadataFetchers").getString(0));
        assertEquals(new JSONObject(read).toString(), options.toString());
    }

    @Test
    public void aNewEntryCarriesBothLists() throws Exception {
        JSONObject options = new JSONObject("{}");
        List<ServerLibrarySources.SourceList> before =
                ServerLibrarySources.lists(options, new JSONObject(AVAILABLE), new JSONObject(SERVER));
        List<ServerLibrarySources.SourceList> after = new ArrayList<>(before);
        List<ServerLibrarySources.Source> off = new ArrayList<>(before.get(0).sources);
        off.set(1, new ServerLibrarySources.Source("A", false));
        after.set(0, new ServerLibrarySources.SourceList("Movie", ServerLibrarySources.Kind.DETAILS, off));
        JSONObject entry = ServerLibrarySources.changed(options, "", null, before, after)
                .getJSONArray("TypeOptions").getJSONObject(0);
        assertEquals("Movie", entry.getString("Type"));
        assertEquals(0, entry.getJSONArray("MetadataFetchers").length());
        assertEquals("[\"P\",\"Q\"]", entry.getJSONArray("ImageFetchers").toString());
        assertFalse(options.has("TypeOptions"));
    }

    @Test
    public void movingPastAnEndChangesNothing() {
        List<ServerLibrarySources.Source> one = new ArrayList<>();
        one.add(new ServerLibrarySources.Source("A", true));
        assertEquals("A+", names(ServerLibrarySources.moved(one, 0, -1)));
        assertEquals("A+", names(ServerLibrarySources.moved(one, 0, 1)));
    }
}
