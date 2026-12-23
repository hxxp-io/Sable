package com.hxxp.sable.data.export

import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.CycleFlag
import com.hxxp.sable.domain.cycle.CycleHistory
import com.hxxp.sable.domain.cycle.FlowHistory
import com.hxxp.sable.domain.cycle.PbacCycleScore

/**
 * Everything the doctor-summary renders, assembled PURELY from the same aggregates the Insights screen
 * shows (INSIGHTS-PLAN Phase 5.1) — so the printed numbers can never disagree with the on-screen ones.
 * No Android, no clock: fully unit-testable. The writer localizes; this holds data only.
 */
data class DoctorSummaryContent(
    val generatedEpochDay: Long,
    val firstLoggedEpochDay: Long?,
    val maskingActive: Boolean,
    // The four FIGO vital signs, as shown on the summary card (nullable = still learning).
    val typicalCycleLengthDays: Int?,
    val cycleLengthMinDays: Int?,
    val cycleLengthMaxDays: Int?,
    val cycleLengthVariationDays: Int?,
    val isRegular: Boolean?,
    val regularityThresholdDays: Int,
    val typicalBleedingDurationDays: Int?,
    val bleedingDurationMinDays: Int?,
    val bleedingDurationMaxDays: Int?,
    val typicalFlowPeak: FlowIntensity?,
    // Recent per-cycle rows (chronological): start epoch-day → value.
    val cycleRows: List<Pair<Long, Int>>,
    val durationRows: List<Pair<Long, Int>>,
    val flowPeakRows: List<Pair<Long, FlowIntensity>>,
    val pbacRows: List<PbacCycleScore>,
    // The safety layer, exactly as tripped on screen.
    val flags: List<CycleFlag>,
    val latestHmb: PbacCycleScore?,
    // Current method first, then earlier ones.
    val birthControl: List<ContraceptionUse> = emptyList(),
    /** True when some of the rows above aren't in the typical values, because birth control shaped them. */
    val someLeftOut: Boolean = false,
) {
    companion object {
        /** Most recent rows a doctor realistically scans; keeps the PDF to a page or two. */
        const val MAX_TABLE_ROWS: Int = 12

        /**
         * The SAME data-sufficiency floors the Insights screen applies (its MIN_TYPICAL_SAMPLES and
         * REGULARITY_MIN_CYCLES): a "typical" needs ≥2 samples and a regularity verdict ≥3 cycles.
         * The PDF must never print a value the screen would still be withholding as "still learning" —
         * printing "typically 28 days" off one cycle is quiet false precision (guardrail #4).
         */
        const val MIN_TYPICAL_SAMPLES: Int = 2
        const val REGULARITY_MIN_CYCLES: Int = 3

        fun from(
            history: CycleHistory,
            flowHistory: FlowHistory,
            flags: List<CycleFlag>,
            pbacScores: List<PbacCycleScore>,
            maskingActive: Boolean,
            todayEpochDay: Long,
            birthControl: List<ContraceptionUse> = emptyList(),
        ): DoctorSummaryContent = DoctorSummaryContent(
            generatedEpochDay = todayEpochDay,
            firstLoggedEpochDay = history.cycleLengths.firstOrNull()?.startEpochDay
                ?: history.periodDurations.firstOrNull()?.startEpochDay
                ?: history.ongoingCycleStartEpochDay,
            maskingActive = maskingActive,
            typicalCycleLengthDays = history.typicalCycleLengthDays
                .takeIf { history.completedCycleCount >= MIN_TYPICAL_SAMPLES },
            cycleLengthMinDays = history.cycleLengthMinDays,
            cycleLengthMaxDays = history.cycleLengthMaxDays,
            cycleLengthVariationDays = history.cycleLengthVariationDays
                .takeIf { history.completedCycleCount >= REGULARITY_MIN_CYCLES },
            isRegular = history.isRegular.takeIf { history.completedCycleCount >= REGULARITY_MIN_CYCLES },
            regularityThresholdDays = history.regularityThresholdDays,
            typicalBleedingDurationDays = history.typicalBleedingDurationDays
                .takeIf { history.durationSampleCount >= MIN_TYPICAL_SAMPLES },
            bleedingDurationMinDays = history.bleedingDurationMinDays,
            bleedingDurationMaxDays = history.bleedingDurationMaxDays,
            typicalFlowPeak = flowHistory.typicalPeak
                .takeIf { flowHistory.cyclesWithFlowCount >= MIN_TYPICAL_SAMPLES },
            cycleRows = history.cycleLengths.takeLast(MAX_TABLE_ROWS).map { it.startEpochDay to it.lengthDays },
            durationRows = history.periodDurations.takeLast(MAX_TABLE_ROWS).map { it.startEpochDay to it.durationDays },
            flowPeakRows = flowHistory.perCyclePeaks.takeLast(MAX_TABLE_ROWS).map { it.startEpochDay to it.peak },
            pbacRows = pbacScores.takeLast(MAX_TABLE_ROWS),
            flags = flags,
            latestHmb = pbacScores.lastOrNull(),
            birthControl = birthControl.sortedByDescending { it.endEpochDay ?: Long.MAX_VALUE }.take(MAX_TABLE_ROWS),
            someLeftOut = history.someLeftOut,
        )
    }
}
