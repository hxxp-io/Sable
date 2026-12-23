package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.cycle.CycleCalculations
import kotlin.math.abs

/**
 * How past estimates turned out. [scored] past cycles were re-run knowing only what came before each one;
 * [insideWindow] of those periods started inside the window shown on the cycle's first day, which was usually
 * [typicalWidthDays] days wide.
 */
data class PredictionTrackRecord(val scored: Int, val insideWindow: Int, val typicalMissDays: Int, val typicalWidthDays: Int) {
    val isReady: Boolean get() = scored >= ClinicalConstants.TRACK_RECORD_MIN_CYCLES

    companion object {
        val EMPTY = PredictionTrackRecord(0, 0, 0, 0)
    }
}

/** Replays the forecast over the user's own history. Pure: nothing is stored, and nothing leaves the phone. */
object PredictionReplay {

    fun evaluate(
        periodStartEpochDays: List<Long>,
        timeline: ContraceptionTimeline,
        ageYears: Int?,
        engine: PeriodPredictionEngine,
        signs: CycleSigns = CycleSigns.NONE,
    ): PredictionTrackRecord {
        // On a hormonal method the pack or the method sets the timing, so there is no cycle estimate to score.
        if (timeline.maskingNow) return PredictionTrackRecord.EMPTY
        val starts = periodStartEpochDays.distinct().sorted()
        val misses = mutableListOf<Int>()
        val widths = mutableListOf<Int>()
        var inside = 0
        starts.zipWithNext().withIndex()
            .filter { (_, cycle) -> timeline.cycleCounts(cycle.first, cycle.second) }
            .takeLast(ClinicalConstants.TRACK_RECORD_MAX_CYCLES)
            .forEach { (i, cycle) ->
                val (start, next) = cycle
                val asOfStart = ContraceptionTimeline(
                    timeline.uses.filter { (it.startEpochDay ?: Long.MIN_VALUE) <= start }, timeline.emergencyPillDays, start,
                )
                val shown = CycleForecaster.forecast(starts.subList(0, i + 1), asOfStart, ageYears, start, engine, signs).prediction
                    ?: return@forEach
                // Probably a period that was never logged: it says nothing about the estimate.
                if (CycleCalculations.isLikelyUnloggedSkip((next - start).toInt(), shown.expectedCycleLengthDays.toDouble())) {
                    return@forEach
                }
                misses += abs(next - shown.likelyStartEpochDay).toInt()
                widths += (shown.latestStartEpochDay - shown.earliestStartEpochDay).toInt() + 1
                if (next in shown.earliestStartEpochDay..shown.latestStartEpochDay) inside++
            }
        if (misses.isEmpty()) return PredictionTrackRecord.EMPTY
        return PredictionTrackRecord(misses.size, inside, misses.sorted()[misses.size / 2], widths.sorted()[widths.size / 2])
    }
}
