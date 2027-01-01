package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ServerStatus { STOPPED, STARTING, RUNNING, STOPPING, FAILED }

data class Endpoint(val label: String, val value: String, val copyText: String?)

data class StartupStep(val label: String, val done: Boolean, val active: Boolean)

data class Startup(val title: String, val finished: Boolean, val steps: List<StartupStep>)

data class ErrorReport(
    val category: String,
    val what: String,
    val why: String,
    val fix: String,
    val raw: String,
    val storageFull: Boolean,
)

data class PasswordReset(val user: String, val pin: String, val expires: String)

/**
 * The places of the server console that Home leads to: a tab of the server screens, or, with
 * [extra], a page that has a screen of its own.
 */
enum class ConsolePlace(val label: String, val page: AdminPage, val extra: ExtrasPage? = null) {
    DASHBOARD("Dashboard", AdminPage.DASHBOARD),
    LIBRARIES("Libraries", AdminPage.LIBRARIES),
    USERS("Users", AdminPage.USERS),
    SERVER("Server", AdminPage.SERVER),
    PLUGINS("Plugins", AdminPage.SERVER, ExtrasPage.CATALOG),
    NETWORK("Network", AdminPage.SERVER, ExtrasPage.NETWORK),
    SCHEDULES("Schedules", AdminPage.SERVER, ExtrasPage.SCHEDULES),
    LOGS("Conversion logs", AdminPage.SERVER, ExtrasPage.LOGS),
}

/** What the Home screen shows. The activity owns the server logic and writes the results here. */
class HomeUi {
    var dark by mutableStateOf(true)
    var version by mutableStateOf("")
    var tab by mutableIntStateOf(0)
    /** Where the pill and the pages are between destinations. */
    val pill = PillMotion()
    var navVisible by mutableStateOf(true)

    var status by mutableStateOf(ServerStatus.STOPPED)
    var statusTitle by mutableStateOf("Server stopped")
    var uptime by mutableStateOf("")

    var endpoints by mutableStateOf(emptyList<Endpoint>())
    var account by mutableStateOf<Endpoint?>(null)

    var openVisible by mutableStateOf(false)
    var openReady by mutableStateOf(false)
    var webClientOn by mutableStateOf(true)
    var startLabel by mutableStateOf("Start server")
    var startEnabled by mutableStateOf(true)
    var stopEnabled by mutableStateOf(false)
    var restartEnabled by mutableStateOf(false)
    var resetCrashLabel by mutableStateOf<String?>(null)
    var reinstallVisible by mutableStateOf(false)
    var reinstallEnabled by mutableStateOf(true)

    var startup by mutableStateOf<Startup?>(null)
    var error by mutableStateOf<ErrorReport?>(null)
    var passwordReset by mutableStateOf<PasswordReset?>(null)
    var batteryPrompt by mutableStateOf(false)

    /** Whether Home shows the addresses for other devices instead of the dashboard. */
    var connectOpen by mutableStateOf(false)

    /** Empty until the first reading, and while Home is not on screen. */
    var vitals by mutableStateOf(emptyList<VitalCard>())

    /** Battery temperatures while the server has run, with the minutes before now for each. */
    var temperatures by mutableStateOf<Temperatures?>(null)
}

/** @param limit the heat guard's limit, or null while it is off */
data class Temperatures(val minutesAgo: List<Float>, val celsius: List<Float>, val limit: Float?)

interface HomeActions {
    fun selectTab(tab: Int)
    /** A finger holds the pill [at] this place along it; the pages go with it. */
    fun dragTabs(at: Float)
    /** The finger lifted [at], going [speed] places a second; the pages settle on [place]. */
    fun dropTabs(at: Float, speed: Float, place: Int)
    fun openJellyfin()
    fun openConsole(place: ConsolePlace)
    fun startServer()
    fun restartServer()
    fun stopServer()
    fun resetCrashLoop()
    fun reinstallRuntime()
    fun openMovieImporter()
    fun openMediaStorage()
    fun copy(label: String, text: String)
    fun dismissError()
    fun copyDiagnostics()
    fun clearCache()
    fun openStorageSettings()
    fun openPasswordResetPage()
    fun dismissPasswordReset()
    fun grantBattery()
}

/** One Vitals card. progress is 0 to 1 for the ring around the icon, or null when there is no ring to show. */
data class VitalCard @JvmOverloads constructor(
    val id: String,
    val label: String,
    val value: String,
    val sub: String,
    val progress: Float?,
    /** Recent readings from 0 to 1, oldest first. */
    val trend: List<Float> = emptyList(),
    /** Set while a video is being converted; the card then spans the screen and draws the speed. */
    val live: Conversion? = null,
    /** What a reading of 1 stands for on the chart's axis: 100 per cent, or the installed memory in GB. */
    val full: Float? = null,
    /** The server's recent traffic, drawn as a chart. */
    val traffic: Traffic? = null,
)

/** Bytes a second received and sent at each reading, oldest first. */
data class Traffic(val down: List<Float>, val up: List<Float>)

/**
 * A running conversion. speed is null until two readings have been taken, and 1 means just as fast
 * as the video plays. ahead means FFmpeg is resting because it is far enough in front of the player.
 */
data class Conversion(
    val speed: Float?,
    val history: List<Float>,
    val ahead: Boolean,
    val source: String,
    val output: String,
    val celsius: Float?,
)
