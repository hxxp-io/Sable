package com.example.sable.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.sable.SableApplication
import com.example.sable.data.db.entity.FlowIntensity
import com.example.sable.data.db.entity.FlowLogEntity
import com.example.sable.data.db.entity.PeriodEntity
import com.example.sable.data.repository.CycleRepository
import com.example.sable.data.time.TimeProvider
import com.example.sable.domain.calendar.CalendarModel
import com.example.sable.domain.calendar.DayCell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

/** The month grid + the week-start the header row must use (kept consistent with the grid). */
data class CalendarUiState(
    val loading: Boolean,
    val yearMonth: YearMonth,
    val firstDayOfWeek: DayOfWeek,
    val weeks: List<List<DayCell?>>,
)

/**
 * Context for the tapped day, driving the logging bottom sheet.
 * @property endablePeriodId  the id of an OPEN period (no end yet) that could be ended on this day
 *                            (its start ≤ this day), or null if none applies.
 */
data class DayDetail(
    val epochDay: Long,
    val isPeriodStart: Boolean,
    val flow: FlowIntensity?,
    val endablePeriodId: Long?,
)

class CalendarViewModel(
    private val repository: CycleRepository,
    time: TimeProvider,
) : ViewModel() {

    private val today: Long = time.todayEpochDay()
    private val firstDayOfWeek: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private val displayedMonth = MutableStateFlow(YearMonth.from(LocalDate.ofEpochDay(today)))
    private val selectedDate = MutableStateFlow<Long?>(null)

    val uiState: StateFlow<CalendarUiState> =
        combine(
            displayedMonth,
            repository.observePeriods(),
            repository.observeFlowLogs(),
        ) { month, periods, flows ->
            CalendarUiState(
                loading = false,
                yearMonth = month,
                firstDayOfWeek = firstDayOfWeek,
                weeks = CalendarModel.buildWeeks(month, periods, flows, today, firstDayOfWeek),
            )
        }.flowOn(Dispatchers.Default).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CalendarUiState(
                loading = true,
                yearMonth = displayedMonth.value,
                firstDayOfWeek = firstDayOfWeek,
                weeks = emptyList(),
            ),
        )

    val selectedDayDetail: StateFlow<DayDetail?> =
        combine(
            selectedDate,
            repository.observePeriods(),
            repository.observeFlowLogs(),
        ) { date, periods, flows ->
            date?.let { buildDayDetail(it, periods, flows) }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    private fun buildDayDetail(
        date: Long,
        periods: List<PeriodEntity>,
        flows: List<FlowLogEntity>,
    ): DayDetail {
        val openPeriod = periods.filter { it.endDate == null }.maxByOrNull { it.startDate }
        val endableId = openPeriod?.takeIf { it.startDate <= date }?.id
        return DayDetail(
            epochDay = date,
            isPeriodStart = periods.any { it.startDate == date },
            flow = FlowIntensity.fromCode(flows.firstOrNull { it.date == date }?.intensityCode),
            endablePeriodId = endableId,
        )
    }

    // ── Month navigation ────────────────────────────────────────────────────
    fun showPreviousMonth() = displayedMonth.update { it.minusMonths(1) }
    fun showNextMonth() = displayedMonth.update { it.plusMonths(1) }

    // ── Day selection (opens/closes the log sheet) ──────────────────────────
    fun openDay(epochDay: Long) { selectedDate.value = epochDay }
    fun closeDay() { selectedDate.value = null }

    // ── Logging actions for the selected day ────────────────────────────────
    fun startPeriodOn(epochDay: Long) = viewModelScope.launch { repository.logPeriodStart(epochDay) }
    fun removePeriodStartOn(epochDay: Long) = viewModelScope.launch { repository.removePeriodStartingOn(epochDay) }
    fun endPeriodOn(periodId: Long, epochDay: Long) = viewModelScope.launch { repository.setPeriodEnd(periodId, epochDay) }
    fun setFlowOn(epochDay: Long, intensity: FlowIntensity) = viewModelScope.launch { repository.setFlow(epochDay, intensity.code) }
    fun clearFlowOn(epochDay: Long) = viewModelScope.launch { repository.clearFlow(epochDay) }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                CalendarViewModel(app.cycleRepository, app.timeProvider)
            }
        }
    }
}
