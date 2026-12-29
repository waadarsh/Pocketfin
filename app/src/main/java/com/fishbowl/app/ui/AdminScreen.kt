package com.fishbowl.app.ui

import android.content.Context
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import io.github.waadarsh.expressivecharts.DonutChart
import io.github.waadarsh.expressivecharts.PieEntry
import kotlin.math.roundToInt

object AdminViews {
    @JvmStatic
    fun admin(context: Context, ui: AdminUi, actions: AdminActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(systemIsDark()) { AdminScreen(ui, actions) } }
        }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AdminScreen(ui: AdminUi, actions: AdminActions, modifier: Modifier = Modifier) {
    val back = backGesture(ui.page != AdminPage.DASHBOARD) { actions.openPage(AdminPage.DASHBOARD) }
    Surface(modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding().then(back), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Dimens.contentMax).fillMaxSize().padding(horizontal = Dimens.l)) {
                PageTitle("Your server") { actions.close() }
                if (ui.stage != AdminStage.READY) {
                    Gate(ui.stage, actions)
                } else {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = Dimens.s)) {
                        AdminPage.entries.forEach { page ->
                            SegmentedButton(
                                selected = ui.page == page,
                                onClick = { actions.openPage(page) },
                                shape = SegmentedButtonDefaults.itemShape(page.ordinal, AdminPage.entries.size),
                            ) { Text(page.title) }
                        }
                    }
                    PageSwitch(ui.page, { it.ordinal }, Modifier.weight(1f)) { page ->
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Dimens.xl),
                            verticalArrangement = Arrangement.spacedBy(Dimens.s),
                        ) {
                            when (page) {
                                AdminPage.DASHBOARD -> Dashboard(ui, actions)
                                AdminPage.LIBRARIES -> Libraries(ui, actions)
                                AdminPage.USERS -> Users(ui, actions)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What stands in the way: a server that is off, not set up, or not signed in to. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Gate(stage: AdminStage, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.m)) {
        when (stage) {
            AdminStage.LOADING, AdminStage.READY -> LoadingIndicator(Modifier.size(Dimens.statusBadge))
            AdminStage.OFF -> {
                Text("The server is not answering. Start it from Home, then try again.")
                Button(onClick = actions::retry) { Text("Try again") }
            }
            AdminStage.SETUP -> {
                Text("This server is new. Make its administrator account here; there is no web setup to go through.")
                Button(onClick = actions::setUpServer) { Text("Set up your server") }
            }
            AdminStage.SIGN_IN -> {
                Text(
                    "Sign in once as an administrator. Pocketfin keeps a key from the server, " +
                        "encrypted on this phone, and not your password.",
                )
                Button(onClick = actions::signIn) { Text("Sign in") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Title(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = Dimens.s, start = Dimens.xs),
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** A row with something under it, both on the row's own background. */
@Composable
private fun RowCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Column(content = content)
    }
}

/** Where what stands under a row sits: in line with its text, clear of the card's corners. */
private fun barModifier() = Modifier.fillMaxWidth().padding(start = Dimens.m, end = Dimens.m, bottom = Dimens.m)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Dashboard(ui: AdminUi, actions: AdminActions) {
    Title("Now playing")
    Group(Modifier.animateContentSize()) {
        if (ui.playing.isEmpty()) SettingRow("Nothing is playing", null)
        ui.playing.forEach { now ->
            RowCard {
                SettingRow(
                    now.title,
                    "${now.who}\n${now.method}" + if (now.reasons.isEmpty()) "" else ": ${now.reasons}",
                )
                LinearWavyProgressIndicator(progress = { now.progress }, barModifier())
            }
        }
    }

    Title("Tasks")
    var allTasks by rememberSaveable { mutableStateOf(false) }
    Group(Modifier.animateContentSize()) {
        ui.jobs.filter { it.running }.forEach { Job(it, actions) }
        if (ui.jobs.none { it.running }) SettingRow("No task is running", null)
        AnimatedVisibility(allTasks) {
            Group { ui.jobs.filterNot { it.running }.forEach { Job(it, actions) } }
        }
    }
    TextButton(onClick = { allTasks = !allTasks }) { Text(if (allTasks) "Hide other tasks" else "Show all tasks") }

    if (ui.counts.isNotEmpty()) {
        Title("In your libraries")
        if (ui.counts.size > 1) {
            DonutChart(
                ui.counts.map { PieEntry(it.label, it.count.toFloat()) },
                valueFormatter = { it.roundToInt().toString() },
                centerLabel = "Items",
            )
        }
        Group { ui.counts.forEach { SettingRow(it.label, null, trailing = { Text(it.count.toString()) }) } }
    }
    if (ui.disks.isNotEmpty()) {
        Title("Drives under your folders")
        Group {
            ui.disks.forEach { disk ->
                RowCard {
                    SettingRow(disk.title, disk.detail)
                    disk.fraction?.let { UsageBar(it, barModifier()) }
                }
            }
        }
    }
    if (ui.recent.isNotEmpty()) {
        Title("Recently added")
        Group { ui.recent.forEach { SettingRow(it, null) } }
    }
    if (ui.seen.isNotEmpty()) {
        Title("Users")
        Group { ui.seen.forEach { SettingRow(it.name, "Last active ${it.time}") } }
    }
    if (ui.log.isNotEmpty()) {
        Title("Activity")
        Group {
            ui.log.forEach { entry ->
                SettingRow(entry.text, entry.time, trailing = if (entry.bad) {
                    { Text("Problem", color = MaterialTheme.colorScheme.error) }
                } else {
                    null
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Job(job: JobRow, actions: AdminActions, modifier: Modifier = Modifier) {
    RowCard(modifier) {
        SettingRow(
            job.name,
            if (job.running) "${(job.progress * 100).roundToInt()}%" else job.lastResult.ifEmpty { "Not run yet" },
            trailing = {
                TextButton(onClick = { actions.runTask(job.id, !job.running) }) {
                    Text(if (job.running) "Stop" else "Run")
                }
            },
        )
        if (job.running) LinearWavyProgressIndicator(progress = { job.progress }, barModifier())
    }
}

@Composable
private fun ColumnScope.Libraries(ui: AdminUi, actions: AdminActions) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Button(onClick = actions::addLibrary) { Text("Add library") }
        FilledTonalButton(onClick = actions::scanLibraries) { Text("Scan all") }
    }
    if (ui.libraries.isEmpty()) Text("No libraries yet. Add one and pick the folder that holds its files.")
    ui.libraries.forEach { library ->
        Title("${library.name} · ${library.type}")
        Group(Modifier.animateContentSize()) {
            library.folders.forEach { folder ->
                RowCard {
                    SettingRow(
                        folder.path,
                        when {
                            folder.missing -> "Not on this phone"
                            folder.onDrive -> "On a drive"
                            else -> null
                        },
                        trailing = {
                            TextButton(onClick = { actions.removeFolder(library.name, folder.path) }) { Text("Remove") }
                        },
                    )
                    if (folder.missing) {
                        FilledTonalButton(
                            onClick = { actions.moveFolder(library.name, folder.path) },
                            modifier = barModifier(),
                        ) {
                            Text("Choose where it is now")
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            FilledTonalButton(onClick = { actions.addFolder(library.name) }) { Text("Add folder") }
            TextButton(onClick = { actions.renameLibrary(library.name) }) { Text("Rename") }
            TextButton(onClick = { actions.libraryOptions(library.name) }) { Text("Options") }
            TextButton(onClick = { actions.removeLibrary(library.name) }) { Text("Remove library") }
        }
    }
}

@Composable
private fun ColumnScope.Users(ui: AdminUi, actions: AdminActions) {
    Button(onClick = actions::addUser) { Text("Add user") }
    ui.users.forEach { user ->
        Group { SettingRow(user.name, user.detail) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            FilledTonalButton(onClick = { actions.userLibraries(user.id) }) { Text("Libraries") }
            TextButton(onClick = { actions.userPassword(user.id) }) { Text("Password") }
            if (user.canDelete) {
                OutlinedButton(onClick = { actions.deleteUser(user.id) }) { Text("Delete") }
            }
        }
    }
}
