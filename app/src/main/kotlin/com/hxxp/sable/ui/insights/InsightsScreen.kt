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
import com.hxxp.sable.domain.cycle.CycleHistory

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
