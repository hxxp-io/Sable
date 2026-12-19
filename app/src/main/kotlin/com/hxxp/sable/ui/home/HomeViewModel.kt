package com.hxxp.sable.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ContraceptionType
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
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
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
    /**
     * R4/A5: true on a progestin-only-class method, whose breakthrough bleeding no calendar can honestly
     * predict — [prediction] is forced null and the wheel explains WHY (a dedicated state, so it never
     * shows the misleading "log a couple of cycles for an estimate" learning copy).
     */
    val predictionSuppressedByMethod: Boolean = false,
    /**
     * E1 masking gate: true on a hormonal method whose bleed is a WITHDRAWAL/breakthrough bleed rather
     * than true menstruation (§B.2). Interpretive copy must then say "bleeding", never "period" — the
     * convention Insights already follows ("Typical bleeding length", "Your next withdrawal bleed").
     */
    val masksMenstruation: Boolean = false,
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
    todayEpochDay: Long,
    currentYear: Int,
    predictionEngine: PeriodPredictionEngine,
): HomeUiState {
    val status = CycleStatus.compute(periods, todayEpochDay)
    // Age (from optional birth_year) tunes the prediction band at life-stage extremes (A4).
    val ageYears = profile?.birthYear?.let { currentYear - it }
    // R4/A5: contraception routes the prediction MODE before any cycle math. Progestin-only-class
    // methods produce breakthrough bleeding no calendar can honestly predict → no window at all.
    // Combined methods keep their (relabelled) window: the withdrawal bleed is pack-scheduled, and
    // her own logged bleed cadence tracks it. Only an EXPLICITLY set method routes (null ≠ NONE).
    val method = ContraceptionType.fromCode(profile?.contraceptionTypeCode)
    val suppressedByMethod = method?.suppressesCyclePrediction == true
    val prediction = if (suppressedByMethod) {
        null
    } else {
        predictionEngine.predictNextPeriod(
            periodStartEpochDays = periods.map { it.startDate },
            ageYears = ageYears,
            todayEpochDay = todayEpochDay,
        )
    }
    // The user's own median bleeding duration (from logged period end-dates) sizes the "period"
    // range on the wheel; falls back to the clinical average until enough end-dates exist.
    val durations = periods.mapNotNull { CycleCalculations.bleedingDurationDays(it.startDate, it.endDate) }
    val periodLen = durations.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
        ?: ClinicalConstants.PERIOD_LENGTH_DEFAULT_DAYS

    // Phase estimate for the cycle graphic — only when we have both a cycle day and a prediction,
    // and NEVER on a hormonal method (E6/`anovulatory-method-suppresses-fertility`): the method
    // suppresses ovulation, so drawing follicular/fertile/luteal phases from a withdrawal bleed
    // would chart an ovarian cycle that is not happening.
    val phase = if (status.cycleDay != null && prediction != null && method?.masksMenstruation != true) {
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
        predictionSuppressedByMethod = suppressedByMethod,
        masksMenstruation = method?.masksMenstruation == true,
    )
}

/** One-off, user-facing outcomes. The UI maps these to (discreet) string resources — keeps the VM testable. */
enum class HomeMessage { PERIOD_STARTED, PERIOD_ALREADY_LOGGED, PERIOD_INSIDE_EXISTING, PERIOD_ENDED, PERIOD_REOPENED, FLOW_SAVED, FLOW_CLEARED }

class HomeViewModel(
    private val repository: CycleRepository,
    private val predictionEngine: PeriodPredictionEngine,
    private val settings: SettingsRepository,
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
            ) { periods, todayFlow, profile ->
                // All assembly lives in the pure [buildHomeUiState] so it can be unit-tested without a device.
                buildHomeUiState(
                    periods = periods,
                    todayFlowIntensityCode = todayFlow?.intensityCode,
                    profile = profile,
                    todayEpochDay = todayEpochDay,
                    currentYear = LocalDate.ofEpochDay(todayEpochDay).year,
                    predictionEngine = predictionEngine,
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
                HomeViewModel(app.cycleRepository, app.periodPredictionEngine, app.settingsRepository, app.timeProvider)
            }
        }
    }
}
