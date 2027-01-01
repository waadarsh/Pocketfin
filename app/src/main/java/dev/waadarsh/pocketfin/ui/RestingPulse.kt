package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.waadarsh.expressivecharts.LocalChartAnimations
import io.github.waadarsh.expressivecharts.Status
import kotlinx.coroutines.delay

private const val PULSE_MS = 6_000L

/**
 * A live status mark pulses for as long as it is shown, and that redraws the window at the screen's
 * full rate. Here it pulses when the status appears, then rests as a ringed dot.
 */
@Composable
internal fun RestingPulse(status: Status, content: @Composable () -> Unit) {
    var pulsing by remember(status) { mutableStateOf(true) }
    LaunchedEffect(status) {
        pulsing = true
        delay(PULSE_MS)
        pulsing = false
    }
    CompositionLocalProvider(LocalChartAnimations provides (LocalChartAnimations.current && pulsing), content = content)
}
