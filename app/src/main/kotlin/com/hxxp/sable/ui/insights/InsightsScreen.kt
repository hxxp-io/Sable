package com.hxxp.sable.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import com.hxxp.sable.domain.cycle.CycleHistory
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Insights — the "understand my body" payoff (UX-UI-GUIDE.md §5). This first increment (INSIGHTS-PLAN.md
 * Phase 0/1.1) shows the retrospective **"your typical cycle"** summary of the FIGO vital signs Sable can
 * already compute (frequency/regularity/duration), with honest data-sufficiency gating ("log a little more
 * to see this"), the contraception masking note, and a first-run empty state. Trend charts, flags, and
 * forecasts land in later phases. Colours from theme roles; the summary is stats, NOT a duplicate of the
 * Cycle tab's live countdown. All LOGS-derived; nothing here diagnoses.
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
            TypicalCycleCard(history)
            // Trends (INSIGHTS-PLAN.md Phase 1.2/1.4): each needs ≥2 points to be an honest series.
            if (history.cycleLengths.size >= MIN_CHART_POINTS) CycleLengthChartCard(history)
            if (history.periodDurations.size >= MIN_CHART_POINTS) DurationChartCard(history)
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
private fun TypicalCycleCard(h: CycleHistory) {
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
        }
    }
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

// ── Value builders (composable, because they resolve plural string resources) ───────────────────────

@Composable
private fun cycleLengthValue(h: CycleHistory): String =
    h.typicalCycleLengthDays?.let { days(it) } ?: stringResource(R.string.insights_still_learning_cycle)

@Composable
private fun durationValue(h: CycleHistory): String =
    h.typicalBleedingDurationDays?.let { days(it) } ?: stringResource(R.string.insights_still_learning_duration)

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

// ── Trend charts (Phase 1.2/1.4) ────────────────────────────────────────────────────────────────────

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
        bandCaption = stringResource(R.string.insights_cycle_band_caption),
        tableHeaderValue = stringResource(R.string.insights_table_length),
        tableRows = h.cycleLengths.map { formatShortDate(it.startEpochDay) to days(it.lengthDays) },
        points = h.cycleLengths.map { TrendPoint(it.startEpochDay, it.lengthDays.toFloat()) },
        yMin = (minOf(bandLow, min) - Y_PAD).toFloat(),
        yMax = (maxOf(bandHigh, max) + Y_PAD).toFloat(),
        bandLow = bandLow.toFloat(),
        bandHigh = bandHigh.toFloat(),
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
        bandCaption = stringResource(R.string.insights_duration_ref_caption),
        tableHeaderValue = stringResource(R.string.insights_table_length),
        tableRows = h.periodDurations.map { formatShortDate(it.startEpochDay) to days(it.durationDays) },
        points = h.periodDurations.map { TrendPoint(it.startEpochDay, it.durationDays.toFloat()) },
        yMin = 0f,
        yMax = (maxOf(ref, max) + Y_PAD).toFloat(),
        referenceLine = ref.toFloat(),
    )
}

private const val MIN_CHART_POINTS = 2
private const val Y_PAD = 2 // days of vertical headroom around the band/data

private val insightsDateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatShortDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(insightsDateFormatter)
