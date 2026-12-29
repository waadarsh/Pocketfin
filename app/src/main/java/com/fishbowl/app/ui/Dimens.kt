package com.fishbowl.app.ui

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The only place raw sizes are written down. Everything else in the Compose screens uses these. */
internal object Dimens {
    val hair = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp

    val logo = 40.dp
    val icon = 20.dp
    val statusBadge = 56.dp
    val statusGlyph = 28.dp
    val successBadge = 96.dp
    val successGlyph = 48.dp
    val primaryButton = 72.dp
    val button = 56.dp
    val chart = 140.dp
    val vitalRing = 40.dp
    val vitalGlyph = 20.dp
    val skeletonRow = 72.dp
    val skeletonTile = 128.dp
    val contentMax = 640.dp

    val barShadow = 6.dp
    val rim = 1.dp
    val navBadge = 40.dp
    /** How far from the end the log may be and still follow new lines. */
    val followSlack = 140.dp
}

/** The floating bar's measures: larger in landscape, where there is width to spare. */
internal class BarSize(val height: Dp, val item: Dp, val icon: Dp, val glyph: Dp, val pad: Dp) {
    /** Room left under a page so its last row can scroll clear of the floating bar. */
    val clearance = height + 24.dp
}

private val PortraitBar = BarSize(height = 60.dp, item = 48.dp, icon = 20.dp, glyph = 28.dp, pad = 12.dp)
private val LandscapeBar = BarSize(height = 76.dp, item = 62.dp, icon = 28.dp, glyph = 38.dp, pad = 24.dp)

@Composable
internal fun barSize(): BarSize =
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) LandscapeBar else PortraitBar

/** The bar's labels, grown along with it. */
@Composable
internal fun barLabel(): TextStyle = MaterialTheme.typography.run {
    if (barSize() === LandscapeBar) titleMedium.copy(fontSize = 18.sp) else titleSmall
}
