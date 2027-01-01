package dev.waadarsh.pocketfin.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.waadarsh.expressivecharts.Stat
import io.github.waadarsh.expressivecharts.StatGroup

/**
 * Whether the window is wide enough (a phone on its side, a tablet) for the destinations to stand
 * at the side, where they take width there is to spare and leave the height to the page.
 */
@Composable
internal fun useRail(): Boolean = isRailWidth(LocalWindowInfo.current.containerSize.width, LocalDensity.current.density)

/** The same question for code that only has the window's width in pixels. */
internal fun isRailWidth(pixels: Int, density: Float): Boolean = pixels / density >= Dimens.railFrom.value

/** The rail's width, which grows with the text so that its labels keep fitting. */
@Composable
internal fun railWidth(): Dp = Dimens.rail * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

/** Keeps a page clear of the status bar, a cutout, side system bars and, if it has them, the rail. */
@Composable
internal fun Modifier.pageInsets(destinations: Boolean = true): Modifier {
    val rail = if (destinations && useRail()) railWidth() + Dimens.s else 0.dp
    return windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .statusBarsPadding()
        .padding(start = rail)
}

/**
 * A page of cards, centred and no wider than reads well. [content] is told whether the window has
 * room for two columns; a page that is one list passes [wide] false. With [panes], such a page
 * holds [Panes], which scroll by themselves; otherwise the page scrolls as a whole.
 */
@Composable
internal fun ScrollPage(
    modifier: Modifier = Modifier,
    wide: Boolean = true,
    panes: Boolean = true,
    scroll: ScrollState = rememberScrollState(),
    destinations: Boolean = true,
    content: @Composable ColumnScope.(twoPanes: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize().pageInsets(destinations)) {
        val two = wide && maxWidth >= Dimens.twoPanesFrom
        Box(
            Modifier.fillMaxSize().then(if (two && panes) Modifier else Modifier.verticalScroll(scroll)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = if (two) Dimens.contentWide else Dimens.contentMax)
                    .fillMaxWidth()
                    .padding(start = Dimens.l, top = Dimens.l, end = Dimens.l, bottom = if (two && panes) 0.dp else Dimens.l),
                verticalArrangement = Arrangement.spacedBy(Dimens.s),
            ) { content(two) }
        }
    }
}

/**
 * Two columns of cards side by side in what is left of the page. Each scrolls on its own, so
 * scrolling down the longer one never leaves half the window empty.
 */
@Composable
internal fun ColumnScope.Panes(
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    secondShare: Float = 1f,
    firstScroll: ScrollState = rememberScrollState(),
    secondScroll: ScrollState = rememberScrollState(),
) {
    Row(modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(Dimens.l)) {
        Pane(firstScroll, Modifier.weight(1f), first)
        Pane(secondScroll, Modifier.weight(secondShare), second)
    }
}

@Composable
private fun Pane(scroll: ScrollState, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        // The space for the system's bar scrolls with the cards, which show behind it
        modifier.fillMaxHeight().verticalScroll(scroll).navigationBarsPadding()
            .padding(bottom = Dimens.l),
        verticalArrangement = Arrangement.spacedBy(Dimens.s),
        content = content,
    )
}

/**
 * How many cards go in each row when [count] cards have room for [columns] across. The rows are as
 * even as can be, so four cards with room for three make two rows of two and not three and one.
 */
internal fun rowSizes(count: Int, columns: Int): List<Int> {
    if (count <= 0) return emptyList()
    val across = columns.coerceAtLeast(1)
    val rows = (count + across - 1) / across
    return List(rows) { count / rows + if (it < count % rows) 1 else 0 }
}

/**
 * Cards in as many columns as fit, none narrower than [minWidth] (which grows with the text size).
 * Every row is filled to the full width, so no hole is left beside a lone card. With [level], the
 * cards of a row are as tall as the tallest one; content that cannot be asked its height in
 * advance (a table, a stepper) needs [level] false.
 */
@Composable
internal fun CardGrid(
    minWidth: Dp,
    modifier: Modifier = Modifier,
    gap: Dp = Dimens.s,
    level: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Layout(content, modifier.fillMaxWidth()) { cards, constraints ->
        val width = constraints.maxWidth
        val space = gap.roundToPx()
        val columns = (width + space) / ((minWidth * scale).roundToPx() + space)
        var next = 0
        val rows = rowSizes(cards.size, columns).map { size ->
            val row = cards.subList(next, next + size)
            next += size
            val free = width - space * (size - 1)
            // The pixels that do not divide evenly go to the first cards
            val widths = List(size) { free / size + if (it < free % size) 1 else 0 }
            val height = if (level) row.indices.maxOf { row[it].minIntrinsicHeight(widths[it]) } else null
            row.mapIndexed { i, card ->
                card.measure(
                    if (height != null) Constraints.fixed(widths[i], height)
                    else Constraints(minWidth = widths[i], maxWidth = widths[i]),
                )
            }
        }
        val heights = rows.map { row -> row.maxOf { it.height } }
        layout(width, heights.sum() + space * (rows.size - 1).coerceAtLeast(0)) {
            var y = 0
            rows.forEachIndexed { index, row ->
                var x = 0
                row.forEach {
                    it.placeRelative(x, y)
                    x += it.width + space
                }
                y += heights[index] + space
            }
        }
    }
}

/**
 * The headline numbers as one joined block. The library's own StatGroup has a fixed two columns and
 * leaves a gap after an odd one, so each number is its own group here, laid out by [CardGrid].
 */
@Composable
internal fun StatGrid(stats: List<Stat>, modifier: Modifier = Modifier) {
    CardGrid(Dimens.statMin, modifier.clip(RoundedCornerShape(Dimens.statCorner)), gap = Dimens.hair) {
        stats.forEach {
            Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                StatGroup(listOf(it), columns = 1)
            }
        }
    }
}

/**
 * Animates a change of the content's own size, but not one that comes with the window turning or
 * being resized: then everything takes its new place at once, with nothing trailing behind.
 */
@Composable
internal fun Modifier.animateSizeInPlace(): Modifier {
    val window = LocalWindowInfo.current.containerSize
    var settled by remember { mutableStateOf(window) }
    LaunchedEffect(window) {
        delay(RESIZE_SETTLE_MILLIS)
        settled = window
    }
    val spec: FiniteAnimationSpec<IntSize> =
        if (settled == window) spring(stiffness = Spring.StiffnessMediumLow) else snap()
    return animateContentSize(spec)
}

private const val RESIZE_SETTLE_MILLIS = 500L
