package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class AdminStage { LOADING, OFF, SETUP, SIGN_IN, READY }

enum class AdminPage(val title: String) { DASHBOARD("Dashboard"), LIBRARIES("Libraries"), USERS("Users"), SERVER("Server") }

data class PlayingRow(
    val title: String,
    val who: String,
    val progress: Float,
    val method: String,
    val reasons: String,
    val sessionId: String,
    val device: String,
    val paused: Boolean,
    val controllable: Boolean,
    val takesMessages: Boolean,
)

data class JobRow(val id: String, val name: String, val running: Boolean, val progress: Float, val lastResult: String,
    val libraryScan: Boolean = false)

data class LogRow(val text: String, val time: String, val bad: Boolean)

data class DiskRow(val title: String, val detail: String, val fraction: Float?)

data class CountRow(val label: String, val count: Int)

data class SeenRow(val name: String, val time: String)

data class FolderRow(val path: String, val missing: Boolean, val onDrive: Boolean)

data class LibraryRow(val name: String, val type: String, val folders: List<FolderRow>)

/** Plays on each of the last days, today last, and the titles played most. */
data class PlaysChart(
    val days: List<String>,
    val counts: List<Int>,
    val top: List<CountRow>,
    /** Plays in the last seven days, and in the seven before when the server's log goes back that far. */
    val week: Int,
    val weekBefore: Int?,
)

data class FormatsChart(val resolutions: List<CountRow>, val codecs: List<CountRow>)

data class DeviceRow(
    val id: String,
    val name: String,
    val app: String,
    val user: String,
    val minutesAgo: Long?,
    val seen: String,
    val own: Boolean,
)

data class UserRow(val id: String, val name: String, val detail: String, val canDelete: Boolean)

/** What the server screens show. The activity owns the logic and writes the results here. */
class AdminUi {
    var stage by mutableStateOf(AdminStage.LOADING)
    var page by mutableStateOf(AdminPage.DASHBOARD)
    /** The tab the screens were opened at; back returns to it and then leaves. */
    var start by mutableStateOf(AdminPage.DASHBOARD)

    // Null until the server has been asked, so that a placeholder shows and not "none"
    var playing by mutableStateOf<List<PlayingRow>?>(null)
    var jobs by mutableStateOf<List<JobRow>?>(null)
    var log by mutableStateOf<List<LogRow>?>(null)
    var disks by mutableStateOf<List<DiskRow>?>(null)
    var counts by mutableStateOf<List<CountRow>?>(null)
    var posters by mutableStateOf(emptyList<Poster>())
    /** Whether the owner has turned the web client off. */
    var webClientOff by mutableStateOf(false)
    var seen by mutableStateOf<List<SeenRow>?>(null)

    /** Whether the server answered the last time it was asked. */
    var answering by mutableStateOf(true)
    /** Whether the live feed is delivering. */
    var live by mutableStateOf(false)
    /** Whether part of the dashboard could not be read, so its placeholders stop. */
    var unread by mutableStateOf(false)

    var libraries by mutableStateOf(emptyList<LibraryRow>())
    var users by mutableStateOf(emptyList<UserRow>())
    /** Whether the server takes Quick Connect codes; null until it has said. */
    var quickConnect by mutableStateOf<Boolean?>(null)
    var devices by mutableStateOf<List<DeviceRow>?>(null)
    var plays by mutableStateOf<PlaysChart?>(null)
    var formats by mutableStateOf<FormatsChart?>(null)
    var server by mutableStateOf<ServerInfoRow?>(null)
    var apiKeys by mutableStateOf<List<ApiKeyRow>?>(null)
}

interface AdminActions : AdminServerActions, AdminItemActions, AdminUserActions {
    fun controlPlaying(row: PlayingRow, action: PlayAction)
    fun close()
    fun retry()
    fun setUpServer()
    fun signIn()
    fun openPage(page: AdminPage)
    fun runTask(id: String, run: Boolean)

    fun addLibrary()
    fun scanLibraries()
    fun addFolder(library: String)
    fun renameLibrary(library: String)
    fun libraryOptions(library: String)
    fun removeLibrary(library: String)
    fun removeFolder(library: String, path: String)
    fun moveFolder(library: String, path: String)

    fun addUser()
    fun userLibraries(id: String)
    fun userPassword(id: String)
    fun deleteUser(id: String)
    fun userPermissions(id: String)
    fun quickConnect(id: String)
    fun chooseDeviceToSignOut()
    fun showDeviceChecks()
}
