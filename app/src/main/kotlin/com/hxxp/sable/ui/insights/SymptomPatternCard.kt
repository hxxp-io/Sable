package com.hxxp.sable.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.domain.tracker.PatternTiming
import com.hxxp.sable.domain.tracker.SymptomPattern
import com.hxxp.sable.domain.tracker.SymptomPatternReport
import com.hxxp.sable.ui.tracker.trackerOptionLabelRes

/**
 * "Around your period": which logged symptoms and moods keep company with the user's own periods. Three
 * states, all shown with the same weight (DATA-INTERCONNECTIONS D4/D5): still collecting (with the count so
 * far and what is needed), nothing stands out (a normal result, said as one), and the patterns with both of
 * their counts, so the comparison can be judged by the reader. Describes logs; never a cause or a diagnosis.
 */
@Composable
internal fun SymptomPatternCard(report: SymptomPatternReport, maskingActive: Boolean) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(
                    if (maskingActive) R.string.symptom_pattern_title_masked else R.string.symptom_pattern_title,
                ),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            when {
                !report.isReady -> {
                    Text(
                        text = stringResource(
                            if (maskingActive) R.string.symptom_pattern_progress_masked
                            else R.string.symptom_pattern_progress,
                            report.cyclesCompared,
                            ClinicalConstants.SYMPTOM_PATTERN_MIN_CYCLES,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Supporting(
                        stringResource(
                            if (maskingActive) R.string.symptom_pattern_needs_masked
                            else R.string.symptom_pattern_needs,
                            ClinicalConstants.SYMPTOM_PATTERN_MIN_DAYS_PER_WINDOW,
                            COMPARISON_FIRST_DAY,
                            COMPARISON_LAST_DAY,
                        ),
                    )
                    LateDays()
                }

                report.patterns.isEmpty() -> {
                    Text(
                        text = stringResource(
                            if (maskingActive) R.string.symptom_pattern_none_masked else R.string.symptom_pattern_none,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Basis(report, maskingActive)
                    LateDays()
                    Supporting(stringResource(R.string.symptom_pattern_footer))
                }

                else -> {
                    Supporting(
                        stringResource(
                            if (maskingActive) R.string.symptom_pattern_intro_masked
                            else R.string.symptom_pattern_intro,
                            COMPARISON_FIRST_DAY,
                            COMPARISON_LAST_DAY,
                        ),
                    )
                    if (report.cyclesCompared <= ClinicalConstants.SYMPTOM_PATTERN_EARLY_MAX_CYCLES) {
                        Text(
                            text = stringResource(R.string.symptom_pattern_early),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    val shown = if (showAll) report.patterns else report.patterns.take(MAX_COLLAPSED)
                    shown.forEach { PatternRow(it, maskingActive) }
                    val hidden = report.patterns.size - MAX_COLLAPSED
                    if (hidden > 0) {
                        TextButton(
                            onClick = { showAll = !showAll },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                if (showAll) stringResource(R.string.symptom_pattern_show_fewer)
                                else pluralStringResource(R.plurals.symptom_pattern_show_more, hidden, hidden),
                            )
                        }
                    }
                    Basis(report, maskingActive)
                    LateDays()
                    Supporting(stringResource(R.string.symptom_pattern_chance))
                    Supporting(stringResource(R.string.symptom_pattern_footer))
                }
            }
        }
    }
}

@Composable
private fun Basis(report: SymptomPatternReport, maskingActive: Boolean) = Supporting(
    pluralStringResource(
        if (maskingActive) R.plurals.symptom_pattern_basis_masked else R.plurals.symptom_pattern_basis,
        report.cyclesCompared,
        report.cyclesCompared,
    ),
)

@Composable
private fun PatternRow(pattern: SymptomPattern, maskingActive: Boolean) {
    // One TalkBack stop per symptom, so its two counts are always heard together.
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = stringResource(trackerOptionLabelRes(pattern.option)),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(
                when (pattern.timing) {
                    PatternTiming.BEFORE_PERIOD ->
                        if (maskingActive) R.string.symptom_pattern_before_masked else R.string.symptom_pattern_before
                    PatternTiming.DURING_PERIOD ->
                        if (maskingActive) R.string.symptom_pattern_during_masked else R.string.symptom_pattern_during
                },
                pattern.cyclesNearPeriod,
                pattern.cyclesCompared,
                ClinicalConstants.SYMPTOM_COMPARISON_START_OFFSET_DAYS, // the "first days" run up to it
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Supporting(
            stringResource(
                R.string.symptom_pattern_comparison,
                COMPARISON_FIRST_DAY,
                COMPARISON_LAST_DAY,
                pattern.cyclesInComparison,
                pattern.cyclesCompared,
            ),
        )
    }
}

@Composable
private fun Supporting(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The comparison week as cycle days, counting the first day of bleeding as day 1. */
private const val COMPARISON_FIRST_DAY = ClinicalConstants.SYMPTOM_COMPARISON_START_OFFSET_DAYS + 1
private const val COMPARISON_LAST_DAY = ClinicalConstants.SYMPTOM_COMPARISON_END_OFFSET_DAYS + 1

/** Rows shown before "show more" (layout, not clinical). */
private const val MAX_COLLAPSED = 5

@Composable
private fun LateDays() = Supporting(
    stringResource(R.string.symptom_pattern_late, ClinicalConstants.SYMPTOM_PATTERN_MAX_LOG_DELAY_DAYS),
)
