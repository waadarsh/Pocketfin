package com.fishbowl.app.ui

import android.animation.ValueAnimator
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch

/**
 * Back that the page follows: it shrinks a little under the finger, then closes, or grows back if
 * the gesture is let go. Stays still when the phone's "Remove animations" is on. Gives the modifier
 * that draws this; apply it to the page.
 */
@Composable
internal fun backGesture(enabled: Boolean, onBack: () -> Unit): Modifier {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val back = rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { events ->
        var finished = false
        try {
            events.collect { if (ValueAnimator.areAnimatorsEnabled()) progress.snapTo(it.progress) }
            finished = true
            back.value()
        } finally {
            // A cancelled gesture cancels this block, so the way back runs on its own
            scope.launch { if (finished) progress.snapTo(0f) else progress.animateTo(0f) }
        }
    }
    return Modifier.graphicsLayer {
        val scale = 1f - BACK_SHRINK * progress.value
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Pages that open and close: a deeper page comes in from the end, and leaving it reverses that.
 * Compose takes the phone's "Remove animations" into account by itself.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> PageSwitch(target: T, depth: (T) -> Int, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val move = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(
        target,
        modifier,
        transitionSpec = {
            val way = if (depth(targetState) >= depth(initialState)) 1 else -1
            (slideInHorizontally(move) { way * it / PAGE_SHIFT } + fadeIn(fade)) togetherWith
                (slideOutHorizontally(move) { -way * it / PAGE_SHIFT } + fadeOut(fade))
        },
        label = "page",
    ) { content(it) }
}

private const val BACK_SHRINK = 0.1f
private const val PAGE_SHIFT = 5
