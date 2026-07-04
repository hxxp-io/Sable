package com.hxxp.sable.ui.weight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.hxxp.sable.domain.weight.WeightPoint

/**
 * A simple, honest line chart of weight over time (Task 5). X is real calendar time (epoch-day), so
 * gaps between sparse entries are shown truthfully rather than evenly spaced. Y auto-scales to the
 * logged range with a little headroom. One point renders as a single dot. All colour is from
 * `MaterialTheme.colorScheme` roles (theme/contrast-safe); the whole chart collapses to one TalkBack
 * description ([a11yDescription]) since a screen-reader can't parse the pixels.
 *
 * NEUTRAL by design: the line is the primary role, carrying no good/bad valence — weight direction is
 * not judged here (§B.0.1). Callers handle the empty series (this expects ≥1 point).
 */
@Composable
fun WeightChart(
    points: List<WeightPoint>,
    a11yDescription: String,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val pointColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .clearAndSetSemantics { contentDescription = a11yDescription },
    ) {
        if (points.isEmpty()) return@Canvas

        val padX = 12.dp.toPx()
        val padY = 16.dp.toPx()
        val w = size.width - padX * 2
        val h = size.height - padY * 2

        val grams = points.map { it.grams }
        val minG = grams.min()
        val maxG = grams.max()
        val gRange = (maxG - minG).coerceAtLeast(1)

        val days = points.map { it.epochDay }
        val minD = days.min()
        val maxD = days.max()
        val dRange = (maxD - minD).coerceAtLeast(1L)

        fun px(p: WeightPoint): Offset {
            // Single point (or all same day) → centre horizontally; otherwise map by real time.
            val fx = if (points.size == 1 || maxD == minD) 0.5f else (p.epochDay - minD).toFloat() / dRange
            // Higher weight → higher on screen (smaller y). Flat series → centre vertically.
            val fy = if (maxG == minG) 0.5f else (p.grams - minG).toFloat() / gRange
            return Offset(padX + fx * w, padY + (1f - fy) * h)
        }

        // Baseline + top grid lines mark the logged min/max band.
        val gridStroke = 1.dp.toPx()
        drawLine(gridColor, Offset(padX, padY + h), Offset(padX + w, padY + h), gridStroke)
        drawLine(gridColor, Offset(padX, padY), Offset(padX + w, padY), gridStroke)

        val offsets = points.map { px(it) }

        if (offsets.size >= 2) {
            val path = Path().apply {
                moveTo(offsets.first().x, offsets.first().y)
                offsets.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }

        val dotRadius = 3.5.dp.toPx()
        offsets.forEach { drawCircle(color = pointColor, radius = dotRadius, center = it) }
    }
}
