package com.hxxp.sable.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.LogPeriodResult
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.cycle.CycleCalculations
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.cycle.CyclePhaseInfo
import com.hxxp.sable.domain.cycle.CycleStatus
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val isCurrentlyBleeding: Boolean,
    val currentPeriodIsOngoing: Boolean,
    val currentPeriodId: Long?,
    val todayFlow: FlowIntensity?,
    val todayEpochDay: Long,
    val prediction: NextPeriodPrediction?,
    val phase: CyclePhaseInfo?,
) {
    companion object {
        fun loading(todayEpochDay: Long) = HomeUiState(
            loading = true,
            hasAnyData = false,
            cycleDay = null,
            isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false,
            currentPeriodId = null,
            todayFlow = null,
            todayEpochDay = todayEpochDay,
            prediction = null,
            phase = null,
        )
    }
}

/** One-off, user-facing outcomes. The UI maps these to (discreet) string resources — keeps the VM testable. */
enum class HomeMessage { PERIOD_STARTED, PERIOD_ALREADY_LOGGED, PERIOD_ENDED, PERIOD_REOPENED, FLOW_SAVED, FLOW_CLEARED }

class HomeViewModel(
    private val repository: CycleRepository,
    private val predictionEngine: PeriodPredictionEngine,
    private val settings: SettingsRepository,
    time: TimeProvider,
) : ViewModel() {

    /** "Today" is captured once per ViewModel; adequate for a session (Phase-2 scope). */
    private val today: Long = time.todayEpochDay()

    /** Current calendar year (derived from "today", clock-free) — used to turn birth_year into age. */
    private val currentYear: Int = LocalDate.ofEpochDay(today).year

    private val messageChannel = Channel<HomeMessage>(Channel.BUFFERED)
    val messages: Flow<HomeMessage> = messageChannel.receiveAsFlow()

    val uiState: StateFlow<HomeUiState> =
        combine(
            repository.observePeriods(),
            repository.observeFlowForDate(today),
            settings.observeProfile(),
        ) { periods, todayFlow, profile ->
            val status = CycleStatus.compute(periods, today)
            // Age (from optional birth_year) tunes the prediction band at life-stage extremes (A4).
            val ageYears = profile?.birthYear?.let { currentYear - it }
            val prediction = predictionEngine.predictNextPeriod(
                periodStartEpochDays = periods.map { it.startDate },
                ageYears = ageYears,
                todayEpochDay = today,
            )
            // The user's own median bleeding duration (from logged period end-dates) sizes the "period"
            // range on the wheel; falls back to the clinical average until enough end-dates exist.
            val durations = periods.mapNotNull { CycleCalculations.bleedingDurationDays(it.startDate, it.endDate) }
            val periodLen = durations.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }
                ?: ClinicalConstants.PERIOD_LENGTH_DEFAULT_DAYS

            // Phase estimate for the cycle graphic — only when we have both a cycle day and a prediction.
            val phase = if (status.cycleDay != null && prediction != null) {
                CyclePhaseCalculator.estimate(
                    cycleDay = status.cycleDay,
                    isBleeding = status.isCurrentlyBleeding,
                    expectedCycleLengthDays = prediction.expectedCycleLengthDays,
                    periodLengthDays = periodLen,
                )
            } else {
                null
            }
            HomeUiState(
                loading = false,
                hasAnyData = status.hasAnyData,
                cycleDay = status.cycleDay,
                isCurrentlyBleeding = status.isCurrentlyBleeding,
                currentPeriodIsOngoing = status.currentPeriodIsOngoing,
                currentPeriodId = status.currentPeriodId,
                todayFlow = FlowIntensity.fromCode(todayFlow?.intensityCode),
                todayEpochDay = today,
                prediction = prediction,
                phase = phase,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = HomeUiState.loading(today),
        )

    fun onPeriodStartedToday() = viewModelScope.launch {
        val message = when (repository.logPeriodStart(today)) {
            is LogPeriodResult.Inserted -> HomeMessage.PERIOD_STARTED
            is LogPeriodResult.AlreadyExists -> HomeMessage.PERIOD_ALREADY_LOGGED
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
