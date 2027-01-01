package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class RuntimeVersionsTest {
    @Test
    public void jellyfinComesFromItsOwnAssembliesNotTheProgramEntry() {
        String deps = "{\"jellyfin/1.0.0\": {}, \"Jellyfin.XmlTv/10.12.0-pre1\": {},"
                + " \"Jellyfin.Common/12.4.0\": {}}";
        assertEquals("12.4.0", RuntimeVersions.parseJellyfin(deps));
        assertNull(RuntimeVersions.parseJellyfin("{\"jellyfin/1.0.0\": {}}"));
        assertNull(RuntimeVersions.parseJellyfin(""));
        assertNull(RuntimeVersions.parseJellyfin(null));
    }

    @Test
    public void dotnetIsTheNewestVersionFolder() {
        assertEquals("10.0.12", RuntimeVersions.parseDotnet(new String[] {"10.0.9", "10.0.12", ".version"}));
        assertNull(RuntimeVersions.parseDotnet(new String[0]));
        assertNull(RuntimeVersions.parseDotnet(null));
    }

    @Test
    public void ffmpegIsReadFromItsFirstLine() {
        assertEquals("8.1.3", RuntimeVersions.parseFfmpeg(
                "ffmpeg version 8.1.3-Jellyfin Copyright (c) 2000-2026 the FFmpeg developers"));
        assertEquals("7.1", RuntimeVersions.parseFfmpeg("ffmpeg version n7.1"));
        assertNull(RuntimeVersions.parseFfmpeg("CANNOT LINK EXECUTABLE: library not found"));
        assertNull(RuntimeVersions.parseFfmpeg(null));
    }
}
