package com.hxxp.sable.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.domain.cycle.CycleFlag
import com.hxxp.sable.domain.cycle.CycleFlagCode
import com.hxxp.sable.domain.cycle.CycleHistory
import com.hxxp.sable.domain.cycle.FlowHistory
import com.hxxp.sable.ui.common.flowLabel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Insights — the "understand my body" payoff (UX-UI-GUIDE.md §5). This increment (INSIGHTS-PLAN.md Phase
 * 0/1) shows the retrospective **"your typical cycle"** summary of all four FIGO vital signs Sable can
 * compute (frequency/regularity/duration from period dates, plus VOLUME/flow from the flow log), each with
 * honest data-sufficiency gating ("log a little more to see this"), then the four trend charts, the
 * contraception masking note, and a first-run empty state. Colours from theme roles; the summary is stats,
 * NOT a duplicate of the Cycle tab's live countdown. All LOGS-derived; nothing here diagnoses.
 */
@Composable
fun InsightsScreen(
    modifier: Modifier = Modifier,
    viewModel: InsightsViewModel = viewModel(factory = InsightsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    InsightsContent(state = state, modifier = modifier)
}

// internal (not private) so a screenshot/behaviour test can render it with a constructed state.
@Composable
internal fun InsightsContent(state: InsightsUiState, modifier: Modifier = Modifier) {
    if (state.loading) {
        Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.insights_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        val history = state.history
        if (history == null || !history.hasAnyData) {
            Text(
                text = stringResource(R.string.insights_empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (state.maskingActive) MaskingNote()
            TypicalCycleCard(history, state.flowHistory)
            // Flags sit directly under the summary, ABOVE the trends: a "worth mentioning to a clinician"
            // pattern is the most actionable thing on this page when it fires, and burying it below three
            // charts would cost the user two screens of scrolling. They are rare and take no space when
            // nothing trips (deliberate deviation from INSIGHTS-PLAN.md §1's Summary→Trends→Flags order).
            if (state.flags.isNotEmpty()) FlagsSection(state.flags, state.maskingActive)
            // Trends (INSIGHTS-PLAN.md Phase 1.2/1.4/1.5): each needs ≥2 points to be an honest series.
            if (history.cycleLengths.size >= MIN_CHART_POINTS) CycleLengthChartCard(history)
            if (history.periodDurations.size >= MIN_CHART_POINTS) DurationChartCard(history)
            if (state.flowHistory.perCyclePeaks.size >= MIN_CHART_POINTS) FlowTrendChartCard(state.flowHistory)
        }
    }
}

@Composable
private fun MaskingNote() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.insights_masking_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun TypicalCycleCard(h: CycleHistory, flow: FlowHistory) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = stringResource(R.string.insights_summary_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            StatTile(
                label = stringResource(R.string.insights_cycle_length_label),
                value = cycleLengthValue(h),
                sub = rangeText(h.cycleLengthMinDays, h.cycleLengthMaxDays),
            )
            StatTile(
                label = stringResource(R.string.insights_regularity_label),
                value = regularityValue(h),
            )
            StatTile(
                label = stringResource(R.string.insights_period_length_label),
                value = durationValue(h),
                sub = rangeText(h.bleedingDurationMinDays, h.bleedingDurationMaxDays),
            )
            // The fourth FIGO vital sign, VOLUME — the user's own ordinal flow tier, never a mL figure.
            StatTile(
                label = stringResource(R.string.insights_flow_label),
                value = flowValue(flow),
                sub = flowRangeText(flow),
            )
        }
    }
}

// ── Non-diagnostic flags (Phase 2, SCIENCE-FRAMEWORK.md §4) ─────────────────────────────────────────

/** The "worth mentioning" section. Rendered only when something actually tripped — never as an empty shell. */
@Composable
private fun FlagsSection(flags: List<CycleFlag>, maskingActive: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.insights_flags_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.insights_flags_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        flags.forEach { FlagCard(it, maskingActive) }
    }
}

/**
 * One flag: the observation → the **why** (built from the very numbers that tripped it) → the clinician
 * nudge, which is never omitted (guardrail #5). Icon + text carry the meaning, never colour alone; the
 * calm default Card is deliberate — an `errorContainer` red would read as an emergency, and these are
 * "worth noting", not alarms. Announced as one TalkBack node so the nudge is never heard in isolation.
 */
@Composable
private fun FlagCard(flag: CycleFlag, maskingActive: Boolean) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null, // decorative — the title/why/nudge already say it
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = flagTitle(flag, maskingActive), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = flagWhy(flag, maskingActive),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.insights_flag_clinician_nudge),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * Under a hormonal method the bleed is a withdrawal bleed, so the duration flag must not call it a
 * "period" — the masking note directly above says the opposite (E1). Only DURATION can reach here while
 * masked; the timing flags are suppressed upstream by the engine.
 */
@Composable
private fun flagTitle(flag: CycleFlag, maskingActive: Boolean): String = stringResource(
    when (flag.code) {
        CycleFlagCode.CYCLE_SHORT -> R.string.insights_flag_cycle_short_title
        CycleFlagCode.CYCLE_LONG -> R.string.insights_flag_cycle_long_title
        CycleFlagCode.IRREGULAR -> R.string.insights_flag_irregular_title
        CycleFlagCode.PROLONGED_BLEEDING ->
            if (maskingActive) R.string.insights_flag_prolonged_title_masked
            else R.string.insights_flag_prolonged_title
    },
)

/** The "why", built from the flag's own numbers + its ClinicalConstants threshold — so it can't drift. */
@Composable
private fun flagWhy(flag: CycleFlag, maskingActive: Boolean): String = when (flag.code) {
    CycleFlagCode.CYCLE_SHORT -> stringResource(
        R.string.insights_flag_cycle_short_why, flag.affectedCount, flag.consideredCount, flag.thresholdDays,
    )
    CycleFlagCode.CYCLE_LONG -> stringResource(
        R.string.insights_flag_cycle_long_why, flag.affectedCount, flag.consideredCount, flag.thresholdDays,
    )
    // observedVariationDays is non-null for IRREGULAR by CycleFlag's own `require` invariant.
    CycleFlagCode.IRREGULAR -> stringResource(
        R.string.insights_flag_irregular_why,
        flag.consideredCount,
        flag.observedVariationDays ?: 0,
        flag.thresholdDays,
    )
    CycleFlagCode.PROLONGED_BLEEDING -> stringResource(
        if (maskingActive) R.string.insights_flag_prolonged_why_masked else R.string.insights_flag_prolonged_why,
        flag.affectedCount, flag.consideredCount, flag.thresholdDays,
    )
}

/** One stat: label + value (+ optional range sub-line), announced together as one TalkBack node. */
@Composable
private fun StatTile(label: String, value: String, sub: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (sub != null) {
            Text(text = sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Value builders (composable, because they resolve plural/label string resources) ──────────────────

@Composable
private fun cycleLengthValue(h: CycleHistory): String =
    h.typicalCycleLengthDays?.let { days(it) } ?: stringResource(R.string.insights_still_learning_cycle)

@Composable
private fun durationValue(h: CycleHistory): String =
    h.typicalBleedingDurationDays?.let { days(it) } ?: stringResource(R.string.insights_still_learning_duration)

@Composable
private fun flowValue(flow: FlowHistory): String =
    flow.typicalPeak?.let { flowLabel(it) } ?: stringResource(R.string.insights_still_learning_flow)

/** "Light–Heavy" spread of the per-cycle peaks, or null when every cycle peaked at the same tier. */
@Composable
private fun flowRangeText(flow: FlowHistory): String? {
    val lo = flow.lightestPeak
    val hi = flow.heaviestPeak
    return if (lo != null && hi != null && lo != hi) {
        stringResource(R.string.insights_flow_range, flowLabel(lo), flowLabel(hi))
    } else {
        null
    }
}

@Composable
private fun regularityValue(h: CycleHistory): String {
    val variation = h.cycleLengthVariationDays
    return when {
        // Hold the regularity verdict until ≥3 cycle lengths — a two-cycle spread is too thin (and one
        // un-logged period could flip it), matching the app's ≥3-cycle "still learning" threshold.
        variation == null || h.isRegular == null || h.completedCycleCount < REGULARITY_MIN_CYCLES ->
            stringResource(R.string.insights_still_learning_regularity)
        variation == 0 -> stringResource(R.string.insights_regular_identical)
        h.isRegular == true -> pluralStringResource(R.plurals.insights_regular, variation, variation)
        else -> pluralStringResource(R.plurals.insights_variable, variation, variation)
    }
}

/** Minimum completed cycles before the summary shows a regularity verdict (else "still learning"). */
private const val REGULARITY_MIN_CYCLES = 3

/** "N–M days" when the range is a spread, else null (a single value already carries it). */
@Composable
private fun rangeText(min: Int?, max: Int?): String? =
    if (min != null && max != null && min != max) stringResource(R.string.insights_range, min, max) else null

@Composable
private fun days(n: Int): String = pluralStringResource(R.plurals.insights_days, n, n)

// ── Trend charts (Phase 1.2/1.4/1.5) ──────────────────────────────────────────────────────────────────

/** Cycle-length over time, with the FIGO 24–38-day normal band as fixed context. */
@Composable
private fun CycleLengthChartCard(h: CycleHistory) {
    val values = h.cycleLengths.map { it.lengthDays }
    val min = values.min()
    val max = values.max()
    val median = h.typicalCycleLengthDays ?: min
    val bandLow = ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS
    val bandHigh = ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS
    val takeaway = if (min == max) {
        pluralStringResource(R.plurals.insights_cycle_takeaway_same, min, min, bandLow, bandHigh)
    } else {
        stringResource(R.string.insights_cycle_takeaway_range, min, max, median, bandLow, bandHigh)
    }
    InsightChartCard(
        title = stringResource(R.string.insights_cycle_chart_title),
        takeaway = takeaway,
        chartA11y = stringResource(R.string.insights_cycle_a11y, values.size, min, max, median, bandLow, bandHigh),
        caption = stringResource(R.string.insights_cycle_band_caption),
        tableHeaderValue = stringResource(R.string.insights_table_length),
        tableRows = h.cycleLengths.map { formatShortDate(it.startEpochDay) to days(it.lengthDays) },
        chart = {
            TrendChart(
                points = h.cycleLengths.map { TrendPoint(it.startEpochDay, it.lengthDays.toFloat()) },
                yMin = (minOf(bandLow, min) - Y_PAD).toFloat(),
                yMax = (maxOf(bandHigh, max) + Y_PAD).toFloat(),
                bandLow = bandLow.toFloat(),
                bandHigh = bandHigh.toFloat(),
                referenceLine = null,
            )
        },
    )
}

/** Period (bleeding) length over time, with a dashed reference line at the ≤8-day "prolonged" threshold. */
@Composable
private fun DurationChartCard(h: CycleHistory) {
    val values = h.periodDurations.map { it.durationDays }
    val min = values.min()
    val max = values.max()
    val median = h.typicalBleedingDurationDays ?: min
    val ref = ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS
    val takeaway = if (min == max) {
        pluralStringResource(R.plurals.insights_duration_takeaway_same, min, min, ref)
    } else {
        stringResource(R.string.insights_duration_takeaway_range, min, max, median, ref)
    }
    InsightChartCard(
        title = stringResource(R.string.insights_duration_chart_title),
        takeaway = takeaway,
        chartA11y = stringResource(R.string.insights_duration_a11y, values.size, min, max, median, ref),
        caption = stringResource(R.string.insights_duration_ref_caption),
        tableHeaderValue = stringResource(R.string.insights_table_length),
        tableRows = h.periodDurations.map { formatShortDate(it.startEpochDay) to days(it.durationDays) },
        chart = {
            TrendChart(
                points = h.periodDurations.map { TrendPoint(it.startEpochDay, it.durationDays.toFloat()) },
                yMin = 0f,
                yMax = (maxOf(ref, max) + Y_PAD).toFloat(),
                bandLow = null,
                bandHigh = null,
                referenceLine = ref.toFloat(),
            )
        },
    )
}

/**
 * Flow (VOLUME) over time — the fourth vital sign. Ordinal per-cycle PEAK on a fixed tier ladder; no mL,
 * no normal-range band (heaviness has no honest ordinal threshold — that is the later mL/PBAC screen's
 * job), and deliberately NO "trending heavier" claim (weak-evidence; INSIGHTS-PLAN.md 1.5 / Phase 2.4).
 */
@Composable
private fun FlowTrendChartCard(flow: FlowHistory) {
    val peaks = flow.perCyclePeaks
    val lightest = flow.lightestPeak ?: return
    val heaviest = flow.heaviestPeak ?: return
    val typical = flow.typicalPeak ?: lightest
    val lightestLabel = flowLabel(lightest)
    val heaviestLabel = flowLabel(heaviest)
    val typicalLabel = flowLabel(typical)
    val count = peaks.size
    val sameTier = lightest == heaviest
    val takeaway = if (sameTier) {
        stringResource(R.string.insights_flow_takeaway_same, typicalLabel)
    } else {
        stringResource(R.string.insights_flow_takeaway_range, lightestLabel, heaviestLabel, typicalLabel)
    }
    val chartA11y = if (sameTier) {
        stringResource(R.string.insights_flow_a11y_same, count, typicalLabel)
    } else {
        stringResource(R.string.insights_flow_a11y_range, count, lightestLabel, heaviestLabel, typicalLabel)
    }
    InsightChartCard(
        title = stringResource(R.string.insights_flow_chart_title),
        takeaway = takeaway,
        chartA11y = chartA11y,
        caption = stringResource(R.string.insights_flow_scale_caption),
        tableHeaderValue = stringResource(R.string.insights_table_flow),
        tableRows = peaks.map { formatShortDate(it.startEpochDay) to flowLabel(it.peak) },
        chart = {
            FlowBarChart(
                barCodes = peaks.map { it.peak.code },
                tierLabels = FlowIntensity.entries.map { flowLabel(it) },
            )
        },
    )
}

private const val MIN_CHART_POINTS = 2
private const val Y_PAD = 2 // days of vertical headroom around the band/data

private val insightsDateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatShortDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(insightsDateFormatter)
