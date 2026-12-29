package com.fishbowl.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class AdminStage { LOADING, OFF, SETUP, SIGN_IN, READY }

enum class AdminPage(val title: String) { DASHBOARD("Dashboard"), LIBRARIES("Libraries"), USERS("Users") }

data class PlayingRow(
    val title: String,
    val who: String,
    val progress: Float,
    val method: String,
    val reasons: String,
)

data class JobRow(val id: String, val name: String, val running: Boolean, val progress: Float, val lastResult: String)

data class LogRow(val text: String, val time: String, val bad: Boolean)

data class DiskRow(val title: String, val detail: String, val fraction: Float?)

data class CountRow(val label: String, val count: Int)

data class SeenRow(val name: String, val time: String)

data class FolderRow(val path: String, val missing: Boolean, val onDrive: Boolean)

data class LibraryRow(val name: String, val type: String, val folders: List<FolderRow>)

/** Plays on each of the last days, today last, and the titles played most. */
data class PlaysChart(val days: List<String>, val counts: List<Int>, val top: List<CountRow>)

data class FormatsChart(val resolutions: List<CountRow>, val codecs: List<CountRow>)

data class DeviceRow(val id: String, val name: String, val detail: String, val own: Boolean)

data class UserRow(val id: String, val name: String, val detail: String, val canDelete: Boolean)

/** What the server screens show. The activity owns the logic and writes the results here. */
class AdminUi {
    var stage by mutableStateOf(AdminStage.LOADING)
    var page by mutableStateOf(AdminPage.DASHBOARD)

    var playing by mutableStateOf(emptyList<PlayingRow>())
    var jobs by mutableStateOf(emptyList<JobRow>())
    var log by mutableStateOf(emptyList<LogRow>())
    var disks by mutableStateOf(emptyList<DiskRow>())
    var counts by mutableStateOf(emptyList<CountRow>())
    var recent by mutableStateOf(emptyList<String>())
    var seen by mutableStateOf(emptyList<SeenRow>())

    var libraries by mutableStateOf(emptyList<LibraryRow>())
    var users by mutableStateOf(emptyList<UserRow>())
    /** Whether the server takes Quick Connect codes; null until it has said. */
    var quickConnect by mutableStateOf<Boolean?>(null)
    var devices by mutableStateOf(emptyList<DeviceRow>())
    var plays by mutableStateOf<PlaysChart?>(null)
    var formats by mutableStateOf<FormatsChart?>(null)
}

interface AdminActions {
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
    fun quickConnect(id: String)
    fun signOutDevice(id: String)
}
