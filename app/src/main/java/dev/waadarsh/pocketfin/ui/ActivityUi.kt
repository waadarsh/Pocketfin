package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class LogFilter(val label: String) { ALL("All"), ERROR("Errors"), WARNING("Warnings"), INFO("Info") }

enum class LogLevel { ERROR, WARNING, INFO, DEBUG }

/** [continuation] marks a line, such as a stack frame, that belongs to the entry above it. */
data class LogLine @JvmOverloads constructor(
    val level: LogLevel,
    val text: String,
    val continuation: Boolean = false,
)

/** What the Activity screen shows. The activity reads the log and writes it here. */
class ActivityUi {
    var filter by mutableStateOf(LogFilter.ALL)
    var autoScroll by mutableStateOf(true)
    var lines by mutableStateOf(emptyList<LogLine>())

    /** The lines on screen after pause, level filter and search. Copy takes these. */
    var shown by mutableStateOf(emptyList<LogLine>())
    var query by mutableStateOf("")
    var wrap by mutableStateOf(true)

    /** Shown in place of the log when there are no lines. */
    var emptyText by mutableStateOf("")
    var status by mutableStateOf("")

    /** Errors and warnings among the latest lines, whatever the filter shows. */
    var errors by mutableIntStateOf(0)
    var warnings by mutableIntStateOf(0)

    /** Raised to ask the log to jump to its newest line. */
    var jump by mutableIntStateOf(0)
}

interface ActivityActions {
    fun setLogFilter(filter: LogFilter)
    fun toggleAutoScroll()
    fun copyLogs()
    fun clearLogs()
}
