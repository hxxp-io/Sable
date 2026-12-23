package com.hxxp.sable.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.ui.common.missedBleedAdviceRes
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CyclePhase
import com.hxxp.sable.domain.cycle.CyclePhaseInfo
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The glanceable cycle graphic (UX-UI-GUIDE.md §5). One ring = one cycle. It shows three named RANGES —
 * PERIOD (primary), estimated FERTILE window (a softer tone) with an OVULATION marker at its peak, and
 * the PRE-PERIOD run-up (softest) — plus a "you" marker for the current day and a TRANSITION tick at the
 * top marking where this cycle ends and a new one begins. Each marker carries its own on-ring LABEL
 * (Task 1) rather than a caption; the centre shows days-until-next-period AS A RANGE, its text bounded
 * to the ring's inner hole so no state's copy can touch the stroke (it wraps, centred, first).
 *
 * The CARD holds only what you read at a glance: the ring, the phase/day line, and the band legend. The
 * two fine-print disclaimers — the prediction-provenance/estimate caption and the non-negotiable
 * fertility caution — live OUTSIDE the card, at the foot of the screen, in [CycleFootnotes]. That
 * separation is deliberate: stacking four text blocks under the graphic made the card read as a wall of
 * captions, and the disclaimers are page-level qualifiers rather than part of the glance.
 *
 * Because they moved out, they are also no longer folded into this card's collapsed TalkBack string —
 * they are real text nodes down there instead, so each is announced exactly once and can be navigated to
 * directly rather than sitting at the tail of a sixty-word blob.
 *
 * COLOUR (Task 4): all four bands/markers derive from `MaterialTheme.colorScheme` roles (no raw hex →
 * theme/contrast-safe) but are spread across distinct TONES so they stay distinguishable even on the
 * monochrome themes where primary/secondary/tertiary share a hue (see [rememberWheelColors]). The whole
 * graphic collapses into ONE TalkBack description; a legend maps the band colours for sighted users.
 */
@Composable
fun CycleWheelCard(state: HomeUiState, modifier: Modifier = Modifier) {
    val d = rememberWheelDisplay(state)
    val colors = rememberWheelColors()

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
            Ring(d, colors)
            Text(
                text = d.phaseLine,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (d.phase != null) Legend(colors)
        }
    }
}

/**
 * The page-level fine print that sits BELOW the cycle card: the prediction's provenance + estimate
 * clarifier, and the non-negotiable non-contraception caution.
 *
 * Separated from [CycleWheelCard] so the card stays a clean glance surface. Both lines keep the same
 * conditions they had inside the card — the caption only appears when a real prediction exists (and drops
 * its "this is an estimate" half while bleeding, when no countdown is on screen to clarify), and the
 * fertility caution appears whenever a phase is shown, i.e. wherever the fertile band is drawn.
 *
 * These are ordinary text nodes on purpose: unlike the card they carry no `clearAndSetSemantics`, so a
 * screen reader reaches each disclaimer as its own passage.
 */
@Composable
fun CycleFootnotes(state: HomeUiState, modifier: Modifier = Modifier) {
    val d = rememberWheelDisplay(state)
    val signUsed = state.prediction?.ovulationSignLogged == true
    if (d.finePrint == null && d.phase == null && !signUsed) return

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (d.finePrint != null) {
            Text(
                text = d.finePrint,
                style = MaterialTheme.typography.labelSmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (d.phase != null) {
            // NON-NEGOTIABLE: a visible non-contraception caution wherever the fertile window shows. Larger with
            // a copper IUD, where someone may be weighing these days against the device (E3).
            val copperIud = state.birthControl?.method == ContraceptionType.COPPER_IUD
            Text(
                text = stringResource(
                    if (copperIud) R.string.home_wheel_fertility_caution_copper_iud else R.string.home_wheel_fertility_caution,
                ),
                style = if (copperIud) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (signUsed) {
            Text(
                text = stringResource(R.string.home_wheel_sign_caution),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * When to take a pregnancy test. Above the card, so nobody has to scroll to find it, and scrolling with it, so
 * large text can't push the wheel off the screen. An emergency pill isn't named here: this is the first thing
 * on screen when the app opens, where others may see it (B.0.1). Insights has that advice in full.
 */
@Composable
fun CycleSafetyNotes(state: HomeUiState, modifier: Modifier = Modifier) {
    val notes = listOfNotNull(
        R.string.home_advice_in_insights.takeIf { state.emergencyPillAdvice },
        state.missedBleedAdvice?.let(::missedBleedAdviceRes),
    )
    if (notes.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        notes.forEach { Text(text = stringResource(it), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Ring(d: WheelDisplay, colors: WheelColors, modifier: Modifier = Modifier) {
    // Marker labels (Task 1) — attached just outside the ring at each marker's angle, de-collided so
    // overlapping markers (e.g. "Today" sitting on the top tick early in the cycle) don't stack.
    val labels = rememberRingLabels(d)

    // A custom polar layout: slot 0 is the ring+centre, the rest are the marker labels placed around it.
    // The layout sizes itself to fit the labels so none clip, then the parent centres it.
    Layout(
        modifier = modifier,
        content = {
            RingCore(d, colors)
            labels.forEach { label ->
                Text(
                    text = label.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.label,
                    maxLines = 1,
                )
            }
        },
    ) { measurables, constraints ->
        val gapPx = LABEL_GAP_DP.dp.roundToPx()
        val fullRingPx = WHEEL_SIZE_DP.dp.roundToPx()
        // Labels are measured at their intrinsic (font-scaled) size — they are NOT shrunk.
        val labelPlaceables = measurables.drop(1).map { it.measure(Constraints()) }
        val n = labelPlaceables.size
        val xs = FloatArray(n)
        val ys = FloatArray(n)

        // Place the labels around a ring of diameter [ringPx] and return the union bounds
        // [minX, minY, maxX, maxY] (in ring-local coords where the ring box is (0,0)..(ringPx,ringPx)).
        fun placeLabels(ringPx: Int): FloatArray {
            val cx = ringPx / 2f
            val cy = ringPx / 2f
            val rLabel = ringPx / 2f + gapPx
            var minX = 0f
            var minY = 0f
            var maxX = ringPx.toFloat()
            var maxY = ringPx.toFloat()
            for (i in 0 until n) {
                val a = Math.toRadians((START_ANGLE + labels[i].fraction * FULL_SWEEP).toDouble())
                val c = cos(a).toFloat()
                val s = sin(a).toFloat()
                val px = cx + rLabel * c
                val py = cy + rLabel * s
                // Anchor the label so it radiates OUTWARD from its marker point (right-side labels grow
                // rightward, left grow left, top/bottom centre) — keeps text clear of the ring.
                val ax = 0.5f - 0.5f * c
                val ay = 0.5f - 0.5f * s
                val x = px - labelPlaceables[i].width * ax
                val y = py - labelPlaceables[i].height * ay
                xs[i] = x
                ys[i] = y
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x + labelPlaceables[i].width)
                maxY = max(maxY, y + labelPlaceables[i].height)
            }
            return floatArrayOf(minX, minY, maxX, maxY)
        }

        // Shrink-to-fit: if the labels push the graphic past the available space (narrow screen or a
        // large font scale), scale the RING down so labels never clip. Labels keep their readable size;
        // the ring shrinks (never below MIN_RING_SCALE) so accessibility/dynamic-type never truncates them.
        // Iterated because labels don't scale with the ring, so one pass under/overshoots; this converges.
        var ringPx = fullRingPx
        var b = placeLabels(ringPx)
        val minRingPx = (fullRingPx * MIN_RING_SCALE).roundToInt()
        repeat(SHRINK_TO_FIT_PASSES) {
            val fitW = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() / (b[2] - b[0]) else 1f
            val fitH = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() / (b[3] - b[1]) else 1f
            val ratio = min(fitW, fitH)
            if (ratio >= 1f || ringPx <= minRingPx) return@repeat
            ringPx = (ringPx * ratio).roundToInt().coerceAtLeast(minRingPx)
            b = placeLabels(ringPx)
        }

        val ring = measurables[0].measure(Constraints.fixed(ringPx, ringPx))
        val minX = b[0]
        val minY = b[1]
        val w = (b[2] - minX).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
        val h = (b[3] - minY).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(w, h) {
            ring.place((-minX).roundToInt(), (-minY).roundToInt())
            for (i in 0 until n) {
                labelPlaceables[i].place((xs[i] - minX).roundToInt(), (ys[i] - minY).roundToInt())
            }
        }
    }
}

/** The ring canvas + centred headline/label. Measured at a fixed [WHEEL_SIZE_DP] inside [Ring]. */
@Composable
private fun RingCore(d: WheelDisplay, colors: WheelColors) {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        // Bound the centre text to the square inscribed in the ring's INNER hole (diameter − 2×stroke,
        // scaled by 1/√2): long copy wraps, centred, before it can reach the stroke sideways.
        // WIDTH-only by design: a height cap would TRUNCATE at large font scales, which the §2 a11y
        // floor forbids outright. Residual: at raised font scales the wordiest state's block can grow
        // past the inscribed square and graze the stroke's inner edge — accepted (matches the
        // MIN_RING_SCALE philosophy: degrade gracefully, never clip away information; the collapsed
        // TalkBack summary carries everything regardless).
        val centerMaxWidth = (maxWidth - (2 * STROKE_DP).dp) * CENTER_TEXT_WIDTH_FACTOR
        // fillMaxSize so the ring scales to the (possibly shrink-to-fit) size the parent Layout gives it.
        Canvas(modifier = Modifier.fillMaxSize()) {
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
            drawArc(colors.track, START_ANGLE, FULL_SWEEP, false, topLeft, arcSize, style = strokeStyle)

            val phase = d.phase
            if (phase != null) {
                val expected = phase.expectedCycleLengthDays.toFloat()
                // Draw softest → strongest so the stronger period arc wins any rounding overlap.
                rangeArc(phase.prePeriodStartDay, phase.expectedCycleLengthDays, colors.prePeriod, expected)
                rangeArc(phase.fertileWindowStartDay, phase.fertileWindowEndDay, colors.fertile, expected)
                rangeArc(1, phase.periodLengthDays, colors.period, expected)
                // Ovulation marker (peak of the fertile window) — a tick at the middle of the ovulation day.
                radialTick((phase.estimatedOvulationDay - 0.5f) / expected, colors.ovulation, stroke * OVULATION_TICK_FACTOR)
                // Transition marker at the top: where this cycle ends and a new one begins.
                radialTick(0f, colors.transition, stroke * TRANSITION_TICK_FACTOR)
                // "You are here" marker at the current day.
                val you = pointAt(phase.cycleProgress)
                drawCircle(colors.youRing, radius = stroke * YOU_RING_FACTOR, center = you)
                drawCircle(colors.youDot, radius = stroke * YOU_DOT_FACTOR, center = you)
            } else {
                // Still-learning state: just the transition tick so the ring reads as a cycle.
                radialTick(0f, colors.transition, stroke * TRANSITION_TICK_FACTOR)
            }
        }

        // Centre: the days-until headline + label (decorative for a11y; the summary is on the outer Column).
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = centerMaxWidth),
        ) {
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
private fun Legend(colors: WheelColors) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The three filled BANDS (the ovulation marker is labelled inline on the ring, Task 1), in the
        // fixed order pre-period → period → fertile (est.).
        LegendItem(colors.prePeriod, R.string.home_legend_pre_period)
        LegendItem(colors.period, R.string.home_legend_period)
        LegendItem(colors.fertile, R.string.home_legend_fertile)
    }
}

@Composable
private fun LegendItem(color: Color, labelRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Which centre state the wheel shows. Extracted as a PURE decision (below) because this branch is where
 * the "ended period still reads as ongoing" defect lived, and the composable that renders it can only be
 * tested on a device — so without this seam the JVM suite cannot tell a fixed build from a broken one.
 */
internal enum class WheelCenterState { BLEEDING_NOW, NO_GUESS, STILL_LEARNING, COUNTDOWN }

/** Which phase-line label the wheel shows. Pure decision; the composable resolves it to a string. */
internal enum class WheelPhaseLabel { NONE, FROM_PHASE, PERIOD_ENDED_TODAY, BLEEDING_ENDED_TODAY }

/**
 * BLEEDING_NOW is gated on [BleedingToday.IN_PROGRESS] alone — never on "today is a bleeding day".
 * Once the period is closed out the wheel falls through to the ordinary prediction states, so the glance
 * surface returns to its job (UX-UI-GUIDE §5) instead of asserting she is still on her period.
 */
internal fun wheelCenterStateOf(state: HomeUiState): WheelCenterState = when {
    state.bleedingToday == BleedingToday.IN_PROGRESS -> WheelCenterState.BLEEDING_NOW
    state.prediction != null -> WheelCenterState.COUNTDOWN
    state.noForecast == null || state.noForecast == NoForecast.STILL_LEARNING -> WheelCenterState.STILL_LEARNING
    else -> WheelCenterState.NO_GUESS
}

/**
 * Keyed off [HomeUiState.bleedingToday] rather than [HomeUiState.phase] so the close-out is still
 * acknowledged in the states where `phase` is null (too little history for a prediction, or a
 * menstruation-masking method). On a masking method the bleed is a withdrawal/breakthrough bleed, not
 * menstruation (§B.2), so it is relabelled "bleeding", as is the rest of the wheel and Insights.
 */
internal fun wheelPhaseLabelOf(state: HomeUiState): WheelPhaseLabel = when {
    state.bleedingToday == BleedingToday.ENDED_TODAY && state.masksMenstruation ->
        WheelPhaseLabel.BLEEDING_ENDED_TODAY
    state.bleedingToday == BleedingToday.ENDED_TODAY -> WheelPhaseLabel.PERIOD_ENDED_TODAY
    state.phase != null -> WheelPhaseLabel.FROM_PHASE
    else -> WheelPhaseLabel.NONE
}

/** A marker label + the ring fraction [0,1) it is anchored to. */
private data class RingLabel(val fraction: Float, val text: String)

/**
 * The marker labels to draw (Task 1), priority-ordered Today > Ovulation > Next-cycle. Labels closer
 * than [LABEL_MIN_SEP_FRACTION] to an already-kept label (accounting for ring wrap-around) are dropped,
 * so a marker the "you" dot is currently sitting on doesn't get a doubled/overlapping label.
 */
@Composable
private fun rememberRingLabels(d: WheelDisplay): List<RingLabel> {
    val phase = d.phase ?: return emptyList()
    val expected = phase.expectedCycleLengthDays.toFloat()
    val candidates = listOf(
        RingLabel(phase.cycleProgress, stringResource(R.string.home_wheel_label_today)),
        RingLabel((phase.estimatedOvulationDay - 0.5f) / expected, stringResource(R.string.home_wheel_label_ovulation)),
        RingLabel(0f, stringResource(R.string.home_wheel_label_next_cycle)),
    )
    val kept = mutableListOf<RingLabel>()
    for (c in candidates) {
        if (kept.none { ringFractionGap(it.fraction, c.fraction) < LABEL_MIN_SEP_FRACTION }) kept.add(c)
    }
    return kept
}

/** Shortest gap between two ring fractions, treating 0 and 1 as the same point (the top). */
private fun ringFractionGap(a: Float, b: Float): Float {
    val diff = abs(a - b) % 1f
    return min(diff, 1f - diff)
}

/** The four theme-derived arc/marker colours, spread across distinct tones (Task 4). */
private data class WheelColors(
    val track: Color,
    val period: Color,
    val fertile: Color,
    val prePeriod: Color,
    val ovulation: Color,
    val transition: Color,
    val youDot: Color,
    val youRing: Color,
    val label: Color,
)

/**
 * Derive the wheel palette from theme roles. Period keeps the full-strength `primary`; fertile and
 * pre-period are the theme's `tertiary`/`secondary` pulled toward the ring track by increasing amounts,
 * so the three bands occupy three clearly separated TONES even when a theme's accents share one hue
 * (verified across all 9 palettes × light/dark — worst-case Oklab separation ≈ 0.11, comfortably above
 * the ~0.02 just-noticeable threshold). Ovulation/you use the high-contrast `onSurface` neutral.
 */
@Composable
private fun rememberWheelColors(): WheelColors {
    val cs = MaterialTheme.colorScheme
    return WheelColors(
        track = cs.surfaceVariant,
        period = cs.primary,
        fertile = lerp(cs.tertiary, cs.surfaceVariant, FERTILE_TONE_BLEND),
        prePeriod = lerp(cs.secondary, cs.surfaceVariant, PRE_PERIOD_TONE_BLEND),
        ovulation = cs.onSurface,
        transition = cs.onSurfaceVariant,
        youDot = cs.onSurface,
        youRing = cs.surface,
        label = cs.onSurfaceVariant,
    )
}

/** The computed, localized display model for the wheel. */
private data class WheelDisplay(
    val headline: String,
    val label: String,
    val phase: CyclePhaseInfo?,
    val phaseLine: String,
    /**
     * The single caption under the phase line: "Based on your last N cycles · confidence" plus — only
     * when a countdown estimate is actually shown — the §B.3 clarifier sentence. Null with no prediction.
     */
    val finePrint: String?,
    val a11y: String,
)

/**
 * Center headline/label + the spoken status phrase for one wheel state. [showNote] marks the states that
 * show a countdown ESTIMATE — it appends the §B.3 clarifier sentence to the fine-print caption, as that
 * caption's second LINE. It has not been a separate text NODE since the caption merge, which is what
 * keeps a screen reader announcing the caption once.
 */
private data class WheelCenter(val headline: String, val label: String, val showNote: Boolean, val statusPhrase: String)

@Composable
private fun rememberWheelDisplay(state: HomeUiState): WheelDisplay {
    val cycleDay = state.cycleDay ?: 0
    val phase = state.phase
    val prediction = state.prediction

    // On the day a period is closed out, the phase LABEL carries the acknowledgement. It goes here and
    // not in the ring centre deliberately: the centre block is width-bounded to the ring's inner hole
    // (CENTER_TEXT_WIDTH_FACTOR) and its wordiest state already grazes the stroke at large font scales,
    // whereas this line is full-width, uncapped and has no maxLines (so it wraps, never truncates) —
    // "Period ended today · Day 5" is shorter than the shipping "Fertile window (estimate) · Day 14",
    // adding no layout risk at any font scale. The decision itself lives in [wheelPhaseLabelOf].
    val phaseLabel = when (wheelPhaseLabelOf(state)) {
        WheelPhaseLabel.PERIOD_ENDED_TODAY -> stringResource(R.string.home_phase_period_ended)
        WheelPhaseLabel.BLEEDING_ENDED_TODAY -> stringResource(R.string.home_phase_bleeding_ended)
        WheelPhaseLabel.FROM_PHASE -> phase?.phase?.let { stringResource(it.labelRes()) }
        WheelPhaseLabel.NONE -> null
    }
    val phaseLine = if (phaseLabel != null) {
        stringResource(R.string.home_phase_day_line, phaseLabel, cycleDay)
    } else {
        stringResource(R.string.home_cycle_day, cycleDay)
    }
    val estimateNote = stringResource(R.string.home_wheel_estimate_note)
    val rangesNote = stringResource(R.string.home_wheel_ranges_a11y)
    // (The fertility caution is NOT read here: it renders as its own text node in [CycleFootnotes] so a
    // screen reader announces it exactly once. A local for it lingered unused after that move.)
    val cycleDayPhrase = stringResource(R.string.home_a11y_cycle_day, cycleDay)

    // TASK 3: "based on your last N cycles · <confidence>" — shown whenever a real prediction exists, so
    // logging more history has a visible, honest effect (count climbs, confidence firms, band tightens).
    // When something other than her past cycles sets the window, the line names that instead of a count.
    val masked = state.masksMenstruation
    val historyLine: String? = if (prediction != null) {
        val confidence = when (prediction.confidence) {
            PredictionConfidence.LOW -> stringResource(
                if (prediction.latestStartEpochDay < state.todayEpochDay) R.string.home_wheel_conf_low_passed else R.string.home_wheel_conf_low,
            )
            PredictionConfidence.MODERATE -> stringResource(R.string.home_wheel_conf_moderate)
            PredictionConfidence.HIGH -> stringResource(R.string.home_wheel_conf_high)
        }
        val count = prediction.basedOnCycleCount
        when (prediction.reason) {
            PredictionReason.PACK_SCHEDULE -> stringResource(R.string.home_wheel_history_pack, confidence)
            PredictionReason.EMERGENCY_PILL -> stringResource(R.string.home_wheel_history_emergency_pill)
            PredictionReason.OVULATION_SIGN ->
                pluralStringResource(R.plurals.home_wheel_history_ovulation_sign, count, count, confidence)
            PredictionReason.RUNNING_LONG -> {
                val days = (prediction.latestStartEpochDay - state.todayEpochDay).toInt()
                pluralStringResource(R.plurals.home_wheel_history_running_long, days, days)
            }
            PredictionReason.AFTER_STOPPING ->
                pluralStringResource(R.plurals.home_wheel_history_after_stopping, count, count, confidence)
            else -> pluralStringResource(
                if (masked) R.plurals.home_wheel_history_masked else R.plurals.home_wheel_history,
                count,
                count,
                confidence,
            )
        }
    } else {
        null
    }

    // Branch choice is the pure [wheelCenterStateOf]; this `when` only resolves the chosen state to
    // strings. ENDED_TODAY is NOT a centre state of its own — it deliberately falls through to the
    // ordinary prediction states, so the glance surface returns to its job (UX-UI-GUIDE §5:
    // days-until-next-period as a range) and stops contradicting Insights, which already shows the
    // forecast in this state. Nothing is lost: the phase line above says "Period ended today", the ring
    // still draws her period band with the "you" dot inside it, the Calendar still tints today, and
    // Today still shows "Ended today" beside the "Still going" undo.
    // `prediction == null` stands in for STILL_LEARNING, and `else` for COUNTDOWN, only so the compiler can
    // smart-cast `prediction` below; with the two arms above ruled out they are the same thing.
    val centerState = wheelCenterStateOf(state)
    val c: WheelCenter = when {
        centerState == WheelCenterState.BLEEDING_NOW -> WheelCenter(
            stringResource(if (masked) R.string.home_wheel_bleeding_now else R.string.home_wheel_period_now),
            stringResource(R.string.home_wheel_period_now_label, cycleDay),
            false,
            stringResource(if (masked) R.string.home_a11y_bleeding_now else R.string.home_a11y_period_now),
        )
        // The generic "log a couple of cycles for an estimate" would be a false promise here, so each
        // reason has its own words.
        centerState == WheelCenterState.NO_GUESS -> when (state.noForecast) {
            NoForecast.AFTER_STOPPING -> WheelCenter(
                stringResource(R.string.home_wheel_learning),
                stringResource(R.string.home_wheel_after_stopping_label),
                false,
                stringResource(R.string.home_a11y_after_stopping),
            )
            NoForecast.NO_PLANNED_BREAK -> WheelCenter(
                stringResource(R.string.home_wheel_method),
                stringResource(R.string.home_wheel_no_break_label),
                false,
                stringResource(R.string.home_a11y_no_break),
            )
            NoForecast.NOTHING_LOGGED_LATELY -> WheelCenter(
                stringResource(R.string.home_wheel_method),
                stringResource(R.string.home_wheel_nothing_logged_label),
                false,
                stringResource(R.string.home_a11y_nothing_logged),
            )
            else -> WheelCenter(
                stringResource(R.string.home_wheel_method),
                stringResource(R.string.home_wheel_method_label),
                false,
                stringResource(R.string.home_a11y_method),
            )
        }
        prediction == null -> WheelCenter(
            stringResource(R.string.home_wheel_learning),
            stringResource(if (masked) R.string.home_wheel_learning_label_masked else R.string.home_wheel_learning_label),
            false,
            stringResource(R.string.home_a11y_learning),
        )
        else -> {
            val today = state.todayEpochDay
            val earliest = (prediction.earliestStartEpochDay - today).toInt()
            val latest = (prediction.latestStartEpochDay - today).toInt()
            // Measured from the first estimate: the updated one always lies ahead.
            val likely = (prediction.expectedStartEpochDay - today).toInt()
            when {
                latest < 0 || prediction.reason == PredictionReason.RUNNING_LONG -> {
                    val daysPast = (-likely).coerceAtLeast(0)
                    WheelCenter(
                        stringResource(if (masked) R.string.home_wheel_later_masked else R.string.home_wheel_later),
                        pluralStringResource(
                            if (masked) R.plurals.home_wheel_later_label_masked else R.plurals.home_wheel_later_label,
                            daysPast, daysPast,
                        ),
                        true,
                        pluralStringResource(
                            if (masked) R.plurals.home_a11y_next_later_masked else R.plurals.home_a11y_next_later,
                            daysPast, daysPast,
                        ),
                    )
                }
                likely <= 0 -> WheelCenter(
                    stringResource(R.string.home_wheel_any_day),
                    stringResource(if (masked) R.string.home_wheel_any_day_label_masked else R.string.home_wheel_any_day_label),
                    true,
                    stringResource(if (masked) R.string.home_a11y_next_any_day_masked else R.string.home_a11y_next_any_day),
                )
                else -> {
                    val lo = earliest.coerceAtLeast(0)
                    WheelCenter(
                        stringResource(R.string.home_wheel_days_range, lo, latest),
                        stringResource(if (masked) R.string.home_wheel_days_label_masked else R.string.home_wheel_days_label),
                        true,
                        pluralStringResource(
                            if (masked) R.plurals.home_a11y_next_range_masked else R.plurals.home_a11y_next_range,
                            latest, lo, latest,
                        ),
                    )
                }
            }
        }
    }

    // One caption merges Task 3's provenance with the §B.3 estimate clarifier, the clarifier on its own
    // LINE (the joiner carries a \n) — still one text node, so TalkBack announces it once. While bleeding
    // (or in any state without a shown countdown, c.showNote == false) the clarifier half stays off —
    // there is no estimate on screen to clarify, and claiming one would be false. Sentence composition
    // AND the line break live in the home_wheel_fine_print* format strings, never hardcoded here
    // (localizable: a translator can move or drop the break).
    val finePrint: String? = when {
        historyLine == null -> null
        c.showNote -> stringResource(R.string.home_wheel_fine_print, historyLine, estimateNote)
        else -> stringResource(R.string.home_wheel_fine_print_history_only, historyLine)
    }

    // Describes the GRAPHIC only. The fine-print caption and the fertility caution are deliberately NOT
    // folded in: they render as their own text nodes in [CycleFootnotes] below the card, so repeating
    // them here would make a screen reader announce each of them twice.
    val a11y = buildString {
        append(cycleDayPhrase)
        if (phaseLabel != null) append(" ").append(phaseLabel).append(".")
        append(" ").append(c.statusPhrase)
        if (phase != null) append(" ").append(rangesNote)
    }

    return WheelDisplay(c.headline, c.label, phase, phaseLine, finePrint, a11y)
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
private const val WHEEL_SIZE_DP = 260
private const val STROKE_DP = 20
// Centre-text bound: the widest square inscribed in the ring's inner hole is (Ø − 2×stroke) × 1/√2.
// Capping the centre Column at that width makes every state's copy wrap inside the circle (UI-rendering
// constant, not clinical).
private const val CENTER_TEXT_WIDTH_FACTOR = 0.7071f
private const val TICK_WIDTH_DP = 3
private const val LABEL_GAP_DP = 6 // gap between the ring's outer edge and a marker label
// Shrink-to-fit floor: the ring never scales below this fraction of WHEEL_SIZE_DP (keeps the graphic
// legible on very narrow screens / large font scales; below this we'd rather the layout clip than vanish).
private const val MIN_RING_SCALE = 0.6f
// Iterations to converge the ring size against the (unscaled) label extents. 4 is ample in practice.
private const val SHRINK_TO_FIT_PASSES = 4
private const val START_ANGLE = -90f // 12 o'clock
private const val FULL_SWEEP = 360f
private const val OVULATION_TICK_FACTOR = 0.75f
private const val TRANSITION_TICK_FACTOR = 0.95f
private const val YOU_RING_FACTOR = 0.58f
private const val YOU_DOT_FACTOR = 0.40f
// Two marker labels closer than this fraction of the ring apart → keep only the higher-priority one.
private const val LABEL_MIN_SEP_FRACTION = 0.07f
// Task-4 tone spread (fraction each band is pulled toward the ring track). Chosen by a perceptual
// (Oklab) analysis across all themes so the three bands stay clearly separated in shade; see
// rememberWheelColors. UI-rendering constants, not clinical values.
private const val FERTILE_TONE_BLEND = 0.28f
private const val PRE_PERIOD_TONE_BLEND = 0.55f
