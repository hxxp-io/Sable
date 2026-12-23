package com.hxxp.sable.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.BbtRepository
import com.hxxp.sable.data.repository.ContraceptionRepository
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.prediction.CycleForecast
import com.hxxp.sable.domain.prediction.CycleForecaster
import com.hxxp.sable.domain.prediction.CycleSigns
import com.hxxp.sable.domain.prediction.NoForecast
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
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
import com.hxxp.sable.domain.prediction.PredictionReplay
import com.hxxp.sable.domain.prediction.PredictionTrackRecord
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
    /** The honest next-period forecast (always a RANGE + confidence + reason), or why there isn't one. */
    val forecast: CycleForecast = CycleForecast(null, NoForecast.STILL_LEARNING),
    /** Which birth control was in use when. */
    val birthControl: ContraceptionTimeline = ContraceptionTimeline.EMPTY,
    /** Symptoms and moods logged around the user's own periods. EMPTY hides the card. */
    val symptomPatterns: SymptomPatternReport = SymptomPatternReport.EMPTY,
    /** How past estimates turned out. */
    val trackRecord: PredictionTrackRecord = PredictionTrackRecord.EMPTY,
    /**
     * "Today" as an epoch-day, so the forecast card can tell a live window from one that has passed.
     * Deliberately has NO default: it must travel with [forecast], and a silent 0L would make every
     * real window look un-passed. The only caller that may omit it is [Loading], which passes null for
     * the prediction and returns before the card renders.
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
    private val contraception: ContraceptionRepository,
    private val temperatures: BbtRepository,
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
            combine(contraception.observeUses(), temperatures.observeAll(), ::Pair),
        ) { periods, profile, flowLogs, trackerHistory, (uses, bbt) ->
            val signs = CycleSigns.from(trackerHistory.selectionsByDay, bbt.associate { it.date to it.tempMilliC })
            val emergencyPillDays = trackerHistory.selectionsByDay
                .filterValues { TrackerOption.ACTIVITY_EMERGENCY_PILL in it }.keys
            val timeline = ContraceptionTimeline.of(uses, emergencyPillDays, today)
            val ageYears = profile?.birthYear?.let { currentYear - it }
            val history = CycleHistoryCalculator.compute(
                periods = periods,
                todayEpochDay = today,
                ageYears = ageYears,
                // Same window the flag engine uses, so the summary verdict and the clinician
                // flag on this screen can never disagree about the same cycles.
                regularityWindowStartEpochDay = aubWindowStart,
                timeline = timeline,
            )
            val flowHistory = FlowHistoryCalculator.compute(flowLogs, periods, timeline)
            val pbacScores = PbacCalculator.compute(flowLogs, periods)
            val hmbScore = pbacScores.lastOrNull()
            val flags = CycleFlagEngine.evaluate(
                history = history,
                windowStartEpochDay = aubWindowStart,
                ageYears = ageYears,
                maskingActive = timeline.maskingNow,
            )
            // The SAME forecast Today's wheel shows; Insights adds the explanation.
            val forecast = CycleForecaster.forecast(
                periodStartEpochDays = periods.map { it.startDate },
                timeline = timeline,
                ageYears = ageYears,
                todayEpochDay = today,
                engine = predictionEngine,
                signs = signs,
            )
            // Bleeding on a progestin-only-class method follows no cycle, so there is no "week before" to
            // compare; the card stays hidden rather than reading a rhythm into it.
            val symptomPatterns = if (forecast.noForecast == NoForecast.METHOD_HAS_NO_RHYTHM) {
                SymptomPatternReport.EMPTY
            } else {
                SymptomPatternEngine.evaluate(
                    periodStartEpochDays = periods.map { it.startDate },
                    logsByDay = trackerHistory.selectionsByDay,
                    todayEpochDay = today,
                    filledInLaterDays = trackerHistory.filledInLaterDays,
                    timeline = timeline,
                )
            }
            InsightsUiState(
                loading = false,
                hasAnyData = history.hasAnyData,
                history = history,
                maskingActive = timeline.maskingNow,
                flowHistory = flowHistory,
                pbacScores = pbacScores,
                hmbScore = hmbScore,
                flags = flags,
                forecast = forecast,
                birthControl = timeline,
                symptomPatterns = symptomPatterns,
                trackRecord = PredictionReplay.evaluate(
                    periods.map { it.startDate }, timeline, ageYears, predictionEngine, signs,
                ),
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
                    app.contraceptionRepository,
                    app.bbtRepository,
                    app.periodPredictionEngine,
                    app.timeProvider,
                )
            }
        }
    }
}
