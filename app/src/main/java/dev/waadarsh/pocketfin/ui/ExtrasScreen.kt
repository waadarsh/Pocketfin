@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Spacer
import android.content.Context
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import dev.waadarsh.pocketfin.R

object ExtrasViews {
    @JvmStatic
    fun extras(context: Context, ui: ExtrasUi, actions: ExtrasActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(systemIsDark()) { ExtrasScreen(ui, actions) } }
        }
}

@Composable
private fun ExtrasScreen(ui: ExtrasUi, actions: ExtrasActions, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxSize()) {
        val log = ui.log
        if (log != null) {
            BackHandler(onBack = actions::closeLog)
            LogView(log, actions)
        } else {
            ScrollPage(wide = false, panes = false, destinations = false) {
                PageTitle(ui.page.title) { actions.close() }
                Status(ui, actions)
                when (ui.page) {
                    ExtrasPage.CATALOG -> Catalog(ui, actions)
                    ExtrasPage.NETWORK -> ui.network?.let { Network(it, actions) }
                    ExtrasPage.SCHEDULES -> ui.schedules?.let { Schedules(it, actions) }
                    ExtrasPage.LOGS -> ui.logs?.let { Logs(it, actions) }
                }
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

/** What is being waited for, or what went wrong. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Status(ui: ExtrasUi, actions: ExtrasActions) {
    ui.problem?.let {
        SectionCard {
            Text(it, color = MaterialTheme.colorScheme.error)
            Button(onClick = actions::retry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
        }
    }
    val loaded = when (ui.page) {
        // The catalog itself is waited for where it will appear
        ExtrasPage.CATALOG -> ui.repositories != null
        ExtrasPage.NETWORK -> ui.network != null
        ExtrasPage.SCHEDULES -> ui.schedules != null
        ExtrasPage.LOGS -> ui.logs != null
    }
    val busy = ui.busy
    if (busy != null) {
        SectionCard {
            Text(busy)
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
    } else if (!loaded && ui.problem == null) {
        Loading()
    }
}

@Composable
private fun ColumnScope.Installed(plugins: List<PluginRow>, actions: ExtrasActions) {
    SectionTitle("Installed")
    Group {
        if (plugins.isEmpty()) SettingRow("No plugins are installed", null)
        plugins.forEach { plugin ->
            SettingRow(plugin.name, "${plugin.version} · ${plugin.status}", trailing = { PluginMenu(plugin, actions) })
        }
    }
}

@Composable
private fun PluginMenu(plugin: PluginRow, actions: ExtrasActions, modifier: Modifier = Modifier) {
    val items = mutableListOf<Pair<String, () -> Unit>>(
        (if (plugin.disabled) "Turn on" else "Turn off") to { actions.setPluginEnabled(plugin, plugin.disabled) },
    )
    if (plugin.canUninstall) items += "Uninstall" to { actions.uninstallPlugin(plugin) }
    MoreMenu("More for ${plugin.name}", items, modifier)
}

@Composable
private fun ColumnScope.Catalog(ui: ExtrasUi, actions: ExtrasActions) {
    if (ui.restartNeeded) {
        SectionCard { Text("The server needs a restart to finish a change. Restart it from Home.") }
    }
    Muted(
        "An installed plugin loads only after the server is restarted. A plugin runs code on the server " +
            "with everything the server can reach; third-party ones are not checked by Jellyfin.",
    )
    ui.installed?.let { Installed(it, actions) }
    FilledTonalButton(onClick = actions::showStarterPack, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
        Text("Starter pack…")
    }
    ui.repositories?.let { repositories ->
        SectionTitle("Repositories")
        Group {
            if (repositories.isEmpty()) SettingRow("No repositories", null)
            repositories.forEach { repository ->
                SettingRow(
                    repository.name,
                    repository.url + if (repository.enabled) "" else "\nTurned off",
                    trailing = {
                        IconButton(onClick = { actions.removeRepository(repository) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                "Remove ${repository.name}",
                                Modifier.size(Dimens.icon),
                            )
                        }
                    },
                )
            }
        }
        FilledTonalButton(onClick = actions::addRepository, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
            Text("Add repository")
        }
    }
    val catalog = ui.catalog
    if (catalog == null) {
        if (ui.busy == null && ui.repositories != null) {
            SectionTitle("Catalog")
            SectionCard {
                if (ui.problem == null) {
                    Text("The server is reading the repositories. This can take a couple of minutes.")
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    // Said again here: the message at the top is out of sight from this far down
                    Text("The server could not read the catalog.", color = MaterialTheme.colorScheme.error)
                    Button(onClick = actions::retry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
                }
            }
        }
        return
    }
    SectionTitle("Catalog")
    SearchField("Search", ui.search, { ui.search = it })
    val wanted = ui.search.trim()
    val shown = catalog.filter { row ->
        wanted.isEmpty() || listOf(row.name, row.detail, row.category).any { it.contains(wanted, ignoreCase = true) }
    }
    if (shown.isEmpty()) {
        Muted(if (catalog.isEmpty()) "The repositories offer nothing. The server needs the internet to read them." else "Nothing matches.")
        // A repository that did not answer in time leaves an empty catalog, not an error
        if (catalog.isEmpty()) Button(onClick = actions::retry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
    }
    shown.groupBy { it.category.ifEmpty { "Other" } }.toSortedMap().forEach { (category, rows) ->
        SectionTitle(category)
        Group {
            rows.forEach { row -> SettingRow(row.name, row.detail, onClick = { actions.showPackage(row.id) }) }
        }
    }
}

@Composable
private fun ColumnScope.Network(network: NetworkRow, actions: ExtrasActions) {
    Group {
        SettingRow(
            "Remote access",
            "When off, only devices on the home network can connect",
            trailing = { Switch(checked = network.remoteAccess, onCheckedChange = actions::setRemoteAccess) },
        )
    }
    if (network.filtered > 0) {
        Muted("A list of outside addresses is also set on this server (${network.filtered}). It is left as it is.")
    }
    SectionTitle("Published addresses")
    Muted("The address the server tells apps to use, for example behind your own domain. With none, it uses its own.")
    if (network.addresses.isNotEmpty()) {
        Group {
            network.addresses.forEach { address ->
                SettingRow(
                    address.who,
                    address.address,
                    trailing = {
                        IconButton(onClick = { actions.removeAddress(address) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(painterResource(R.drawable.ic_close), "Remove address", Modifier.size(Dimens.icon))
                        }
                    },
                )
            }
        }
    }
    FilledTonalButton(onClick = actions::addAddress, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
        Text("Add address")
    }
    Muted("Ports, HTTPS and the base URL are left alone: Pocketfin reaches the server through them.")
}

@Composable
private fun ColumnScope.Schedules(tasks: List<ScheduleRow>, actions: ExtrasActions) {
    Muted("Tap a task to change when it runs. Times are by the server's clock.")
    Group {
        tasks.forEach { task -> SettingRow(task.name, task.detail, onClick = { actions.showSchedule(task.id) }) }
    }
}

@Composable
private fun ColumnScope.Logs(files: List<LogFileRow>, actions: ExtrasActions) {
    Muted("Logs can name your files, users and devices. Take care who sees them.")
    Group {
        if (files.isEmpty()) SettingRow("No video has needed converting yet", null)
        files.forEach { file -> SettingRow(file.name, file.detail, onClick = { actions.openLog(file.name) }) }
    }
}

/** A log's lines, opened at its end where the latest entries are. */
@Composable
private fun LogView(log: LogText, actions: ExtrasActions, modifier: Modifier = Modifier) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = log.lines.size)
    Column(
        modifier.fillMaxSize().pageInsets(destinations = false)
            .padding(start = Dimens.l, top = Dimens.l, end = Dimens.l),
    ) {
        PageTitle(log.name) { actions.closeLog() }
        if (log.cut) Muted("Only the end of this file is shown.")
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
            state = list,
            verticalArrangement = Arrangement.spacedBy(Dimens.xs),
        ) {
            items(log.lines) { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
