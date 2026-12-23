package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import kotlin.math.max
import kotlin.math.min

/** Why there is no window to show. Each has its own plain explanation on screen. */
enum class NoForecast {
    /** Not enough logged yet. */
    STILL_LEARNING,

    /** Progestin-only methods: bleeding follows no schedule. */
    METHOD_HAS_NO_RHYTHM,

    /** Combined method used back to back, so no bleed is planned. */
    NO_PLANNED_BREAK,

    /** Several planned bleeds in a row with nothing logged: the next one needs logging to pick up again. */
    NOTHING_LOGGED_LATELY,

    /** A hormonal method was stopped and no full cycle has passed since. */
    AFTER_STOPPING,
}

/** Which pregnancy test advice fits when an expected bleed hasn't been logged. */
enum class MissedBleedAdvice { MONTHLY_PACK, EXTENDED_PACK, COPPER_IUD, GENERAL }

/**
 * @property prediction the next period or planned bleed, always a range; null exactly when [noForecast] is set.
 * @property unloggedPlannedBleeds planned bleeds before this one that passed without it: spotting at another time doesn't count.
 * @property missedBleedAdvice set while it belongs on screen.
 * @property fertileDaysKnown fertile days may be estimated from past cycles. Not on a hormonal or unknown method,
 *           in the first cycles after one, or after an emergency pill: all can shift ovulation or stop it. Not once
 *           an ovulation sign was logged either, because it can contradict what past cycles say.
 * @property emergencyPill an emergency pill was logged this cycle or in the last few weeks, so the next period may
 *           shift and nothing about ovulation can be read from the calendar.
 * @property emergencyPillAdvice its test and pain advice still applies: for the weeks after the pill, and until a
 *           period that is expected has come.
 */
data class CycleForecast(
    val prediction: NextPeriodPrediction?,
    val noForecast: NoForecast? = null,
    val unloggedPlannedBleeds: Int = 0,
    val emergencyPill: Boolean = false,
    val emergencyPillAdvice: Boolean = false,
    val missedBleedAdvice: MissedBleedAdvice? = null,
    val fertileDaysKnown: Boolean = prediction != null,
)

/**
 * The one way to ask "what's next?". Birth control decides HOW it can be answered before any maths runs
 * (DATA-INTERCONNECTIONS A5/E6), so Today and Insights can never answer differently:
 *  • progestin-only methods: no answer, because their bleeding follows no schedule;
 *  • combined pill, patch or ring with a known schedule: the pack sets the timing, not the ovaries;
 *  • otherwise: [PeriodPredictionEngine], fed only cycles that match the user's situation now.
 *
 * Pure and deterministic: no clock, database or Android.
 */
object CycleForecaster {

    fun forecast(
        periodStartEpochDays: List<Long>,
        timeline: ContraceptionTimeline,
        ageYears: Int?,
        todayEpochDay: Long,
        engine: PeriodPredictionEngine,
        signs: CycleSigns = CycleSigns.NONE,
    ): CycleForecast {
        val starts = periodStartEpochDays.distinct().sorted()
        val use = timeline.current
        val lastStart = starts.lastOrNull()
        val emergencyPill = timeline.emergencyPillRecent ||
            (lastStart != null && timeline.emergencyPillIn(lastStart, todayEpochDay))
        // "Other" may be a hormonal method, and an emergency pill can act on ovulation: neither leaves a sign of
        // it to rely on.
        val usableSigns = if (emergencyPill || use?.method == ContraceptionType.OTHER) CycleSigns.NONE else signs
        // An emergency pill gets one wide window for the whole cycle instead of one that moves each day.
        val asOf = if (emergencyPill && lastStart != null) lastStart else todayEpochDay
        val base = when {
            use == null || !timeline.maskingNow -> naturalCycle(starts, timeline, ageYears, todayEpochDay, asOf, engine, usableSigns)
            use.method.suppressesCyclePrediction -> CycleForecast(null, NoForecast.METHOD_HAS_NO_RHYTHM)
            // Just stopped: one more withdrawal bleed is likely, then natural cycles have to show themselves.
            !use.covers(todayEpochDay) -> CycleForecast(null, NoForecast.AFTER_STOPPING)
            else -> when (use.schedule) {
                PackSchedule.DAYS_21_7 -> pack(use, 21, ClinicalConstants.PACK_LENGTH_DAYS, starts, todayEpochDay)
                PackSchedule.DAYS_24_4 -> pack(use, 24, ClinicalConstants.PACK_LENGTH_DAYS, starts, todayEpochDay)
                PackSchedule.EXTENDED_84_7 ->
                    pack(use, 84, ClinicalConstants.PACK_LENGTH_EXTENDED_DAYS, starts, todayEpochDay)
                PackSchedule.CONTINUOUS -> CycleForecast(null, NoForecast.NO_PLANNED_BREAK)
                null -> null
            } ?: ownRhythm(starts, timeline, ageYears, engine)
        }
        val forecast = if (emergencyPill) {
            base.copy(
                prediction = base.prediction?.widenedForEmergencyPill(),
                emergencyPill = true,
                emergencyPillAdvice = timeline.emergencyPillRecent ||
                    base.noForecast != NoForecast.METHOD_HAS_NO_RHYTHM && base.noForecast != NoForecast.NO_PLANNED_BREAK,
            )
        } else {
            base
        }
        return forecast.copy(
            // A window that came and went was no sure thing, whatever set it.
            prediction = forecast.prediction?.let {
                if (it.latestStartEpochDay < todayEpochDay) it.copy(confidence = PredictionConfidence.LOW) else it
            },
            missedBleedAdvice = adviceFor(timeline, todayEpochDay).takeIf { forecast.needsAdvice(timeline, todayEpochDay) },
            fertileDaysKnown = forecast.fertileDaysKnown && forecast.prediction?.ovulationSignLogged == false &&
                !timeline.maskingNow && !emergencyPill && use?.method != ContraceptionType.OTHER,
        )
    }

    private fun CycleForecast.needsAdvice(timeline: ContraceptionTimeline, today: Long): Boolean = when (noForecast) {
        NoForecast.NOTHING_LOGGED_LATELY, NoForecast.AFTER_STOPPING -> true
        // No date yet to pass on a pack with an unknown schedule, so its advice stands from the start.
        NoForecast.STILL_LEARNING -> timeline.maskingNow
        NoForecast.METHOD_HAS_NO_RHYTHM, NoForecast.NO_PLANNED_BREAK -> false
        // By the first window from past cycles: the one on screen moves on each day, or when a test is logged, and
        // a test can also read positive in pregnancy.
        null -> unloggedPlannedBleeds > 0 || (prediction != null && prediction.firstExpectedByEpochDay < today)
    }

    private fun adviceFor(timeline: ContraceptionTimeline, today: Long): MissedBleedAdvice {
        val use = timeline.current?.takeIf { it.covers(today) }
        return when {
            // Even while an earlier pill still counts as the current method for bleeding.
            timeline.uses.any { it.method == ContraceptionType.COPPER_IUD && it.covers(today) } -> MissedBleedAdvice.COPPER_IUD
            use == null || !use.method.hasPackSchedule -> MissedBleedAdvice.GENERAL
            use.schedule == PackSchedule.EXTENDED_84_7 -> MissedBleedAdvice.EXTENDED_PACK
            else -> MissedBleedAdvice.MONTHLY_PACK
        }
    }

    private fun naturalCycle(
        starts: List<Long>,
        timeline: ContraceptionTimeline,
        ageYears: Int?,
        today: Long,
        asOf: Long,
        engine: PeriodPredictionEngine,
        signs: CycleSigns,
    ): CycleForecast {
        val counted = countedCycles(starts, timeline)
        val stopped = timeline.lastMaskedEpochDay
            ?: return engine.over(starts, counted, ageYears, asOf, signs)

        // The first cycles after stopping can run longer (up to nine months in one study, PMID 12396560), so
        // they are read on their own until there are enough of them to stand next to earlier natural ones.
        val sinceStopping = counted.filter { it > stopped }
        if (sinceStopping.isEmpty()) return CycleForecast(null, NoForecast.AFTER_STOPPING)
        if (sinceStopping.size < ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE) {
            val forecast = engine.over(starts, sinceStopping, ageYears, asOf, signs)
            return forecast.copy(
                prediction = forecast.prediction?.let {
                    val saysMore = it.reason == PredictionReason.RUNNING_LONG || it.reason == PredictionReason.OVULATION_SIGN
                    it.copy(
                        reason = if (saysMore) it.reason else PredictionReason.AFTER_STOPPING,
                        confidence = PredictionConfidence.LOW,
                    )
                },
                fertileDaysKnown = false,
            )
        }
        val recent = counted.filter { it > stopped || it >= today - ClinicalConstants.PRE_METHOD_CYCLE_MAX_AGE_DAYS }
        val forecast = engine.over(starts, recent, ageYears, asOf, signs)
        return if (sinceStopping.size < ClinicalConstants.UNSETTLED_CYCLES_AFTER_STOPPING) forecast.neverHigh() else forecast
    }

    /** Combined method, but the schedule is unknown or the bleeds don't follow it: go by the user's own bleeds. */
    private fun ownRhythm(
        starts: List<Long>,
        timeline: ContraceptionTimeline,
        ageYears: Int?,
        engine: PeriodPredictionEngine,
    ): CycleForecast {
        // As of the last bleed, so the window doesn't move: once it has passed, a pregnancy test may be due.
        val asOf = starts.lastOrNull() ?: return CycleForecast(null, NoForecast.STILL_LEARNING)
        // Never HIGH: Sable is inferring a schedule it hasn't been told.
        return engine.over(starts, countedCycles(starts, timeline), ageYears, asOf, CycleSigns.NONE).neverHigh()
    }

    private fun CycleForecast.neverHigh() = copy(
        prediction = prediction?.let { it.copy(confidence = minOf(it.confidence, PredictionConfidence.MODERATE)) },
    )

    /**
     * Bleeding on a combined method starts a few days into the break, so it recurs once per pack. Counted from
     * the last planned bleed rather than from the first pack, because people shift, extend and skip.
     *
     * @return null when the user's own bleeds clearly don't follow the pack they named.
     */
    private fun pack(use: ContraceptionUse, activeDays: Int, packLength: Int, starts: List<Long>, today: Long): CycleForecast? {
        val pack = PackRhythm(packLength, use.startEpochDay?.plus(activeDays + ClinicalConstants.PACK_BLEED_BREAK_DAY - 1))
        val bleeds = starts.filter { use.shapesBleedStarting(it) && pack.couldBePlanned(it) }
        val (planned, lastCameEarly) = pack.plannedAmong(bleeds, today)
        val fits = planned.zipWithNext { a, b -> pack.onSchedule(b - a) }

        val enough = ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE
        // With fewer bleeds one long gap would be all there is to go by, and that may be missed bleeds.
        if (bleeds.size >= enough && bleeds.last() - bleeds.first() >= enough * packLength &&
            fits.takeLast(enough).none { it } && !pack.repeatedLately(bleeds)
        ) {
            return null
        }
        val anchor = planned.lastOrNull()
            ?: pack.firstPlanned?.minus(packLength)
            ?: return CycleForecast(null, NoForecast.STILL_LEARNING)

        val proven = planned.size >= enough && fits.takeLast(enough - 1).all { it }
        val halfWidth = if (proven) {
            ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS
        } else {
            ClinicalConstants.PACK_BLEED_LOW_CONFIDENCE_HALF_WIDTH_DAYS
        }
        // The first planned bleed that hasn't been over for more than the grace period.
        val overdue = today - ClinicalConstants.PACK_BLEED_PASSED_GRACE_DAYS - halfWidth - anchor
        val packsAhead = max(1L, -Math.floorDiv(-overdue, packLength.toLong()))
        // Any bleed that could be a planned one has become the anchor, so the ones since then never came.
        val unlogged = (packsAhead - 1).toInt()
        val lastBleed = max(anchor, bleeds.lastOrNull() ?: anchor)
        val packsSinceAnyBleed = unlogged - (lastBleed - anchor) / packLength
        if (packsSinceAnyBleed >= ClinicalConstants.PACK_BLEED_MAX_UNLOGGED) return CycleForecast(null, NoForecast.NOTHING_LOGGED_LATELY)

        val likely = anchor + packsAhead * packLength
        return CycleForecast(
            prediction = NextPeriodPrediction(
                likelyStartEpochDay = likely,
                earliestStartEpochDay = likely - halfWidth,
                latestStartEpochDay = likely + halfWidth,
                confidence = if (proven) PredictionConfidence.MODERATE else PredictionConfidence.LOW,
                basedOnCycleCount = planned.size,
                expectedCycleLengthDays = packLength,
                reason = PredictionReason.PACK_SCHEDULE,
            ),
            // Early bleeding and then no planned bleed can be a pack stopped early, but also early pregnancy.
            unloggedPlannedBleeds = unlogged + if (lastCameEarly) 1 else 0,
        )
    }

    /** Tells the planned bleeds of a pack from spotting. [firstPlanned] is known only when the start date is. */
    private class PackRhythm(private val packLength: Int, val firstPlanned: Long?) {
        private val tolerance = ClinicalConstants.PACK_BLEED_TOLERANCE_DAYS

        /** Bleeding before the first planned bleed is unscheduled, whatever its timing. */
        fun couldBePlanned(day: Long) = firstPlanned == null || day >= firstPlanned - tolerance

        /** Two bleeds one pack apart, the later one within the last pack: the pack is being followed. */
        fun repeatedLately(bleeds: List<Long>) = bleeds.any { day ->
            day > bleeds.last() - packLength && bleeds.any { day - it in packLength - tolerance..packLength + tolerance }
        }

        fun onSchedule(daysApart: Long): Boolean {
            val past = Math.floorMod(daysApart, packLength.toLong())
            return min(past, packLength - past) <= tolerance
        }

        /**
         * The bleeds that follow the pack, moving to a new timing when the pack moved: a break taken early, late
         * or not at all. The flag says the last one came early, in place of a planned bleed that never did.
         */
        fun plannedAmong(bleeds: List<Long>, today: Long): Pair<List<Long>, Boolean> {
            val shift = ClinicalConstants.PACK_SHIFT_MAX_DAYS
            // With a known start, the first bleed is held against the pack too: it may be spotting.
            val first = firstPlanned?.minus(packLength) ?: bleeds.firstOrNull() ?: return emptyList<Long>() to false
            val planned = mutableListOf(first)
            var timingBefore: Long? = null // a bleed on the timing the last one moved away from
            var cameEarly = false
            for (day in bleeds.filter { it > first }) {
                val last = planned.last()
                val dueBefore = day - Math.floorMod(day - last, packLength.toLong())
                val dueAfter = dueBefore + packLength
                val fits = day >= last + packLength - tolerance && onSchedule(day - last)
                val fitsBefore = timingBefore?.let { day >= last + shift && onSchedule(day - it) } == true
                // Spotting this soon after a missed bleed looks the same as a late pack. It is read as one on purpose:
                // the advice for the missed bleed has been on screen since, and the next missed one brings it back.
                val ranLate = dueBefore > last && day - dueBefore <= shift
                val endedEarly = dueAfter - day <= shift &&
                    today > dueAfter + ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS &&
                    // No bleed since that fits the old timing better than the new one.
                    bleeds.none { it in dueAfter - tolerance until day + packLength - tolerance }
                // Two bleeds one pack apart from each other, and none on the old timing: the pack moved further.
                val onePackBefore = bleeds.lastOrNull { it > last && day - it in packLength - tolerance..packLength + tolerance }
                val moved = !fits && !fitsBefore
                when {
                    fits || fitsBefore || ranLate || endedEarly -> planned += day
                    onePackBefore != null -> planned += listOf(onePackBefore, day)
                    else -> continue
                }
                timingBefore = last.takeIf { !fits }
                cameEarly = moved && !ranLate && endedEarly
            }
            return planned.filter { it in bleeds } to cameEarly
        }
    }

    /** Starts of the completed cycles that match the user's situation now. */
    private fun countedCycles(starts: List<Long>, timeline: ContraceptionTimeline): List<Long> =
        starts.zipWithNext().filter { (start, next) -> timeline.cycleCounts(start, next) }.map { it.first }

    private fun PeriodPredictionEngine.over(
        starts: List<Long>,
        cycles: List<Long>,
        ageYears: Int?,
        asOf: Long,
        signs: CycleSigns,
    ): CycleForecast {
        val leftOut = starts.dropLast(1).toSet() - cycles.toSet()
        val prediction = predictNextPeriod(starts, ageYears, asOf, leftOut, signs)
        return CycleForecast(prediction, if (prediction == null) NoForecast.STILL_LEARNING else null)
    }

    private fun NextPeriodPrediction.widenedForEmergencyPill(): NextPeriodPrediction {
        val days = ClinicalConstants.EMERGENCY_PILL_HALF_WIDTH_DAYS
        return copy(
            earliestStartEpochDay = min(earliestStartEpochDay, likelyStartEpochDay - days),
            latestStartEpochDay = max(latestStartEpochDay, likelyStartEpochDay + days),
            firstExpectedByEpochDay = max(latestStartEpochDay, likelyStartEpochDay + days),
            confidence = PredictionConfidence.LOW,
            reason = PredictionReason.EMERGENCY_PILL,
        )
    }
}
