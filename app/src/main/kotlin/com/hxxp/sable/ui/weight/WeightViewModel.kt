package com.hxxp.sable.ui.weight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.WeightUnit
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.repository.WeightRepository
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.weight.WeightPoint
import com.hxxp.sable.domain.weight.WeightStats
import com.hxxp.sable.domain.weight.WeightSummary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State for the weight screen (Task 5): the full series (for the chart), the derived [WeightSummary]
 * (current, net change, trend, moving average), the user's display [unit], and today's logged value
 * (to pre-fill / label the entry). All amounts are canonical grams; the UI converts at the edge.
 */
data class WeightUiState(
    val loading: Boolean,
    val unit: WeightUnit,
    val series: List<WeightPoint>,
    val summary: WeightSummary,
    val todayGrams: Int?,
    val todayEpochDay: Long,
) {
    companion object {
        fun loading(todayEpochDay: Long) = WeightUiState(
            loading = true,
            unit = WeightUnit.KILOGRAMS,
            series = emptyList(),
            summary = WeightStats.summarize(emptyList()),
            todayGrams = null,
            todayEpochDay = todayEpochDay,
        )
    }
}

class WeightViewModel(
    private val weightRepository: WeightRepository,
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

    val uiState: StateFlow<WeightUiState> =
        combine(
            weightRepository.observeAll(),
            settings.observeProfile(),
        ) { logs, profile ->
            val points = logs.map { WeightPoint(it.date, it.weightGrams) }
            WeightUiState(
                loading = false,
                unit = WeightUnit.fromCode(profile?.weightUnitCode),
                series = points,
                summary = WeightStats.summarize(points),
                todayGrams = logs.firstOrNull { it.date == today }?.weightGrams,
                todayEpochDay = today,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = WeightUiState.loading(today),
        )

    /** Save/replace today's weight (canonical grams). */
    fun onSaveTodayGrams(grams: Int) = viewModelScope.launch {
        weightRepository.setWeight(today, grams)
    }

    fun onDeleteDate(epochDay: Long) = viewModelScope.launch {
        weightRepository.deleteForDate(epochDay)
    }

    fun onSetUnit(unit: WeightUnit) = viewModelScope.launch {
        settings.setWeightUnit(unit)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                WeightViewModel(app.weightRepository, app.settingsRepository, app.timeProvider)
            }
        }
    }
}
