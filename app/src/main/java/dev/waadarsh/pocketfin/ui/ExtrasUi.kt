package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The pages reached from the Server page, each in [dev.waadarsh.pocketfin.ServerExtrasActivity]. */
enum class ExtrasPage(val title: String, val detail: String) {
    CATALOG("Plugins", "Installed plugins, the catalog and repositories"),
    NETWORK("Networking", "Remote access and published addresses"),
    SCHEDULES("Task schedules", "When the server's tasks run by themselves"),
    /** Reached from Activity, which shows the server's own log. */
    LOGS("Conversion logs", "What the server did to convert a video"),
}

data class CatalogRow(val id: String, val name: String, val detail: String, val category: String)

data class RepositoryRow(val name: String, val url: String, val enabled: Boolean)

data class AddressRow(val entry: String, val who: String, val address: String)

data class NetworkRow(val remoteAccess: Boolean, val addresses: List<AddressRow>, val filtered: Int)

data class ScheduleRow(val id: String, val name: String, val detail: String)

data class LogFileRow(val name: String, val detail: String)

/** The end of the log being read. */
data class LogText(val name: String, val lines: List<String>, val cut: Boolean)

/** What these pages show. Null until the server has answered. */
class ExtrasUi(val page: ExtrasPage) {
    var installed by mutableStateOf<List<PluginRow>?>(null)
    var catalog by mutableStateOf<List<CatalogRow>?>(null)
    var repositories by mutableStateOf<List<RepositoryRow>?>(null)
    var restartNeeded by mutableStateOf(false)
    var search by mutableStateOf("")
    var network by mutableStateOf<NetworkRow?>(null)
    var schedules by mutableStateOf<List<ScheduleRow>?>(null)
    var logs by mutableStateOf<List<LogFileRow>?>(null)
    var log by mutableStateOf<LogText?>(null)
    /** What the server is being waited for, or what stopped the page from being read. */
    var busy by mutableStateOf<String?>(null)
    var problem by mutableStateOf<String?>(null)
}

interface ExtrasActions {
    fun close()
    fun retry()
    fun showPackage(id: String)
    fun showStarterPack()
    fun setPluginEnabled(plugin: PluginRow, on: Boolean)
    fun uninstallPlugin(plugin: PluginRow)
    fun addRepository()
    fun removeRepository(repository: RepositoryRow)
    fun setRemoteAccess(on: Boolean)
    fun addAddress()
    fun removeAddress(address: AddressRow)
    fun showSchedule(id: String)
    fun openLog(name: String)
    fun closeLog()
}
