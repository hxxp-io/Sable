package com.hxxp.sable.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * The glanceable cycle graphic (Task 4, UX-UI-GUIDE.md §5). A calm ring shows WHERE in the cycle the
 * user is (a progress arc + marker), with the estimated fertile window as a subtle secondary arc, and
 * the CENTRE shows how many days remain until the next period **as a RANGE** with a small italic
 * "estimate" clarifier (the honesty rule, CLAUDE.md §B.3 — never a false-precise single date).
 *
 * All colour comes from `MaterialTheme.colorScheme` roles (no raw hex → theme-safe + contrast-safe,
 * UX-UI-GUIDE §4). The whole graphic is collapsed into ONE TalkBack description (the visual numbers
 * are decorative duplicates of that summary).
 */
@Composable
fun CycleWheelCard(state: HomeUiState, modifier: Modifier = Modifier) {
    val d = rememberWheelDisplay(state)

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp, horizontal = 16.dp)
                .clearAndSetSemantics { contentDescription = d.a11y },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Ring(d)
            if (d.showEstimateNote) {
                // The required small italic clarifier that the prediction is only an estimate (Task 4).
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
        }
    }
}

@Composable
private fun Ring(d: WheelDisplay) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary
    val fertileColor = MaterialTheme.colorScheme.tertiary.copy(alpha = FERTILE_ALPHA)
    val markerColor = MaterialTheme.colorScheme.primary
    val markerRing = MaterialTheme.colorScheme.surface

    Box(contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(WHEEL_SIZE_DP.dp)) {
            val stroke = STROKE_DP.dp.toPx()
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round)

            // Base track = the whole cycle.
            drawArc(track, START_ANGLE, FULL_SWEEP, false, topLeft, arcSize, style = strokeStyle)

            // Estimated fertile window (subtle secondary arc — clearly an estimate).
            if (d.fertileStartFraction != null && d.fertileSweepFraction != null && d.fertileSweepFraction > 0f) {
                drawArc(
                    fertileColor,
                    START_ANGLE + d.fertileStartFraction * FULL_SWEEP,
                    d.fertileSweepFraction * FULL_SWEEP,
                    false, topLeft, arcSize, style = strokeStyle,
                )
            }

            // Progress = how far into the cycle the user is (the "where am I" arc).
            if (d.progress > 0f) {
                drawArc(progressColor, START_ANGLE, d.progress * FULL_SWEEP, false, topLeft, arcSize, style = strokeStyle)
            }

            // Position marker at the current day.
            val angleRad = Math.toRadians((START_ANGLE + d.progress * FULL_SWEEP).toDouble())
            val r = (size.minDimension - stroke) / 2f
            val markerCenter = Offset(
                size.width / 2f + r * cos(angleRad).toFloat(),
                size.height / 2f + r * sin(angleRad).toFloat(),
            )
            drawCircle(markerRing, radius = stroke * MARKER_RING_FACTOR, center = markerCenter)
            drawCircle(markerColor, radius = stroke * MARKER_DOT_FACTOR, center = markerCenter)
        }

        // Centre: the headline number/word + its label. Decorative for a11y (summary is on the Column).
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

/** The computed, localized display model for the wheel — derived from the honest prediction + phase. */
private data class WheelDisplay(
    val headline: String,
    val label: String,
    val showEstimateNote: Boolean,
    val progress: Float,
    val fertileStartFraction: Float?,
    val fertileSweepFraction: Float?,
    val phaseLine: String,
    val a11y: String,
)

@Composable
private fun rememberWheelDisplay(state: HomeUiState): WheelDisplay {
    val cycleDay = state.cycleDay ?: 0
    val phase = state.phase
    val prediction = state.prediction
    val progress = phase?.cycleProgress ?: 0f

    // Fertile-window fractions on the ring (only when a phase estimate exists).
    val fertileStart: Float?
    val fertileSweep: Float?
    if (phase != null) {
        val expected = phase.expectedCycleLengthDays.toFloat()
        fertileStart = ((phase.fertileWindowStartDay - 1) / expected).coerceIn(0f, 1f)
        fertileSweep = ((phase.fertileWindowEndDay - phase.fertileWindowStartDay + 1) / expected).coerceIn(0f, 1f)
    } else {
        fertileStart = null
        fertileSweep = null
    }

    // Phase line ("Follicular phase · Day 12", or just "Day 12" before a phase estimate exists).
    val phaseLabel = phase?.phase?.let { stringResource(it.labelRes()) }
    val phaseLine = if (phaseLabel != null) {
        stringResource(R.string.home_phase_day_line, phaseLabel, cycleDay)
    } else {
        stringResource(R.string.home_cycle_day, cycleDay)
    }
    // Spoken (TalkBack) copy must ALSO carry the "estimate" clarifier — appended to prediction states.
    val estimateNote = stringResource(R.string.home_wheel_estimate_note)

    // Days-until-next-period, honest: a RANGE, with clear handling of "due now" and "running long".
    val today = state.todayEpochDay
    return when {
        state.isCurrentlyBleeding -> WheelDisplay(
            headline = stringResource(R.string.home_wheel_period_now),
            label = stringResource(R.string.home_wheel_period_now_label, cycleDay),
            showEstimateNote = false,
            progress = progress, fertileStartFraction = fertileStart, fertileSweepFraction = fertileSweep,
            phaseLine = phaseLine,
            a11y = stringResource(R.string.home_wheel_a11y, cycleDay, phaseLabel ?: "", stringResource(R.string.home_a11y_period_now)),
        )

        prediction == null -> WheelDisplay(
            headline = stringResource(R.string.home_wheel_learning),
            label = stringResource(R.string.home_wheel_learning_label),
            showEstimateNote = false,
            progress = progress, fertileStartFraction = fertileStart, fertileSweepFraction = fertileSweep,
            phaseLine = phaseLine,
            a11y = stringResource(R.string.home_wheel_a11y, cycleDay, phaseLabel ?: "", stringResource(R.string.home_a11y_learning)),
        )

        else -> {
            val earliest = (prediction.earliestStartEpochDay - today).toInt()
            val latest = (prediction.latestStartEpochDay - today).toInt()
            val likely = (prediction.likelyStartEpochDay - today).toInt()
            when {
                latest < 0 -> {
                    val daysPast = (-likely).coerceAtLeast(0)
                    WheelDisplay(
                        headline = stringResource(R.string.home_wheel_later),
                        label = pluralStringResource(R.plurals.home_wheel_later_label, daysPast, daysPast),
                        showEstimateNote = true,
                        progress = progress, fertileStartFraction = fertileStart, fertileSweepFraction = fertileSweep,
                        phaseLine = phaseLine,
                        a11y = stringResource(R.string.home_wheel_a11y, cycleDay, phaseLabel ?: "", pluralStringResource(R.plurals.home_a11y_next_later, daysPast, daysPast)) + " " + estimateNote,
                    )
                }
                likely <= 0 -> WheelDisplay(
                    headline = stringResource(R.string.home_wheel_any_day),
                    label = stringResource(R.string.home_wheel_any_day_label),
                    showEstimateNote = true,
                    progress = progress, fertileStartFraction = fertileStart, fertileSweepFraction = fertileSweep,
                    phaseLine = phaseLine,
                    a11y = stringResource(R.string.home_wheel_a11y, cycleDay, phaseLabel ?: "", stringResource(R.string.home_a11y_next_any_day)) + " " + estimateNote,
                )
                else -> {
                    val lo = earliest.coerceAtLeast(0)
                    WheelDisplay(
                        headline = stringResource(R.string.home_wheel_days_range, lo, latest),
                        label = stringResource(R.string.home_wheel_days_label),
                        showEstimateNote = true,
                        progress = progress, fertileStartFraction = fertileStart, fertileSweepFraction = fertileSweep,
                        phaseLine = phaseLine,
                        a11y = stringResource(R.string.home_wheel_a11y, cycleDay, phaseLabel ?: "", pluralStringResource(R.plurals.home_a11y_next_range, latest, lo, latest)) + " " + estimateNote,
                    )
                }
            }
        }
    }
}

private fun CyclePhase.labelRes(): Int = when (this) {
    CyclePhase.MENSTRUAL -> R.string.home_phase_menstrual
    CyclePhase.FOLLICULAR -> R.string.home_phase_follicular
    CyclePhase.FERTILE_WINDOW -> R.string.home_phase_fertile
    CyclePhase.LUTEAL -> R.string.home_phase_luteal
    CyclePhase.LATE -> R.string.home_phase_late
}

// Ring geometry / style constants.
private const val WHEEL_SIZE_DP = 220
private const val STROKE_DP = 20
private const val START_ANGLE = -90f // 12 o'clock
private const val FULL_SWEEP = 360f
private const val FERTILE_ALPHA = 0.40f
private const val MARKER_RING_FACTOR = 0.55f
private const val MARKER_DOT_FACTOR = 0.38f
