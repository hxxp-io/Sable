package com.hxxp.sable.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.ProductType
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.repository.UpdatePeriodResult
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.calendar.CalendarModel
import com.hxxp.sable.domain.calendar.DayCell
import com.hxxp.sable.domain.cycle.CycleCalculations
import com.hxxp.sable.domain.cycle.PeriodDateRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
 * The logged period a tapped day belongs to, with the range of dates its edit dialog may offer.
 * @property bounds         from [PeriodDateRules.boundsFor] — the SAME rules the repository enforces,
 *                          so the date pickers can grey out exactly the days an edit would be refused for.
 * @property previousStartEpochDay  the previous period's start (null if this is the first period).
 * @property previousEndEpochDay    the previous period's end (null if never ended or no previous).
 * @property flowDays       the days with logged flow among this period's covered days. With the
 *                          neighbours' dates, these let the dialog say via [PeriodDateRules.vacatedDays]
 *                          how many days of flow an edit will clear — the same rule the repository
 *                          applies when it saves.
 * @property todayEpochDay  the "today" these were computed against.
 */
data class PeriodOnDay(
    val id: Long,
    val startEpochDay: Long,
    val endEpochDay: Long?,
    val bounds: PeriodDateRules.Bounds,
    val previousStartEpochDay: Long? = null,
    val previousEndEpochDay: Long? = null,
    val flowDays: List<Long> = emptyList(),
    val todayEpochDay: Long = bounds.latestDayEpochDay,
) {
    /** How many [flowDays] saving these dates would clear (0 when the dates are unchanged). */
    fun flowDaysClearedBy(newStartEpochDay: Long, newEndEpochDay: Long?): Int {
        if (flowDays.isEmpty()) return 0
        val vacated = PeriodDateRules.vacatedDays(
            oldStartEpochDay = startEpochDay,
            oldEndEpochDay = endEpochDay,
            newStartEpochDay = newStartEpochDay,
            newEndEpochDay = newEndEpochDay,
            previousStartEpochDay = previousStartEpochDay,
            previousEndEpochDay = previousEndEpochDay,
            nextStartEpochDay = bounds.nextStartEpochDay,
            todayEpochDay = todayEpochDay,
        )
        return flowDays.count { day -> vacated.any { day in it } }
    }
}

/**
 * Context for the tapped day, driving the logging bottom sheet.
 * @property endablePeriodId  the id of an OPEN period (no end yet) that could be ended on this day
 *                            (its start ≤ this day), or null if none applies.
 * @property endablePeriod    that same period with its flow days, so the sheet can say how many days
 *                            of flow ending it here would remove ([PeriodOnDay.flowDaysClearedBy]).
 * @property period           the logged period whose days include this one (as the calendar paints
 *                            it), or null — drives "Edit period dates" and hides "Bleeding started this
 *                            day", which would split that period in two.
 * @property movablePeriod    a period starting within [MOVE_START_OFFER_WINDOW_DAYS] AFTER this day
 *                            whose start may legally move here, or null. The sheet then offers "move
 *                            its start to this day" INSTEAD of logging a new period, which would
 *                            create a fake cycle a few days long.
 * @property trackerSelections  the symptoms, moods, events and flow appearance logged for this day.
 */
data class DayDetail(
    val epochDay: Long,
    val isPeriodStart: Boolean,
    val flow: FlowIntensity?,
    val endablePeriodId: Long?,
    val endablePeriod: PeriodOnDay? = null,
    val period: PeriodOnDay? = null,
    val movablePeriod: PeriodOnDay? = null,
    // Optional PBAC-style detail (Phase 2.4 substrate) — round-tripped so the sheet edits, not clobbers.
    val clotSize: ClotSize? = null,
    val productType: ProductType? = null,
    val productCount: Int? = null,
    val floodingCount: Int? = null,
    val trackerSelections: Set<TrackerOption> = emptySet(),
)

class CalendarViewModel(
    private val repository: CycleRepository,
    private val trackerRepository: TrackerRepository,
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
    private val firstDayOfWeek: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private val displayedMonth = MutableStateFlow(YearMonth.from(LocalDate.ofEpochDay(today)))
    private val selectedDate = MutableStateFlow<Long?>(null)

    val uiState: StateFlow<CalendarUiState> =
        combine(
            displayedMonth,
            repository.observePeriods(),
            repository.observeFlowLogs(),
            trackerRepository.observeSelectionsByDay(),
        ) { month, periods, flows, tracker ->
            CalendarUiState(
                loading = false,
                yearMonth = month,
                firstDayOfWeek = firstDayOfWeek,
                weeks = CalendarModel.buildWeeks(month, periods, flows, today, firstDayOfWeek, tracker.keys),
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
            trackerRepository.observeSelectionsByDay(),
        ) { date, periods, flows, tracker ->
            date?.let { buildDayDetail(it, periods, flows, today, tracker[it].orEmpty()) }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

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

    /**
     * Change a period's dates. Runs in [viewModelScope] (not the caller's composition scope) so a
     * write that has started still completes if the sheet is dismissed meanwhile; the caller awaits the
     * result to either close its dialog or show why the edit was refused.
     */
    suspend fun updatePeriodDates(periodId: Long, startEpochDay: Long, endEpochDay: Long?): UpdatePeriodResult =
        viewModelScope.async { repository.updatePeriodDates(periodId, startEpochDay, endEpochDay) }.await()
    fun setFlowOn(epochDay: Long, intensity: FlowIntensity) = viewModelScope.launch { repository.setFlow(epochDay, intensity.code) }
    fun clearFlowOn(epochDay: Long) = viewModelScope.launch { repository.clearFlow(epochDay) }

    /** Persist the optional PBAC-style detail for a day that has a flow log (no-op otherwise). */
    fun setFlowDetailOn(
        epochDay: Long,
        clotSize: ClotSize?,
        productType: ProductType?,
        productCount: Int?,
        floodingCount: Int?,
    ) = viewModelScope.launch {
        repository.setFlowDetail(
            epochDay = epochDay,
            clotSizeCode = clotSize?.code,
            productTypeCode = productType?.code,
            productCount = productCount,
            floodingCount = floodingCount,
        )
    }

    /** Add or remove one symptom, mood or event on [epochDay] (same rules as logging it on the day). */
    fun toggleTrackerOn(epochDay: Long, option: TrackerOption) =
        viewModelScope.launch { trackerRepository.toggle(epochDay, option) }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                CalendarViewModel(app.cycleRepository, app.trackerRepository, app.timeProvider)
            }
        }
    }
}

/**
 * Pure assembly of the tapped day's [DayDetail] (top-level and `internal` so it is unit-testable
 * without a ViewModel or device).
 */
internal fun buildDayDetail(
    date: Long,
    periods: List<PeriodEntity>,
    flows: List<FlowLogEntity>,
    today: Long,
    trackerSelections: Set<TrackerOption> = emptySet(),
): DayDetail {
    val openPeriod = periods.filter { it.endDate == null }.maxByOrNull { it.startDate }
    val endable = openPeriod
        ?.takeIf { it.startDate <= date }
        // A bleed cannot still be running once the NEXT period has begun. Without this, tapping
        // "End period here" on any later day resolved to the oldest un-closed row regardless of
        // what had been logged since - closing a forgotten period months later into a multi-month
        // "bleed" that then entered the duration chart, the typical-duration median and the
        // prolonged-bleeding flag as though it were real. The repository refuses this too
        // (SetEndResult.EndAfterNextPeriod); hiding the affordance keeps the UI honest rather than
        // offering a button that silently does nothing.
        ?.takeIf { open -> periods.none { it.startDate > open.startDate && it.startDate <= date } }
    val flowRow = flows.firstOrNull { it.date == date }
    val covering = PeriodDateRules.periodCovering(date, periods, today)
    val nextAfter = periods.filter { it.startDate > date }.minByOrNull { it.startDate }
    val movable = nextAfter
        ?.takeIf { covering == null && it.startDate - date <= MOVE_START_OFFER_WINDOW_DAYS }
        ?.let { it to PeriodDateRules.boundsFor(it, periods, today) }
        ?.takeIf { (_, b) -> b.earliestStartEpochDay == null || date >= b.earliestStartEpochDay }
    return DayDetail(
        epochDay = date,
        isPeriodStart = periods.any { it.startDate == date },
        flow = FlowIntensity.fromCode(flowRow?.intensityCode),
        endablePeriodId = endable?.id,
        endablePeriod = endable?.let { periodOnDay(it, PeriodDateRules.boundsFor(it, periods, today), periods, flows, today) },
        clotSize = ClotSize.fromCode(flowRow?.clotSizeCode),
        productType = ProductType.fromCode(flowRow?.productTypeCode),
        productCount = flowRow?.productCount,
        floodingCount = flowRow?.floodingCount,
        period = covering?.let { periodOnDay(it, PeriodDateRules.boundsFor(it, periods, today), periods, flows, today) },
        movablePeriod = movable?.let { (p, b) -> periodOnDay(p, b, periods, flows, today) },
        trackerSelections = trackerSelections,
    )
}

private fun periodOnDay(
    period: PeriodEntity,
    bounds: PeriodDateRules.Bounds,
    periods: List<PeriodEntity>,
    flows: List<FlowLogEntity>,
    today: Long,
): PeriodOnDay {
    val previous = periods.filter { it.id != period.id && it.startDate < period.startDate }.maxByOrNull { it.startDate }
    val coveredTo = CycleCalculations.coverageEndEpochDay(period.startDate, period.endDate, bounds.nextStartEpochDay, today)
    return PeriodOnDay(
        id = period.id,
        startEpochDay = period.startDate,
        endEpochDay = period.endDate,
        bounds = bounds,
        previousStartEpochDay = previous?.startDate,
        previousEndEpochDay = previous?.endDate,
        flowDays = if (coveredTo == null) emptyList() else flows.map { it.date }.filter { it in period.startDate..coveredTo },
        todayEpochDay = today,
    )
}

/**
 * How many days before a logged period's start a tapped day offers "move that period's start here"
 * instead of "Bleeding started this day". [JUDGMENT] - a UI heuristic, not a clinical threshold: no
 * real cycle is a week long, so a start logged up to a week before an existing one is almost always the
 * same period that really began earlier, and logging it as a new period would add a fake cycle of a
 * few days to every average and flag. Further out, both readings are plausible, so the ordinary
 * "start" button is offered and the user can still edit dates from the period itself.
 */
internal const val MOVE_START_OFFER_WINDOW_DAYS = 7
