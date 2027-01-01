package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.List;

public class DeviceChecksTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:30Z");

    private static final String ITEM = "\"NowPlayingItem\":{\"Name\":\"Secret title\",\"Container\":\"mkv\",\"MediaStreams\":["
            + "{\"Type\":\"Video\",\"Index\":0,\"Codec\":\"hevc\",\"Width\":3840,\"Height\":1600,\"VideoRangeType\":\"HDR10\"},"
            + "{\"Type\":\"Audio\",\"Index\":1,\"Codec\":\"aac\"},"
            + "{\"Type\":\"Audio\",\"Index\":2,\"Codec\":\"truehd\"}]}";

    private static JSONArray session(String id, String state, String extra) throws Exception {
        return new JSONArray("[{\"DeviceId\":\"" + id + "\",\"DeviceName\":\"TV\",\"Client\":\"Android TV\","
                + "\"ApplicationVersion\":\"1.0\",\"UserName\":\"someone\",\"PlayState\":" + state + "," + ITEM
                + extra + "}]");
    }

    private static DeviceChecks.Report only(JSONObject store) throws Exception {
        List<DeviceChecks.Report> reports = DeviceChecks.reports(store);
        assertEquals(1, reports.size());
        return reports.get(0);
    }

    @Test
    public void directPlayShowsWhatTheDeviceTook() throws Exception {
        JSONObject store = new JSONObject();
        DeviceChecks.observe(store, session("a", "{\"PlayMethod\":\"DirectPlay\",\"AudioStreamIndex\":2}", ""), NOW);
        DeviceChecks.Report report = only(store);
        assertEquals("Android TV 1.0", report.app);
        assertEquals("2027-01-01T10:00:00Z", report.lastSeen);
        assertEquals("Has played\nVideo: HEVC\nSound: TRUEHD\nLargest picture: 4K\nPicture range: HDR10\n"
                + "Files: MKV\n\nNo conversion seen", report.detail);
        // Neither what was watched nor who watched is kept
        assertFalse(store.toString().contains("Secret title"));
        assertFalse(store.toString().contains("someone"));
    }

    @Test
    public void transcodeSaysWhatChangedAndWhyOnce() throws Exception {
        JSONObject store = new JSONObject();
        JSONArray sessions = session("a", "{\"PlayMethod\":\"Transcode\",\"AudioStreamIndex\":2}",
                ",\"TranscodingInfo\":{\"IsVideoDirect\":false,\"IsAudioDirect\":false,\"VideoCodec\":\"h264\","
                        + "\"AudioCodec\":\"aac\",\"TranscodeReasons\":[\"VideoCodecNotSupported\",\"VideoLevelNotSupported\"]}");
        DeviceChecks.observe(store, sessions, NOW);
        DeviceChecks.observe(store, sessions, NOW);
        DeviceChecks.Report report = only(store);
        assertEquals(1, report.conversions);
        assertEquals("Has played\nVideo: H264\nSound: AAC\n\nConverted for it\n"
                + "Video HEVC 4K HDR10 to H264, Audio TRUEHD to AAC\n"
                + "Because the app cannot play this video format; video level not supported", report.detail);
    }

    @Test
    public void aRepackagedFileKeepsItsPictureAndSound() throws Exception {
        JSONObject store = new JSONObject();
        DeviceChecks.observe(store, session("a", "{\"PlayMethod\":\"DirectStream\"}",
                ",\"TranscodingInfo\":{\"IsVideoDirect\":true,\"IsAudioDirect\":true,"
                        + "\"TranscodeReasons\":[\"ContainerNotSupported\"]}"), NOW);
        String detail = only(store).detail;
        assertTrue(detail.contains("Video: HEVC\nSound: AAC"));
        assertTrue(detail.contains("Repackaged, picture and sound unchanged\nBecause the app cannot open"));
        assertFalse(detail.contains("Files:"));
    }

    @Test
    public void nothingIsNotedBeforeTheServerSaysHow() throws Exception {
        JSONObject store = new JSONObject();
        DeviceChecks.observe(store, session("a", "{\"PlayMethod\":\"Transcode\"}", ""), NOW);
        assertTrue(only(store).detail.equals("No conversion seen"));
    }

    @Test
    public void anIdleAppCanSayWhatItPlaysAndOwnSignInsAreLeftOut() throws Exception {
        String profile = "\"Capabilities\":{\"DeviceProfile\":{\"DirectPlayProfiles\":["
                + "{\"Type\":\"Video\",\"Container\":\"mp4,mkv\",\"VideoCodec\":\"h264,hevc\",\"AudioCodec\":\"aac\"},"
                + "{\"Type\":\"Video\",\"Container\":\"-avi\",\"VideoCodec\":\"h264\"},"
                + "{\"Type\":\"Audio\",\"Container\":\"flac\"}]}}";
        JSONObject store = new JSONObject();
        DeviceChecks.observe(store, new JSONArray("[{\"DeviceId\":\"tv\",\"DeviceName\":\"TV\"," + profile + "},"
                + "{\"DeviceId\":\"pocketfin-admin\"," + profile + "},{\"DeviceId\":\"idle\"}]"), NOW);
        DeviceChecks.Report report = only(store);
        assertEquals("", report.lastSeen);
        assertEquals("The app says it plays\nVideo: H264, HEVC\nSound: AAC\nFiles: MP4, MKV\n\nNo conversion seen",
                report.detail);
    }

    @Test
    public void onlyTheDevicesSeenLastAreKept() throws Exception {
        JSONObject store = new JSONObject();
        for (int i = 0; i < 35; i++) {
            DeviceChecks.observe(store, session("d" + i, "{\"PlayMethod\":\"DirectPlay\"}", ""),
                    NOW.plusSeconds(i * 60L));
        }
        List<DeviceChecks.Report> reports = DeviceChecks.reports(store);
        assertEquals(30, reports.size());
        assertEquals("d34", reports.get(0).id);
        assertEquals("d5", reports.get(29).id);
    }
}
