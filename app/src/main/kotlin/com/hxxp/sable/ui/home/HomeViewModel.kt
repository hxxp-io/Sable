package com.hxxp.sable.ui.home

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
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.domain.prediction.CycleForecaster
import com.hxxp.sable.domain.prediction.CycleSigns
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.LogPeriodResult
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CycleCalculations
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.cycle.CyclePhaseInfo
import com.hxxp.sable.domain.cycle.CycleStatus
import com.hxxp.sable.domain.prediction.MissedBleedAdvice
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
import com.hxxp.sable.domain.prediction.PredictionReason
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Glanceable Home state (UX-UI-GUIDE.md §5). [prediction] is the honest next-period RANGE + confidence
 * (null until ≥1 completed cycle, so Home shows a "still learning" state); [phase] is the current
 * cycle-phase estimate for the cycle graphic (null until a cycle day + prediction both exist).
 * [todayFlow] is the decoded flow intensity logged for today, if any.
 */
data class HomeUiState(
    val loading: Boolean,
    val hasAnyData: Boolean,
    val cycleDay: Int?,
    /**
     * Today's bleeding state as ONE tri-state fact. Consumers must branch on all three: the day a
     * period is closed out is still a bleeding DAY (the calendar paints it, the duration counts it) but
     * is no longer bleeding IN PROGRESS, so present-tense copy must not claim it is.
     */
    val bleedingToday: BleedingToday,
    val currentPeriodId: Long?,
    val todayFlow: FlowIntensity?,
    val todayEpochDay: Long,
    val prediction: NextPeriodPrediction?,
    val phase: CyclePhaseInfo?,
    /** Why [prediction] is null, so the wheel can say so instead of asking for more logging in vain. */
    val noForecast: NoForecast? = null,
    /**
     * E1 masking gate: true on a hormonal method whose bleed is a WITHDRAWAL/breakthrough bleed rather
     * than true menstruation (§B.2). Interpretive copy must then say "bleeding", never "period" — the
     * convention Insights already follows ("Typical bleeding length", "Your next withdrawal bleed").
     */
    val masksMenstruation: Boolean = false,
    /** The birth control shaping bleeding today, if any. */
    val birthControl: ContraceptionUse? = null,
    /** An expected bleed hasn't been logged: when to take a pregnancy test. */
    val missedBleedAdvice: MissedBleedAdvice? = null,
    /** An emergency pill was logged and its test and pain advice still applies. */
    val emergencyPillAdvice: Boolean = false,
) {
    companion object {
        fun loading(todayEpochDay: Long) = HomeUiState(
            loading = true,
            hasAnyData = false,
            cycleDay = null,
            bleedingToday = BleedingToday.NONE,
            currentPeriodId = null,
            todayFlow = null,
            todayEpochDay = todayEpochDay,
            prediction = null,
            phase = null,
        )
    }
}

/**
 * Pure, deterministic assembly of the Home/Cycle state — deliberately kept OUT of the ViewModel, like
 * [CycleStatus] and [com.hxxp.sable.domain.calendar.CalendarModel], so it is fully unit-testable with no
 * Android, no clock and no DB.
 *
 * Extracting it is not cosmetic. The single most dangerous line in this file is the one feeding
 * [CyclePhaseCalculator]: it must receive the RECORD ([CurrentStatus.todayIsBleedingDay]) and never the
 * live state ([CurrentStatus.bleedingInProgress]). Swapping them compiles cleanly and silently
 * reintroduces the "period still reads as ongoing"/contradictory-graphic family of defects, so that wiring
 * needs a test that runs without a device.
 */
internal fun buildHomeUiState(
    periods: List<PeriodEntity>,
    todayFlowIntensityCode: Int?,
    profile: UserProfileEntity?,
    timeline: ContraceptionTimeline,
    todayEpochDay: Long,
    currentYear: Int,
    predictionEngine: PeriodPredictionEngine,
    signs: CycleSigns = CycleSigns.NONE,
): HomeUiState {
    val status = CycleStatus.compute(periods, todayEpochDay)
    // Age (from optional birth_year) tunes the prediction band at life-stage extremes (A4).
    val ageYears = profile?.birthYear?.let { currentYear - it }
    val forecast = CycleForecaster.forecast(
        periodStartEpochDays = periods.map { it.startDate },
        timeline = timeline,
        ageYears = ageYears,
        todayEpochDay = todayEpochDay,
        engine = predictionEngine,
        signs = signs,
    )
    val prediction = forecast.prediction
    // The user's own median bleeding duration (from logged period end-dates) sizes the "period"
    // range on the wheel; falls back to the clinical average until enough end-dates exist.
    val durations = periods.filter { timeline.periodCounts(it.startDate) }
        .mapNotNull { CycleCalculations.bleedingDurationDays(it.startDate, it.endDate) }
    val periodLen = durations.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        ?: ClinicalConstants.PERIOD_LENGTH_DEFAULT_DAYS

    // Phase estimate for the cycle graphic — only when we have both a cycle day and a prediction,
    // and only when past cycles can say something about fertile days ([CycleForecast.fertileDaysKnown], E6).
    val phase = if (status.cycleDay != null && prediction != null && forecast.fertileDaysKnown) {
        CyclePhaseCalculator.estimate(
            cycleDay = status.cycleDay,
            // The RECORD, not the live state: the day a period is closed out is still a bleeding
            // day, so it is still the menstrual phase. Passing the live state here instead would
            // caption the ring "Follicular phase" while the "you" dot sits inside the drawn PERIOD
            // band — a self-contradicting graphic in ~56% of realistic cycle/duration combinations.
            todayIsBleedingDay = status.todayIsBleedingDay,
            expectedCycleLengthDays = prediction.expectedCycleLengthDays,
            periodLengthDays = periodLen,
        )
    } else {
        null
    }
    return HomeUiState(
        loading = false,
        hasAnyData = status.hasAnyData,
        cycleDay = status.cycleDay,
        bleedingToday = status.bleedingToday,
        currentPeriodId = status.currentPeriodId,
        todayFlow = FlowIntensity.fromCode(todayFlowIntensityCode),
        todayEpochDay = todayEpochDay,
        prediction = prediction,
        phase = phase,
        noForecast = forecast.noForecast,
        masksMenstruation = timeline.maskingNow,
        birthControl = timeline.current,
        // This tab opens first, where others may see it, so only people who told Sable about birth control, and so
        // expect it to come up, get the advice here. Insights has it for everyone.
        missedBleedAdvice = forecast.missedBleedAdvice.takeIf { timeline.uses.isNotEmpty() },
        emergencyPillAdvice = forecast.emergencyPillAdvice,
    )
}

/** One-off, user-facing outcomes. The UI maps these to (discreet) string resources — keeps the VM testable. */
enum class HomeMessage { PERIOD_STARTED, PERIOD_ALREADY_LOGGED, PERIOD_INSIDE_EXISTING, PERIOD_ENDED, PERIOD_REOPENED, FLOW_SAVED, FLOW_CLEARED }

class HomeViewModel(
    private val repository: CycleRepository,
    private val predictionEngine: PeriodPredictionEngine,
    private val settings: SettingsRepository,
    private val contraception: ContraceptionRepository,
    private val tracker: TrackerRepository,
    private val temperatures: BbtRepository,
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

    private val messageChannel = Channel<HomeMessage>(Channel.BUFFERED)
    val messages: Flow<HomeMessage> = messageChannel.receiveAsFlow()

    /**
     * Emits the current day, re-evaluated whenever the upstream is (re)started.
     *
     * `observeFlowForDate` binds a DAY into a query, so the getter alone is not enough here: the flow
     * would stay pinned to whatever day the ViewModel was built on. flatMapLatest over this re-derives
     * the whole chain, and SharingStarted.WhileSubscribed restarts it when the screen is re-subscribed
     * after being away - which is exactly when the date is likely to have changed.
     */
    private val todayFlow: Flow<Long> = flow { emit(time.todayEpochDay()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HomeUiState> =
        todayFlow.flatMapLatest { todayEpochDay ->
            combine(
                repository.observePeriods(),
                repository.observeFlowForDate(todayEpochDay),
                settings.observeProfile(),
                contraception.observeUses(),
                combine(tracker.observeSelectionsByDay(), temperatures.observeAll(), ::Pair),
            ) { periods, todayFlow, profile, uses, (selections, bbt) ->
                // All assembly lives in the pure [buildHomeUiState] so it can be unit-tested without a device.
                buildHomeUiState(
                    periods = periods,
                    todayFlowIntensityCode = todayFlow?.intensityCode,
                    profile = profile,
                    timeline = ContraceptionTimeline.of(
                        uses, selections.filterValues { TrackerOption.ACTIVITY_EMERGENCY_PILL in it }.keys, todayEpochDay,
                    ),
                    todayEpochDay = todayEpochDay,
                    currentYear = LocalDate.ofEpochDay(todayEpochDay).year,
                    predictionEngine = predictionEngine,
                    signs = CycleSigns.from(selections, bbt.associate { it.date to it.tempMilliC }),
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = HomeUiState.loading(today),
        )

    fun onPeriodStartedToday() = viewModelScope.launch {
        val message = when (repository.logPeriodStart(today)) {
            is LogPeriodResult.Inserted -> HomeMessage.PERIOD_STARTED
            is LogPeriodResult.AlreadyExists -> HomeMessage.PERIOD_ALREADY_LOGGED
            is LogPeriodResult.InsideExistingPeriod -> HomeMessage.PERIOD_INSIDE_EXISTING
        }
        messageChannel.send(message)
    }

    fun onPeriodEndedToday() = viewModelScope.launch {
        val periodId = uiState.value.currentPeriodId ?: return@launch
        repository.setPeriodEnd(periodId, today)
        messageChannel.send(HomeMessage.PERIOD_ENDED)
    }

    fun onReopenPeriod() = viewModelScope.launch {
        val periodId = uiState.value.currentPeriodId ?: return@launch
        repository.clearPeriodEnd(periodId)
        messageChannel.send(HomeMessage.PERIOD_REOPENED)
    }

    fun onSetFlowToday(intensity: FlowIntensity) = viewModelScope.launch {
        repository.setFlow(today, intensity.code)
        messageChannel.send(HomeMessage.FLOW_SAVED)
    }

    fun onClearFlowToday() = viewModelScope.launch {
        repository.clearFlow(today)
        messageChannel.send(HomeMessage.FLOW_CLEARED)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                HomeViewModel(
                    app.cycleRepository,
                    app.periodPredictionEngine,
                    app.settingsRepository,
                    app.contraceptionRepository,
                    app.trackerRepository,
                    app.bbtRepository,
                    app.timeProvider,
                )
            }
        }
    }
}
