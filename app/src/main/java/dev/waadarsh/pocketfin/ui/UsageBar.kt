package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.waadarsh.expressivecharts.Bullet
import io.github.waadarsh.expressivecharts.BulletChart
import kotlin.math.roundToInt

/** How full a drive is, as a bar. [fraction] runs from 0 to 1. */
@Composable
internal fun UsageBar(fraction: Float, modifier: Modifier = Modifier) {
    BulletChart(
        listOf(Bullet("Used", fraction * 100f, max = 100f)),
        modifier,
        valueFormatter = { "${it.roundToInt()}%" },
    )
}
