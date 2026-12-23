package com.hxxp.sable.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.cycle.CycleFlag
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistory
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistory
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.cycle.PbacCalculator
import com.hxxp.sable.domain.cycle.PbacCycleScore
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
import com.hxxp.sable.domain.tracker.SymptomPatternEngine
import com.hxxp.sable.domain.tracker.SymptomPatternReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/**
 * State for the Insights page (INSIGHTS-PLAN.md Phase 0.2 / 1.5). [history] is the retrospective
 * cycle-history summary (three of the four FIGO vital signs — frequency/regularity/duration);
 * [flowHistory] is the fourth, VOLUME, derived from the per-day flow log; [maskingActive] is the
 * contraception masking gate (E6) — true on a hormonal method, where bleeding reflects the method, not
 * the ovary, so cycle patterns are relabelled. Null/empty [history] → the honest "still learning" state.
 */
data class InsightsUiState(
    val loading: Boolean,
    val hasAnyData: Boolean,
    val history: CycleHistory?,
    val maskingActive: Boolean,
    val flowHistory: FlowHistory = FlowHistory.EMPTY,
    /** Non-diagnostic "worth mentioning to a clinician" patterns; empty is the common, healthy case. */
    val flags: List<CycleFlag> = emptyList(),
    /** All scorable PBAC-style cycle scores (chronological) - the doctor export prints the recent ones. */
    val pbacScores: List<PbacCycleScore> = emptyList(),
    /** Latest scorable PBAC-style cycle score (SCIENCE §5 HMB screen), or null. UI gates on its tier. */
    val hmbScore: PbacCycleScore? = null,
    /** R4/A5: progestin-only-class method - no window can honestly exist; the card shows WHY instead. */
    val predictionSuppressedByMethod: Boolean = false,
    /** The honest next-period forecast: always a RANGE + confidence + reason. Null until predictable. */
    val prediction: NextPeriodPrediction? = null,
    /** Symptoms and moods logged around the user's own periods. EMPTY hides the card. */
    val symptomPatterns: SymptomPatternReport = SymptomPatternReport.EMPTY,
    /**
     * "Today" as an epoch-day, so the forecast card can tell a live window from one that has passed.
     * Deliberately has NO default: it must travel with [prediction], and a silent 0L would make every
     * real window look un-passed. The only caller that may omit it is [Loading], which passes null for
     * [prediction] and returns before the card renders.
     */
    val todayEpochDay: Long,
) {
    companion object {
        val Loading = InsightsUiState(
            loading = true, hasAnyData = false, history = null, maskingActive = false, todayEpochDay = 0L,
        )
    }
}

class InsightsViewModel(
    private val repository: CycleRepository,
    private val settings: SettingsRepository,
    private val tracker: TrackerRepository,
    private val predictionEngine: PeriodPredictionEngine,
    private val time: TimeProvider,
) : ViewModel() {

    /**
     * "Today", re-read from the clock on EVERY access.
     *
     * It used to be captured once when the ViewModel was constructed. ViewModels outlive the screen:
     * open Sable at 23:50, background it, come back at 00:20 with no process death (the common case)
     * and every write still landed on YESTERDAY - including "period started today", the cycle anchor
     * that every downstream calculation derives from, with no in-app affordance to notice or correct
     * it. A getter costs one LocalDate.now() per read and removes the whole class of bug.
     */
    private val today: Long get() = time.todayEpochDay()

    private val currentYear: Int get() = LocalDate.ofEpochDay(today).year

    /**
     * First day of FIGO's ~6-month abnormal-bleeding reference window (SCIENCE-FRAMEWORK.md §4). Real
     * calendar-month arithmetic lives here so [CycleFlagEngine] stays pure epoch-day math.
     */
    private val aubWindowStart: Long
        get() = LocalDate.ofEpochDay(today)
            .minusMonths(ClinicalConstants.AUB_REFERENCE_WINDOW_MONTHS.toLong())
            .toEpochDay()

    val uiState: StateFlow<InsightsUiState> =
        combine(
            repository.observePeriods(),
            settings.observeProfile(),
            repository.observeFlowLogs(),
            tracker.observeHistory(),
        ) { periods, profile, flowLogs, trackerHistory ->
            val ageYears = profile?.birthYear?.let { currentYear - it }
            val history = CycleHistoryCalculator.compute(
                periods = periods,
                todayEpochDay = today,
                ageYears = ageYears,
                // Same window the flag engine uses, so the summary verdict and the clinician
                // flag on this screen can never disagree about the same cycles.
                regularityWindowStartEpochDay = aubWindowStart,
            )
            val flowHistory = FlowHistoryCalculator.compute(flowLogs, periods)
            val pbacScores = PbacCalculator.compute(flowLogs, periods)
            val hmbScore = pbacScores.lastOrNull()
            val method = ContraceptionType.fromCode(profile?.contraceptionTypeCode)
            val masking = method?.masksMenstruation == true
            val flags = CycleFlagEngine.evaluate(
                history = history,
                windowStartEpochDay = aubWindowStart,
                ageYears = ageYears,
                maskingActive = masking,
            )
            // R4/A5 routes the mode BEFORE the engine runs: a progestin-only-class method gets no window
            // at all (its breakthrough bleeding follows no schedule) — the card explains why instead.
            // Otherwise: the SAME engine Home's wheel uses — Insights adds the *explanation*, never a
            // second, divergent forecast.
            val suppressedByMethod = method?.suppressesCyclePrediction == true
            val prediction = if (suppressedByMethod) {
                null
            } else {
                predictionEngine.predictNextPeriod(
                    periodStartEpochDays = periods.map { it.startDate },
                    ageYears = ageYears,
                    todayEpochDay = today,
                )
            }
            // Bleeding on a progestin-only-class method follows no cycle, so there is no "week before" to
            // compare; the card stays hidden rather than reading a rhythm into it.
            val symptomPatterns = if (suppressedByMethod) {
                SymptomPatternReport.EMPTY
            } else {
                SymptomPatternEngine.evaluate(
                    periodStartEpochDays = periods.map { it.startDate },
                    logsByDay = trackerHistory.selectionsByDay,
                    todayEpochDay = today,
                    filledInLaterDays = trackerHistory.filledInLaterDays,
                )
            }
            InsightsUiState(
                loading = false,
                hasAnyData = history.hasAnyData,
                history = history,
                maskingActive = masking,
                flowHistory = flowHistory,
                pbacScores = pbacScores,
                hmbScore = hmbScore,
                flags = flags,
                predictionSuppressedByMethod = suppressedByMethod,
                prediction = prediction,
                symptomPatterns = symptomPatterns,
                todayEpochDay = today,
            )
        }.flowOn(Dispatchers.Default).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = InsightsUiState.Loading,
        )

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                InsightsViewModel(
                    app.cycleRepository,
                    app.settingsRepository,
                    app.trackerRepository,
                    app.periodPredictionEngine,
                    app.timeProvider,
                )
            }
        }
    }
}
