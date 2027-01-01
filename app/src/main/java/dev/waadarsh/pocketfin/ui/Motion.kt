package dev.waadarsh.pocketfin.ui

import android.animation.ValueAnimator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Where back leads from the page shown, and how to go there. */
internal class Back<T>(val to: T, val go: () -> Unit)

/**
 * Pages that open and close. A deeper page comes in from the end, and leaving it reverses that;
 * with [tabs], the pages stand side by side and slide as one strip, on the spring the pill uses.
 * With [upright] too, the strip is a column, matching a pill at the side: the next tab comes up
 * from below, and going back it comes down from above.
 *
 * While a back gesture is held, the page [back] leads to lies underneath and the current one moves
 * aside under the finger; letting go finishes or undoes it. Compose takes the phone's "Remove
 * animations" into account by itself, and the gesture then moves nothing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> PageSwitch(
    target: T,
    depth: (T) -> Int,
    modifier: Modifier = Modifier,
    back: Back<T>? = null,
    tabs: Boolean = false,
    upright: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    val move = if (tabs) pillSpring(IntOffset(1, 1)) else MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val state = remember { SeekableTransitionState(target) }
    val transition = rememberTransition(state, label = "page")
    val pages = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val backNow = rememberUpdatedState(back)
    // 1 while a gesture from the left edge is in charge, -1 from the right, otherwise 0
    var swipe by remember { mutableIntStateOf(0) }

    PredictiveBackHandler(back != null) { events ->
        val to = backNow.value ?: return@PredictiveBackHandler
        try {
            events.collect {
                if (ValueAnimator.areAnimatorsEnabled()) {
                    swipe = if (it.swipeEdge == BackEventCompat.EDGE_RIGHT) -1 else 1
                    state.seekTo(it.progress * BACK_REACH, to.to)
                }
            }
            to.go()
        } catch (cancelled: CancellationException) {
            // A cancelled gesture cancels this block, so the way back runs on its own
            scope.launch {
                val from = state.fraction
                if (from > 0f) {
                    animate(from, 0f, animationSpec = tween((from * BACK_MILLIS).toInt())) { value, _ ->
                        scope.launch { if (value > 0f) state.seekTo(value) }
                    }
                }
                state.snapTo(state.currentState)
                swipe = 0
            }
            throw cancelled
        }
    }

    LaunchedEffect(target) {
        val left = state.currentState
        state.animateTo(target)
        swipe = 0
        // A page left by going back starts at its top the next time
        if (depth(left) > depth(target)) pages.removeState(keyOf(left))
    }

    transition.AnimatedContent(
        // Shows around a page that is moving
        modifier.background(MaterialTheme.colorScheme.surface),
        transitionSpec = {
            val deeper = depth(targetState) >= depth(initialState)
            val way = if (deeper) 1 else -1
            val edge = swipe
            val change: ContentTransform = when {
                edge != 0 && !deeper && tabs && upright -> {
                    val slide = tween<IntOffset>(BACK_MILLIS, easing = LinearEasing)
                    val dim = tween<Float>(BACK_MILLIS, easing = LinearEasing)
                    (slideInVertically(slide) { -it / BEHIND_SHIFT } + fadeIn(dim, BEHIND_ALPHA)) togetherWith
                        (slideOutVertically(slide) { it } + scaleOut(dim, BACK_SCALE))
                }
                edge != 0 && !deeper -> {
                    // Even speed, so that the page keeps step with the finger
                    val slide = tween<IntOffset>(BACK_MILLIS, easing = LinearEasing)
                    val dim = tween<Float>(BACK_MILLIS, easing = LinearEasing)
                    (slideInHorizontally(slide) { -edge * it / BEHIND_SHIFT } + fadeIn(dim, BEHIND_ALPHA)) togetherWith
                        (slideOutHorizontally(slide) { edge * it } + scaleOut(dim, BACK_SCALE))
                }
                tabs && upright -> slideInVertically(move) { way * it } togetherWith slideOutVertically(move) { -way * it }
                tabs -> slideInHorizontally(move) { way * it } togetherWith slideOutHorizontally(move) { -way * it }
                else -> (slideInHorizontally(move) { way * it / PAGE_SHIFT } + fadeIn(fade)) togetherWith
                    (slideOutHorizontally(move) { -way * it / PAGE_SHIFT } + fadeOut(fade))
            }
            // The deeper page is the one on top, whichever way it is going
            change.apply { targetContentZIndex = depth(targetState).toFloat() }
        },
    ) { page ->
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(if (swipe != 0) Dimens.xl else 0.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            pages.SaveableStateProvider(keyOf(page)) { content(page) }
        }
    }
}

private fun keyOf(page: Any?): Any = page ?: "root"

/** How far of the whole way a gesture held to its end takes the page. */
internal const val BACK_REACH = 0.5f

/** The page's size once it has left, and the page underneath before it arrives. */
internal const val BACK_SCALE = 0.85f
internal const val BEHIND_ALPHA = 0.6f
internal const val BEHIND_SHIFT = 4

private const val BACK_MILLIS = 300
private const val PAGE_SHIFT = 5
