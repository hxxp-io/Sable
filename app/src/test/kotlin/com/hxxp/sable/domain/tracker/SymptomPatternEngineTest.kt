package com.hxxp.sable.domain.tracker

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.db.entity.TrackerOption.DIGESTION_BLOATED
import com.hxxp.sable.data.db.entity.TrackerOption.DIGESTION_CRAMPING
import com.hxxp.sable.data.db.entity.TrackerOption.FLOW_COLOR_BROWN
import com.hxxp.sable.data.db.entity.TrackerOption.MOOD_CALM
import com.hxxp.sable.data.db.entity.TrackerOption.MOOD_IRRITABLE
import com.hxxp.sable.data.db.entity.TrackerOption.SYMPTOM_BLOATING
import com.hxxp.sable.data.db.entity.TrackerOption.SYMPTOM_CRAMPS
import com.hxxp.sable.data.db.entity.TrackerOption.SYMPTOM_HEADACHE
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Period starts are 28 days apart; "today" is well after the last comparison week unless a test says so. */
class SymptomPatternEngineTest {

    private fun starts(n: Int, gap: Long = 28L) = List(n) { 1_000L + it * gap }

    /** Every day from two weeks before the first period to two weeks after the last carries a calm mood. */
    private fun dailyLogs(starts: List<Long>): MutableMap<Long, MutableSet<TrackerOption>> =
        (starts.first() - 14..starts.last() + 14).associateWithTo(HashMap()) { mutableSetOf(MOOD_CALM) }

    private fun MutableMap<Long, MutableSet<TrackerOption>>.log(day: Long, option: TrackerOption) {
        getOrPut(day) { mutableSetOf() } += option
    }

    private fun evaluate(
        starts: List<Long>,
        logs: Map<Long, Set<TrackerOption>>,
        today: Long = starts.last() + 100,
    ) = SymptomPatternEngine.evaluate(starts, logs, today, emptySet())

    @Test
    fun loggedBeforeMostPeriods_andRarelyAfter_isReportedWithBothCounts() {
        val s = starts(6)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 2, SYMPTOM_HEADACHE) }
        logs.log(s[5] + 6, SYMPTOM_HEADACHE)
        assertEquals(
            listOf(SymptomPattern(SYMPTOM_HEADACHE, PatternTiming.BEFORE_PERIOD, 6, 1, 6)),
            evaluate(s, logs).patterns,
        )
    }

    @Test
    fun cyclesOnBirthControlOrWithAnEmergencyPill_areLeftOut() {
        val s = starts(6)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 2, SYMPTOM_HEADACHE) }
        val today = s.last() + 100
        fun cycles(vararg uses: ContraceptionUse, pills: Set<Long> = emptySet()) =
            SymptomPatternEngine.evaluate(s, logs, today, emptySet(), ContraceptionTimeline(uses.toList(), pills, today)).cyclesCompared
        assertEquals(6, cycles())
        assertEquals("the period that follows the pill", 5, cycles(pills = setOf(s[3] - 14)))
        assertEquals(3, cycles(ContraceptionUse(1, ContraceptionType.IMPLANT, null, s[0] - 400, s[2] + 10)))
    }

    @Test
    fun loggedInTheFirstDaysOfThePeriod_isReportedAsDuring() {
        val s = starts(4)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it + 1, SYMPTOM_CRAMPS) }
        assertEquals(
            listOf(SymptomPattern(SYMPTOM_CRAMPS, PatternTiming.DURING_PERIOD, 4, 0, 4)),
            evaluate(s, logs).patterns,
        )
    }

    @Test
    fun loggedAllCycleLong_isNotAPattern_evenThoughItPrecedesEveryPeriod() {
        val s = starts(6)
        val logs = dailyLogs(s)
        logs.keys.toList().forEach { logs.log(it, SYMPTOM_HEADACHE) }
        val report = evaluate(s, logs)
        assertTrue(report.isReady)
        assertTrue(report.patterns.isEmpty())
    }

    @Test
    fun oneCycleShortOfClearlyMore_isNotAPattern() {
        val s = starts(6)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 2, SYMPTOM_HEADACHE) }
        s.take(2).forEach { logs.log(it + 6, SYMPTOM_HEADACHE) } // leads by 4; 6 cycles need 5
        assertTrue(evaluate(s, logs).patterns.isEmpty())
    }

    @Test
    fun beforeHalfThePeriods_isNotOftenEnough() {
        val s = starts(6)
        val logs = dailyLogs(s)
        s.take(3).forEach { logs.log(it - 1, SYMPTOM_HEADACHE) }
        assertTrue(evaluate(s, logs).patterns.isEmpty())
    }

    @Test
    fun windowEdges_dayMinus7AndDay10Count_dayMinus8AndDay11DoNot() {
        val s = starts(4)
        val inside = dailyLogs(s).also { l -> s.forEach { l.log(it - 7, SYMPTOM_HEADACHE) } }
        assertEquals(4, evaluate(s, inside).patterns.single().cyclesNearPeriod)
        val outside = dailyLogs(s).also { l -> s.forEach { l.log(it - 8, SYMPTOM_HEADACHE) } }
        assertTrue(evaluate(s, outside).patterns.isEmpty())

        val comparisonHit = dailyLogs(s).also { l ->
            s.forEach { l.log(it - 1, SYMPTOM_HEADACHE) }; l.log(s[0] + 10, SYMPTOM_HEADACHE)
        }
        assertTrue(evaluate(s, comparisonHit).patterns.isEmpty())
        val justAfterComparison = dailyLogs(s).also { l ->
            s.forEach { l.log(it - 1, SYMPTOM_HEADACHE) }; l.log(s[0] + 11, SYMPTOM_HEADACHE)
        }
        assertEquals(1, evaluate(s, justAfterComparison).patterns.size)
    }

    @Test
    fun aWeekWithoutEntriesIsUnknown_notSymptomFree() {
        val s = starts(5)
        val logs = HashMap<Long, MutableSet<TrackerOption>>()
        // Logs only on bad days: three before each period, nothing at all afterwards.
        s.forEach { start -> (1L..3L).forEach { logs.log(start - it, SYMPTOM_HEADACHE) } }
        val report = evaluate(s, logs)
        assertTrue(report.hasSymptomLogs)
        assertEquals(0, report.cyclesCompared)
        assertFalse(report.isReady)
        assertTrue(report.patterns.isEmpty())
    }

    @Test
    fun threeLoggedDaysInEachWindowIsEnough_twoIsNot() {
        fun logs(days: Int) = HashMap<Long, MutableSet<TrackerOption>>().also { l ->
            starts(4).forEach { s ->
                repeat(days) { l.log(s - 1 - it, SYMPTOM_HEADACHE); l.log(s + 4 + it, MOOD_CALM) }
            }
        }
        assertEquals(4, evaluate(starts(4), logs(3)).cyclesCompared)
        assertEquals(0, evaluate(starts(4), logs(2)).cyclesCompared)
    }

    @Test
    fun entriesThatSayNothingAboutSymptoms_doNotCountAsLoggedDays() {
        val s = starts(4)
        val logs = HashMap<Long, MutableSet<TrackerOption>>()
        s.forEach { start ->
            (-7L..10L).forEach { logs.log(start + it, FLOW_COLOR_BROWN); logs.log(start + it, TrackerOption.FITNESS_GYM) }
        }
        val report = evaluate(s, logs)
        assertEquals(0, report.cyclesCompared)
        assertFalse(report.hasSymptomLogs)
    }

    @Test
    fun theCurrentCycleWaitsUntilItsComparisonWeekIsOver() {
        val s = starts(4)
        val logs = dailyLogs(s)
        assertEquals(3, evaluate(s, logs, today = s.last() + 10).cyclesCompared)
        assertEquals(4, evaluate(s, logs, today = s.last() + 11).cyclesCompared)
    }

    @Test
    fun onlyTheLatestEightCyclesCount_soAnOldPatternFades() {
        val s = starts(12)
        val logs = dailyLogs(s)
        s.take(8).forEach { logs.log(it - 1, SYMPTOM_HEADACHE) } // 4 of the latest 8
        val report = evaluate(s, logs, today = s.last() + 11)
        assertEquals(8, report.cyclesCompared)
        assertTrue(report.patterns.isEmpty())
    }

    @Test
    fun cyclesOlderThanAYear_areNoLongerDescribed() {
        val s = starts(5)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 1, SYMPTOM_HEADACHE) }
        assertEquals(5, evaluate(s, logs, today = s.first() + 364).cyclesCompared)
        assertEquals(4, evaluate(s, logs, today = s.first() + 365).cyclesCompared)
        assertFalse(evaluate(s, logs, today = s.last() + 365).isReady)
    }

    @Test
    fun daysFilledInFromMemory_areUnknown_whateverTheySay() {
        val s = starts(5)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 2, SYMPTOM_HEADACHE) }
        fun with(later: Set<Long>) = SymptomPatternEngine.evaluate(s, logs, s.last() + 100, later)
        assertEquals(1, with(emptySet()).patterns.size)
        assertTrue("the only headache entries came from memory", with(s.map { it - 2 }.toSet()).patterns.isEmpty())
        val allLater = with(logs.keys)
        assertEquals(0, allLater.cyclesCompared)
        assertTrue("the card still shows, to say what is needed", allLater.hasSymptomLogs)
    }

    @Test
    fun aSymptomOnTheOnlyLoggedPeriodDay_stillCounts() {
        val s = starts(6)
        val logs = HashMap<Long, MutableSet<TrackerOption>>()
        s.forEach { start ->
            logs.log(start, SYMPTOM_CRAMPS)
            listOf(-5L, -4L, -3L, 5L, 7L, 9L).forEach { logs.log(start + it, MOOD_CALM) }
        }
        assertEquals(
            listOf(SymptomPattern(SYMPTOM_CRAMPS, PatternTiming.DURING_PERIOD, 6, 0, 6)),
            evaluate(s, logs).patterns,
        )
    }

    /** Six cycles, headache on 1 of 7 days before; only 3 days logged afterwards, so it is easily missed. */
    @Test
    fun aLeadThatComesOnlyFromLoggingMoreDays_isNotAPattern() {
        val s = starts(6)
        val logs = HashMap<Long, MutableSet<TrackerOption>>()
        s.forEach { start ->
            (1L..7L).forEach { logs.log(start - it, MOOD_CALM) }
            (5L..7L).forEach { logs.log(start + it, MOOD_CALM) }
            logs.log(start - 4, SYMPTOM_HEADACHE)
        }
        assertTrue(evaluate(s, logs).patterns.isEmpty())
        s.forEach { start -> (1L..5L).forEach { logs.log(start - it, SYMPTOM_HEADACHE) } }
        assertEquals("on most days before, it holds up", 1, evaluate(s, logs).patterns.size)
    }

    @Test
    fun beforeAndDuring_showsTheStronger_andATieGoesToBefore() {
        val s = starts(5)
        val logs = dailyLogs(s)
        s.take(4).forEach { logs.log(it - 1, SYMPTOM_CRAMPS) }
        s.forEach { logs.log(it, SYMPTOM_CRAMPS) }
        assertEquals(PatternTiming.DURING_PERIOD, evaluate(s, logs).patterns.single().timing)
        logs.log(s.last() - 1, SYMPTOM_CRAMPS)
        assertEquals(PatternTiming.BEFORE_PERIOD, evaluate(s, logs).patterns.single().timing)
    }

    @Test
    fun neededLead_isTheSmallestThatLuckRarelyReaches() {
        assertEquals(
            listOf(null, null, null, null, 4, 4, 5, 5, 5),
            (0..8).map { SymptomPatternEngine.neededLead(it) },
        )
    }

    @Test
    fun veryShortCycles_whereWindowsWouldOverlap_areSkipped() {
        // 18 days apart: day +10 and day -7 of the next period are neighbours. 17: they are the same day.
        assertEquals(4, evaluate(starts(4, gap = 18), dailyLogs(starts(4, gap = 18))).cyclesCompared)
        assertEquals(0, evaluate(starts(4, gap = 17), dailyLogs(starts(4, gap = 17))).cyclesCompared)
    }

    @Test
    fun bloatingFromEitherCategory_isOneSymptom() {
        val s = starts(4)
        val logs = dailyLogs(s)
        s.forEachIndexed { i, start -> logs.log(start - 2, if (i % 2 == 0) SYMPTOM_BLOATING else DIGESTION_BLOATED) }
        assertEquals(listOf(SYMPTOM_BLOATING), evaluate(s, logs).patterns.map { it.option })
        assertEquals(4, evaluate(s, logs).patterns.single().cyclesNearPeriod)
    }

    @Test
    fun pleasantMoodsAndDigestiveCramping_areNeverPatterns() {
        val s = starts(4)
        val logs = dailyLogs(s)
        s.forEach { logs.log(it - 2, TrackerOption.MOOD_HAPPY); logs.log(it - 2, DIGESTION_CRAMPING) }
        assertTrue(evaluate(s, logs).patterns.isEmpty())
    }

    @Test
    fun strongestPatternComesFirst_andUnorderedStartsGiveTheSameAnswer() {
        val s = starts(5)
        val logs = dailyLogs(s)
        s.take(4).forEach { logs.log(it - 1, SYMPTOM_HEADACHE) }
        s.forEach { logs.log(it - 1, MOOD_IRRITABLE) }
        assertEquals(listOf(MOOD_IRRITABLE, SYMPTOM_HEADACHE), evaluate(s, logs).patterns.map { it.option })
        assertEquals(evaluate(s, logs), SymptomPatternEngine.evaluate(s.reversed(), logs, s.last() + 100, emptySet()))
    }

    @Test
    fun noPeriodsOrNoLogs_isEmptyAndNotReady() {
        assertEquals(SymptomPatternReport.EMPTY, SymptomPatternEngine.evaluate(emptyList(), emptyMap(), 0L, emptySet()))
        assertFalse(evaluate(starts(6), emptyMap()).isReady)
    }

    /**
     * How often would pure chance be called a pattern? Symptoms land on random days with no link to the
     * period, for rare to frequent symptoms, 4 to 8 cycles, and three ways of logging: every day, most days,
     * and the realistic uneven one (every day around the period, only 3 days of the comparison week).
     * Both stretches are tested per symptom, so the bound is twice the engine's per-stretch limit.
     */
    @Test
    fun randomLogging_isRarelyCalledAPattern() {
        val random = Random(20261223)
        val symptoms = TrackerOption.forCategory(TrackerCategory.SYMPTOM)
        val uneven = (-7L..3L).toList()
        val waysOfLogging = mapOf(
            "daily" to { (-7L..10L).toList() },
            "most days" to { (-7L..10L).shuffled(random).take(13) },
            "uneven" to { uneven + (4L..10L).shuffled(random).take(3) },
        )
        var worst = 0.0
        for ((_, daysLogged) in waysOfLogging) for (cycles in listOf(4, 5, 6, 8)) {
            for (dailyChance in listOf(0.03, 0.08, 0.15, 0.3)) {
                var found = 0
                val runs = 300
                repeat(runs) {
                    val s = starts(cycles)
                    val logs = HashMap<Long, MutableSet<TrackerOption>>()
                    s.forEach { start -> daysLogged().forEach { logs.log(start + it, MOOD_CALM) } }
                    logs.keys.toList().forEach { day ->
                        symptoms.forEach { if (random.nextDouble() < dailyChance) logs.log(day, it) }
                    }
                    found += evaluate(s, logs).patterns.size
                }
                worst = maxOf(worst, found.toDouble() / (runs * symptoms.size))
            }
        }
        println("Symptom pattern false-positive rate, worst case per symptom: $worst")
        assertTrue("worst-case false-positive rate was $worst", worst < 2 * ClinicalConstants.SYMPTOM_PATTERN_MAX_CHANCE)
    }
}
