package dev.waadarsh.pocketfin.ui

/** The lines left after filtering, and how often the search text occurs in them. */
data class LogResult(val lines: List<LogLine> = emptyList(), val matches: Int = 0)

/** Reading, filtering and searching of server log lines. */
object LogTools {
    private val tag = Regex("\\[(VRB|DBG|DEBUG|INF|WRN|WARN|ERR|ERROR|FTL|FATAL)]", RegexOption.IGNORE_CASE)

    private fun tagged(text: String): LogLevel? =
        // Only the head of a line: a message may quote a tag further along
        when (tag.find(text.take(60))?.groupValues?.get(1)?.uppercase()) {
            null -> null
            "ERR", "ERROR", "FTL", "FATAL" -> LogLevel.ERROR
            "WRN", "WARN" -> LogLevel.WARNING
            "INF" -> LogLevel.INFO
            else -> LogLevel.DEBUG
        }

    /**
     * Takes the level from Jellyfin's tag, and gives untagged lines that follow a tagged one
     * (stack traces) that entry's level. Other lines keep the level they came with.
     */
    @JvmStatic
    fun group(lines: List<LogLine>): MutableList<LogLine> {
        var entry: LogLevel? = null
        return lines.mapTo(ArrayList(lines.size)) { line ->
            val level = tagged(line.text)
            val current = entry
            when {
                level != null -> LogLine(level, line.text).also { entry = level }
                current != null && !line.text.startsWith("[") -> LogLine(current, line.text, true)
                else -> line.also { entry = null }
            }
        }
    }

    /** Where [query] occurs in [text], ignoring case. */
    fun matches(text: String, query: String): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val found = ArrayList<IntRange>()
        var at = text.indexOf(query, ignoreCase = true)
        while (at >= 0) {
            found.add(at until at + query.length)
            at = text.indexOf(query, at + query.length, ignoreCase = true)
        }
        return found
    }

    /** Keeps whole entries: of the chosen level, with [query] in any of their lines. */
    fun filter(lines: List<LogLine>, filter: LogFilter, query: String): LogResult {
        val kept = ArrayList<LogLine>()
        var total = 0
        var start = 0
        while (start < lines.size) {
            var end = start + 1
            while (end < lines.size && lines[end].continuation) end++
            val level = lines[start].level
            val wanted = when (filter) {
                LogFilter.ALL -> true
                LogFilter.ERROR -> level == LogLevel.ERROR
                LogFilter.WARNING -> level == LogLevel.ERROR || level == LogLevel.WARNING
                LogFilter.INFO -> level == LogLevel.INFO
            }
            if (wanted) {
                val entry = lines.subList(start, end)
                val found = entry.sumOf { matches(it.text, query).size }
                if (query.isEmpty() || found > 0) {
                    kept.addAll(entry)
                    total += found
                }
            }
            start = end
        }
        return LogResult(kept, total)
    }
}
