package com.example.sable.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.sable.SableApplication
import com.example.sable.data.db.entity.FlowIntensity
import com.example.sable.data.repository.CycleRepository
import com.example.sable.data.repository.LogPeriodResult
import com.example.sable.data.time.TimeProvider
import com.example.sable.domain.cycle.CycleStatus
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Glanceable Home state (UX-UI-GUIDE.md §5). NOTE: no prediction is exposed — the honest next-period
 * range is Phase 3 (§B.3), so Home shows only what is actually known (cycle day, bleeding status) and
 * the one-tap logging actions (§3). [todayFlow] is the decoded flow intensity logged for today, if any.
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
        )
    }
}

/** One-off, user-facing outcomes. The UI maps these to (discreet) string resources — keeps the VM testable. */
enum class HomeMessage { PERIOD_STARTED, PERIOD_ALREADY_LOGGED, PERIOD_ENDED, PERIOD_REOPENED, FLOW_SAVED, FLOW_CLEARED }

class HomeViewModel(
    private val repository: CycleRepository,
    time: TimeProvider,
) : ViewModel() {

    /** "Today" is captured once per ViewModel; adequate for a session (Phase-2 scope). */
    private val today: Long = time.todayEpochDay()

    private val messageChannel = Channel<HomeMessage>(Channel.BUFFERED)
    val messages: Flow<HomeMessage> = messageChannel.receiveAsFlow()

    val uiState: StateFlow<HomeUiState> =
        combine(repository.observePeriods(), repository.observeFlowForDate(today)) { periods, todayFlow ->
            val status = CycleStatus.compute(periods, today)
            HomeUiState(
                loading = false,
                hasAnyData = status.hasAnyData,
                cycleDay = status.cycleDay,
                isCurrentlyBleeding = status.isCurrentlyBleeding,
                currentPeriodIsOngoing = status.currentPeriodIsOngoing,
                currentPeriodId = status.currentPeriodId,
                todayFlow = FlowIntensity.fromCode(todayFlow?.intensityCode),
                todayEpochDay = today,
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
                HomeViewModel(app.cycleRepository, app.timeProvider)
            }
        }
    }
}
