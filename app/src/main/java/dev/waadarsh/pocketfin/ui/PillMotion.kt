package dev.waadarsh.pocketfin.ui

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.pow
import kotlin.math.roundToInt

/** The spring the pill and the pages share: a soft start and next to no bounce. */
internal fun <T> pillSpring(threshold: T? = null) = spring(dampingRatio = 0.86f, stiffness = 300f, visibilityThreshold = threshold)

/**
 * Where the pill is on its way from one destination to another, counted in places along the bar.
 * Whatever moves it (a tap, a drag, the pages) writes here, so that all of it moves as one.
 */
class PillMotion {
    var from by mutableFloatStateOf(0f)
        private set
    var to by mutableFloatStateOf(0f)
        private set
    var part by mutableFloatStateOf(1f)
        private set
    /** Whether the pages themselves are moving, and the headings are to stay where they are. */
    var paging by mutableStateOf(false)
        private set

    val position: Float get() = from + (to - from) * part

    fun set(from: Float, to: Float, part: Float, paging: Boolean = false) {
        this.from = from
        this.to = to
        this.part = part
        this.paging = paging && from != to
    }

    fun rest(at: Float) = set(at, at, 1f)

    internal class Heading(val at: Offset, val width: Int, val content: @Composable () -> Unit)

    /** Each page's heading, by its place along the bar. */
    internal val headings = mutableStateMapOf<Int, Heading>()
}

/** How far along the edge that goes first is, and the one that follows; their gap is the stretch. */
internal fun pillEdges(part: Float, forward: Boolean): Pair<Float, Float> {
    if (part <= 0f || part >= 1f) return part to part
    val lead = 1f - (1f - part).pow(STRETCH)
    val trail = part.pow(STRETCH)
    // The first value is the start side's edge, the second the end side's
    return if (forward) trail to lead else lead to trail
}

private const val STRETCH = 1.7f

/** A page's heading: it stays put and fades while the pages slide beneath it. */
@Composable
internal fun PageHeading(motion: PillMotion?, place: Int, content: @Composable () -> Unit) {
    if (motion == null) return content()
    var at by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableStateOf(0) }
    // Read here, in composition: reads inside the effect alone would not bring it round again
    val heading = if (width > 0) PillMotion.Heading(at, width, content) else null
    SideEffect { if (heading != null) motion.headings[place] = heading }
    DisposableEffect(motion, place) { onDispose { motion.headings.remove(place) } }
    Box(
        Modifier
            .onGloballyPositioned {
                at = it.positionInRoot()
                width = it.size.width
            }
            .graphicsLayer { alpha = if (motion.paging) 0f else 1f },
    ) { content() }
}

/** Draws the two headings over the moving pages, the old one fading out before the new one shows. */
@Composable
internal fun MovingHeadings(motion: PillMotion) {
    if (!motion.paging) return
    val places = listOf(motion.from.roundToInt() to true, motion.to.roundToInt() to false)
    places.forEach { (place, leaving) ->
        val heading = motion.headings[place] ?: return@forEach
        val width = with(LocalDensity.current) { heading.width.toDp() }
        Box(
            Modifier
                .offset { IntOffset(heading.at.x.roundToInt(), heading.at.y.roundToInt()) }
                .width(width)
                .graphicsLayer {
                    val part = motion.part
                    alpha = (if (leaving) 1f - 2f * part else 2f * part - 1f).coerceIn(0f, 1f)
                }
                .clearAndSetSemantics {},
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { heading.content() }
        }
    }
}
