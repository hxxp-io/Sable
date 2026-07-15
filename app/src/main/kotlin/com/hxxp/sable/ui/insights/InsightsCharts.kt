package com.hxxp.sable.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R

/** One point on a trend chart: a value on a real calendar day (epoch-day x, so gaps are honest). */
data class TrendPoint(val epochDay: Long, val value: Float)

/**
 * An accessible chart card (INSIGHTS-PLAN.md §1 four-layer stack). Every chart carries: (1) a visible
 * plain-language **takeaway** (the primary spoken carrier), (2) the [TrendChart] with a **rich data
 * `contentDescription`** ([chartA11y]) since the Canvas is invisible to screen readers, and (3) a
 * **data-table equivalent** behind a "view as table" toggle. Callers pass already-formatted strings
 * (localised in the caller) and the numeric chart model. No colour is a lone cue.
 */
@Composable
fun InsightChartCard(
    title: String,
    takeaway: String,
    chartA11y: String,
    bandCaption: String?,
    tableHeaderValue: String,
    tableRows: List<Pair<String, String>>,
    points: List<TrendPoint>,
    yMin: Float,
    yMax: Float,
    bandLow: Float? = null,
    bandHigh: Float? = null,
    referenceLine: Float? = null,
    modifier: Modifier = Modifier,
) {
    var showTable by rememberSaveable(title) { mutableStateOf(false) }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            // Layer 1: the plain-language finding, on-screen and spoken for everyone.
            Text(text = takeaway, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (showTable) {
                DataTable(headerValue = tableHeaderValue, rows = tableRows)
            } else {
                // Layer 2: the chart, decorative-but-described (a screen reader gets the stats via [chartA11y]).
                TrendChart(
                    points = points,
                    yMin = yMin,
                    yMax = yMax,
                    bandLow = bandLow,
                    bandHigh = bandHigh,
                    referenceLine = referenceLine,
                    a11yDescription = chartA11y,
                )
                if (bandCaption != null) {
                    Text(text = bandCaption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            TextButton(onClick = { showTable = !showTable }) {
                Text(stringResource(if (showTable) R.string.insights_show_chart else R.string.insights_view_as_table))
            }
        }
    }
}

/** Layer 3: the data-table alternative — each row a single ≥48dp merged-semantics node. */
@Composable
private fun DataTable(headerValue: String, rows: List<Pair<String, String>>) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.insights_table_when),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(text = headerValue, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        rows.forEach { (whenLabel, value) ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = whenLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(text = value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * A small, honest trend chart. Y is a FIXED [yMin]..[yMax] window (never auto-scaled to the data) so an
 * optional normal-range **band** ([bandLow]..[bandHigh]) and/or a **reference line** always give clinical
 * context — a 2-day swing near a boundary can't be exaggerated. X is real calendar time (epoch-day), so
 * gaps are truthful. The Canvas collapses to one TalkBack node; the meaning lives in the card's takeaway +
 * [a11yDescription] + the data table. All colour from theme roles. Expects ≥1 point.
 */
@Composable
private fun TrendChart(
    points: List<TrendPoint>,
    yMin: Float,
    yMax: Float,
    bandLow: Float?,
    bandHigh: Float?,
    referenceLine: Float?,
    a11yDescription: String,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = BAND_ALPHA)
    // `outline` (not the fainter `outlineVariant`) so the band edges + reference line clear the ≥3:1
    // non-text-contrast floor across every palette; the soft 12% fill carries the region, the edges the bound.
    val edgeColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT_DP.dp)
            .clearAndSetSemantics { contentDescription = a11yDescription },
    ) {
        if (points.isEmpty()) return@Canvas
        val padX = 12.dp.toPx()
        val padY = 14.dp.toPx()
        val w = size.width - padX * 2
        val h = size.height - padY * 2
        val yRange = (yMax - yMin).coerceAtLeast(1f)

        fun py(value: Float) = padY + (1f - ((value - yMin) / yRange)) * h

        val days = points.map { it.epochDay }
        val minD = days.min()
        val maxD = days.max()
        val dRange = (maxD - minD).coerceAtLeast(1L)
        fun pxx(epochDay: Long): Float =
            if (points.size == 1 || maxD == minD) padX + 0.5f * w else padX + ((epochDay - minD).toFloat() / dRange) * w

        // Normal-range band (shaded region + boundary lines) — the honest clinical context.
        if (bandLow != null && bandHigh != null) {
            val top = py(bandHigh).coerceIn(padY, padY + h)
            val bottom = py(bandLow).coerceIn(padY, padY + h)
            drawRect(color = bandColor, topLeft = Offset(padX, top), size = Size(w, (bottom - top).coerceAtLeast(0f)))
            val bandStroke = 1.dp.toPx()
            drawLine(edgeColor, Offset(padX, top), Offset(padX + w, top), bandStroke)
            drawLine(edgeColor, Offset(padX, bottom), Offset(padX + w, bottom), bandStroke)
        }

        // A single reference line (e.g. the "prolonged if above" duration threshold), drawn dashed.
        if (referenceLine != null) {
            val ry = py(referenceLine).coerceIn(padY, padY + h)
            drawLine(
                color = edgeColor,
                start = Offset(padX, ry),
                end = Offset(padX + w, ry),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
            )
        }

        val offsets = points.map { Offset(pxx(it.epochDay), py(it.value).coerceIn(padY, padY + h)) }
        if (offsets.size >= 2) {
            val path = Path().apply {
                moveTo(offsets.first().x, offsets.first().y)
                offsets.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        val dotRadius = 3.5.dp.toPx()
        offsets.forEach { drawCircle(color = lineColor, radius = dotRadius, center = it) }
    }
}

private const val CHART_HEIGHT_DP = 168
private const val BAND_ALPHA = 0.12f
