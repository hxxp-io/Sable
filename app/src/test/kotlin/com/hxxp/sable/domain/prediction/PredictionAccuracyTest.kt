package com.hxxp.sable.domain.prediction

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Proves the estimates got better, on made-up people whose cycles behave like published ones: means around 29
 * days, most people varying by 1.5 to 3.5 days, long cycles commoner than short ones, and a few very long ones
 * (Bull 2019). Seeded, so a change that makes Sable worse fails here. It says nothing about any real user.
 */
class PredictionAccuracyTest {

    private val engine = PeriodPredictionEngineImpl()

    private class Person(private val r: Random, usualSpread: Double?) {
        private val follicular = 16.5 + 2.4 * r.nextGaussian()
        private val luteal = 12.5 + 1.4 * r.nextGaussian()
        private val sd = usualSpread ?: exp(Math.log(2.0) + 0.45 * r.nextGaussian())

        /** Cycle length, and the day of a positive test (now and then a false early one). */
        fun cycle(): Pair<Int, Int> {
            val x = r.nextGaussian()
            val before = follicular + x * sd * (if (x > 0) 1.18 else 0.9) + if (r.nextDouble() < 0.03) 8 + 22 * r.nextDouble() else 0.0
            val length = max(15.0, before + luteal + 1.4 * r.nextGaussian()).roundToInt()
            val early = if (r.nextDouble() < 0.08) 3 + 5 * r.nextDouble() else 0.0
            return length to (before - 1 - early + 0.6 * r.nextGaussian()).roundToInt()
        }
    }

    private class Score { var n = 0; var miss = 0.0; var inside = 0; var width = 0.0
        fun add(p: NextPeriodPrediction, actual: Long) {
            n++; miss += abs(actual - p.likelyStartEpochDay); width += p.latestStartEpochDay - p.earliestStartEpochDay + 1
            if (actual in p.earliestStartEpochDay..p.latestStartEpochDay) inside++
        }
        val meanMiss get() = miss / n
        val hitRate get() = inside.toDouble() / n
        override fun toString() = "%.2f days off, %.0f%% inside, %.1f days wide (%d)".format(meanMiss, 100 * hitRate, width / n, n)
    }

    private fun people(count: Int, spread: Double? = null, use: (starts: List<Long>, tests: Set<Long>, next: Long, nextTest: Long) -> Unit) {
        val r = Random(7)
        repeat(count) {
            val person = Person(r, spread)
            val cycles = List(listOf(2, 3, 4, 6, 9, 13)[r.nextInt(6)]) { person.cycle() }
            val starts = cycles.runningFold(20_000L) { day, (length, _) -> day + length }
            val tests = cycles.mapIndexed { i, (_, test) -> starts[i] + test }.toSet()
            val (length, test) = person.cycle()
            use(starts, tests, starts.last() + length, starts.last() + test)
        }
    }

    @Test
    fun onceDaysPassWithoutAPeriod_theUpdatedWindowBeatsTheFixedOne() {
        for (daysOver in listOf(0, 2, 4)) {
            val fixed = Score()
            val updated = Score()
            people(6_000) { starts, _, next, _ ->
                val first = engine.predictNextPeriod(starts, 30, starts.last())!!
                val today = first.likelyStartEpochDay + daysOver
                if (next >= today) {
                    fixed.add(first, next)
                    updated.add(engine.predictNextPeriod(starts, 30, today)!!, next)
                }
            }
            println("day +$daysOver: fixed $fixed | updated $updated")
            assertTrue("$daysOver: $fixed vs $updated", updated.meanMiss < fixed.meanMiss)
            assertTrue("$daysOver: $updated", updated.hitRate in 0.75..0.95)
            if (daysOver > 0) assertTrue("$daysOver: $fixed vs $updated", updated.hitRate > fixed.hitRate)
        }
    }

    @Test
    fun aPositiveTest_beatsTheCalendar_andTheWindowKeepsItsPromise() {
        val calendar = Score()
        val signs = Score()
        people(6_000) { starts, tests, next, nextTest ->
            val today = nextTest + 1
            if (nextTest - starts.last() >= 8 && next > today) {
                calendar.add(engine.predictNextPeriod(starts, 30, today)!!, next)
                signs.add(engine.predictNextPeriod(starts, 30, today, signs = CycleSigns(tests + nextTest))!!, next)
            }
        }
        println("after a test: calendar $calendar | with it $signs")
        assertTrue("$calendar vs $signs", signs.meanMiss < 0.9 * calendar.meanMiss)
        assertTrue("$signs", signs.hitRate in 0.75..0.95)
    }

    @Test
    fun aPositiveTest_helpsWhateverTheUsersSpread_andMostWhenOvulationIsLate() {
        for (spread in listOf(1.0, 2.0, 4.0, 6.0)) {
            val calendar = Score(); val signs = Score(); val lateCalendar = Score(); val late = Score()
            people(6_000, spread) { starts, tests, next, nextTest ->
                val today = nextTest + 1
                if (nextTest - starts.last() < 8 || next <= today) return@people
                val without = engine.predictNextPeriod(starts, 30, today)!!
                val with = engine.predictNextPeriod(starts, 30, today, signs = CycleSigns(tests + nextTest))!!
                calendar.add(without, next); signs.add(with, next)
                if (nextTest + 14 - without.expectedStartEpochDay >= 5) { lateCalendar.add(without, next); late.add(with, next) }
            }
            println("spread $spread: calendar $calendar | with a test $signs || ovulated late: $lateCalendar | $late")
            assertTrue("$spread: $calendar vs $signs", signs.meanMiss < calendar.meanMiss)
            assertTrue("$spread: $signs", signs.hitRate > 0.78)
            assertTrue("$spread: $lateCalendar vs $late", late.meanMiss < 0.6 * lateCalendar.meanMiss)
            assertTrue("$spread: $late", late.hitRate > 0.75)
        }
    }

    @Test
    fun onTheFirstDayOfACycle_aboutFourInFivePeriodsStartInsideTheWindow() {
        val score = Score()
        people(6_000) { starts, _, next, _ -> score.add(engine.predictNextPeriod(starts, 30, starts.last())!!, next) }
        println("first day: $score")
        assertTrue("$score", score.hitRate in 0.75..0.93)
    }
}
