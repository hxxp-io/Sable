package com.hxxp.sable.ui.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.hxxp.sable.data.db.entity.BbtLogEntity

/**
 * A simple line chart of basal temperature over real calendar time (Task 6) — the biphasic pattern is
 * what's informative, so this shows the shape honestly (sparse gaps shown truthfully). Theme roles only;
 * one TalkBack description. Callers handle the empty series (expects ≥1 point).
 */
@Composable
fun TemperatureChart(
    series: List<BbtLogEntity>,
    a11yDescription: String,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .clearAndSetSemantics { contentDescription = a11yDescription },
    ) {
        if (series.isEmpty()) return@Canvas

        val padX = 12.dp.toPx()
        val padY = 16.dp.toPx()
        val w = size.width - padX * 2
        val h = size.height - padY * 2

        val temps = series.map { it.tempMilliC }
        val minT = temps.min()
        val maxT = temps.max()
        val tRange = (maxT - minT).coerceAtLeast(1)

        val days = series.map { it.date }
        val minD = days.min()
        val maxD = days.max()
        val dRange = (maxD - minD).coerceAtLeast(1L)

        fun px(p: BbtLogEntity): Offset {
            val fx = if (series.size == 1 || maxD == minD) 0.5f else (p.date - minD).toFloat() / dRange
            val fy = if (maxT == minT) 0.5f else (p.tempMilliC - minT).toFloat() / tRange
            return Offset(padX + fx * w, padY + (1f - fy) * h)
        }

        val gridStroke = 1.dp.toPx()
        drawLine(gridColor, Offset(padX, padY + h), Offset(padX + w, padY + h), gridStroke)
        drawLine(gridColor, Offset(padX, padY), Offset(padX + w, padY), gridStroke)

        val offsets = series.map { px(it) }
        if (offsets.size >= 2) {
            val path = Path().apply {
                moveTo(offsets.first().x, offsets.first().y)
                offsets.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        val dot = 3.5.dp.toPx()
        offsets.forEach { drawCircle(color = lineColor, radius = dot, center = it) }
    }
}
