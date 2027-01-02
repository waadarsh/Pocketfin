@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.movableContentOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import android.content.Context
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import dev.waadarsh.pocketfin.R
import io.github.waadarsh.expressivecharts.BarChart
import io.github.waadarsh.expressivecharts.ChartSeries
import io.github.waadarsh.expressivecharts.ChartSkeleton
import io.github.waadarsh.expressivecharts.DataTable
import io.github.waadarsh.expressivecharts.EventTimeline
import io.github.waadarsh.expressivecharts.HorizontalBarChart
import io.github.waadarsh.expressivecharts.Stat
import io.github.waadarsh.expressivecharts.Status
import io.github.waadarsh.expressivecharts.StatusRow
import io.github.waadarsh.expressivecharts.TableColumn
import io.github.waadarsh.expressivecharts.TableSort
import io.github.waadarsh.expressivecharts.TimelineEvent
import io.github.waadarsh.expressivecharts.TrendDirection
import io.github.waadarsh.expressivecharts.skeleton
import java.text.NumberFormat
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
    // From the tab it was opened at, back leaves the screen, which Android does itself and can preview
    val back = Back(ui.start) { actions.openPage(ui.start) }.takeIf { ui.page != ui.start }
    Surface(modifier.fillMaxSize()) {
        Box {
            if (ui.stage != AdminStage.READY) {
                Page(actions, wide = false) { Gate(ui.stage, ui.webClientOff, actions) }
            } else {
                FrostSource {
                    PageSwitch(ui.page, { it.ordinal }, back = back, tabs = true, upright = useRail()) { page ->
                        val scroll = rememberScrollState()
                        Page(actions, panes = page == AdminPage.DASHBOARD, scroll = scroll) { twoPanes ->
                            when (page) {
                                AdminPage.DASHBOARD -> Dashboard(ui, actions, twoPanes, scroll)
                                AdminPage.LIBRARIES -> Libraries(ui, actions)
                                AdminPage.USERS -> Users(ui, actions)
                                AdminPage.SERVER -> ServerPage(ui, actions)
                            }
                            if (!(twoPanes && page == AdminPage.DASHBOARD)) BarClearance()
                        }
                    }
                }
                DestinationBar(
                    AdminPage.entries.map { Triple(it.ordinal, iconOf(it), it.title) },
                    ui.page.ordinal,
                    { actions.openPage(AdminPage.entries[it]) },
                )
            }
        }
    }
}

private fun iconOf(page: AdminPage): Int = when (page) {
    AdminPage.DASHBOARD -> R.drawable.ic_activity
    AdminPage.LIBRARIES -> R.drawable.ic_storage
    AdminPage.USERS -> R.drawable.ic_users
    AdminPage.SERVER -> R.drawable.ic_settings
}

/** A page under its title, scrolling as the other screens of the app do. */
@Composable
private fun Page(
    actions: AdminActions,
    modifier: Modifier = Modifier,
    wide: Boolean = true,
    panes: Boolean = false,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.(twoPanes: Boolean) -> Unit,
) {
    ScrollPage(modifier, wide, panes, scroll) { twoPanes ->
        PageTitle("Your server") { actions.close() }
        content(twoPanes)
    }
}

/** What stands in the way: a server that is off, not set up, or not signed in to. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Gate(stage: AdminStage, webClientOff: Boolean, actions: AdminActions, modifier: Modifier = Modifier) {
    if (stage == AdminStage.LOADING || stage == AdminStage.READY) {
        Loading(modifier)
        return
    }
    SectionCard(modifier) {
        when (stage) {
            AdminStage.OFF -> {
                StatusRow("Server not answering", "Start it from Home, then try again.", Status.Off)
                Button(onClick = actions::retry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
            }
            AdminStage.SETUP -> {
                Text("This server is new. Make its administrator account here; there is no web setup to go through.")
                Button(onClick = actions::setUpServer, shapes = ButtonDefaults.shapes()) { Text("Set up your server") }
            }
            else -> {
                Text(
                    "Sign in once as an administrator. Pocketfin keeps a key from the server, " +
                        "encrypted on this phone, and not your password.",
                )
                Button(onClick = actions::signIn, shapes = ButtonDefaults.shapes()) { Text("Sign in") }
            }
        }
        // The switch is on the Server page, which cannot be reached from here: someone who has
        // forgotten the password needs the web pages to get it back
        if (webClientOff && stage != AdminStage.SETUP) {
            TextButton(onClick = { actions.setWebClient(true) }, shapes = ButtonDefaults.shapes()) {
                Text("Turn the web client back on")
            }
        }
    }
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
private fun ColumnScope.Dashboard(ui: AdminUi, actions: AdminActions, twoPanes: Boolean, scroll: ScrollState) {
    // Movable, so that turning the phone moves the cards and charts without starting them again
    val now = remember(ui, actions) {
        movableContentOf {
            // A part that could not be read keeps no placeholder; the status line says why it is missing
            val waiting = !ui.unread
            ServerState(ui)
            ui.playing?.let { NowPlaying(it, actions) } ?: Placeholder(waiting, Dimens.skeletonRow)
            Glance(ui, actions, waiting)

            SectionTitle("Tasks")
            val jobs = ui.jobs
            if (jobs == null) {
                Placeholder(waiting, Dimens.skeletonRow)
            } else {
                Tasks(jobs, actions)
            }
        }
    }
    val library = remember(ui) {
        movableContentOf {
            val waiting = !ui.unread
            LibraryStats(ui.counts, ui.plays, waiting)
            ui.plays?.let { Plays(it) } ?: ChartPlaceholder(waiting, "Plays in the last 30 days")
            ui.formats?.let { Formats(it) } ?: ChartPlaceholder(waiting, "Resolution")
            val disks = ui.disks
            if (disks == null) {
                ChartPlaceholder(waiting, "Storage")
            } else if (disks.isNotEmpty()) {
                Storage(disks)
            }
        }
    }
    val history = remember(ui) {
        movableContentOf {
            val waiting = !ui.unread
            PosterSection(ui.posters, openable = !ui.webClientOff)
            val log = ui.log
            if (log == null) {
                SectionTitle("Activity")
                repeat(3) { Placeholder(waiting, Dimens.skeletonRow) }
            } else {
                Activity(log)
            }
        }
    }
    // Side by side, what is going on stays on the left and what the libraries hold goes right
    if (twoPanes) {
        Panes(
            firstScroll = scroll,
            first = {
                now()
                history()
            },
            second = { library() },
        )
    } else {
        now()
        library()
        history()
    }
}

/** Whether the server is running, and whether what is shown keeps up with it by itself. */
@Composable
private fun ServerState(ui: AdminUi, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        when {
            !ui.answering -> StatusRow("Server not answering", "Trying again. Start it from Home if it is stopped.", Status.Off)
            ui.unread -> StatusRow("Server running", "Part of this could not be read. Trying again.", Status.Warn)
            ui.live -> RestingPulse(Status.Live) {
                StatusRow("Server running", "Live: changes show as they happen", Status.Live)
            }
            else -> StatusRow("Server running", "Not live just now; read again every few seconds", Status.Ok)
        }
    }
}

/** A shimmering block where something will be. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Placeholder(waiting: Boolean, height: Dp, modifier: Modifier = Modifier) {
    if (!waiting) return
    Box(modifier.fillMaxWidth().height(height).skeleton(true, MaterialTheme.shapes.extraLarge))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChartPlaceholder(waiting: Boolean, title: String, modifier: Modifier = Modifier) {
    if (!waiting) return
    SectionCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
        ChartSkeleton.Bar()
    }
}

@Composable
private fun Glance(ui: AdminUi, actions: AdminActions, waiting: Boolean, modifier: Modifier = Modifier) {
    val counts = ui.counts
    val jobs = ui.jobs
    val disks = ui.disks
    val seen = ui.seen
    if (counts != null && jobs != null && disks != null && seen != null) {
        // The two that have a tab of their own lead to it
        VitalsSection(glance(counts, jobs, disks, seen), modifier, title = "At a glance") { card ->
            when (card.id) {
                "streams" -> ({ actions.openPage(AdminPage.LIBRARIES) })
                "users" -> ({ actions.openPage(AdminPage.USERS) })
                else -> null
            }
        }
    } else if (waiting) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
            SectionTitle("At a glance")
            CardGrid(Dimens.tileMin, level = false) {
                repeat(4) { Placeholder(true, Dimens.skeletonTile) }
            }
        }
    }
}

@Composable
private fun Tasks(jobs: List<JobRow>, actions: AdminActions, modifier: Modifier = Modifier) {
    var allTasks by rememberSaveable { mutableStateOf(false) }
    Group(modifier.animateSizeInPlace()) {
        jobs.filter { it.running }.forEach { Job(it, actions) }
        if (jobs.none { it.running }) SettingRow("No task is running", null)
        AnimatedVisibility(allTasks) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.hair)) {
                jobs.filterNot { it.running }.forEach { Job(it, actions) }
            }
        }
        RowCard {
            TextButton(onClick = { allTasks = !allTasks }, shapes = ButtonDefaults.shapes(), Modifier.fillMaxWidth()) {
                Text(if (allTasks) "Hide other tasks" else "Show all tasks")
            }
        }
    }
}

/** The four figures worth seeing without scrolling. */
private fun glance(
    counts: List<CountRow>,
    jobs: List<JobRow>,
    disks: List<DiskRow>,
    seen: List<SeenRow>,
): List<VitalCard> {
    val running = jobs.filter { it.running }
    val fullest = disks.filter { it.fraction != null }.maxByOrNull { it.fraction ?: 0f }
    return listOf(
        VitalCard("streams", "Library", counts.sumOf { it.count }.toString(), "items to watch", null),
        VitalCard(
            "tasks", "Tasks", running.size.toString(), running.firstOrNull()?.name ?: "running now",
            running.firstOrNull()?.progress,
        ),
        VitalCard(
            "storage", "Storage", fullest?.fraction?.let { "${(it * 100).roundToInt()}%" } ?: "–",
            fullest?.detail?.substringBefore(" of ") ?: "Size not known", fullest?.fraction,
        ),
        VitalCard("users", "Users", seen.size.toString(), if (seen.size == 1) "account" else "accounts", null),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NowPlaying(playing: List<PlayingRow>, actions: AdminActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.animateSizeInPlace(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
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
                    PlayingControls(now, { actions.controlPlaying(now, it) })
                }
            }
        }
    }
}

/** How much there is of each kind, and how much was played this week. */
@Composable
private fun LibraryStats(counts: List<CountRow>?, plays: PlaysChart?, waiting: Boolean, modifier: Modifier = Modifier) {
    if (counts == null) {
        Placeholder(waiting, Dimens.skeletonTile, modifier)
        return
    }
    val number = NumberFormat.getIntegerInstance()
    val stats = counts.map { Stat(it.label, number.format(it.count)) } +
        listOfNotNull(plays?.let { weekStat(it, number) })
    if (stats.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("In your libraries")
        StatGrid(stats)
    }
}

private fun weekStat(plays: PlaysChart, number: NumberFormat): Stat {
    val value = number.format(plays.week)
    val before = plays.weekBefore ?: return Stat("Plays, last 7 days", value)
    val change = plays.week - before
    return Stat(
        "Plays, last 7 days",
        value,
        deltaText = when {
            change > 0 -> "+${number.format(change)}"
            change < 0 -> "−${number.format(-change)}"
            else -> "No change"
        },
        direction = when {
            change > 0 -> TrendDirection.Up
            change < 0 -> TrendDirection.Down
            else -> TrendDirection.Flat
        },
        comparedTo = "vs the 7 days before",
    )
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Activity(log: List<LogRow>, modifier: Modifier = Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    Column(modifier.animateSizeInPlace(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("Activity")
        SectionCard {
            if (log.isEmpty()) Muted("Nothing has happened yet.")
            val problem = MaterialTheme.colorScheme.error
            EventTimeline(
                (if (all) log else log.take(SHORT_LOG)).map {
                    TimelineEvent(
                        time = it.time,
                        title = it.text,
                        detail = if (it.bad) "Problem" else null,
                        shape = if (it.bad) MaterialShapes.Diamond else null,
                        color = if (it.bad) problem else Color.Unspecified,
                    )
                },
            )
            if (log.size > SHORT_LOG) {
                TextButton(onClick = { all = !all }, shapes = ButtonDefaults.shapes(), Modifier.fillMaxWidth()) {
                    Text(if (all) "Show less" else "Show more")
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
                TextButton(onClick = { actions.runTask(job.id, !job.running) }, shapes = ButtonDefaults.shapes()) {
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
    // The scan started above is watched here, not only on the dashboard
    ui.jobs?.firstOrNull { it.libraryScan && it.running }?.let { Job(it, actions) }
    if (ui.libraries.isNotEmpty()) {
        FilledTonalButton(onClick = actions::browseItems, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
            Text("Browse and fix items")
        }
    }
    if (ui.libraries.isEmpty()) {
        SectionCard { Text("No libraries yet. Add one and pick the folder that holds its files.") }
    }
    // A library card holds rows of its own, so the grid takes each at its own height
    CardGrid(Dimens.cardMin, level = false) { ui.libraries.forEach { LibraryCard(it, actions) } }
}

@Composable
private fun LibraryCard(library: LibraryRow, actions: AdminActions, modifier: Modifier = Modifier) {
    SectionCard(modifier.animateSizeInPlace()) {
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
                                IconButton(onClick = { actions.removeFolder(library.name, folder.path) }, shapes = IconButtonDefaults.shapes()) {
                                    Icon(painterResource(R.drawable.ic_close), "Remove folder", Modifier.size(Dimens.icon))
                                }
                            },
                        )
                        if (folder.missing) {
                            FilledTonalButton(
                                onClick = { actions.moveFolder(library.name, folder.path) },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.underRow(),
                            ) { Text("Choose where it is now") }
                        }
                    }
                }
            }
        }
        FilledTonalButton(onClick = { actions.addFolder(library.name) }, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
            Text("Add folder")
        }
    }
}

/** What is done to a library now and then, out of the way of what is done often. */
@Composable
private fun LibraryMenu(library: String, actions: AdminActions, modifier: Modifier = Modifier) {
    MoreMenu(
        "More for $library",
        listOf(
            "Rename" to { actions.renameLibrary(library) },
            "Options" to { actions.libraryOptions(library) },
            "Languages and sources" to { actions.librarySources(library) },
            "Remove library" to { actions.removeLibrary(library) },
        ),
        modifier,
    )
}

@Composable
private fun Devices(devices: List<DeviceRow>?, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("Signed-in devices")
        if (devices == null) {
            Placeholder(true, Dimens.skeletonTile)
            return@Column
        }
        SectionCard {
            if (devices.isEmpty()) {
                Muted("No device is signed in")
            } else {
                DeviceTable(devices)
            }
            FilledTonalButton(onClick = actions::showDeviceChecks, shapes = ButtonDefaults.shapes(), Modifier.fillMaxWidth()) {
                Text("What each device plays…")
            }
            if (devices.any { !it.own }) {
                FilledTonalButton(onClick = actions::chooseDeviceToSignOut, shapes = ButtonDefaults.shapes(), Modifier.fillMaxWidth()) {
                    Text("Sign out a device…")
                }
            }
        }
    }
}

/** The devices, sortable by any column; the one seen last is first to begin with. */
@Composable
private fun DeviceTable(devices: List<DeviceRow>, modifier: Modifier = Modifier) {
    // The column sorts by minutes; the same number of minutes always reads the same
    val seen = devices.associate { it.minutesAgo to it.seen }
    DataTable(
        devices,
        listOf(
            TableColumn<DeviceRow, String>("Device") { if (it.own) "${it.name} (this app)" else it.name },
            TableColumn<DeviceRow, Long>("Last seen", numeric = true, format = { seen[it].orEmpty() }) { it.minutesAgo },
            TableColumn<DeviceRow, String>("App") { it.app },
            TableColumn<DeviceRow, String>("User") { it.user },
        ),
        modifier,
        sort = TableSort(column = 1),
    )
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
                    FilledTonalButton(onClick = { actions.quickConnect(it.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Sign in as ${it.name}")
                    }
                }
                TextButton(onClick = { actions.setQuickConnect(false) }, shapes = ButtonDefaults.shapes()) {
                    Text("Turn off")
                }
            }
        } else {
            Muted("It is off on this server.")
            FilledTonalButton(onClick = { actions.setQuickConnect(true) }, shapes = ButtonDefaults.shapes()) {
                Text("Turn on")
            }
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
    CardGrid(Dimens.cardMin, level = false) {
        ui.users.forEach { user ->
            SectionCard {
                CardHeader(user.name, user.detail, badge = {
                    Text(user.name.take(1).uppercase(), style = MaterialTheme.typography.titleLargeEmphasized)
                })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    FilledTonalButton(onClick = { actions.userLibraries(user.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Libraries")
                    }
                    OutlinedButton(onClick = { actions.userPassword(user.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Password")
                    }
                    OutlinedButton(onClick = { actions.userPermissions(user.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Permissions")
                    }
                    OutlinedButton(onClick = { actions.userLimits(user.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Limits")
                    }
                    OutlinedButton(onClick = { actions.userParental(user.id) }, shapes = ButtonDefaults.shapes()) {
                        Text("Parental")
                    }
                    if (user.canDelete) {
                        TextButton(
                            onClick = { actions.deleteUser(user.id) },
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Delete") }
                    }
                }
            }
        }
    }
    Devices(ui.devices, actions)
}
