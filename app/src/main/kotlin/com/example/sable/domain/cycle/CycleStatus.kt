package com.example.sable.domain.cycle

import com.example.sable.data.db.entity.PeriodEntity

/**
 * The glanceable "what's happening now" state for the Home screen (UX-UI-GUIDE.md §5), derived
 * purely from logged periods + a reference "today". No prediction is involved here — prediction is
 * Phase 3 and is deliberately NOT surfaced yet (honesty rule §B.3: we do not fabricate a range
 * before the real engine exists).
 *
 * @property hasAnyData              false on first run (no periods logged) → Home shows the empty state.
 * @property cycleDay                1-based day of the CURRENT cycle = today − currentAnchorStart + 1,
 *                                   where currentAnchorStart is the latest period start on-or-before
 *                                   today. null if there is no period starting on-or-before today.
 * @property isCurrentlyBleeding     true if today falls within a logged period's [start, end] (an
 *                                   ongoing period with a null end counts from its start onward).
 * @property currentPeriodId         the id of the ongoing/covering period when bleeding, else null.
 * @property currentPeriodIsOngoing  true if the covering period has no logged end date yet.
 * @property currentAnchorStartEpochDay the start of the current cycle (for display), or null.
 */
data class CurrentStatus(
    val hasAnyData: Boolean,
    val cycleDay: Int?,
    val isCurrentlyBleeding: Boolean,
    val currentPeriodId: Long?,
    val currentPeriodIsOngoing: Boolean,
    val currentAnchorStartEpochDay: Long?,
)

/**
 * Pure, deterministic Home-status derivation. Kept out of the ViewModel so it is fully unit-testable
 * (no Android, no clock). All inputs are explicit epoch-days.
 */
object CycleStatus {

    fun compute(periods: List<PeriodEntity>, todayEpochDay: Long): CurrentStatus {
        if (periods.isEmpty()) {
            return CurrentStatus(
                hasAnyData = false,
                cycleDay = null,
                isCurrentlyBleeding = false,
                currentPeriodId = null,
                currentPeriodIsOngoing = false,
                currentAnchorStartEpochDay = null,
            )
        }

        // Current-cycle anchor = the most recent period that has already started (start ≤ today).
        // Future-dated starts (start > today) do not anchor the *current* cycle day.
        val anchor = periods
            .filter { it.startDate <= todayEpochDay }
            .maxByOrNull { it.startDate }

        val cycleDay = anchor?.let { (todayEpochDay - it.startDate + 1).toInt() }

        // Bleeding if today is inside some period's [start, end]. A null end = ongoing (from start on).
        // Pick the LATEST-starting covering period so `currentPeriodId` stays consistent with the
        // cycle-day `anchor` when data contains overlapping/multiple-open periods (the anchor is also
        // the latest start). Home's "ended today"/"reopen" then act on the same period Home is showing.
        val covering = periods
            .filter { p -> p.startDate <= todayEpochDay && (p.endDate == null || todayEpochDay <= p.endDate) }
            .maxByOrNull { it.startDate }

        return CurrentStatus(
            hasAnyData = true,
            cycleDay = cycleDay,
            isCurrentlyBleeding = covering != null,
            currentPeriodId = covering?.id,
            currentPeriodIsOngoing = covering != null && covering.endDate == null,
            currentAnchorStartEpochDay = anchor?.startDate,
        )
    }
}
