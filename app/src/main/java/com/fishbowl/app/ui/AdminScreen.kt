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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import com.termux.R
import io.github.waadarsh.expressivecharts.BarChart
import io.github.waadarsh.expressivecharts.ChartSeries
import io.github.waadarsh.expressivecharts.HorizontalBarChart
import kotlin.math.roundToInt

object AdminViews {
    @JvmStatic
    fun admin(context: Context, ui: AdminUi, actions: AdminActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(systemIsDark()) { AdminScreen(ui, actions) } }
        }
}

@Composable
private fun AdminScreen(ui: AdminUi, actions: AdminActions, modifier: Modifier = Modifier) {
    val back = backGesture(ui.page != AdminPage.DASHBOARD) { actions.openPage(AdminPage.DASHBOARD) }
    Surface(modifier.fillMaxSize()) {
        Box {
            if (ui.stage != AdminStage.READY) {
                Page(actions) { Gate(ui.stage, actions) }
            } else {
                PageSwitch(ui.page, { it.ordinal }, back) { page ->
                    Page(actions) {
                        when (page) {
                            AdminPage.DASHBOARD -> Dashboard(ui, actions)
                            AdminPage.LIBRARIES -> Libraries(ui, actions)
                            AdminPage.USERS -> Users(ui, actions)
                        }
                        BarClearance()
                    }
                }
                PillBar(
                    AdminPage.entries.map { Triple(it.ordinal, iconOf(it), it.title) },
                    ui.page.ordinal,
                    { actions.openPage(AdminPage.entries[it]) },
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Dimens.s),
                )
            }
        }
    }
}

private fun iconOf(page: AdminPage): Int = when (page) {
    AdminPage.DASHBOARD -> R.drawable.ic_activity
    AdminPage.LIBRARIES -> R.drawable.ic_storage
    AdminPage.USERS -> R.drawable.ic_users
}

/** A page under its title, scrolling as the other screens of the app do. */
@Composable
private fun Page(actions: AdminActions, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = Dimens.contentMax).fillMaxWidth().padding(Dimens.l),
            verticalArrangement = Arrangement.spacedBy(Dimens.s),
        ) {
            PageTitle("Your server") { actions.close() }
            content()
        }
    }
}

/** What stands in the way: a server that is off, not set up, or not signed in to. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Gate(stage: AdminStage, actions: AdminActions, modifier: Modifier = Modifier) {
    if (stage == AdminStage.LOADING || stage == AdminStage.READY) {
        LoadingIndicator(modifier.size(Dimens.statusBadge))
        return
    }
    SectionCard(modifier) {
        when (stage) {
            AdminStage.OFF -> {
                Text("The server is not answering. Start it from Home, then try again.")
                Button(onClick = actions::retry) { Text("Try again") }
            }
            AdminStage.SETUP -> {
                Text("This server is new. Make its administrator account here; there is no web setup to go through.")
                Button(onClick = actions::setUpServer) { Text("Set up your server") }
            }
            else -> {
                Text(
                    "Sign in once as an administrator. Pocketfin keeps a key from the server, " +
                        "encrypted on this phone, and not your password.",
                )
                Button(onClick = actions::signIn) { Text("Sign in") }
            }
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = Dimens.xs, top = Dimens.s),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** A card's first line: a round badge, a name and what there is to say about it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CardHeader(
    title: String,
    detail: String,
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            Modifier.size(Dimens.statusBadge),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) { badge() }
        }
        Column(Modifier.weight(1f).padding(start = Dimens.m)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            Muted(detail)
        }
        trailing()
    }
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
private fun Modifier.underRow() = fillMaxWidth().padding(start = Dimens.l, end = Dimens.l, bottom = Dimens.m)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Dashboard(ui: AdminUi, actions: AdminActions) {
    NowPlaying(ui.playing)
    VitalsSection(glance(ui), title = "At a glance")

    Heading("Tasks")
    var allTasks by rememberSaveable { mutableStateOf(false) }
    Group(Modifier.animateContentSize()) {
        ui.jobs.filter { it.running }.forEach { Job(it, actions) }
        if (ui.jobs.none { it.running }) SettingRow("No task is running", null)
        AnimatedVisibility(allTasks) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.hair)) {
                ui.jobs.filterNot { it.running }.forEach { Job(it, actions) }
            }
        }
        RowCard {
            TextButton(onClick = { allTasks = !allTasks }, Modifier.fillMaxWidth()) {
                Text(if (allTasks) "Hide other tasks" else "Show all tasks")
            }
        }
    }

    if (ui.counts.isNotEmpty()) Counts(ui.counts)
    ui.plays?.let { Plays(it) }
    ui.formats?.let { Formats(it) }
    if (ui.disks.isNotEmpty()) Storage(ui.disks)
    if (ui.recent.isNotEmpty()) {
        Heading("Recently added")
        Group { ui.recent.forEach { SettingRow(it, null) } }
    }
    if (ui.seen.isNotEmpty()) {
        Heading("Users")
        Group { ui.seen.forEach { SettingRow(it.name, "Last active ${it.time}") } }
    }
    if (ui.log.isNotEmpty()) Activity(ui.log)
}

/** The four figures worth seeing without scrolling. */
private fun glance(ui: AdminUi): List<VitalCard> {
    val running = ui.jobs.filter { it.running }
    val fullest = ui.disks.filter { it.fraction != null }.maxByOrNull { it.fraction ?: 0f }
    return listOf(
        VitalCard("streams", "Library", ui.counts.sumOf { it.count }.toString(), "items to watch", null),
        VitalCard(
            "tasks", "Tasks", running.size.toString(), running.firstOrNull()?.name ?: "running now",
            running.firstOrNull()?.progress,
        ),
        VitalCard(
            "storage", "Storage", fullest?.fraction?.let { "${(it * 100).roundToInt()}%" } ?: "–",
            fullest?.detail?.substringBefore(" of ") ?: "Size not known", fullest?.fraction,
        ),
        VitalCard("users", "Users", ui.seen.size.toString(), if (ui.seen.size == 1) "account" else "accounts", null),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NowPlaying(playing: List<PlayingRow>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (playing.isEmpty()) {
            SectionCard {
                CardHeader("Nothing is playing", "What is being watched shows here.", badge = {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(Dimens.statusGlyph))
                })
            }
        }
        playing.forEach { now ->
            Surface(
                Modifier.fillMaxWidth(),
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    Text("Now playing", style = MaterialTheme.typography.labelLargeEmphasized)
                    Text(now.title, style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(now.who, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        now.method + if (now.reasons.isEmpty()) "" else ": ${now.reasons}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LinearWavyProgressIndicator(progress = { now.progress }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Counts(counts: List<CountRow>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text("In your libraries", style = MaterialTheme.typography.titleMediumEmphasized)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            counts.forEach {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(it.count.toString(), style = MaterialTheme.typography.headlineSmallEmphasized)
                    Muted(it.label)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Plays(plays: PlaysChart, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionCard {
            Text("Plays in the last 30 days", style = MaterialTheme.typography.titleMediumEmphasized)
            if (plays.counts.all { it == 0 }) {
                Muted("Nothing has been played in the last 30 days.")
            } else {
                BarChart(
                    series = listOf(ChartSeries("Plays", plays.counts.map { it.toFloat() })),
                    categories = plays.days,
                    valueFormatter = { it.roundToInt().toString() },
                )
            }
        }
        if (plays.top.isNotEmpty()) Ranking("Most played", "Plays", plays.top)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Ranking(title: String, unit: String, rows: List<CountRow>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
        HorizontalBarChart(
            series = listOf(ChartSeries(unit, rows.map { it.count.toFloat() })),
            categories = rows.map { it.label },
            valueFormatter = { it.roundToInt().toString() },
        )
    }
}

@Composable
private fun Formats(formats: FormatsChart, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (formats.resolutions.isEmpty()) {
            SectionCard { Muted("There are no videos in your libraries yet.") }
        } else {
            Ranking("Resolution", "Videos", formats.resolutions)
            Ranking("Video codec", "Videos", formats.codecs)
        }
    }
}

/** One entry for each drive, naming the libraries that have folders on it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Storage(disks: List<DiskRow>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text("Storage", style = MaterialTheme.typography.titleMediumEmphasized)
        disks.groupBy { it.detail to it.fraction }.forEach { (size, folders) ->
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                Text(size.first, style = MaterialTheme.typography.titleSmall)
                size.second?.let { UsageBar(it) }
                Muted(folders.joinToString("\n") { it.title.replace("/storage/emulated/0/", "") })
            }
        }
    }
}

@Composable
private fun Activity(log: List<LogRow>, modifier: Modifier = Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    Column(modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Heading("Activity")
        Group {
            (if (all) log else log.take(SHORT_LOG)).forEach { entry ->
                SettingRow(entry.text, entry.time, trailing = if (entry.bad) {
                    { Text("Problem", color = MaterialTheme.colorScheme.error) }
                } else {
                    null
                })
            }
            if (log.size > SHORT_LOG) {
                RowCard {
                    TextButton(onClick = { all = !all }, Modifier.fillMaxWidth()) {
                        Text(if (all) "Show less" else "Show more")
                    }
                }
            }
        }
    }
}

private const val SHORT_LOG = 5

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
        if (job.running) LinearWavyProgressIndicator(progress = { job.progress }, Modifier.underRow())
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Libraries(ui: AdminUi, actions: AdminActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        val half = Modifier.weight(1f).heightIn(min = Dimens.button)
        Button(onClick = actions::addLibrary, shapes = ButtonDefaults.shapes(), modifier = half) { Text("Add library") }
        FilledTonalButton(onClick = actions::scanLibraries, shapes = ButtonDefaults.shapes(), modifier = half) {
            Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(Dimens.icon))
            Text("Scan all", Modifier.padding(start = Dimens.s))
        }
    }
    if (ui.libraries.isEmpty()) {
        SectionCard { Text("No libraries yet. Add one and pick the folder that holds its files.") }
    }
    ui.libraries.forEach { LibraryCard(it, actions) }
}

@Composable
private fun LibraryCard(library: LibraryRow, actions: AdminActions, modifier: Modifier = Modifier) {
    SectionCard(modifier.animateContentSize()) {
        val count = library.folders.size
        CardHeader(
            library.name,
            "${library.type} · $count ${if (count == 1) "folder" else "folders"}",
            badge = { Icon(painterResource(R.drawable.ic_storage), contentDescription = null, Modifier.size(Dimens.icon)) },
            trailing = { LibraryMenu(library.name, actions) },
        )
        if (count > 0) {
            Group {
                library.folders.forEach { folder ->
                    RowCard {
                        SettingRow(
                            // The phone's own storage goes without saying
                            folder.path.removePrefix("/storage/emulated/0/"),
                            when {
                                folder.missing -> "Not on this phone"
                                folder.onDrive -> "On a drive"
                                else -> null
                            },
                            trailing = {
                                IconButton(onClick = { actions.removeFolder(library.name, folder.path) }) {
                                    Icon(painterResource(R.drawable.ic_close), "Remove folder", Modifier.size(Dimens.icon))
                                }
                            },
                        )
                        if (folder.missing) {
                            FilledTonalButton(
                                onClick = { actions.moveFolder(library.name, folder.path) },
                                modifier = Modifier.underRow(),
                            ) { Text("Choose where it is now") }
                        }
                    }
                }
            }
        }
        FilledTonalButton(onClick = { actions.addFolder(library.name) }, Modifier.fillMaxWidth()) { Text("Add folder") }
    }
}

/** What is done to a library now and then, out of the way of what is done often. */
@Composable
private fun LibraryMenu(library: String, actions: AdminActions, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More for $library") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun item(text: String, action: (String) -> Unit) {
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    open = false
                    action(library)
                })
            }
            item("Rename", actions::renameLibrary)
            item("Options", actions::libraryOptions)
            item("Remove library", actions::removeLibrary)
        }
    }
}

@Composable
private fun Devices(devices: List<DeviceRow>, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Heading("Signed-in devices")
        Group {
            if (devices.isEmpty()) SettingRow("No device is signed in", null)
            devices.forEach { device ->
                SettingRow(device.name, device.detail, trailing = {
                    if (device.own) {
                        Muted("This app")
                    } else {
                        TextButton(onClick = { actions.signOutDevice(device.id) }) { Text("Sign out") }
                    }
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickConnectCard(on: Boolean, users: List<UserRow>, actions: AdminActions, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text("Quick Connect", style = MaterialTheme.typography.titleMediumEmphasized)
        if (on) {
            Muted("Sign in a TV or another device with the code it shows, without typing a password there.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                users.forEach {
                    FilledTonalButton(onClick = { actions.quickConnect(it.id) }) { Text("Sign in as ${it.name}") }
                }
            }
        } else {
            Muted("It is off on this server. It can be turned on in Jellyfin's web dashboard.")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Users(ui: AdminUi, actions: AdminActions) {
    Button(
        onClick = actions::addUser,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.button),
    ) { Text("Add user") }
    ui.quickConnect?.let { QuickConnectCard(it, ui.users, actions) }
    ui.users.forEach { user ->
        SectionCard {
            CardHeader(user.name, user.detail, badge = {
                Text(user.name.take(1).uppercase(), style = MaterialTheme.typography.titleLargeEmphasized)
            })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                FilledTonalButton(onClick = { actions.userLibraries(user.id) }) { Text("Libraries") }
                OutlinedButton(onClick = { actions.userPassword(user.id) }) { Text("Password") }
                if (user.canDelete) {
                    TextButton(
                        onClick = { actions.deleteUser(user.id) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
            }
        }
    }
    Devices(ui.devices, actions)
}
