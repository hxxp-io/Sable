package com.hxxp.sable.ui.insights

import android.provider.DocumentsContract
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.export.DoctorSummaryContent
import com.hxxp.sable.data.export.DoctorSummaryPdfWriter
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.CycleCalculations
import com.hxxp.sable.domain.cycle.CycleFlag
import com.hxxp.sable.domain.cycle.CycleFlagCode
import com.hxxp.sable.domain.cycle.CycleHistory
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistory
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.cycle.HmbTier
import com.hxxp.sable.domain.cycle.PbacCycleScore
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import com.hxxp.sable.domain.prediction.PredictionTrackRecord
import com.hxxp.sable.ui.common.birthControlEffectsRes
import com.hxxp.sable.ui.common.flowLabel
import com.hxxp.sable.ui.common.missedBleedAdviceRes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

        // Outside the has-data branch: someone may log an emergency pill before ever logging a period.
        if (state.forecast.emergencyPillAdvice) EmergencyPillNote()

        val missedBleedAdvice = state.forecast.missedBleedAdvice?.let(::missedBleedAdviceRes)
        val history = state.history
        if (history == null || !state.hasAnyData) {
            missedBleedAdvice?.let { ForecastNote(it) }
            Text(
                text = stringResource(R.string.insights_empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (state.maskingActive) MaskingNote(state.birthControl.current)
            TypicalCycleCard(history, state.flowHistory, state.maskingActive)
            // Doctor summary is a FIRST-CLASS action (Tier-2 #10 / UX §5): near the top, ≤2 taps, behind
            // an explicit plaintext-honesty dialog — the one sanctioned unencrypted artifact (Part E).
            DoctorSummaryAction(state)
            // Flags sit directly under the summary, ABOVE the trends: a "worth mentioning to a clinician"
            // pattern is the most actionable thing on this page when it fires, and burying it below three
            // charts would cost the user two screens of scrolling. They are rare and take no space when
            // nothing trips (deliberate deviation from INSIGHTS-PLAN.md §1's Summary→Trends→Flags order).
            if (state.flags.isNotEmpty()) FlagsSection(state.flags, state.maskingActive, state.settlingMonthsForProlonged())
            // The HMB/anemia SCREEN (Phase 2.4, SCIENCE §5) — per-cycle, so it sits with the flags but is
            // deliberately its own card: a screen with a stated score, not a FIGO majority-window pattern.
            state.hmbScore?.takeIf { it.tier != HmbTier.BELOW_SCREEN }?.let {
                HmbScreenCard(it, state.maskingActive, state.settlingMonthsForHeavy(it))
            }
            // Forward look (INSIGHTS-PLAN.md 3.1). Sits below the flags — a "worth mentioning" pattern
            // outranks planning — and above the trends, since "what's next" is why most people open this.
            // When birth control means there is no window to show, say why, once, calmly. The descriptive
            // charts below remain: they are her logged pattern, not a guess.
            state.forecast.noForecast?.let {
                NoForecastNote(it, missedBleedAdvice)
            }
            state.forecast.prediction?.let { prediction ->
                val daysSince = history.ongoingCycleStartEpochDay
                    ?.let { start -> (state.todayEpochDay - start).toInt() }
                ForecastCard(
                    prediction = prediction,
                    todayEpochDay = state.todayEpochDay,
                    maskingActive = state.maskingActive,
                    // Only the number the summary tile actually SHOWS (same ≥2-sample floor): the shift
                    // note exists to explain a visible on-screen contradiction, so below the floor —
                    // where the tile says "still learning" — there is no shown number to contradict.
                    ownTypicalCycleLengthDays = history.typicalCycleLengthDays
                        .takeIf { _ -> history.completedCycleCount >= MIN_TYPICAL_SAMPLES },
                    daysSinceLastStart = daysSince,
                    startedByNowTenths = daysSince?.let {
                        CycleCalculations.tenthsOfCyclesStartedWithin(
                            history.cycleLengths.filter { c -> c.counts }.map { c -> c.lengthDays },
                            it,
                        )
                    },
                    missedBleedAdvice = missedBleedAdvice,
                )
            }
            if (state.trackRecord.isReady) TrackRecordCard(state.trackRecord)
            if (state.symptomPatterns.hasSymptomLogs) {
                SymptomPatternCard(state.symptomPatterns, state.maskingActive)
            }
            // Trends (INSIGHTS-PLAN.md Phase 1.2/1.4/1.5): each needs ≥2 points to be an honest series.
            if (history.cycleLengths.size >= MIN_CHART_POINTS) CycleLengthChartCard(history)
            if (history.periodDurations.size >= MIN_CHART_POINTS) DurationChartCard(history, state.maskingActive)
            if (state.flowHistory.perCyclePeaks.size >= MIN_CHART_POINTS) FlowTrendChartCard(state.flowHistory)
        }

        // The medical disclaimer closes the page unconditionally — including in the empty state, so it
        // is present from first launch. Insights is where Sable does its most clinical-sounding talking
        // (FIGO reference ranges, "worth mentioning to a clinician" flags, an HMB/anemia screen), so
        // Part D #5's "the app never diagnoses" needs to be visible HERE, not only inside an exported
        // PDF the user may never generate.
        Text(
            text = stringResource(R.string.disclaimer_short),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * "Create doctor summary" (Phase 5.2): an explicit honesty dialog first — the file is plain and leaves
 * Sable's protection (Part E's sanctioned, user-initiated plaintext artifact; nothing is written until
 * the user both confirms AND picks a destination via the system file picker, so no permission and no
 * exported provider). Generation runs off the main thread; outcome lands as a discreet toast.
 */
@Composable
private fun DoctorSummaryAction(state: InsightsUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDialog by rememberSaveable { mutableStateOf(false) }

    // Resolved HERE, in composition, rather than via context.getString inside the result callbacks:
    // those callbacks are not composable, and querying resources off LocalContext skips Compose's
    // configuration tracking (lint: LocalContextGetResourceValueCall), so a locale or font-scale change
    // would not be observed. Hoisting also keeps the toasts on the same string-resolution path as the
    // rest of the screen.
    val savedMessage = stringResource(R.string.export_saved)
    val failedMessage = stringResource(R.string.export_failed)

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val history = state.history
        if (history == null) {
            // SAF already created the document; a silent bail would leave a stray empty "summary".
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        val content = DoctorSummaryContent.from(
            history = history,
            flowHistory = state.flowHistory,
            flags = state.flags,
            pbacScores = state.pbacScores,
            maskingActive = state.maskingActive,
            todayEpochDay = state.todayEpochDay,
            birthControl = state.birthControl.uses,
        )
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        DoctorSummaryPdfWriter(context).write(content, out)
                    } ?: error("stream")
                    true
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel // never swallow cancellation
                } catch (_: Exception) {
                    // A failed write must not leave a partial/empty "summary" behind at the chosen
                    // location — that file would look like real medical data and contain garbage.
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    false
                }
            }
            Toast.makeText(
                context,
                if (ok) savedMessage else failedMessage,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    OutlinedButton(
        onClick = { showDialog = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(R.string.export_button))
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.export_dialog_title)) },
            text = { Text(stringResource(R.string.export_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        val date = LocalDate.ofEpochDay(state.todayEpochDay)
                        createDocument.launch("sable-summary-$date.pdf")
                    },
                ) { Text(stringResource(R.string.export_dialog_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.export_dialog_cancel))
                }
            },
        )
    }
}

@Composable
private fun MaskingNote(use: ContraceptionUse?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.insights_masking_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            use?.let { birthControlEffectsRes(it.method, it.schedule) }?.let {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TypicalCycleCard(h: CycleHistory, flow: FlowHistory, maskingActive: Boolean) {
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
                // E1: on a hormonal method the bleed is withdrawal/breakthrough — the masking note
                // directly above says it isn't a true period, so this tile must not call it one.
                label = stringResource(
                    if (maskingActive) R.string.insights_period_length_label_masked
                    else R.string.insights_period_length_label,
                ),
                value = durationValue(h, maskingActive),
                sub = rangeText(h.bleedingDurationMinDays, h.bleedingDurationMaxDays),
            )
            // The fourth FIGO vital sign, VOLUME — the user's own ordinal flow tier, never a mL figure.
            StatTile(
                label = stringResource(R.string.insights_flow_label),
                value = flowValue(flow),
                sub = flowRangeText(flow),
            )
            if (h.someLeftOut) {
                Text(
                    text = stringResource(
                        if (maskingActive) R.string.insights_left_out_masked else R.string.insights_left_out,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── Forward forecast (Phase 3.1, SCIENCE-FRAMEWORK.md §1) ───────────────────────────────────────────

/**
 * What stands in for the forecast when birth control means there isn't one. "Still learning" gets only the
 * missed bleed advice, if any: the wheel and the summary above already ask for more logging.
 */
@Composable
private fun NoForecastNote(reason: NoForecast, missedBleedAdvice: Int?) = when (reason) {
    NoForecast.STILL_LEARNING -> if (missedBleedAdvice != null) ForecastNote(missedBleedAdvice) else Unit
    NoForecast.METHOD_HAS_NO_RHYTHM -> ForecastNote(R.string.insights_forecast_method_note)
    NoForecast.NO_PLANNED_BREAK -> ForecastNote(R.string.insights_forecast_no_break_note)
    NoForecast.AFTER_STOPPING ->
        ForecastNote(*listOfNotNull(R.string.insights_forecast_after_stopping_note, missedBleedAdvice).toIntArray())
    NoForecast.NOTHING_LOGGED_LATELY ->
        ForecastNote(*listOfNotNull(R.string.insights_forecast_nothing_logged_note, missedBleedAdvice).toIntArray())
}

/** Shown for the weeks the advice covers, bleeding or not: bleeding after the pill can be mistaken for a period. */
@Composable
private fun EmergencyPillNote() =
    ForecastNote(R.string.insights_emergency_pill_note, titleRes = R.string.tracker_opt_activity_emergency_pill)

/** A titled note, read by TalkBack as one passage. */
@Composable
private fun ForecastNote(vararg bodyRes: Int, titleRes: Int = R.string.insights_forecast_title) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            bodyRes.forEach {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What past estimates were worth, good or bad: the user's own evidence for how far to trust the next one. */
@Composable
private fun TrackRecordCard(record: PredictionTrackRecord) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.insights_track_record_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.insights_track_record_inside, record.scored, record.insideWindow),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = if (record.typicalMissDays == 0) {
                    stringResource(R.string.insights_track_record_typical_same_day)
                } else {
                    pluralStringResource(
                        R.plurals.insights_track_record_typical, record.typicalMissDays, record.typicalMissDays,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.insights_track_record_width, record.typicalWidthDays),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.insights_track_record_how),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The honest next-period forecast. §1 is categorical that this is a RANGE with a visible reason, never
 * "your period is on the 14th" — so this renders the engine's band as real dates plus the [PredictionReason]
 * behind its width, which the engine has always computed but nothing surfaced. The Cycle tab's wheel owns
 * the glanceable days-until countdown; this is deliberately the other half — the *why* and the *how* —
 * rather than a second countdown that could drift from it (both read the same engine).
 *
 * The whole card is one merged TalkBack node so the range is never heard without its reason. "How Sable
 * predicts this" is progressive disclosure (§B.6): the honest accuracy ceiling is one tap away, not
 * shouted, and not hidden.
 */
@Composable
private fun ForecastCard(
    prediction: NextPeriodPrediction,
    todayEpochDay: Long,
    maskingActive: Boolean,
    ownTypicalCycleLengthDays: Int?,
    daysSinceLastStart: Int?,
    startedByNowTenths: Int?,
    missedBleedAdvice: Int?,
) {
    var showHow by rememberSaveable { mutableStateOf(false) }
    // Three window states, flipping at the same instants as the Cycle wheel: UPCOMING, OPEN ("any day
    // now" — entered at the LIKELY day, exactly like the wheel's "Any day" state, so the two surfaces
    // can never disagree mid-window), PASSED (past tense + honest re-centring).
    val windowHasPassed = prediction.latestStartEpochDay < todayEpochDay
    val runningLong = prediction.reason == PredictionReason.RUNNING_LONG
    val windowIsOpen = !windowHasPassed && todayEpochDay >= prediction.expectedStartEpochDay

    // The one disclosure the band cannot make itself: when the window sits at odds with the "typical
    // cycle length" number shown in the summary card directly above (the engine leans on the RECENT
    // cycles and skip-filters; the summary medians all history — INSIGHTS-PLAN.md §5c F3-d), the same
    // screen would otherwise show two contradicting numbers with no explanation. Gate on the OBSERVABLE
    // gap: her displayed typical length lying at or beyond the edge of the displayed window. (The old
    // second gate — "prior holds half the estimate", n ≤ κ — retired itself when κ_mean was corrected
    // to its EB-derived 0.25: no cycle count is ≤ 0.25, and the prior now holds ≤20% from the first log.)
    val halfWidthDays = (prediction.firstExpectedByEpochDay - prediction.expectedStartEpochDay).toInt()
    val ownPatternShiftDays = ownTypicalCycleLengthDays
        ?.let { abs(it - prediction.expectedCycleLengthDays) }
        ?: 0
    // Suppressed under masking: "your cycles have typically run N days" is a cycle-pattern read, and the
    // masked reason line directly above says Sable doesn't make one from method-driven bleeding (E1/E6).
    // A sign of ovulation or a long cycle moved the window: its own line already says so.
    val windowSitsOffOwnPattern = !maskingActive && !runningLong &&
        prediction.reason != PredictionReason.OVULATION_SIGN &&
        ownTypicalCycleLengthDays != null &&
        ownPatternShiftDays >= halfWidthDays
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.insights_forecast_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Tense follows the state: future for an upcoming window, "any day now" while it is open
                // (mirroring the wheel's straddle state), PAST tense once it has elapsed — "is likely to
                // start between" two elapsed dates is simply false. "You're late" is never the framing
                // (the documented self-blame harm, §B.3).
                Text(
                    text = if (windowIsOpen) {
                        stringResource(
                            if (maskingActive) R.string.insights_forecast_window_open_masked
                            else R.string.insights_forecast_window_open,
                            formatShortDate(prediction.latestStartEpochDay),
                        )
                    } else {
                        stringResource(
                            when {
                                windowHasPassed && maskingActive -> R.string.insights_forecast_range_past_masked
                                windowHasPassed -> R.string.insights_forecast_range_past
                                maskingActive -> R.string.insights_forecast_range_masked
                                else -> R.string.insights_forecast_range
                            },
                            formatShortDate(prediction.earliestStartEpochDay),
                            formatShortDate(prediction.latestStartEpochDay),
                        )
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (windowHasPassed || runningLong) {
                    // Re-centre with her OWN empirical odds — calm, factual, never "late". Suppressed
                    // under masking ("your cycles" odds are a cycle-pattern read, E1/E6) and at 0 tenths,
                    // where "running longer than your usual" would contradict her own history.
                    if (!maskingActive && startedByNowTenths != null && startedByNowTenths >= 1) {
                        Text(
                            text = if (startedByNowTenths >= TENTHS_ALL) {
                                stringResource(R.string.insights_forecast_recentre_all)
                            } else {
                                stringResource(R.string.insights_forecast_recentre, startedByNowTenths)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (windowHasPassed) {
                    Text(
                        text = stringResource(
                            if (maskingActive) R.string.insights_forecast_passed_masked
                            else R.string.insights_forecast_passed,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Far past the window — at the engine's own missed-log boundary — gently offer the
                    // most likely explanation as housekeeping, never as an accusation.
                    val farPast = daysSinceLastStart != null &&
                        daysSinceLastStart >=
                        ClinicalConstants.PREDICTION_SKIP_MIN_FACTOR * prediction.expectedCycleLengthDays
                    if (farPast) {
                        Text(
                            text = stringResource(
                                if (maskingActive) R.string.insights_forecast_unlogged_prompt_masked
                                else R.string.insights_forecast_unlogged_prompt,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (missedBleedAdvice != null) {
                    Text(
                        text = stringResource(missedBleedAdvice),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = forecastWhy(prediction, maskingActive),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (windowSitsOffOwnPattern) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.insights_forecast_shift_note,
                            ownTypicalCycleLengthDays,
                            ownTypicalCycleLengthDays,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Every estimate a sign touched carries the caution; the ovulation reason above has its own.
                if (prediction.ovulationSignLogged && prediction.reason != PredictionReason.OVULATION_SIGN) {
                    Text(
                        text = stringResource(R.string.home_wheel_sign_caution),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // SCIENCE-FRAMEWORK.md §1 requires a VISIBLE confidence level beside the range, and the
                // reason is not a stand-in: the engine can rate a REGULAR-reason user only MODERATE.
                Text(
                    text = forecastConfidence(prediction, windowHasPassed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showHow) {
                Text(
                    text = stringResource(
                        if (prediction.reason == PredictionReason.PACK_SCHEDULE) R.string.insights_forecast_how_body_pack
                        else R.string.insights_forecast_how_body,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // stateDescription lets TalkBack announce the disclosure's state; the revealed body sits ABOVE
            // the button, so the flipping label alone leaves a screen-reader user without a clear signal.
            val howState = stringResource(
                if (showHow) R.string.insights_state_expanded else R.string.insights_state_collapsed,
            )
            TextButton(
                onClick = { showHow = !showHow },
                modifier = Modifier.semantics { stateDescription = howState },
            ) {
                Text(
                    stringResource(
                        if (showHow) R.string.insights_forecast_how_hide
                        else R.string.insights_forecast_how_action,
                    ),
                )
            }
        }
    }
}

/**
 * The band's width explained in the user's own terms — straight from the engine's reason code.
 *
 * Under masking every reason EXCEPT "still learning" collapses to one neutral string: the others are all
 * verdicts about cycle regularity, which Sable must not narrate from method-driven bleeding — the flag
 * engine suppresses those same axes, and the masking note says they may not apply (E1). LIFESTAGE_VARIABLE
 * collapses too, since E6 gates life-stage reads off a hormonal method outright.
 */
@Composable
private fun forecastWhy(prediction: NextPeriodPrediction, maskingActive: Boolean): String = when (prediction.reason) {
    PredictionReason.PACK_SCHEDULE -> stringResource(R.string.insights_forecast_why_pack)
    PredictionReason.EMERGENCY_PILL -> stringResource(R.string.insights_forecast_why_emergency_pill)
    PredictionReason.OVULATION_SIGN -> stringResource(R.string.insights_forecast_why_ovulation_sign)
    PredictionReason.RUNNING_LONG ->
        stringResource(R.string.insights_forecast_why_running_long, formatShortDate(prediction.firstExpectedByEpochDay))
    PredictionReason.AFTER_STOPPING -> pluralStringResource(
        R.plurals.insights_forecast_why_after_stopping,
        prediction.basedOnCycleCount,
        prediction.basedOnCycleCount,
    )
    else -> forecastWhyFromCycles(prediction, maskingActive)
}

@Composable
private fun forecastWhyFromCycles(prediction: NextPeriodPrediction, maskingActive: Boolean): String = pluralStringResource(
    when {
        maskingActive && prediction.reason == PredictionReason.STILL_LEARNING ->
            R.plurals.insights_forecast_why_still_learning_masked
        maskingActive -> R.plurals.insights_forecast_why_masked
        else -> when (prediction.reason) {
            PredictionReason.STILL_LEARNING -> R.plurals.insights_forecast_why_still_learning
            PredictionReason.REGULAR -> R.plurals.insights_forecast_why_regular
            PredictionReason.SOMEWHAT_VARIABLE -> R.plurals.insights_forecast_why_somewhat_variable
            PredictionReason.IRREGULAR -> R.plurals.insights_forecast_why_irregular
            PredictionReason.LIFESTAGE_VARIABLE -> R.plurals.insights_forecast_why_lifestage
            PredictionReason.PACK_SCHEDULE, PredictionReason.EMERGENCY_PILL, PredictionReason.AFTER_STOPPING,
            PredictionReason.OVULATION_SIGN, PredictionReason.RUNNING_LONG ->
                error("explained by forecastWhy")
        }
    },
    prediction.basedOnCycleCount,
    prediction.basedOnCycleCount,
)

/**
 * The visible confidence tier §1 requires. Read from the SAME [PredictionConfidence] the Cycle wheel
 * reads, so the two surfaces cannot disagree about the tier; only the register differs (the wheel needs a
 * compact chip phrase, this needs a standalone line).
 */
@Composable
private fun forecastConfidence(prediction: NextPeriodPrediction, windowHasPassed: Boolean): String = stringResource(
    when (prediction.confidence) {
        PredictionConfidence.LOW ->
            if (windowHasPassed || prediction.reason == PredictionReason.EMERGENCY_PILL ||
                prediction.reason == PredictionReason.RUNNING_LONG
            ) {
                R.string.insights_forecast_confidence_low_this_cycle
            } else {
                R.string.insights_forecast_confidence_low
            }
        PredictionConfidence.MODERATE -> R.string.insights_forecast_confidence_moderate
        PredictionConfidence.HIGH -> R.string.insights_forecast_confidence_high
    },
)

// ── Non-diagnostic flags (Phase 2, SCIENCE-FRAMEWORK.md §4) ─────────────────────────────────────────

/** The "worth mentioning" section. Rendered only when something actually tripped — never as an empty shell. */
@Composable
private fun FlagsSection(flags: List<CycleFlag>, maskingActive: Boolean, settlingMonths: Int?) {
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
        flags.forEach { FlagCard(it, maskingActive, settlingMonths) }
    }
}

/**
 * One flag: the observation → the **why** (built from the very numbers that tripped it) → the clinician
 * nudge, which is never omitted (guardrail #5). Icon + text carry the meaning, never colour alone; the
 * calm default Card is deliberate — an `errorContainer` red would read as an emergency, and these are
 * "worth noting", not alarms. Announced as one TalkBack node so the nudge is never heard in isolation.
 */
@Composable
private fun FlagCard(flag: CycleFlag, maskingActive: Boolean, settlingMonths: Int?) {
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
                if (flag.code == CycleFlagCode.PROLONGED_BLEEDING) {
                    settlingMonths?.let { SettlingNote(R.string.insights_flag_new_method, it) }
                }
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

/**
 * The HMB/anemia screen card (SCIENCE §5): score + the threshold it crossed (both straight from
 * [ClinicalConstants]), "at least" when unweighted products make it a lower bound, the stronger iron
 * line only at the anemia-associated tier, an explicit rough-screen disclaimer, and — always — the
 * clinician nudge. One merged TalkBack node so the nudge is never heard apart from its context.
 */
@Composable
private fun HmbScreenCard(score: PbacCycleScore, maskingActive: Boolean, settlingMonths: Int?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = stringResource(R.string.insights_hmb_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(
                        if (maskingActive) R.string.insights_hmb_why_masked else R.string.insights_hmb_why,
                        if (score.isLowerBound) stringResource(R.string.insights_hmb_at_least) else "",
                        score.score,
                        ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (score.tier == HmbTier.ANEMIA_ASSOCIATED) {
                    Text(
                        text = stringResource(R.string.insights_hmb_iron),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                settlingMonths?.let { SettlingNote(R.string.insights_flag_new_copper_iud, it) }
                Text(
                    text = stringResource(R.string.insights_hmb_screen_note),
                    style = MaterialTheme.typography.bodySmall,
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

/** Set only when every bleed behind the flag came after the method began. */
private fun InsightsUiState.settlingMonthsForProlonged(): Int? {
    val flagged = flags.firstOrNull { it.code == CycleFlagCode.PROLONGED_BLEEDING } ?: return null
    val long = history?.periodDurations.orEmpty().filter { it.durationDays > flagged.thresholdDays }
    return birthControl.settlingMonthsFor(long.takeLast(flagged.affectedCount).map { it.startEpochDay })
}

/** Heavier bleeding at first is known for the copper IUD only. */
private fun InsightsUiState.settlingMonthsForHeavy(score: PbacCycleScore): Int? =
    birthControl.settlingMonthsFor(listOf(score.startEpochDay))
        .takeIf { birthControl.current?.method == ContraceptionType.COPPER_IUD }

/** Context for a bleeding flag on a new method. It never replaces the clinician line. */
@Composable
private fun SettlingNote(textRes: Int, months: Int) {
    Text(
        text = stringResource(textRes, months),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

// A "typical" tile needs at least two samples: a single cycle/period/peak is a data point, not a
// pattern, and labelling it "typical" is quiet false precision (guardrail #4). Below the floor the
// tiles keep their honest "still learning" invitations. (Display sufficiency, not a clinical value.)
private const val MIN_TYPICAL_SAMPLES = 2

@Composable
private fun cycleLengthValue(h: CycleHistory): String =
    h.typicalCycleLengthDays
        ?.takeIf { h.completedCycleCount >= MIN_TYPICAL_SAMPLES }
        ?.let { days(it) }
        ?: stringResource(R.string.insights_still_learning_cycle)

@Composable
private fun durationValue(h: CycleHistory, maskingActive: Boolean): String =
    h.typicalBleedingDurationDays
        ?.takeIf { h.durationSampleCount >= MIN_TYPICAL_SAMPLES }
        ?.let { days(it) }
        ?: stringResource(
            // The invitation names the thing to log; under masking that thing is a bleed, not a period.
            if (maskingActive) R.string.insights_still_learning_duration_masked
            else R.string.insights_still_learning_duration,
        )

@Composable
private fun flowValue(flow: FlowHistory): String =
    flow.typicalPeak
        ?.takeIf { flow.cyclesWithFlowCount >= MIN_TYPICAL_SAMPLES }
        ?.let { flowLabel(it) }
        ?: stringResource(R.string.insights_still_learning_flow)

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
    // Everything charted, which can be more than the summary's "typical" counts.
    val median = with(CycleHistoryCalculator) { values.medianOrNull() } ?: min
    val bandLow = ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS
    val bandHigh = ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS
    val takeaway = if (min == max) {
        pluralStringResource(R.plurals.insights_cycle_takeaway_same, min, min, bandLow, bandHigh)
    } else {
        stringResource(R.string.insights_cycle_takeaway_range, min, max, median, bandLow, bandHigh)
    }
    val axisStart = formatAxisMonth(h.cycleLengths.first().startEpochDay)
    val axisEnd = formatAxisMonth(h.cycleLengths.last().startEpochDay)
    InsightChartCard(
        title = stringResource(R.string.insights_cycle_chart_title),
        takeaway = takeaway,
        chartA11y = stringResource(R.string.insights_cycle_a11y, values.size, min, max, median, bandLow, bandHigh) +
            " " + chartSpanA11y(axisStart, axisEnd),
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
                xStartLabel = axisStart,
                xEndLabel = axisEnd,
            )
        },
    )
}

/**
 * Period (bleeding) length over time, with a dashed reference line at the ≤8-day "prolonged" threshold.
 * Under a hormonal method every "period(s)" is relabelled "bleed(s)" (E1) — the masking note on the same
 * screen says the bleeding isn't a true period, so this card must not call it one.
 */
@Composable
private fun DurationChartCard(h: CycleHistory, maskingActive: Boolean) {
    val values = h.periodDurations.map { it.durationDays }
    val min = values.min()
    val max = values.max()
    val median = with(CycleHistoryCalculator) { values.medianOrNull() } ?: min
    val ref = ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS
    val takeaway = if (min == max) {
        pluralStringResource(
            if (maskingActive) R.plurals.insights_duration_takeaway_same_masked
            else R.plurals.insights_duration_takeaway_same,
            min, min, ref,
        )
    } else {
        stringResource(
            if (maskingActive) R.string.insights_duration_takeaway_range_masked
            else R.string.insights_duration_takeaway_range,
            min, max, median, ref,
        )
    }
    val axisStart = formatAxisMonth(h.periodDurations.first().startEpochDay)
    val axisEnd = formatAxisMonth(h.periodDurations.last().startEpochDay)
    InsightChartCard(
        title = stringResource(
            if (maskingActive) R.string.insights_duration_chart_title_masked
            else R.string.insights_duration_chart_title,
        ),
        takeaway = takeaway,
        chartA11y = stringResource(
            if (maskingActive) R.string.insights_duration_a11y_masked else R.string.insights_duration_a11y,
            values.size, min, max, median, ref,
        ) + " " + chartSpanA11y(axisStart, axisEnd),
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
                xStartLabel = axisStart,
                xEndLabel = axisEnd,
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
    val codes = peaks.map { it.peak.code }
    val lightest = FlowIntensity.fromCode(codes.minOrNull()) ?: return
    val heaviest = FlowIntensity.fromCode(codes.maxOrNull()) ?: return
    val typical = with(FlowHistoryCalculator) { FlowIntensity.fromCode(codes.medianCodeOrNull()) } ?: lightest
    val lightestLabel = flowLabel(lightest)
    val heaviestLabel = flowLabel(heaviest)
    val typicalLabel = flowLabel(typical)
    val count = peaks.size
    val sameTier = lightest == heaviest
    // "Cycle's heaviest day", never "your period peaked": the peak is the max over the whole cycle
    // window (a mid-cycle bleed can be it), and only cycles WITH flow logged appear — the copy carries
    // that count so "each" can never over-claim cycles that logged nothing.
    val takeaway = if (sameTier) {
        pluralStringResource(R.plurals.insights_flow_takeaway_same, count, count, typicalLabel)
    } else {
        stringResource(R.string.insights_flow_takeaway_range, lightestLabel, heaviestLabel, typicalLabel)
    }
    val chartA11y = if (sameTier) {
        stringResource(R.string.insights_flow_a11y_same, count, typicalLabel)
    } else {
        stringResource(R.string.insights_flow_a11y_range, count, lightestLabel, heaviestLabel, typicalLabel)
    }
    val axisStart = formatAxisMonth(peaks.first().startEpochDay)
    val axisEnd = formatAxisMonth(peaks.last().startEpochDay)
    InsightChartCard(
        title = stringResource(R.string.insights_flow_chart_title),
        takeaway = takeaway,
        chartA11y = chartA11y + " " + chartSpanA11y(axisStart, axisEnd),
        caption = stringResource(
            R.string.insights_flow_scale_caption,
            flowLabel(FlowIntensity.SPOTTING),
            flowLabel(FlowIntensity.FLOODING),
        ),
        tableHeaderValue = stringResource(R.string.insights_table_flow),
        tableRows = peaks.map { formatShortDate(it.startEpochDay) to flowLabel(it.peak) },
        chart = {
            FlowBarChart(
                barCodes = peaks.map { it.peak.code },
                tierLabels = FlowIntensity.entries.map { flowLabel(it) },
                xStartLabel = axisStart,
                xEndLabel = axisEnd,
            )
        },
    )
}

private const val MIN_CHART_POINTS = 2

/** tenthsOfCyclesStartedWithin tops out at 10/10 — "every time" reads better than "about 10 in 10". */
private const val TENTHS_ALL = 10
private const val Y_PAD = 2 // days of vertical headroom around the band/data

/**
 * Built per call rather than held in a top-level val.
 *
 * DateTimeFormatter captures the locale at CONSTRUCTION, and a top-level val is constructed once when
 * the class loads - so the formatter kept the locale the process started with and ignored a runtime
 * locale change for the life of the process (lint: ConstantLocale). Constructing per call is cheap
 * next to the recomposition that triggered it, and always reflects the current locale.
 */
private fun insightsDateFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private fun formatShortDate(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(insightsDateFormatter())

// Localized month + year (e.g. "Sep 2025") for the charts' x-axis frame of reference. java.time has no
// month+year FormatStyle, so the pattern comes from the platform's locale-aware skeleton resolver.
private fun axisMonthFormatter(): DateTimeFormatter {
    // Resolved against the CURRENT default locale on every call - see insightsDateFormatter().
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMM"), locale)
}

private fun formatAxisMonth(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(axisMonthFormatter())

/** The spoken twin of the charts' visible x-axis span, appended to each chart's collapsed description. */
@Composable
private fun chartSpanA11y(startLabel: String, endLabel: String): String =
    if (startLabel == endLabel) {
        stringResource(R.string.insights_chart_span_single_a11y, startLabel)
    } else {
        stringResource(R.string.insights_chart_span_a11y, startLabel, endLabel)
    }
