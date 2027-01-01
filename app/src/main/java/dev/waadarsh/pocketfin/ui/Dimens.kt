package dev.waadarsh.pocketfin.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    val posterWidth = 128.dp
    val posterHeight = 192.dp
    val chart = 140.dp
    /** Tall enough for the chart library to put four divisions on the value axis. */
    val chartTall = 180.dp
    val vitalRing = 40.dp
    val vitalGlyph = 20.dp
    val skeletonRow = 72.dp
    val skeletonTile = 128.dp
    val contentMax = 640.dp
    /** The widest a page of two columns gets. */
    val contentWide = 1040.dp
    /** Window width from which the destinations stand at the side. */
    val railFrom = 600.dp
    /** Page width from which there is room for two columns. */
    val twoPanesFrom = 600.dp
    /** A window lower than this has little height for a log under its controls. */
    val shortWindow = 600.dp
    val logBesideFrom = 840.dp
    val shortLog = 280.dp
    /** Below this width the pill's chosen tab goes without its icon, to keep every label whole. */
    val tightBar = 340.dp
    val rail = 80.dp
    /** The margin round the highlight in the side pill, and the play button's arrow beside it. */
    val railPad = 6.dp
    val railGlyph = 32.dp
    /** The narrowest a destination in the bottom pill gets. */
    val barItemMin = 64.dp
    /** The narrowest a vitals tile, a headline number and a card with rows of its own may get. */
    val tileMin = 150.dp
    /** The narrowest a console tile on Home may get: four across on a phone held upright. */
    /** How wide Home's readings are beside its controls, as a share of them. */
    const val readingsShare = 1.25f
    val statMin = 140.dp
    val cardMin = 320.dp
    /** The corners of the chart library's StatGroup. */
    val statCorner = 20.dp

    val barShadow = 6.dp
    val rim = 1.dp
    val navBadge = 40.dp
    /** How far from the end the log may be and still follow new lines. */
    val followSlack = 140.dp
}

/** The floating bar's measures. */
internal class BarSize(val height: Dp, val item: Dp, val icon: Dp, val glyph: Dp, val pad: Dp) {
    /** Room left under a page so its last row can scroll clear of the floating bar. */
    val clearance = height + 24.dp
}

internal val barSize = BarSize(height = 60.dp, item = 48.dp, icon = 20.dp, glyph = 28.dp, pad = 12.dp)
