package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class BenchmarkSummaryTest {

    @Test
    public void aPassedRunIsShownAsFigures() {
        TranscodingDiagnostics.TranscodeTestResult result = new TranscodingDiagnostics.TranscodeTestResult();
        result.success = true;
        result.speed = "6.63x";
        result.fps = "69";
        result.durationMs = 858;
        BenchmarkSummary shown = BenchmarkSummary.of(result);
        assertEquals("Passed · HEVC 1080p → H.264 720p", shown.detail);
        assertArrayEquals(new String[] {"Speed ×", "6.63", "Frame rate", "69", "Seconds", "0.86"},
                shown.figures);
        assertEquals("", shown.note);
    }

    @Test
    public void aFailedRunShowsWhatWasSaidAndNoFigures() {
        TranscodingDiagnostics.TranscodeTestResult result = new TranscodingDiagnostics.TranscodeTestResult();
        result.error = "FFmpeg failed with exit code 1.";
        BenchmarkSummary shown = BenchmarkSummary.of(result);
        assertEquals("Failed · HEVC 1080p → H.264 720p", shown.detail);
        assertEquals(0, shown.figures.length);
        assertEquals("FFmpeg failed with exit code 1.", shown.note);
    }

    @Test
    public void theSubtitleCheckListsWhatItFound() {
        TranscodingDiagnostics.TranscodeTestResult result = new TranscodingDiagnostics.TranscodeTestResult();
        result.details = "Subtitle Engines: libass (Active), FreeType 2.x, Fontconfig. Fallback Font: None. "
                + "Direct Subtitle Extraction: ENABLED.";
        BenchmarkSummary shown = BenchmarkSummary.of(result);
        assertEquals("No fallback font found", shown.detail);
        assertEquals(3, shown.note.split("\n").length);
    }

    @Test
    public void theAuditBecomesHeadingsAndRows() {
        List<BenchmarkSummary.Entry> entries = BenchmarkSummary.audit("=== AUDIT ===\n\n"
                + "--- HARDWARE DECODERS (1) ---\n\n* Codec: c2.x.avc\n  Format: H.264\n  Bitrate: up to 100 Mbps\n"
                + "\n--- AUDIO ---\nDecoders (1):\n* c2.x.aac [AAC]\n");
        assertTrue(entries.get(0).heading);
        assertEquals("c2.x.avc", entries.get(1).title);
        assertEquals("Format: H.264\nBitrate: up to 100 Mbps", entries.get(1).detail);
        assertEquals("Decoders (1)", entries.get(3).title);
        assertEquals("AAC", entries.get(4).detail);
    }
}
