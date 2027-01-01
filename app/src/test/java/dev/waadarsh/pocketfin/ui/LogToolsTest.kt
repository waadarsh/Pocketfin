package dev.waadarsh.pocketfin.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LogToolsTest {
    private fun read(vararg text: String) = LogTools.group(text.map { LogLine(LogLevel.INFO, it) })

    private val log = read(
        "[10:00:00] [INF] [1] Main: Started, no failures",
        "[10:00:01] [ERR] [1] Main: Scan stopped",
        "System.IO.IOException: Disk full",
        "   at Jellyfin.Scan()",
        "[10:00:02] [WRN] [1] Main: Slow disk",
        "[10:00:03] [FTL] [1] Main: Giving up",
    )

    @Test
    fun levelsComeFromTagsAndStackTracesStayWithTheirEntry() {
        assertEquals(
            listOf(LogLevel.INFO, LogLevel.ERROR, LogLevel.ERROR, LogLevel.ERROR, LogLevel.WARNING, LogLevel.ERROR),
            log.map { it.level },
        )
        assertEquals(listOf(false, false, true, true, false, false), log.map { it.continuation })
    }

    @Test
    fun linesWithoutAnEntryKeepTheirLevel() {
        val line = LogLine(LogLevel.ERROR, "Server process failed")
        assertEquals(listOf(line), LogTools.group(listOf(line)))
    }

    @Test
    fun levelFilterKeepsWholeEntries() {
        assertEquals(4, LogTools.filter(log, LogFilter.ERROR, "").lines.size)
        assertEquals(5, LogTools.filter(log, LogFilter.WARNING, "").lines.size)
        assertEquals(1, LogTools.filter(log, LogFilter.INFO, "").lines.size)
        assertEquals(6, LogTools.filter(log, LogFilter.ALL, "").lines.size)
    }

    @Test
    fun searchKeepsTheEntryAndCountsEveryMatch() {
        val result = LogTools.filter(log, LogFilter.ALL, "DISK")
        assertEquals(4, result.lines.size)
        assertEquals(2, result.matches)
        assertEquals(0, LogTools.filter(log, LogFilter.INFO, "disk").matches)
    }

    @Test
    fun matchRanges() {
        assertEquals(listOf(0..1, 2..3), LogTools.matches("aAaa", "aa"))
        assertEquals(emptyList<IntRange>(), LogTools.matches("abc", ""))
    }
}
