package dev.waadarsh.pocketfin.ui

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.movableContentOf
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import io.github.waadarsh.expressivecharts.ChartSeries
import io.github.waadarsh.expressivecharts.Goal
import io.github.waadarsh.expressivecharts.LineChart
import io.github.waadarsh.expressivecharts.Status
import io.github.waadarsh.expressivecharts.StatusDot
import kotlin.math.roundToInt
import android.content.Context
import android.animation.ValueAnimator
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.math.ceil
import dev.waadarsh.pocketfin.RuntimeVersions
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import dev.waadarsh.pocketfin.R

/** Entry points for the Java activity. */
object HomeViews {
    @JvmStatic
    fun home(context: Context, ui: HomeUi, actions: HomeActions): View = ComposeView(context).apply {
        setContent { PocketfinTheme(ui.dark) { FrostSource { HomeScreen(ui, actions) } } }
    }

    @JvmStatic
    fun navigationBar(context: Context, ui: HomeUi, actions: HomeActions): View = ComposeView(context).apply {
        setContent {
            PocketfinTheme(ui.dark) {
                Box {
                    MovingHeadings(ui.pill)
                    FloatingBar(ui, actions)
                }
            }
        }
    }
}

/**
 * The destinations in a pill, with Your server in a round button beside it. It floats over
 * the page, which scrolls underneath. In a wide window the pill stands at the side instead, with
 * the button under it, so the view holding this covers the whole window.
 */
@Composable
private fun FloatingBar(ui: HomeUi, actions: HomeActions, modifier: Modifier = Modifier) {
    if (!ui.navVisible) return
    val items = listOf(
        Triple(0, R.drawable.ic_home, "Home"),
        Triple(2, R.drawable.ic_activity, "Activity"),
        Triple(3, R.drawable.ic_settings, "Settings"),
    )
    val drag = remember(actions) {
        PillDrag(ui.pill, move = actions::dragTabs, drop = { at, speed, to -> actions.dropTabs(at, speed, to) })
    }
    DestinationBar(items, ui.tab, actions::selectTab, modifier, drag) { OpenButton(ui, actions) }
}

/**
 * The pill along the bottom, or up the start side where [useRail] says so. Touches beside it fall
 * through to the page: nothing else here takes them.
 */
@Composable
internal fun DestinationBar(
    items: List<Triple<Int, Int, String>>,
    tab: Int,
    select: (Int) -> Unit,
    modifier: Modifier = Modifier,
    drag: PillDrag? = null,
    beside: (@Composable () -> Unit)? = null,
) {
    if (useRail()) {
        Box(
            modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column(
                // A window too short for all of it, such as a split screen, scrolls it
                // The padding is inside the scrolling part, which would otherwise cut the shadows off
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.s).width(railWidth()),
                verticalArrangement = Arrangement.spacedBy(Dimens.s),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PillBar(items, tab, select, Modifier.fillMaxWidth(), vertical = true, drag = drag)
                beside?.invoke()
            }
        }
    } else {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .navigationBarsPadding()
                    .padding(Dimens.s),
                horizontalArrangement = Arrangement.spacedBy(Dimens.s, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillBar(items, tab, select, Modifier.weight(1f, fill = false), drag = drag)
                beside?.invoke()
            }
        }
    }
}

/** Dimmed while the server is not ready; a tap then goes Home, where Start is. */
@Composable
private fun OpenButton(ui: HomeUi, actions: HomeActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ready = ui.openVisible && ui.openReady
    Surface(
        onClick = { if (ready) actions.openConsole(ConsolePlace.DASHBOARD) else actions.selectTab(0) },
        modifier = modifier,
        shape = CircleShape,
        color = if (ready) scheme.primary else scheme.surfaceContainerHighest,
        contentColor = if (ready) scheme.onPrimary else scheme.outline,
        shadowElevation = Dimens.barShadow,
    ) {
        // As thick as the pill it stands beside or under
        val atSide = useRail()
        Box(Modifier.size(if (atSide) railWidth() else barSize.height), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_server),
                if (ready) "Your server" else "The server is not running",
                Modifier.size(if (atSide) Dimens.railGlyph else barSize.glyph),
            )
        }
    }
}

/** Destinations in a floating pill, each an id, an icon and a label. */
@Composable
internal fun PillBar(
    items: List<Triple<Int, Int, String>>,
    tab: Int,
    select: (Int) -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    drag: PillDrag? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = frosted()
    Surface(
        if (glass) modifier.frostedGlass(scheme.surfaceContainerLow) else modifier,
        shape = CircleShape,
        color = if (glass) Color.Transparent else scheme.surfaceContainerHighest,
        // A shadow would show through the glass; the rim sets it apart instead
        shadowElevation = if (glass) 0.dp else Dimens.barShadow,
        border = if (glass) BorderStroke(Dimens.rim, rimColor(scheme.surface)) else null,
    ) {
        Tabs(items, tab, select, vertical, drag)
    }
}

/** The thin light edge of the glass, brighter at the top. */
private fun rimColor(surface: Color) = Brush.verticalGradient(
    if (surface.luminance() < 0.5f) listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.12f))
    else listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.14f)),
)

/**
 * How a pill that moves its pages is dragged: [move] while the finger is down, [drop] when it lifts,
 * with where it was, how fast it went in places a second, and the place it is to settle on.
 */
internal class PillDrag(
    val motion: PillMotion,
    val move: (Float) -> Unit,
    val drop: (Float, Float, Int) -> Unit,
)

/**
 * The destinations, with one filled pill behind them that stretches from the old tab to the chosen
 * one, or follows a finger dragged along the bar.
 */
@Composable
private fun Tabs(
    items: List<Triple<Int, Int, String>>,
    tab: Int,
    select: (Int) -> Unit,
    vertical: Boolean,
    drag: PillDrag?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val selectedIndex = items.indexOfFirst { it.first == tab }
    // With pages of its own to move, they say where the pill is; without, it keeps that itself
    val motion = drag?.motion ?: remember { PillMotion().apply { rest(selectedIndex.coerceAtLeast(0).toFloat()) } }
    var dragging by remember { mutableStateOf(false) }
    if (drag == null) {
        // It stays put on a page that has no tab of its own
        LaunchedEffect(selectedIndex, dragging) {
            if (dragging || selectedIndex < 0) return@LaunchedEffect
            val from = motion.position
            if (from != selectedIndex.toFloat()) {
                if (ValueAnimator.areAnimatorsEnabled()) {
                    animate(0f, 1f, animationSpec = pillSpring(0.001f)) { part, _ -> motion.set(from, selectedIndex.toFloat(), part) }
                }
                motion.rest(selectedIndex.toFloat())
            }
        }
    }
    // The tab under the pill is the one lit, also while it is being dragged
    val lit by remember(motion, items.size) { derivedStateOf { motion.position.roundToInt().coerceIn(0, items.size - 1) } }
    // Each tab's place along the bar, as laid out this frame
    val bounds = remember(vertical) { mutableStateMapOf<Int, Rect>() }
    fun rectAt(position: Float): Rect? {
        val first = position.toInt().coerceIn(0, items.size - 2)
        val start = bounds[first] ?: return null
        val end = bounds[first + 1] ?: return null
        return lerp(start, end, position - first)
    }
    val behind = Modifier.drawBehind {
        if (selectedIndex < 0 && !dragging) return@drawBehind
        val start = rectAt(motion.from) ?: return@drawBehind
        val end = rectAt(motion.to) ?: return@drawBehind
        val part = motion.part
        // While dragged it keeps its shape under the finger, with only a little give
        val (near, far) = pillEdges(part, if (vertical) end.top >= start.top else end.left >= start.left)
        val ease = if (dragging) 0.5f else 1f
        val a = part + (near - part) * ease
        val b = part + (far - part) * ease
        if (vertical) {
            val top = start.top + (end.top - start.top) * a
            val bottom = start.bottom + (end.bottom - start.bottom) * b
            drawRoundRect(
                scheme.secondaryContainer, Offset(start.left, top), Size(start.width, bottom - top),
                CornerRadius(minOf(start.width, bottom - top) / 2),
            )
        } else {
            val left = start.left + (end.left - start.left) * a
            val right = start.right + (end.right - start.right) * b
            // Along the bottom the pill is lower than the bar it sits in
            val height = barSize.item.toPx()
            drawRoundRect(
                scheme.secondaryContainer, Offset(left, (size.height - height) / 2), Size(right - left, height),
                CornerRadius(height / 2),
            )
        }
    }
    /** The place along the bar under a finger at [at], between the two nearest tabs' middles. */
    fun placeAt(at: Float): Float {
        val middles = items.indices.map { bounds[it]?.center?.let { c -> if (vertical) c.y else c.x } ?: return motion.position }
        for (i in 0 until middles.size - 1) {
            val part = (at - middles[i]) / (middles[i + 1] - middles[i])
            if (part in 0f..1f) return i + part
        }
        return if (abs(at - middles.first()) < abs(at - middles.last())) 0f else (middles.size - 1).toFloat()
    }
    val chosen by rememberUpdatedState(select)
    val current by rememberUpdatedState(tab)
    val dragged = Modifier.pointerInput(items.size, vertical, drag, motion) {
        val tracker = VelocityTracker()
        var finger = 0f
        var at = 0f
        fun follow(position: Float) {
            at = position
            if (drag != null) {
                drag.move(position)
            } else {
                val first = position.toInt().coerceIn(0, items.size - 2)
                motion.set(first.toFloat(), first + 1f, position - first)
                val near = items[position.roundToInt()].first
                if (near != current) chosen(near)
            }
        }
        fun lift() {
            val step = bounds[1]?.center?.let { second ->
                bounds[0]?.center?.let { first -> if (vertical) second.y - first.y else second.x - first.x }
            }
            val velocity = tracker.calculateVelocity()
            val speed = if (step == null || step == 0f) 0f else (if (vertical) velocity.y else velocity.x) / step
            val to = (at + speed * FLING_REACH).roundToInt().coerceIn(at.toInt(), ceil(at).toInt())
            dragging = false
            if (drag != null) {
                drag.drop(at, speed, to)
            } else if (items[to].first != current) {
                chosen(items[to].first)
            }
        }
        val start: (Offset) -> Unit = {
            tracker.resetTracking()
            finger = if (vertical) it.y else it.x
            dragging = true
            follow(placeAt(finger))
        }
        val move: (PointerInputChange, Float) -> Unit = { change, by ->
            change.consume()
            tracker.addPosition(change.uptimeMillis, change.position)
            finger += by
            follow(placeAt(finger))
        }
        if (vertical) {
            detectVerticalDragGestures(onDragStart = start, onDragEnd = ::lift, onDragCancel = ::lift, onVerticalDrag = move)
        } else {
            detectHorizontalDragGestures(onDragStart = start, onDragEnd = ::lift, onDragCancel = ::lift, onHorizontalDrag = move)
        }
    }
    val item: @Composable (Int) -> Unit = { index ->
        val (id, icon, label) = items[index]
        val content by animateColorAsState(
            if (index == lit && (selectedIndex >= 0 || dragging)) scheme.onSecondaryContainer else scheme.onSurface,
            label = "tabText",
        )
        Surface(
            selected = tab == id,
            onClick = { select(id) },
            modifier = Modifier
                .onPlaced { bounds[index] = Rect(it.positionInParent(), it.size.toSize()) }
                .semantics { role = Role.Tab },
            shape = CircleShape,
            color = Color.Transparent,
            contentColor = content,
        ) {
            if (vertical) RailItem(icon, label, Modifier.size(railWidth() - Dimens.railPad * 2))
            else BarItem(icon, label)
        }
    }
    if (vertical) {
        // The same margin on every side and square items make the highlight a circle that
        // follows the curve of the pill's ends
        Column(
            modifier.fillMaxWidth().padding(Dimens.railPad).then(dragged).then(behind),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { items.indices.forEach { item(it) } }
    } else {
        Row(
            modifier.height(barSize.height).padding(horizontal = Dimens.xs).then(dragged).then(behind),
            verticalAlignment = Alignment.CenterVertically,
        ) { items.indices.forEach { item(it) } }
    }
}

/** Every destination keeps its icon, over its label, so nothing moves as the pill passes. */
@Composable
private fun BarItem(icon: Int, label: String, modifier: Modifier = Modifier) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val tight = width < Dimens.tightBar * fontScale
    Column(
        modifier.height(barSize.item).widthIn(min = Dimens.barItemMin).padding(horizontal = if (tight) Dimens.xs else barSize.pad),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(barSize.icon))
        // The labels grow with the phone's text size only so far: four of them have to share one row
        val style = MaterialTheme.typography.labelSmall
        val shrink = (MAX_BAR_TEXT_SCALE / fontScale).coerceAtMost(1f)
        Text(label, style = style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink), maxLines = 1)
    }
}

private const val MAX_BAR_TEXT_SCALE = 1.15f

/** How far ahead of the finger, in seconds of its speed, a released pill settles. */
private const val FLING_REACH = 0.15f

/** At the side the icon stands over its label, and every destination keeps its icon. */
@Composable
private fun RailItem(icon: Int, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(barSize.icon))
        // Small enough for the longest, "Dashboard", to sit inside the circle
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
internal fun BarClearance() {
    // At the side there is nothing to clear but the system's own bar
    Spacer(Modifier.navigationBarsPadding().height(if (useRail()) Dimens.hair else barSize.clearance))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeScreen(ui: HomeUi, actions: HomeActions, modifier: Modifier = Modifier) {
    // Only while this is the screen in front
    val back = Back(false) { ui.connectOpen = false }.takeIf { ui.tab == 0 && ui.navVisible && ui.connectOpen }
    Surface(modifier.fillMaxSize()) {
        PageSwitch(ui.connectOpen, { if (it) 1 else 0 }, back = back) { connect ->
            // Stays with the readings when the window turns, so they stay where they were scrolled to
            val scroll = rememberScrollState()
            ScrollPage(wide = !connect && ui.vitals.isNotEmpty(), scroll = scroll) { twoPanes ->
                if (connect) ConnectPage(ui, actions) else Dashboard(ui, actions, twoPanes, scroll)
                // Panes leave that room themselves, inside what they scroll
                if (!twoPanes) BarClearance()
            }
        }
    }
}

/** With room for it, what runs the server stands beside what it reports. */
@Composable
private fun ColumnScope.Dashboard(ui: HomeUi, actions: HomeActions, twoPanes: Boolean, scroll: ScrollState) {
    // Each section is movable: turning the phone moves it, and its charts and rings carry on
    val header = remember(ui) {
        movableContentOf { PageHeading(ui.pill, 0) { Header("${ui.version} • Jellyfin ${RuntimeVersions.current.jellyfin}") } }
    }
    val controls = remember(ui, actions) {
        movableContentOf {
            ui.passwordReset?.let { PasswordResetCard(it, actions) }
            StatusCard(ui, actions)
            ui.startup?.let { StartupCard(it) }
            ui.error?.let { ErrorCard(it, actions) }
            if (ui.batteryPrompt) BatteryCard(actions)
        }
    }
    val connect = remember(ui) { movableContentOf { ConnectRow(ui) } }
    val vitals = remember(ui) { movableContentOf { VitalsSection(ui.vitals) } }
    val temperature = remember(ui) {
        movableContentOf { if (ui.vitals.isNotEmpty()) ui.temperatures?.let { TemperatureCard(it) } }
    }
    if (twoPanes) {
        Panes(
            // The readings get the larger share: their cards sit two abreast
            secondShare = Dimens.readingsShare,
            secondScroll = scroll,
            first = {
                header()
                controls()
                connect()
                temperature()
            },
            second = { vitals() },
        )
    } else {
        header()
        controls()
        vitals()
        temperature()
        connect()
    }
}

@Composable
private fun ConnectRow(ui: HomeUi, modifier: Modifier = Modifier) {
    val address = reachable(ui).let { all -> all.firstOrNull { it.label.startsWith("Wi") } ?: all.firstOrNull() }
    Group(modifier) {
        NavRow(
            Icons.Filled.Phone, "Connect another device", address?.value ?: "Addresses and account",
            onClick = { ui.connectOpen = true },
        )
    }
}

/** 192.0.0.x is the phone's own stand-in address on mobile data; no other device can reach it. */
private fun reachable(ui: HomeUi) = ui.endpoints.filterNot { it.value.startsWith("192.0.0.") }

@Composable
private fun ColumnScope.ConnectPage(ui: HomeUi, actions: HomeActions) {
    PageTitle("Connect a device") { ui.connectOpen = false }
    SectionCard {
        reachable(ui).forEach { EndpointRow(it, actions) }
        ui.account?.let { EndpointRow(it, actions) }
    }
}

@Composable
private fun TemperatureCard(temperatures: Temperatures, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
            Text("Battery temperature", style = MaterialTheme.typography.titleMedium)
            LineChart(
                series = listOf(ChartSeries("°C", temperatures.celsius)),
                xValues = temperatures.minutesAgo.map { -it },
                xFormatter = { if (it > -0.5f) "now" else "${-it.roundToInt()} min ago" },
                showMarkers = false,
                valueFormatter = { "${it.roundToInt()} °C" },
                goal = temperatures.limit?.let { Goal(it, "Limit") },
                height = Dimens.chart,
            )
        }
    }
}

@Composable
private fun BatteryCard(actions: HomeActions, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Row(Modifier.padding(Dimens.l), verticalAlignment = Alignment.CenterVertically) {
            Text("Android may stop the server", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Button(onClick = actions::grantBattery) { Text("Allow") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header(version: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = Dimens.s), verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(R.drawable.ic_pocketfin_logo),
            contentDescription = null,
            modifier = Modifier.size(Dimens.logo),
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
        )
        Column(Modifier.padding(start = Dimens.m)) {
            Text("Pocketfin", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                version,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun statusMark(status: ServerStatus) = when (status) {
    ServerStatus.RUNNING -> Status.Live
    ServerStatus.STARTING, ServerStatus.STOPPING -> Status.Warn
    ServerStatus.FAILED -> Status.Error
    ServerStatus.STOPPED -> Status.Off
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusCard(ui: HomeUi, actions: HomeActions, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when (ui.status) {
            ServerStatus.RUNNING -> scheme.primaryContainer
            ServerStatus.STARTING, ServerStatus.STOPPING -> scheme.secondaryContainer
            ServerStatus.FAILED -> scheme.errorContainer
            ServerStatus.STOPPED -> scheme.surfaceContainerHigh
        },
        label = "status",
    )
    Surface(
        modifier.fillMaxWidth(),
        color = container,
        contentColor = when (ui.status) {
            ServerStatus.RUNNING -> scheme.onPrimaryContainer
            ServerStatus.STARTING, ServerStatus.STOPPING -> scheme.onSecondaryContainer
            ServerStatus.FAILED -> scheme.onErrorContainer
            ServerStatus.STOPPED -> scheme.onSurface
        },
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(ui.status, label = "badge") { status ->
                when (status) {
                    ServerStatus.STARTING, ServerStatus.STOPPING ->
                        LoadingIndicator(Modifier.size(Dimens.statusBadge))
                    ServerStatus.RUNNING -> Badge(
                        MaterialShapes.Cookie9Sided.toShape(), scheme.tertiaryContainer,
                        scheme.onTertiaryContainer, Icons.Filled.CheckCircle,
                    )
                    ServerStatus.FAILED -> Badge(
                        MaterialShapes.SoftBurst.toShape(), scheme.error, scheme.onError, Icons.Filled.Warning,
                    )
                    ServerStatus.STOPPED -> Badge(
                        MaterialShapes.Circle.toShape(), scheme.surfaceContainerHighest,
                        scheme.onSurfaceVariant, Icons.Filled.PlayArrow,
                    )
                }
            }
            Column(Modifier.padding(start = Dimens.l)) {
                Text(ui.statusTitle, style = MaterialTheme.typography.headlineSmallEmphasized)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.xs),
                ) {
                    // The title says the state, so the dot needs no words of its own
                    val mark = statusMark(ui.status)
                    RestingPulse(mark) { StatusDot(mark, contentDescription = null) }
                    Text(
                        if (ui.status == ServerStatus.RUNNING && ui.uptime.isNotEmpty()) "Up ${ui.uptime}"
                        else "Jellyfin on this phone",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        ServerButtons(ui, actions)
        }
    }
}

@Composable
private fun Badge(shape: Shape, color: Color, content: Color, icon: ImageVector, modifier: Modifier = Modifier) {
    Surface(modifier.size(Dimens.statusBadge), shape = shape, color = color, contentColor = content) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(Dimens.statusGlyph))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerButtons(ui: HomeUi, actions: HomeActions, modifier: Modifier = Modifier) {
    Column(modifier.animateSizeInPlace(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        val big = Modifier.fillMaxWidth().heightIn(min = Dimens.primaryButton)
        // Watching happens in Jellyfin's web page; without the web client there is nothing to open
        if (ui.openVisible) {
            if (!ui.openReady) {
                Text("Starting web page…", style = MaterialTheme.typography.titleMedium)
            } else if (ui.webClientOn) {
                Button(onClick = actions::openJellyfin, shapes = ButtonDefaults.shapes(), modifier = big) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(Dimens.icon))
                    Text("Open Jellyfin", Modifier.padding(start = Dimens.s), style = MaterialTheme.typography.titleMediumEmphasized)
                }
            }
        } else {
            Button(onClick = actions::startServer, shapes = ButtonDefaults.shapes(), modifier = big, enabled = ui.startEnabled) {
                Text(ui.startLabel, style = MaterialTheme.typography.titleLargeEmphasized)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            val half = Modifier.weight(1f).heightIn(min = Dimens.button)
            FilledTonalButton(onClick = actions::restartServer, shapes = ButtonDefaults.shapes(), modifier = half, enabled = ui.restartEnabled) {
                Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(Dimens.icon))
                Text("Restart", Modifier.padding(start = Dimens.s))
            }
            Button(
                onClick = actions::stopServer,
                shapes = ButtonDefaults.shapes(),
                modifier = half,
                enabled = ui.stopEnabled,
                // The dark theme's error colour is a pale pink; its container is the red
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.run { if (ui.dark) errorContainer else error },
                    contentColor = MaterialTheme.colorScheme.run { if (ui.dark) onErrorContainer else onError },
                ),
            ) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = null, Modifier.size(Dimens.icon))
                Text("Stop", Modifier.padding(start = Dimens.s))
            }
        }
        ui.resetCrashLabel?.let {
            Button(
                onClick = actions::resetCrashLoop,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(it) }
        }
        AnimatedVisibility(ui.reinstallVisible) {
            TextButton(onClick = actions::reinstallRuntime, modifier = Modifier.fillMaxWidth(), enabled = ui.reinstallEnabled) {
                Text("Reinstall runtime")
            }
        }
    }
}

@Composable
internal fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s), content = content)
    }
}

@Composable
private fun EndpointRow(endpoint: Endpoint, actions: HomeActions, modifier: Modifier = Modifier) {
    ListItem(
        headlineContent = {
            Text(endpoint.value, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        overlineContent = { Text(endpoint.label) },
        trailingContent = endpoint.copyText?.let { text ->
            {
                IconButton(onClick = { actions.copy(endpoint.label, text) }) {
                    Icon(painterResource(R.drawable.ic_copy), "Copy ${endpoint.label}", Modifier.size(Dimens.icon))
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StartupCard(startup: Startup, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text(startup.title, style = MaterialTheme.typography.titleMediumEmphasized)
        if (startup.finished) {
            LinearWavyProgressIndicator(progress = { 1f }, Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
        startup.steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(Dimens.icon), contentAlignment = Alignment.Center) {
                    if (step.done) {
                        Icon(Icons.Filled.CheckCircle, "Done", tint = MaterialTheme.colorScheme.tertiary)
                    } else if (step.active) {
                        CircularWavyProgressIndicator(Modifier.size(Dimens.icon))
                    }
                }
                Text(
                    step.label,
                    Modifier.padding(start = Dimens.s),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (step.done || step.active) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ErrorCard(error: ErrorReport, actions: HomeActions, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
            Text(error.category, style = MaterialTheme.typography.labelLargeEmphasized)
            Text(error.what, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(error.why, style = MaterialTheme.typography.bodyMedium)
            Text(error.fix, style = MaterialTheme.typography.bodyMedium)
            Text(
                error.raw,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                if (error.storageFull) {
                    Button(onClick = actions::clearCache) { Text("Clear cache") }
                    OutlinedButton(onClick = actions::openStorageSettings) { Text("Storage settings") }
                }
                FilledTonalButton(onClick = actions::copyDiagnostics) { Text("Copy diagnostics") }
                TextButton(onClick = actions::dismissError) { Text("Dismiss") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PasswordResetCard(reset: PasswordReset, actions: HomeActions, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text("Password reset requested for ${reset.user}", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(reset.pin, style = MaterialTheme.typography.displaySmallEmphasized, fontFamily = FontFamily.Monospace)
        Text(reset.expires, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.size(Dimens.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            Button(onClick = { actions.copy("Reset PIN", reset.pin) }) { Text("Copy PIN") }
            FilledTonalButton(onClick = actions::openPasswordResetPage) { Text("Open reset page") }
            TextButton(onClick = actions::dismissPasswordReset) { Text("Dismiss") }
        }
    }
}
