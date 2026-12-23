package com.hxxp.sable.ui.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.TemperatureUnit
import com.hxxp.sable.data.repository.BbtRepository
import com.hxxp.sable.data.repository.ContraceptionRepository
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State for the Temperature (BBT) screen (Task 6): the full series (manual + Health-Connect-merged), the
 * display [unit], and today's entry (to pre-fill/label the manual entry). Amounts are canonical
 * milli-Celsius; the UI converts at the edge.
 */
data class TemperatureUiState(
    val loading: Boolean,
    val unit: TemperatureUnit,
    val series: List<BbtLogEntity>,
    val todayEntry: BbtLogEntity?,
    /** The birth control shaping bleeding today: hormonal methods can change the readings or stop ovulation. */
    val birthControl: ContraceptionType? = null,
) {
    companion object {
        val Loading = TemperatureUiState(true, TemperatureUnit.CELSIUS, emptyList(), null)
    }
}

class TemperatureViewModel(
    private val bbtRepository: BbtRepository,
    private val settings: SettingsRepository,
    private val contraception: ContraceptionRepository,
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

    val uiState: StateFlow<TemperatureUiState> =
        combine(
            bbtRepository.observeAll(),
            settings.observeProfile(),
            contraception.observeUses(),
        ) { logs, profile, uses ->
            TemperatureUiState(
                loading = false,
                unit = TemperatureUnit.fromCode(profile?.tempUnitCode),
                series = logs,
                todayEntry = logs.firstOrNull { it.date == today },
                birthControl = ContraceptionTimeline.of(uses, emptySet(), today).current?.method,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = TemperatureUiState.Loading,
        )

    fun onSaveTodayMilliC(milliC: Int) = viewModelScope.launch {
        bbtRepository.setManualBbt(today, milliC)
    }

    fun onDeleteDate(epochDay: Long) = viewModelScope.launch {
        bbtRepository.deleteForDate(epochDay)
    }

    fun onSetUnit(unit: TemperatureUnit) = viewModelScope.launch {
        settings.setTemperatureUnit(unit)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                TemperatureViewModel(app.bbtRepository, app.settingsRepository, app.contraceptionRepository, app.timeProvider)
            }
        }
    }
}
