package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.junit.Test;

import java.util.List;

public class LibraryPostersTest {

    private static List<LibraryPosters.Item> items(String json) throws Exception {
        return LibraryPosters.items(new JSONArray(json.replace('\'', '"')));
    }

    @Test
    public void asksForMoviesAndEpisodesOnly() {
        assertEquals("/Items/Latest?userId=u1&includeItemTypes=Movie%2CEpisode&limit=16",
                LibraryPosters.latest("u1"));
    }

    @Test
    public void aMovieShowsItsYearAndOwnPoster() throws Exception {
        LibraryPosters.Item item = items("[{'Id':'m1','ServerId':'s','Type':'Movie','Name':'Film',"
                + "'ProductionYear':2024,'ImageTags':{'Primary':'t1'}}]").get(0);
        assertEquals("Film", item.title);
        assertEquals("2024", item.subtitle);
        assertEquals("s", item.serverId);
        assertEquals("/Items/m1/Images/Primary?tag=t1&fillWidth=300&fillHeight=450&quality=85",
                LibraryPosters.image(item));
    }

    @Test
    public void anEpisodeShowsItsSeriesPoster() throws Exception {
        LibraryPosters.Item item = items("[{'Id':'e1','Type':'Episode','Name':'Pilot','SeriesName':'Show',"
                + "'SeriesId':'s1','SeriesPrimaryImageTag':'st','ParentIndexNumber':1,'IndexNumber':2,"
                + "'ImageTags':{'Primary':'still'}}]").get(0);
        assertEquals("e1", item.id);
        assertEquals("Show", item.title);
        assertEquals("S1 E2 · Pilot", item.subtitle);
        assertEquals("s1", item.imageId);
        assertEquals("st", item.imageTag);
    }

    @Test
    public void severalNewEpisodesArriveAsTheSeries() throws Exception {
        LibraryPosters.Item item = items("[{'Id':'s1','Type':'Series','Name':'Show','ChildCount':3}]").get(0);
        assertEquals("3 new episodes", item.subtitle);
        assertEquals("", item.imageTag);
    }

    @Test
    public void onlyAnAdministratorIsAskedFor() throws Exception {
        assertEquals("b", LibraryPosters.admin(new JSONArray(
                "[{\"Id\":\"a\",\"Policy\":{}},{\"Id\":\"b\",\"Policy\":{\"IsAdministrator\":true}}]")));
        assertNull(LibraryPosters.admin(new JSONArray()));
    }
}
