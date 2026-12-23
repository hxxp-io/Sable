package com.hxxp.sable.domain.tracker

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import kotlin.math.min
import kotlin.math.pow

/** Which stretch around a period a [SymptomPattern] was found in. */
enum class PatternTiming { BEFORE_PERIOD, DURING_PERIOD }

/**
 * One symptom or mood the user has logged around clearly more of their periods than in the comparison week.
 *
 * Every number is a plain count of cycles, so the UI can show the evidence itself rather than a verdict:
 * "logged before [cyclesNearPeriod] of [cyclesCompared] periods; on days 5 to 11, [cyclesInComparison] of
 * [cyclesCompared]".
 */
data class SymptomPattern(
    val option: TrackerOption,
    val timing: PatternTiming,
    val cyclesNearPeriod: Int,
    val cyclesInComparison: Int,
    val cyclesCompared: Int,
)

/**
 * @property hasSymptomLogs  false until any symptom, mood or digestion entry exists (card stays hidden).
 * @property cyclesCompared  cycles with enough logged days in BOTH the week before the period and the
 *                           comparison week.
 * @property patterns        strongest first. Empty with [isReady] true is a real, common result ("no
 *                           clear pattern"), not a missing one (DATA-INTERCONNECTIONS D5).
 */
data class SymptomPatternReport(
    val hasSymptomLogs: Boolean,
    val cyclesCompared: Int,
    val patterns: List<SymptomPattern>,
) {
    val isReady: Boolean get() = cyclesCompared >= ClinicalConstants.SYMPTOM_PATTERN_MIN_CYCLES

    companion object {
        val EMPTY = SymptomPatternReport(hasSymptomLogs = false, cyclesCompared = 0, patterns = emptyList())
    }
}

/**
 * Finds symptoms and moods that keep company with the user's OWN periods (DATA-INTERCONNECTIONS D2/D4/D5;
 * TRACKER-INSIGHTS S2). It reports what was logged. It never states that a phase causes a mood or symptom
 * ([WEAK EVIDENCE] as a universal claim), never names a condition, and is not the PMS/PMDD read-out: that
 * one needs daily severity ratings, which these tap-to-log entries do not carry.
 *
 * WHY A COMPARISON WEEK. "You logged a headache before 4 of your last 5 periods" sounds like a pattern
 * but means nothing for someone who logs headaches every week. So each cycle is its own control: the week
 * before a period is compared with an equally long stretch after it (the C-PASS frames), and only the
 * cycles where the two DISAGREE count as evidence.
 *
 * UNKNOWN IS NEVER SYMPTOM-FREE. No entry can mean "no symptoms" or "did not open the app", so a cycle is
 * only compared when both weeks have enough days with a mood, symptom or digestion entry. Logging a gym
 * visit or a flow colour does not show that symptoms were considered, so it does not count. Days filled in
 * long afterwards are treated as unknown too (see [ClinicalConstants.SYMPTOM_PATTERN_MAX_LOG_DELAY_DAYS]).
 *
 * EVEN DAYS. People log more around a period, and more logged days mean more chances for a symptom to turn
 * up. On raw counts alone, 7 days against 3 made pure chance look like a pattern up to 20% of the time. So
 * the lead must also hold when both sides of every cycle are cut to the same number of days
 * ([chanceOfSeeing]). That assumes the logged days are a fair sample. Someone who logs mostly on days they
 * feel unwell, or whose symptoms run for several days, can still see a chance pattern in up to about 1 in 20
 * symptoms, which is why the card says one can line up by chance.
 *
 * Frames are anchored on observed period starts only, never on a predicted one.
 *
 * Pure and deterministic: no clock, database or Android.
 */
object SymptomPatternEngine {

    /**
     * @param periodStartEpochDays observed period starts, any order.
     * @param logsByDay every tracker selection, keyed by day.
     * @param filledInLaterDays days whose symptom entries were added well after the day itself; ignored.
     * @param timeline periods on different birth control from now are left out: it can change symptoms.
     * @param todayEpochDay a cycle is compared only once its comparison week is over; a half-finished week
     *   could still gain entries, and would make the days near the period look more special than they are.
     */
    fun evaluate(
        periodStartEpochDays: List<Long>,
        logsByDay: Map<Long, Set<TrackerOption>>,
        todayEpochDay: Long,
        filledInLaterDays: Set<Long>,
        timeline: ContraceptionTimeline = ContraceptionTimeline.EMPTY,
    ): SymptomPatternReport {
        val hasSymptomLogs = logsByDay.values.any { options -> options.any { conceptOf(it) != null } }
        val conceptsByLoggedDay = logsByDay
            .filter { (day, options) -> day !in filledInLaterDays && options.any { it.category in CHECK_IN_CATEGORIES } }
            .mapValues { (_, options) -> options.mapNotNullTo(HashSet(), ::conceptOf) }

        val frames = buildFrames(periodStartEpochDays, conceptsByLoggedDay.keys, todayEpochDay, timeline)
            .takeLast(ClinicalConstants.SYMPTOM_PATTERN_MAX_CYCLES)
        val neededLead = neededLead(frames.size)
            ?: return SymptomPatternReport(hasSymptomLogs, frames.size, emptyList())

        val patterns = CONCEPTS.mapNotNull { option ->
            val before = patternIn(option, PatternTiming.BEFORE_PERIOD, frames, conceptsByLoggedDay, neededLead) { it.before }
            val during = patternIn(option, PatternTiming.DURING_PERIOD, frames, conceptsByLoggedDay, neededLead) { it.during }
            // One line per symptom: the stronger of the two; a tie goes to the earlier stretch.
            listOfNotNull(before, during).maxByOrNull { it.cyclesNearPeriod }
        }.sortedWith(
            compareByDescending<SymptomPattern> { it.cyclesNearPeriod - it.cyclesInComparison }
                .thenByDescending { it.cyclesNearPeriod }
                .thenBy { it.option.ordinal },
        )
        return SymptomPatternReport(hasSymptomLogs, frames.size, patterns)
    }

    /**
     * How many more cycles a symptom must appear in near the period than in the comparison week, or null when
     * [cycles] are too few for any result to be trusted.
     *
     * If a symptom has no link to the period, a cycle where only one side has it is a coin toss. The chance of
     * a lead of k or more over n cycles is then at most P(Binomial(2n, ½) ≥ n + k), reached when the symptom
     * turns up in half of all weeks. This returns the smallest k that keeps it within
     * [ClinicalConstants.SYMPTOM_PATTERN_MAX_CHANCE]: 4 for 4–5 cycles, 5 for 6–8.
     */
    internal fun neededLead(cycles: Int): Int? {
        if (cycles < ClinicalConstants.SYMPTOM_PATTERN_MIN_CYCLES) return null
        val tosses = 2 * cycles
        var ways = 1.0 // C(tosses, heads), starting at heads = tosses
        var tail = 0.0
        var needed: Int? = null
        for (heads in tosses downTo cycles + 1) {
            tail += ways * 0.5.pow(tosses)
            if (tail > ClinicalConstants.SYMPTOM_PATTERN_MAX_CHANCE) break
            needed = heads - cycles
            ways = ways * heads / (tosses - heads + 1)
        }
        return needed
    }

    private class Frame(val before: LongRange, val during: LongRange, val comparison: LongRange)

    private fun buildFrames(
        starts: List<Long>,
        loggedDays: Set<Long>,
        today: Long,
        timeline: ContraceptionTimeline,
    ): List<Frame> {
        val sorted = starts.distinct().sorted()
        return sorted.mapIndexedNotNull { i, start ->
            val frame = Frame(
                before = start - ClinicalConstants.SYMPTOM_WINDOW_BEFORE_DAYS until start,
                during = start until start + ClinicalConstants.SYMPTOM_COMPARISON_START_OFFSET_DAYS,
                comparison = start + ClinicalConstants.SYMPTOM_COMPARISON_START_OFFSET_DAYS..
                    start + ClinicalConstants.SYMPTOM_COMPARISON_END_OFFSET_DAYS,
            )
            // On a very short cycle the comparison week would run into the next period's "before" week, or
            // this "before" week into the previous comparison week, and one day would count on both sides.
            val previousComparisonEnd = sorted.getOrNull(i - 1)
                ?.plus(ClinicalConstants.SYMPTOM_COMPARISON_END_OFFSET_DAYS)
            val nextBeforeStart = sorted.getOrNull(i + 1)?.minus(ClinicalConstants.SYMPTOM_WINDOW_BEFORE_DAYS)
            val overlaps = (previousComparisonEnd != null && previousComparisonEnd >= frame.before.first) ||
                (nextBeforeStart != null && nextBeforeStart <= frame.comparison.last)
            val floor = ClinicalConstants.SYMPTOM_PATTERN_MIN_DAYS_PER_WINDOW
            frame.takeIf {
                !overlaps && frame.comparison.last < today &&
                    start > today - ClinicalConstants.SYMPTOM_PATTERN_MAX_AGE_DAYS &&
                    timeline.daysCount(frame.before.first, frame.comparison.last) &&
                    // An emergency pill has side effects of its own and can shift the period it comes before.
                    !timeline.emergencyPillIn(sorted.getOrNull(i - 1) ?: frame.before.first, frame.comparison.last) &&
                    frame.before.count { it in loggedDays } >= floor &&
                    frame.comparison.count { it in loggedDays } >= floor
            }
        }
    }

    /** A period with nothing logged on its first days counts as not showing the symptom: that can only hide a pattern. */
    private fun patternIn(
        option: TrackerOption,
        timing: PatternTiming,
        frames: List<Frame>,
        conceptsByLoggedDay: Map<Long, Set<TrackerOption>>,
        neededLead: Int,
        window: (Frame) -> LongRange,
    ): SymptomPattern? {
        var near = 0
        var compared = 0
        var evenDaysLead = 0.0
        for (frame in frames) {
            val nearDays = window(frame).mapNotNull { conceptsByLoggedDay[it] }
            val comparisonDays = frame.comparison.mapNotNull { conceptsByLoggedDay[it] }
            val nearHits = nearDays.count { option in it }
            val comparisonHits = comparisonDays.count { option in it }
            if (nearHits > 0) near++
            if (comparisonHits > 0) compared++
            val evenDays = min(nearDays.size, comparisonDays.size)
            evenDaysLead += chanceOfSeeing(nearHits, nearDays.size, evenDays) -
                chanceOfSeeing(comparisonHits, comparisonDays.size, evenDays)
        }
        val clearlyMore = near - compared >= neededLead &&
            evenDaysLead >= neededLead - ClinicalConstants.SYMPTOM_PATTERN_EVEN_DAYS_SLACK
        return if (clearlyMore) SymptomPattern(option, timing, near, compared, frames.size) else null
    }

    /** The chance that [pick] days taken at random from [days] logged days include one of the [hits] days. */
    private fun chanceOfSeeing(hits: Int, days: Int, pick: Int): Double {
        var none = 1.0
        for (i in 0 until pick) none *= (days - hits - i).coerceAtLeast(0).toDouble() / (days - i)
        return 1.0 - none
    }

    /** Entries that show the user considered how they felt that day, good days included. */
    val CHECK_IN_CATEGORIES = setOf(TrackerCategory.MOOD, TrackerCategory.SYMPTOM, TrackerCategory.DIGESTION)

    /**
     * The symptom an entry counts towards, or null if it is not one. Bloating and nausea can each be logged
     * in two categories, so both map to one option and are never listed twice (TRACKER-INSIGHTS §5 rule 9).
     * Digestive "Cramping" is left out: it does not say whether the cramps were period cramps, and showing it
     * beside "Cramps" would blur the two. Pleasant moods count as logged days but are not patterns.
     */
    private fun conceptOf(option: TrackerOption): TrackerOption? = when (option) {
        TrackerOption.DIGESTION_BLOATED -> TrackerOption.SYMPTOM_BLOATING
        TrackerOption.DIGESTION_NAUSEOUS -> TrackerOption.SYMPTOM_NAUSEA
        else -> option.takeIf { it in CONCEPTS }
    }

    private val CONCEPTS: Set<TrackerOption> =
        TrackerOption.forCategory(TrackerCategory.SYMPTOM).toSet() +
            setOf(
                TrackerOption.MOOD_IRRITABLE,
                TrackerOption.MOOD_ANXIOUS,
                TrackerOption.MOOD_SAD,
                TrackerOption.MOOD_LOW,
                TrackerOption.MOOD_MOOD_SWINGS,
                TrackerOption.MOOD_SENSITIVE,
                TrackerOption.MOOD_ANGRY,
                TrackerOption.MOOD_STRESSED,
                TrackerOption.MOOD_APATHETIC,
                TrackerOption.DIGESTION_GASSY,
                TrackerOption.DIGESTION_CONSTIPATED,
                TrackerOption.DIGESTION_DIARRHEA,
                TrackerOption.DIGESTION_HEARTBURN,
            )
}
