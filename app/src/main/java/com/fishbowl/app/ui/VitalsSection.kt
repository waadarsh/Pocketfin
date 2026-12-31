package com.fishbowl.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.termux.R
import io.github.waadarsh.expressivecharts.ChartSeries
import io.github.waadarsh.expressivecharts.GaugeChart
import io.github.waadarsh.expressivecharts.Goal
import io.github.waadarsh.expressivecharts.LineChart
import io.github.waadarsh.expressivecharts.RollingNumber
import io.github.waadarsh.expressivecharts.Sparkline
import java.util.Locale
import kotlin.math.roundToInt

/** Phone and server vitals as a two-column grid of tonal cards. Hidden until the first reading. */
@Composable
internal fun VitalsSection(cards: List<VitalCard>, modifier: Modifier = Modifier, title: String = "Vitals") {
    if (cards.isEmpty()) return
    Column(modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = Dimens.xs, top = Dimens.s),
        )
        cards.filter { it.live == null }.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                pair.forEach { VitalTile(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        cards.forEach { card -> card.live?.let { ConversionCard(card, it, Modifier.fillMaxWidth()) } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VitalTile(card: VitalCard, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(Dimens.vitalRing), contentAlignment = Alignment.Center) {
                    val progress = card.progress
                    if (progress != null) {
                        GaugeChart(
                            value = progress,
                            range = 0f..1f,
                            valueLabel = "",
                            wavy = false,
                            height = Dimens.vitalRing,
                        )
                    } else {
                        Surface(
                            Modifier.size(Dimens.vitalRing),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = scheme.surfaceContainerHighest,
                        ) {}
                    }
                    Icon(
                        painterResource(iconFor(card.id)),
                        contentDescription = null,
                        modifier = Modifier.size(Dimens.vitalGlyph),
                        tint = scheme.primary,
                    )
                }
                Text(
                    card.label,
                    modifier = Modifier.padding(start = Dimens.s),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Value(card)
            if (card.trend.size > 1) {
                Sparkline(card.trend, Modifier.fillMaxWidth().height(Dimens.l * 2))
            }
            Text(
                card.sub,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConversionCard(card: VitalCard, live: Conversion, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val slow = !live.ahead && live.speed != null && live.speed < 1f
    Surface(
        modifier,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(iconFor(card.id)),
                    contentDescription = null,
                    modifier = Modifier.size(Dimens.vitalGlyph),
                    tint = scheme.primary,
                )
                Text(
                    card.label,
                    modifier = Modifier.padding(start = Dimens.s).weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Surface(
                    color = if (slow) scheme.errorContainer else scheme.secondaryContainer,
                    contentColor = if (slow) scheme.onErrorContainer else scheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Text(
                        when {
                            live.speed == null -> "Starting"
                            live.ahead -> "Ahead of the player"
                            slow -> "Will pause to load"
                            else -> "Keeping up"
                        },
                        Modifier.padding(horizontal = Dimens.s, vertical = Dimens.xs),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (live.history.size > 2) {
                LineChart(
                    series = listOf(ChartSeries("Speed", live.history)),
                    xValues = live.history.indices.map { (it - live.history.lastIndex) * SECONDS_PER_SAMPLE },
                    xFormatter = { if (it > -1f) "now" else "${-it.roundToInt()} s ago" },
                    showMarkers = false,
                    valueFormatter = { String.format(Locale.US, "%.1f×", it) },
                    goal = Goal(1f, "1× real time"),
                    height = Dimens.chart,
                )
            } else {
                // The chart shows the newest speed itself, in large figures
                Text(card.value, style = MaterialTheme.typography.headlineMediumEmphasized)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Fact(live.source, "source")
                Fact(live.output, "sending")
                Fact(live.celsius?.let { String.format(Locale.US, "%.1f °C", it) } ?: "—", "battery")
            }
        }
    }
}

@Composable
private fun Fact(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How often Home reads the vitals. */
private const val SECONDS_PER_SAMPLE = 2f

/** The readings that change from moment to moment; their digits roll to the new value. */
private val ROLLING = setOf("cpu", "memory", "temperature")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Value(card: VitalCard, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.headlineSmallEmphasized
    if (card.id in ROLLING) {
        RollingNumber(card.value, modifier, style = style, color = MaterialTheme.colorScheme.onSurface)
    } else {
        // The rolling digits keep a margin above and below; the same here keeps the cards level
        val margin = with(LocalDensity.current) { (style.fontSize.toPx() * ROLL_MARGIN).toDp() }
        Text(
            card.value,
            modifier.padding(vertical = margin),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val ROLL_MARGIN = 0.15f

private fun iconFor(id: String): Int = when (id) {
    "battery" -> R.drawable.ic_vital_battery
    "temperature" -> R.drawable.ic_vital_temperature
    "cpu" -> R.drawable.ic_vital_cpu
    "memory" -> R.drawable.ic_vital_memory
    "storage" -> R.drawable.ic_vital_storage
    "network" -> R.drawable.ic_vital_network
    "streams" -> R.drawable.ic_vital_streams
    "tasks" -> R.drawable.ic_activity
    "users" -> R.drawable.ic_users
    else -> R.drawable.ic_vital_chip
}
