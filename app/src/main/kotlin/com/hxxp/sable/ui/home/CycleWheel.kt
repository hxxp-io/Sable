package com.hxxp.sable.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R
import com.hxxp.sable.domain.cycle.CyclePhase
import com.hxxp.sable.domain.cycle.CyclePhaseInfo
import kotlin.math.cos
import kotlin.math.sin

/**
 * The glanceable cycle graphic (UX-UI-GUIDE.md §5). One ring = one cycle. It shows three named RANGES —
 * PERIOD (primary), estimated FERTILE window (tertiary) with an OVULATION marker at its peak, and the
 * PRE-PERIOD run-up (secondary) — plus a "you" marker for the current day and a TRANSITION tick at the
 * top marking where this cycle ends and a new one begins. The centre shows days-until-next-period AS A
 * RANGE with a small italic "estimate" clarifier (honesty rule §B.3 — never a false-precise date; the
 * fertile window/ovulation are estimates, never contraception).
 *
 * All colour comes from `MaterialTheme.colorScheme` roles (no raw hex → theme/contrast-safe). The whole
 * graphic collapses into ONE TalkBack description; a legend maps the colours for sighted users.
 */
@Composable
fun CycleWheelCard(state: HomeUiState, modifier: Modifier = Modifier) {
    val d = rememberWheelDisplay(state)

    Card(modifier = modifier.fillMaxWidth()) {
        // One TalkBack description for the whole graphic (its parts are decorative duplicates).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp, horizontal = 16.dp)
                .clearAndSetSemantics { contentDescription = d.a11y },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Ring(d)
            if (d.showEstimateNote) {
                // The required small italic clarifier that the prediction is only an estimate.
                Text(
                    text = stringResource(R.string.home_wheel_estimate_note),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = d.phaseLine,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (d.phase != null) {
                Legend()
                Text(
                    text = stringResource(R.string.home_wheel_markers_caption),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                // NON-NEGOTIABLE: a visible non-contraception caution wherever the fertile window shows.
                Text(
                    text = stringResource(R.string.home_wheel_fertility_caution),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Ring(d: WheelDisplay, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val periodColor = MaterialTheme.colorScheme.primary
    val fertileColor = MaterialTheme.colorScheme.tertiary
    val prePeriodColor = MaterialTheme.colorScheme.secondary
    // onSurface is the guaranteed high-contrast neutral — legible on the tertiary fertile arc in BOTH
    // light and dark (onTertiaryContainer pairs with tertiaryContainer, not tertiary).
    val ovulationColor = MaterialTheme.colorScheme.onSurface
    val transitionColor = MaterialTheme.colorScheme.onSurfaceVariant
    val youColor = MaterialTheme.colorScheme.onSurface
    val youRing = MaterialTheme.colorScheme.surface

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(WHEEL_SIZE_DP.dp)) {
            val stroke = STROKE_DP.dp.toPx()
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round)
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rMid = (size.minDimension - stroke) / 2f
            val tickWidth = TICK_WIDTH_DP.dp.toPx()

            fun angle(fraction: Float) = Math.toRadians((START_ANGLE + fraction * FULL_SWEEP).toDouble())
            fun pointAt(fraction: Float): Offset {
                val a = angle(fraction)
                return Offset(cx + rMid * cos(a).toFloat(), cy + rMid * sin(a).toFloat())
            }
            fun radialTick(fraction: Float, color: Color, halfLen: Float) {
                val a = angle(fraction)
                val c = cos(a).toFloat()
                val s = sin(a).toFloat()
                drawLine(
                    color,
                    Offset(cx + (rMid - halfLen) * c, cy + (rMid - halfLen) * s),
                    Offset(cx + (rMid + halfLen) * c, cy + (rMid + halfLen) * s),
                    strokeWidth = tickWidth, cap = StrokeCap.Round,
                )
            }
            fun rangeArc(startDay: Int, endDay: Int, color: Color, expected: Float) {
                val startFraction = (startDay - 1).coerceAtLeast(0) / expected
                val sweepFraction = (endDay - startDay + 1).coerceAtLeast(1) / expected
                drawArc(color, START_ANGLE + startFraction * FULL_SWEEP, sweepFraction * FULL_SWEEP, false, topLeft, arcSize, style = strokeStyle)
            }

            // Base track = the whole cycle.
            drawArc(track, START_ANGLE, FULL_SWEEP, false, topLeft, arcSize, style = strokeStyle)

            val phase = d.phase
            if (phase != null) {
                val expected = phase.expectedCycleLengthDays.toFloat()
                rangeArc(1, phase.periodLengthDays, periodColor, expected)
                rangeArc(phase.fertileWindowStartDay, phase.fertileWindowEndDay, fertileColor, expected)
                rangeArc(phase.prePeriodStartDay, phase.expectedCycleLengthDays, prePeriodColor, expected)
                // Ovulation marker (peak of the fertile window) — a tick at the middle of the ovulation day.
                radialTick((phase.estimatedOvulationDay - 0.5f) / expected, ovulationColor, stroke * OVULATION_TICK_FACTOR)
                // Transition marker at the top: where this cycle ends and a new one begins.
                radialTick(0f, transitionColor, stroke * TRANSITION_TICK_FACTOR)
                // "You are here" marker at the current day.
                val you = pointAt(phase.cycleProgress)
                drawCircle(youRing, radius = stroke * YOU_RING_FACTOR, center = you)
                drawCircle(youColor, radius = stroke * YOU_DOT_FACTOR, center = you)
            } else {
                // Still-learning state: just the transition tick so the ring reads as a cycle.
                radialTick(0f, transitionColor, stroke * TRANSITION_TICK_FACTOR)
            }
        }

        // Centre: the days-until headline + label (decorative for a11y; the summary is on the Ring box).
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = d.headline,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = d.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Legend() {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LegendItem(cs.primary, R.string.home_legend_period)
        LegendItem(cs.tertiary, R.string.home_legend_fertile)
        LegendItem(cs.onSurface, R.string.home_legend_ovulation)
        LegendItem(cs.secondary, R.string.home_legend_pre_period)
    }
}

@Composable
private fun LegendItem(color: Color, labelRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The computed, localized display model for the wheel. */
private data class WheelDisplay(
    val headline: String,
    val label: String,
    val showEstimateNote: Boolean,
    val phase: CyclePhaseInfo?,
    val phaseLine: String,
    val a11y: String,
)

/** Center headline/label + the spoken status phrase for one wheel state. */
private data class WheelCenter(val headline: String, val label: String, val showNote: Boolean, val statusPhrase: String)

@Composable
private fun rememberWheelDisplay(state: HomeUiState): WheelDisplay {
    val cycleDay = state.cycleDay ?: 0
    val phase = state.phase
    val prediction = state.prediction

    val phaseLabel = phase?.phase?.let { stringResource(it.labelRes()) }
    val phaseLine = if (phaseLabel != null) {
        stringResource(R.string.home_phase_day_line, phaseLabel, cycleDay)
    } else {
        stringResource(R.string.home_cycle_day, cycleDay)
    }
    val estimateNote = stringResource(R.string.home_wheel_estimate_note)
    val rangesNote = stringResource(R.string.home_wheel_ranges_a11y)
    val fertilityCaution = stringResource(R.string.home_wheel_fertility_caution)
    val cycleDayPhrase = stringResource(R.string.home_a11y_cycle_day, cycleDay)

    val c: WheelCenter = when {
        state.isCurrentlyBleeding -> WheelCenter(
            stringResource(R.string.home_wheel_period_now),
            stringResource(R.string.home_wheel_period_now_label, cycleDay),
            false,
            stringResource(R.string.home_a11y_period_now),
        )
        prediction == null -> WheelCenter(
            stringResource(R.string.home_wheel_learning),
            stringResource(R.string.home_wheel_learning_label),
            false,
            stringResource(R.string.home_a11y_learning),
        )
        else -> {
            val today = state.todayEpochDay
            val earliest = (prediction.earliestStartEpochDay - today).toInt()
            val latest = (prediction.latestStartEpochDay - today).toInt()
            val likely = (prediction.likelyStartEpochDay - today).toInt()
            when {
                latest < 0 -> {
                    val daysPast = (-likely).coerceAtLeast(0)
                    WheelCenter(
                        stringResource(R.string.home_wheel_later),
                        pluralStringResource(R.plurals.home_wheel_later_label, daysPast, daysPast),
                        true,
                        pluralStringResource(R.plurals.home_a11y_next_later, daysPast, daysPast),
                    )
                }
                likely <= 0 -> WheelCenter(
                    stringResource(R.string.home_wheel_any_day),
                    stringResource(R.string.home_wheel_any_day_label),
                    true,
                    stringResource(R.string.home_a11y_next_any_day),
                )
                else -> {
                    val lo = earliest.coerceAtLeast(0)
                    WheelCenter(
                        stringResource(R.string.home_wheel_days_range, lo, latest),
                        stringResource(R.string.home_wheel_days_label),
                        true,
                        pluralStringResource(R.plurals.home_a11y_next_range, latest, lo, latest),
                    )
                }
            }
        }
    }

    val a11y = buildString {
        append(cycleDayPhrase)
        if (phaseLabel != null) append(" ").append(phaseLabel).append(".")
        append(" ").append(c.statusPhrase)
        if (c.showNote) append(" ").append(estimateNote)
        // Whenever the fertile window/ovulation is drawn, the non-contraception caution is non-negotiable.
        if (phase != null) append(" ").append(rangesNote).append(" ").append(fertilityCaution)
    }

    return WheelDisplay(c.headline, c.label, c.showNote, phase, phaseLine, a11y)
}

private fun CyclePhase.labelRes(): Int = when (this) {
    CyclePhase.MENSTRUAL -> R.string.home_phase_menstrual
    CyclePhase.FOLLICULAR -> R.string.home_phase_follicular
    CyclePhase.FERTILE_WINDOW -> R.string.home_phase_fertile
    CyclePhase.LUTEAL -> R.string.home_phase_luteal
    CyclePhase.PRE_PERIOD -> R.string.home_phase_pre_period
    CyclePhase.LATE -> R.string.home_phase_late
}

// Ring geometry / style constants.
private const val WHEEL_SIZE_DP = 220
private const val STROKE_DP = 20
private const val TICK_WIDTH_DP = 3
private const val START_ANGLE = -90f // 12 o'clock
private const val FULL_SWEEP = 360f
private const val OVULATION_TICK_FACTOR = 0.75f
private const val TRANSITION_TICK_FACTOR = 0.95f
private const val YOU_RING_FACTOR = 0.58f
private const val YOU_DOT_FACTOR = 0.40f
