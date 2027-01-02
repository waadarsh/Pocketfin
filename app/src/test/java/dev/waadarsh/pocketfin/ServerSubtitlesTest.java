package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class ServerSubtitlesTest {

    private static final String ITEM = "{\"Items\":[{\"Id\":\"i1\",\"MediaSources\":["
            + "{\"Id\":\"other\",\"MediaStreams\":[]},"
            + "{\"Id\":\"i1\",\"MediaStreams\":["
            + "{\"Type\":\"Video\",\"Index\":0},"
            + "{\"Type\":\"Subtitle\",\"Index\":2,\"Language\":\"eng\",\"Codec\":\"subrip\",\"IsDefault\":true,"
            + "\"IsForced\":true,\"IsExternal\":false,\"Title\":null},"
            + "{\"Type\":\"Subtitle\",\"Index\":3,\"Language\":\"ger\",\"Codec\":\"srt\",\"IsExternal\":true,"
            + "\"Path\":\"/m/Heat.ger.srt\"}]}]}]}";

    private static List<ServerSubtitles.Track> tracks() throws Exception {
        return ServerSubtitles.tracks(new JSONObject(ITEM), "i1");
    }

    @Test
    public void readsTheSubtitleTracksOfTheItemsOwnVersion() throws Exception {
        List<ServerSubtitles.Track> tracks = tracks();
        assertEquals(2, tracks.size());
        assertEquals("SUBRIP · Inside the video · Default · Forced", ServerSubtitles.detail(tracks.get(0)));
        assertEquals("SRT · Separate file\nHeat.ger.srt", ServerSubtitles.detail(tracks.get(1)));
    }

    @Test
    public void onlyFilesOfTheirOwnCanBeRemovedAndAreFoundAgainByPath() throws Exception {
        List<ServerSubtitles.Track> tracks = tracks();
        assertFalse(tracks.get(0).removable());
        assertTrue(tracks.get(1).removable());
        ServerSubtitles.Track shown = tracks.get(1);
        List<ServerSubtitles.Track> now = tracks();
        now.get(1).index = 2;
        assertEquals(2, ServerSubtitles.sameFile(now, shown).index);
        assertNull(ServerSubtitles.sameFile(now.subList(0, 1), shown));
        assertTrue(ServerSubtitles.added(new HashSet<>(Collections.singletonList("")), tracks));
        assertFalse(ServerSubtitles.added(new HashSet<>(Arrays.asList("", "/m/Heat.ger.srt")), tracks));
        assertEquals("/Videos/i1/Subtitles/3", ServerSubtitles.remove("i1", 3).path);
    }

    @Test
    public void searchesAndDownloadsByLanguageAndId() throws Exception {
        assertEquals("/Items/i1/RemoteSearch/Subtitles/eng", ServerSubtitles.search("i1", "eng").path);
        ServerApi.Request download = ServerSubtitles.download("i1", "ab_srt/1 2");
        assertEquals("POST", download.method);
        assertEquals("/Items/i1/RemoteSearch/Subtitles/ab_srt%2F1%202", download.path);
        ServerSubtitles.Found found = ServerSubtitles.found(new JSONArray("[{\"Id\":\"x\",\"Name\":\"Heat\","
                + "\"ProviderName\":\"Open Subtitles\",\"Format\":\"srt\",\"IsHashMatch\":true,"
                + "\"DownloadCount\":null}]")).get(0);
        assertEquals("Made for this file · Open Subtitles · SRT", ServerSubtitles.detail(found));
        assertTrue(ServerSubtitles.providers(new JSONObject("{\"SubtitleFetchers\":[]}")).isEmpty());
    }

    @Test
    public void defaultsToTheServersLanguageAsThreeLetters() throws Exception {
        ServerSubtitles.Languages languages = ServerSubtitles.languages(new JSONArray("[{\"DisplayName\":\"German\","
                + "\"TwoLetterISOLanguageName\":\"de\",\"ThreeLetterISOLanguageName\":\"ger\","
                + "\"ThreeLetterISOLanguageNames\":[\"ger\",\"deu\"]}]"));
        assertEquals("ger", languages.preferred("de"));
        assertEquals("ger", languages.preferred("de-AT"));
        assertEquals("eng", languages.preferred(""));
        assertEquals("German", languages.name("deu"));
        assertEquals("xyz", languages.name("xyz"));
    }
}
