package com.fishbowl.app;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

public class PlayStatsTest {

    private static final ZoneId ZONE = ZoneOffset.ofHoursMinutes(5, 30);
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 30);

    private static String entry(String type, String date, String item) {
        return "{\"Type\":\"" + type + "\",\"Date\":\"" + date + "\",\"ItemId\":\"" + item + "\"}";
    }

    @Test
    public void startsAreCountedOnTheLocalDay() throws Exception {
        PlayStats.Plays plays = new PlayStats.Plays();
        PlayStats.add(plays, new JSONArray("["
                + entry("VideoPlayback", "2026-03-29T20:00:00.1234567Z", "a") + ","
                + entry("AudioPlayback", "2026-03-01T00:00:00Z", "b") + ","
                + entry("VideoPlaybackStopped", "2026-03-30T00:00:00Z", "a") + ","
                + entry("VideoPlayback", "2026-02-01T00:00:00Z", "a") + "]"), TODAY, ZONE);
        assertEquals(2, plays.total);
        assertEquals(1, plays.perDay[29]);
        assertEquals(1, plays.perDay[0]);
        assertEquals(Integer.valueOf(1), plays.byItem.get("a"));
    }

    @Test
    public void episodesCountUnderTheirSeries() throws Exception {
        PlayStats.Plays plays = new PlayStats.Plays();
        plays.byItem.put("e1", 2);
        plays.byItem.put("e2", 3);
        plays.byItem.put("m", 4);
        plays.byItem.put("gone", 9);
        assertEquals("[Show=5, Film=4]", PlayStats.top(PlayStats.byTitle(plays, new JSONArray(
                "[{\"Id\":\"e1\",\"Name\":\"One\",\"SeriesName\":\"Show\"},"
                        + "{\"Id\":\"e2\",\"Name\":\"Two\",\"SeriesName\":\"Show\"},"
                        + "{\"Id\":\"m\",\"Name\":\"Film\"}]")), 5).toString());
    }

    @Test
    public void videosAreSortedByResolutionAndCodec() throws Exception {
        PlayStats.Formats formats = new PlayStats.Formats();
        PlayStats.addVideos(formats, new JSONArray("["
                + "{\"MediaStreams\":[{\"Type\":\"Audio\",\"Codec\":\"aac\"},"
                + "{\"Type\":\"Video\",\"Codec\":\"h264\",\"Width\":1920,\"Height\":800}]},"
                + "{\"MediaStreams\":[{\"Type\":\"Video\",\"Codec\":\"hevc\",\"Width\":3840,\"Height\":2160}]},"
                + "{\"Name\":\"no streams\"}]"));
        assertEquals("{1080p=1, 4K=1}", formats.resolutions.toString());
        assertEquals("{H.264=1, HEVC=1}", formats.codecs.toString());
    }
}
