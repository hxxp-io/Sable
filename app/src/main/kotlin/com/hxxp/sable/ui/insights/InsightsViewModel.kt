package com.hxxp.sable.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.cycle.CycleHistory
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/**
 * State for the Insights page (INSIGHTS-PLAN.md Phase 0.2). [history] is the retrospective cycle-history
 * summary (the four FIGO vital signs' math, aggregated); [maskingActive] is the contraception masking
 * gate (E6) — true on a hormonal method, where bleeding reflects the method, not the ovary, so cycle
 * patterns are relabelled. Null/empty [history] → the honest "still learning" empty state.
 */
data class InsightsUiState(
    val loading: Boolean,
    val hasAnyData: Boolean,
    val history: CycleHistory?,
    val maskingActive: Boolean,
) {
    companion object {
        val Loading = InsightsUiState(loading = true, hasAnyData = false, history = null, maskingActive = false)
    }
}

class InsightsViewModel(
    private val repository: CycleRepository,
    private val settings: SettingsRepository,
    time: TimeProvider,
) : ViewModel() {

    /** "Today" captured once per ViewModel (adequate for a session), matching HomeViewModel. */
    private val today: Long = time.todayEpochDay()
    private val currentYear: Int = LocalDate.ofEpochDay(today).year

    val uiState: StateFlow<InsightsUiState> =
        combine(repository.observePeriods(), settings.observeProfile()) { periods, profile ->
            val ageYears = profile?.birthYear?.let { currentYear - it }
            val history = CycleHistoryCalculator.compute(periods, todayEpochDay = today, ageYears = ageYears)
            val masking = ContraceptionType.fromCode(profile?.contraceptionTypeCode)?.masksMenstruation == true
            InsightsUiState(
                loading = false,
                hasAnyData = history.hasAnyData,
                history = history,
                maskingActive = masking,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = InsightsUiState.Loading,
        )

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                InsightsViewModel(app.cycleRepository, app.settingsRepository, app.timeProvider)
            }
        }
    }
}
