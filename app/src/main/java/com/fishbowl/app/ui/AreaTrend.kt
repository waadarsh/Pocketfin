package com.fishbowl.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

/**
 * A small smooth area chart for a card: no axes or dots. Readings run from 0 to 1 and are drawn from
 * zero, so the filled part shows how much, not only which way it moved.
 */
@Composable
internal fun AreaTrend(values: List<Float>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val clean = values.filter { it.isFinite() }.map { it.coerceIn(0f, 1f) }
    if (clean.size < 2) return
    val description = "Trend from ${(clean.first() * 100).roundToInt()}% to ${(clean.last() * 100).roundToInt()}%"
    Canvas(modifier.semantics { contentDescription = description }) {
        val line = Dimens.trendLine.toPx()
        val top = line / 2
        val tall = size.height - line
        val step = size.width / (clean.size - 1)
        val points = clean.mapIndexed { i, v -> Offset(step * i, top + tall * (1 - v)) }
        val curve = Path().apply {
            moveTo(points[0].x, points[0].y)
            // Level at each reading, so the curve never goes past one
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                cubicTo(a.x + step / 2, a.y, b.x - step / 2, b.y, b.x, b.y)
            }
        }
        val area = Path().apply {
            addPath(curve)
            lineTo(points.last().x, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(curve, color, style = Stroke(line, cap = StrokeCap.Round))
    }
}
