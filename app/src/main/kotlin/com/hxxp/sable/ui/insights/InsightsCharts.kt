package com.hxxp.sable.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R

/** One point on a trend chart: a value on a real calendar day (epoch-day x, so gaps are honest). */
data class TrendPoint(val epochDay: Long, val value: Float)

/**
 * An accessible chart card (INSIGHTS-PLAN.md §1 four-layer stack). Every chart carries: (1) a visible
 * plain-language **takeaway** (the primary spoken carrier), (2) the [chart] slot collapsed to a single
 * TalkBack node with a rich data **`contentDescription`** ([chartA11y]) — since a Canvas is invisible to
 * screen readers, the card owns this collapse so every chart type gets it uniformly — and (3) a
 * **data-table equivalent** behind a "view as table" toggle. Callers pass already-formatted, localised
 * strings and a chart-body slot ([TrendChart] for numeric series, [FlowBarChart] for ordinal). No colour
 * is ever a lone cue.
 */
@Composable
fun InsightChartCard(
    title: String,
    takeaway: String,
    chartA11y: String,
    caption: String?,
    tableHeaderValue: String,
    tableRows: List<Pair<String, String>>,
    chart: @Composable () -> Unit,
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
                // Layer 2: the chart, decorative-but-described — collapse the whole chart region to ONE
                // TalkBack node whose description ([chartA11y]) carries the stats (the Canvas + any visual
                // axis labels inside are redundant scaffolding for a screen reader).
                Box(modifier = Modifier.clearAndSetSemantics { contentDescription = chartA11y }) {
                    chart()
                }
                if (caption != null) {
                    Text(text = caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // stateDescription so TalkBack announces the toggle's state — the swapped content sits ABOVE
            // the button (same rationale, and same strings, as the forecast card's disclosure toggle).
            val tableState = stringResource(
                if (showTable) R.string.insights_state_expanded else R.string.insights_state_collapsed,
            )
            TextButton(
                onClick = { showTable = !showTable },
                modifier = Modifier.semantics { stateDescription = tableState },
            ) {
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
            // Deliberately NOT heading(): a column label is not a section heading, and marking it would
            // inject a stop into TalkBack's heading-jump navigation whenever a table is open. (This was
            // fixed once before and regressed in a file rewrite — hence the guard comment.)
            Text(
                text = stringResource(R.string.insights_table_when),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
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
 * A small, honest NUMERIC trend chart. Y is a FIXED [yMin]..[yMax] window (never auto-scaled to the data)
 * so an optional normal-range **band** ([bandLow]..[bandHigh]) and/or a **reference line** always give
 * clinical context — a 2-day swing near a boundary can't be exaggerated. X is real calendar time
 * (epoch-day), so gaps are truthful. All colour from theme roles. Expects ≥1 point. The card wraps this in
 * the single a11y node, so this draws only.
 */
@Composable
internal fun TrendChart(
    points: List<TrendPoint>,
    yMin: Float,
    yMax: Float,
    bandLow: Float?,
    bandHigh: Float?,
    referenceLine: Float?,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = BAND_ALPHA)
    // `outline` (not the fainter `outlineVariant`) so the band edges + reference line clear the ≥3:1
    // non-text-contrast floor across every palette; the soft 12% fill carries the region, the edges the bound.
    val edgeColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT_DP.dp),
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

/**
 * A small, honest ORDINAL flow chart (VOLUME axis). Flow has no measured millilitres, so this plots the
 * user's own tier pattern on a FIXED ladder of named tiers ([tierLabels], lightest→heaviest) — bar
 * **height** encodes heaviness (never colour, never a fabricated mL line), one bar per cycle. There is no
 * normal-range band: heaviness has no honest ordinal threshold (that judgement is the mL/PBAC screen's
 * job), so the chart is purely descriptive. Tier labels are real composable [Text] (they scale with the
 * font and stay legible); the card collapses the whole region to one a11y node, so the labels are visual
 * scaffolding only. [barCodes] are 1-based tier codes (1 = lightest). Colour from theme roles.
 */
@Composable
internal fun FlowBarChart(
    barCodes: List<Int>,
    tierLabels: List<String>,
) {
    val barColor = MaterialTheme.colorScheme.primary
    // Tier gridlines are meaningful reference levels (they mark each named tier), so `outline` (≥3:1).
    val gridColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tierCount = tierLabels.size.coerceAtLeast(1)

    Row(modifier = Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp)) {
        // Y-axis tier labels, heaviest at the top → lightest at the bottom, each centred in its band so it
        // lines up with that tier's gridline (same band maths as the Canvas below).
        Column(modifier = Modifier.fillMaxHeight().padding(end = 8.dp)) {
            tierLabels.asReversed().forEach { label ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Text(text = label, style = MaterialTheme.typography.bodySmall, color = labelColor, maxLines = 1)
                }
            }
        }
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val bandH = size.height / tierCount
            // Centre of tier `code`'s band, measured from the top; code 1 sits near the bottom.
            fun yCenter(code: Int): Float = size.height - (code - 0.5f) * bandH

            // One faint level line per tier — aligns with the text labels on the left.
            val gridStroke = 1.dp.toPx()
            for (c in 1..tierCount) {
                val y = yCenter(c)
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), gridStroke)
            }

            val n = barCodes.size
            if (n == 0) return@Canvas
            val slotW = size.width / n
            val barW = slotW * BAR_WIDTH_FRACTION
            barCodes.forEachIndexed { i, code ->
                val clamped = code.coerceIn(1, tierCount)
                val cx = (i + 0.5f) * slotW
                val top = yCenter(clamped)
                drawRect(
                    color = barColor,
                    topLeft = Offset(cx - barW / 2f, top),
                    size = Size(barW, size.height - top),
                )
            }
        }
    }
}

private const val CHART_HEIGHT_DP = 168
private const val BAND_ALPHA = 0.12f
private const val BAR_WIDTH_FRACTION = 0.55f
