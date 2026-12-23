package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.ContraceptionType.COMBINED_PILL
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which way of forecasting applies, and what a pack schedule predicts. The cycle maths has its own test. */
class CycleForecasterTest {

    private val day0 = 20_000L

    private fun forecast(
        starts: List<Long>,
        today: Long,
        vararg uses: ContraceptionUse,
        pills: Set<Long> = emptySet(),
    ) = CycleForecaster.forecast(starts, ContraceptionTimeline(uses.toList(), pills, today), 30, today, PeriodPredictionEngineImpl())

    private fun use(
        start: Long?,
        end: Long? = null,
        schedule: PackSchedule? = null,
        method: ContraceptionType = COMBINED_PILL,
        id: Long = 1,
    ) = ContraceptionUse(id, method, schedule, start, end)

    /** [count] starts, [gap] days apart, the first on [first]. */
    private fun every(gap: Int, count: Int, first: Long = day0) = List(count) { first + it * gap }

    // ── No birth control: exactly the engine ─────────────────────────────────

    @Test
    fun withoutBirthControl_itIsTheEngineUnchanged() {
        val starts = listOf(0L, 28, 57, 84, 113).map { day0 + it }
        val today = day0 + 120
        val f = forecast(starts, today)
        assertEquals(PeriodPredictionEngineImpl().predictNextPeriod(starts, 30, today), f.prediction)
        assertNull(f.noForecast)
        val copper = forecast(starts, today, use(day0 + 50, method = ContraceptionType.COPPER_IUD))
        assertEquals("a copper IUD leaves the natural cycle alone", f.prediction, copper.prediction)
    }

    @Test
    fun tooLittleLogged_isStillLearning() {
        assertEquals(NoForecast.STILL_LEARNING, forecast(emptyList(), day0).noForecast)
        assertEquals(NoForecast.STILL_LEARNING, forecast(listOf(day0), day0 + 3).noForecast)
    }

    // ── Methods with nothing to forecast ─────────────────────────────────────

    @Test
    fun progestinOnlyMethods_giveNoDate_howeverRegularTheLogs() {
        for (m in listOf(
            ContraceptionType.PROGESTIN_ONLY_PILL, ContraceptionType.HORMONAL_IUD,
            ContraceptionType.IMPLANT, ContraceptionType.INJECTION,
        )) {
            val f = forecast(every(28, 8), day0 + 200, use(day0, method = m))
            assertNull(m.name, f.prediction)
            assertEquals(m.name, NoForecast.METHOD_HAS_NO_RHYTHM, f.noForecast)
        }
    }

    @Test
    fun takenWithoutBreaks_noBleedIsPlanned() {
        val f = forecast(every(28, 8), day0 + 200, use(day0, schedule = PackSchedule.CONTINUOUS))
        assertNull(f.prediction)
        assertEquals(NoForecast.NO_PLANNED_BREAK, f.noForecast)
    }

    // ── Pack schedule ────────────────────────────────────────────────────────

    @Test
    fun aNewPack_isPredictedFromItsFirstDay_beforeAnyBleedIsLogged() {
        // First pill on day0: 21 active days, then the third day off is day0 + 23.
        val f = forecast(listOf(day0), day0 + 5, use(day0, schedule = PackSchedule.DAYS_21_7))
        with(f.prediction!!) {
            assertEquals(day0 + 23, likelyStartEpochDay)
            assertEquals(day0 + 20, earliestStartEpochDay)
            assertEquals(day0 + 26, latestStartEpochDay)
            assertEquals(PredictionConfidence.LOW, confidence)
            assertEquals(PredictionReason.PACK_SCHEDULE, reason)
        }
        assertEquals(day0 + 26, forecast(emptyList(), day0 + 5, use(day0, schedule = PackSchedule.DAYS_24_4)).prediction!!.likelyStartEpochDay)
        val long = forecast(emptyList(), day0 + 5, use(day0, schedule = PackSchedule.EXTENDED_84_7)).prediction!!
        assertEquals(day0 + 86, long.likelyStartEpochDay)
        assertEquals(91, long.expectedCycleLengthDays)
    }

    @Test
    fun theOldNaturalCycle_neverLeaksIntoAPackForecast() {
        val natural = every(38, 8, first = day0 - 304)
        val f = forecast(natural + day0, day0 + 5, use(day0, schedule = PackSchedule.DAYS_21_7))
        assertEquals(day0 + 23, f.prediction!!.likelyStartEpochDay)
    }

    @Test
    fun loggedPackBleeds_moveTheEstimate_andNarrowIt() {
        // This user bleeds on the 4th day off (day0 + 24), not the 3rd.
        val bleeds = every(28, 4, first = day0 + 24)
        val f = forecast(bleeds, bleeds.last() + 10, use(day0, schedule = PackSchedule.DAYS_21_7)).prediction!!
        assertEquals(bleeds.last() + 28, f.likelyStartEpochDay)
        assertEquals(2, f.latestStartEpochDay - f.likelyStartEpochDay)
        assertEquals(PredictionConfidence.MODERATE, f.confidence)
    }

    @Test
    fun unscheduledSpotting_doesNotShiftThePlannedBleed() {
        val planned = every(28, 4, first = day0 + 23)
        val spotting = planned.last() + 12
        val f = forecast(planned + spotting, spotting + 1, use(day0, schedule = PackSchedule.DAYS_21_7)).prediction!!
        assertEquals(planned.last() + 28, f.likelyStartEpochDay)
    }

    @Test
    fun aSkippedBleed_rollsForwardAPack_afterAWeek() {
        val bleeds = every(28, 4, first = day0 + 23)
        val expected = bleeds.last() + 28
        val pack = use(day0, schedule = PackSchedule.DAYS_21_7)
        assertEquals("still shown as passed", expected, forecast(bleeds, expected + 9, pack).prediction!!.likelyStartEpochDay)
        val rolled = forecast(bleeds, expected + 10, pack)
        assertEquals(expected + 28, rolled.prediction!!.likelyStartEpochDay)
        assertEquals(1, rolled.unloggedPlannedBleeds)
    }

    @Test
    fun severalUnloggedBleeds_stopTheGuessing() {
        val bleeds = every(28, 4, first = day0 + 23)
        val f = forecast(bleeds, bleeds.last() + 28 * 4, use(day0, schedule = PackSchedule.DAYS_21_7))
        assertNull(f.prediction)
        assertEquals(NoForecast.NOTHING_LOGGED_LATELY, f.noForecast)
    }

    @Test
    fun aSkippedBreak_stillCountsAsOnThePack() {
        // Bleeds one, then two packs apart.
        val bleeds = listOf(23L, 51, 107, 135).map { day0 + it }
        val f = forecast(bleeds, day0 + 140, use(day0, schedule = PackSchedule.DAYS_21_7)).prediction!!
        assertEquals(day0 + 163, f.likelyStartEpochDay)
        assertEquals(PredictionReason.PACK_SCHEDULE, f.reason)
    }

    /** Bleeds as days after the first pill. */
    private fun onPack(schedule: PackSchedule, today: Long, vararg bleeds: Long, dated: Boolean = true) =
        forecast(bleeds.map { day0 + it }, day0 + today, use(day0.takeIf { dated }, schedule = schedule))

    @Test
    fun aPackStartedLate_movesEveryLaterBleed_andNothingIsCalledMissed() {
        val f = onPack(PackSchedule.DAYS_21_7, 148, 23, 51, 79, 107, 142)
        assertEquals(day0 + 170, f.prediction!!.likelyStartEpochDay)
        assertEquals(0, f.unloggedPlannedBleeds)
    }

    @Test
    fun aPackStoppedEarly_isFollowed_onceItsOwnBleedDidntCome() {
        val f = onPack(PackSchedule.DAYS_21_7, 139, 23, 51, 79, 107, 129)
        assertEquals(day0 + 157, f.prediction!!.likelyStartEpochDay)
        assertEquals("the planned one still never came", 1, f.unloggedPlannedBleeds)
        assertTrue(f.missedBleedAdvice != null)
        val next = onPack(PackSchedule.DAYS_21_7, 160, 23, 51, 79, 107, 129, 157)
        assertEquals(0, next.unloggedPlannedBleeds)
    }

    @Test
    fun spottingBeforeAPlannedBleedThatNeverComes_doesntHideThatItIsMissing() {
        for (spotting in 93L..102L) for (today in 110L..160L) {
            val f = onPack(PackSchedule.DAYS_21_7, today, 23, 51, 79, spotting)
            assertTrue("spotting $spotting, day $today", f.missedBleedAdvice != null)
        }
    }

    @Test
    fun aMissingBleed_staysMissing_untilOneIsLogged() {
        for (today in 110L..400L) assertTrue("$today", onPack(PackSchedule.DAYS_21_7, today, 23, 51, 79).missedBleedAdvice != null)
        assertEquals(false, onPack(PackSchedule.DAYS_21_7, 109, 23, 51, 79).missedBleedAdvice != null)
        assertEquals(false, onPack(PackSchedule.DAYS_21_7, 114, 23, 51, 114).missedBleedAdvice != null)
    }

    @Test
    fun spottingAfterAMissedBleed_doesntHideIt() {
        // At every position from two weeks after the missed bleed until the next one is due.
        for (spotting in 122L..130L) for (today in 110L..160L) {
            val bleeds = listOf(23L, 51, 79, spotting).filter { it <= today }.toLongArray()
            assertTrue("spotting $spotting, day $today", onPack(PackSchedule.DAYS_21_7, today, *bleeds).missedBleedAdvice != null)
        }
        for (today in 180L..193L) assertTrue("$today", onPack(PackSchedule.DAYS_21_7, today, 23, 51, 79, 180).unloggedPlannedBleeds > 0)
        for (today in 400L..453L) assertTrue("$today", onPack(PackSchedule.EXTENDED_84_7, today, 86, 177, 400).missedBleedAdvice != null)
    }

    @Test
    fun spottingAsTheVeryFirstBleedOnAPack_doesntHideThatNoneCame() {
        for (today in 40L..100L) assertTrue("$today", onPack(PackSchedule.DAYS_21_7, today, 40).missedBleedAdvice != null)
        for (today in 165L..300L) assertTrue("$today", onPack(PackSchedule.EXTENDED_84_7, today, 165).missedBleedAdvice != null)
    }

    @Test
    fun oneLongGapEarlyOnAPack_keepsThePackSchedule() {
        // One planned bleed, any long gap, and nothing since.
        for ((schedule, length, first) in listOf(Triple(PackSchedule.DAYS_21_7, 28L, 23L), Triple(PackSchedule.EXTENDED_84_7, 91L, 86L))) {
            for (dated in listOf(true, false)) for (gap in length * 2..length * 6) {
                val last = first + gap
                val now = onPack(schedule, last, first, last, dated = dated)
                assertEquals("$schedule $gap", PredictionReason.PACK_SCHEDULE, now.prediction?.reason)
                assertTrue("$schedule $gap", now.prediction!!.likelyStartEpochDay <= day0 + last + length + 14)
                val later = onPack(schedule, last + length + 20, first, last, dated = dated)
                assertTrue("$schedule $gap", later.missedBleedAdvice != null)
            }
        }
    }

    @Test
    fun aShiftedPackWithSpotting_isStillFollowed() {
        val f = onPack(PackSchedule.DAYS_21_7, 205, 23, 88, 104, 116, 144, 163, 172, 200)
        assertEquals(PredictionReason.PACK_SCHEDULE, f.prediction!!.reason)
        assertEquals(day0 + 228, f.prediction!!.likelyStartEpochDay)
    }

    @Test
    fun testAdvice_fitsTheMethod_andTheMoment() {
        fun advice(today: Long, vararg uses: ContraceptionUse) = forecast(every(28, 4), day0 + today, *uses).missedBleedAdvice
        assertEquals("no birth control entered", MissedBleedAdvice.GENERAL, advice(150))
        assertNull(advice(100, use(day0 - 50, method = ContraceptionType.COPPER_IUD)))
        assertEquals(MissedBleedAdvice.COPPER_IUD, advice(150, use(day0 - 50, method = ContraceptionType.COPPER_IUD)))
        assertEquals(
            "from pill to IUD",
            MissedBleedAdvice.COPPER_IUD,
            advice(88, use(day0 - 50, day0 + 85, schedule = PackSchedule.DAYS_21_7), use(day0 + 85, method = ContraceptionType.COPPER_IUD)),
        )
        assertEquals(MissedBleedAdvice.GENERAL, advice(150, use(day0 - 50, method = ContraceptionType.OTHER)))
        assertNull("no bleed is expected", advice(150, use(day0 - 50, method = ContraceptionType.IMPLANT)))
        assertNull(advice(150, use(day0 - 50, schedule = PackSchedule.CONTINUOUS)))
        assertEquals(MissedBleedAdvice.EXTENDED_PACK, advice(300, use(day0 - 2, schedule = PackSchedule.EXTENDED_84_7)))
        for (sinceStopping in listOf(1L, 20L, 90L)) {
            assertEquals(MissedBleedAdvice.GENERAL, advice(90 + sinceStopping, use(day0 - 50, day0 + 90, schedule = PackSchedule.DAYS_21_7)))
        }
        val unknown = forecast(emptyList(), day0 + 60, use(day0))
        assertEquals(NoForecast.STILL_LEARNING, unknown.noForecast)
        assertEquals(MissedBleedAdvice.MONTHLY_PACK, unknown.missedBleedAdvice)
    }

    /** The window on screen moves on each day, or when a test is logged. The advice must not move with it. */
    @Test
    fun testAdvice_startsTheDayAfterTheFirstWindow_andStays() {
        val iud = use(day0 - 400, method = ContraceptionType.COPPER_IUD)
        val stoppedPill = use(day0 - 400, day0 - 10, schedule = PackSchedule.DAYS_21_7)
        for (history in listOf(every(28, 7), listOf(24, 33, 27, 36, 25, 31).runningFold(day0) { d, l -> d + l }, listOf(day0, day0 + 30))) {
            for (uses in listOf(emptyList(), listOf(iud), listOf(stoppedPill), listOf(stoppedPill, use(day0 - 10, method = ContraceptionType.COPPER_IUD)))) {
                val end = forecast(history, history.last(), *uses.toTypedArray()).prediction!!.latestStartEpochDay
                for (testDay in listOf(null, 17L, 24L, 33L, 38L)) for (today in history.last()..history.last() + 70) {
                    val signs = CycleSigns(positiveTestDays = setOfNotNull(testDay?.plus(history.last())))
                    val f = CycleForecaster.forecast(
                        history, ContraceptionTimeline(uses, emptySet(), today), 30, today, PeriodPredictionEngineImpl(), signs,
                    )
                    if (today > end) assertTrue("$uses test $testDay day ${today - history.last()}", f.missedBleedAdvice != null)
                    if (testDay == null && today <= end) assertNull("$uses day ${today - history.last()}", f.missedBleedAdvice)
                }
            }
        }
    }

    @Test
    fun afterStopping_aLongCycleOrATestStillExplainsItself() {
        val stopped = use(day0 - 400, day0 - 10, schedule = PackSchedule.DAYS_21_7)
        fun on(day: Long, vararg tests: Long) = CycleForecaster.forecast(
            listOf(day0, day0 + 30), ContraceptionTimeline(listOf(stopped), emptySet(), day0 + 30 + day), 30, day0 + 30 + day,
            PeriodPredictionEngineImpl(), CycleSigns(positiveTestDays = tests.map { day0 + 30 + it }.toSet()),
        )
        assertEquals(PredictionReason.AFTER_STOPPING, on(5).prediction!!.reason)
        assertEquals(PredictionReason.OVULATION_SIGN, on(16, 15).prediction!!.reason)
        assertEquals(PredictionReason.RUNNING_LONG, on(42).prediction!!.reason)
        for (f in listOf(on(5), on(16, 15), on(42))) {
            assertEquals(PredictionConfidence.LOW, f.prediction!!.confidence)
            assertEquals(false, f.fertileDaysKnown)
        }
    }

    @Test
    fun aPassedWindow_isLowConfidence_onAPackToo() {
        val starts = every(28, 7)
        for (schedule in listOf(PackSchedule.DAYS_21_7, null)) {
            val pack = use(day0 - 400, schedule = schedule)
            for (day in 0..36L) {
                val p = forecast(starts, starts.last() + day, pack).prediction ?: continue
                if (p.latestStartEpochDay < starts.last() + day) assertEquals("$schedule day $day", PredictionConfidence.LOW, p.confidence)
            }
            assertTrue(forecast(starts, starts.last() + 5, pack).prediction!!.confidence != PredictionConfidence.LOW)
        }
    }

    /** Whatever happened once, regular bleeds since then set the date again. */
    @Test
    fun afterAnyOneOddGap_theDateIsRightAgain_withinThreeBleeds() {
        for ((schedule, pack) in listOf(PackSchedule.DAYS_21_7 to 28L, PackSchedule.EXTENDED_84_7 to 91L)) {
            for (dated in listOf(true, false)) for (gap in 5L..250L) for (since in 2..6) {
                val before = List(3) { pack - 5 + it * pack }
                val after = List(since + 1) { before.last() + gap + it * pack }
                val f = onPack(schedule, after.last() + 5, *(before + after).toLongArray(), dated = dated)
                val miss = f.prediction!!.likelyStartEpochDay - day0 - (after.last() + pack)
                assertTrue("$schedule gap $gap, $since bleeds later: $miss days off", miss in -2..2)
                assertEquals(false, f.missedBleedAdvice != null)
            }
        }
    }

    @Test
    fun naturalCyclesFromBeforeAnUndatedPack_dontHoldTheDateBack() {
        val r = java.util.Random(3)
        repeat(3_000) {
            var day = 0L
            val bleeds = mutableListOf(0L)
            repeat(3 + r.nextInt(8)) { day += 26 + r.nextInt(12); bleeds += day }
            day += 10 + r.nextInt(30)
            repeat(5) { bleeds += day; day += 28 }
            val f = onPack(PackSchedule.DAYS_21_7, bleeds.last() + 5, *bleeds.toLongArray(), dated = false)
            assertEquals("$bleeds", day0 + day, f.prediction!!.likelyStartEpochDay)
        }
    }

    @Test
    fun earlySpottingThenALatePlannedBleed_followsThePlannedOne() {
        val f = onPack(PackSchedule.DAYS_21_7, 60, 23, 37, 56)
        assertEquals(day0 + 84, f.prediction!!.likelyStartEpochDay)
    }

    @Test
    fun spottingBeforeOrBetweenPlannedBleeds_isNeverTheAnchor() {
        assertEquals(day0 + 140, onPack(PackSchedule.DAYS_21_7, 118, 0, 28, 56, 84, 96, 112, dated = false).prediction!!.likelyStartEpochDay)
        assertEquals(day0 + 107, onPack(PackSchedule.DAYS_21_7, 85, 23, 35, 51, 63, 79).prediction!!.likelyStartEpochDay)
        assertEquals(day0 + 86, onPack(PackSchedule.EXTENDED_84_7, 75, 0, 20, 45, 70).prediction!!.likelyStartEpochDay)
    }

    @Test
    fun oneRecentBleedAfterALongTimeOnThePack_isEnoughToGoOn() {
        val f = onPack(PackSchedule.DAYS_21_7, 400, 395)
        assertEquals(day0 + 423, f.prediction!!.likelyStartEpochDay)
        assertEquals(PredictionConfidence.LOW, f.prediction!!.confidence)
    }

    @Test
    fun bleedsThatClearlyDontFollowTheNamedPack_winOverIt() {
        val bleeds = every(40, 6)
        val f = forecast(bleeds, bleeds.last() + 5, use(null, schedule = PackSchedule.DAYS_21_7)).prediction!!
        assertTrue(f.reason != PredictionReason.PACK_SCHEDULE)
        assertTrue("near the user's own 40 days", f.likelyStartEpochDay - bleeds.last() in 37..41)
        assertTrue(f.confidence != PredictionConfidence.HIGH)
    }

    @Test
    fun unknownSchedule_usesOwnBleedsOnTheMethodOnly_neverHighConfidence() {
        val natural = every(38, 8, first = day0 - 304)
        val onPill = every(28, 8, first = day0)
        val f = forecast(natural + onPill, onPill.last() + 5, use(day0)).prediction!!
        assertEquals("the period the pill was started on is a natural one", 6, f.basedOnCycleCount)
        assertEquals(28, f.expectedCycleLengthDays)
        assertEquals(PredictionConfidence.MODERATE, f.confidence)
    }

    // ── After stopping ───────────────────────────────────────────────────────

    @Test
    fun afterStopping_nothingIsGuessedUntilAFullCycleHasPassed() {
        val onPill = every(28, 8)
        val stop = onPill.last() + 20
        val f = forecast(onPill + (stop + 4), stop + 10, use(day0, stop))
        assertNull(f.prediction)
        assertEquals(NoForecast.AFTER_STOPPING, f.noForecast)
    }

    @Test
    fun rightAfterStoppingAPack_noDateIsGivenForItsLastBleed() {
        val onPill = every(28, 8, first = day0 + 23)
        val stop = onPill.last() + 24
        val f = forecast(onPill, stop + 2, use(day0, stop, schedule = PackSchedule.DAYS_21_7))
        assertEquals(NoForecast.AFTER_STOPPING, f.noForecast)
    }

    @Test
    fun anInjectionWearingOff_hidesTheDate_evenWithACopperIudInstead() {
        val f = forecast(
            every(28, 6), day0 + 150,
            use(day0 - 200, day0 + 100, method = ContraceptionType.INJECTION),
            use(day0 + 110, method = ContraceptionType.COPPER_IUD, id = 2),
        )
        assertEquals(NoForecast.METHOD_HAS_NO_RHYTHM, f.noForecast)
    }

    @Test
    fun theFirstCyclesAfterStopping_standAlone() {
        val natural = every(28, 6, first = day0 - 168)
        val stop = day0 + 100
        // The bleed 4 days after the last pill is the pack's, not a natural period.
        val after = listOf(stop + 4, stop + 34, stop + 74)
        val f = forecast(natural + every(28, 4) + after, stop + 80, use(day0, stop)).prediction!!
        assertEquals(1, f.basedOnCycleCount)
        assertEquals(PredictionReason.AFTER_STOPPING, f.reason)
        assertEquals(PredictionConfidence.LOW, f.confidence)
    }

    @Test
    fun onceThreeCyclesHavePassed_recentCyclesFromBeforeTheMethodJoinIn_butOldOnesDont() {
        val stop = day0 + 100
        val after = every(30, 5, first = stop + 4)
        val today = after.last() + 5
        val recent = every(30, 4, first = day0 - 90) // the last one is also the first pill day
        val old = every(30, 4, first = today - 1200)
        val f = forecast(old + recent + every(28, 3, first = day0 + 28) + after, today, use(day0, stop)).prediction!!
        assertEquals(3 + 3, f.basedOnCycleCount)
        assertTrue(f.reason != PredictionReason.AFTER_STOPPING)
        assertTrue("cycles can stay longer for months", f.confidence != PredictionConfidence.HIGH)
    }

    // ── Emergency pill ───────────────────────────────────────────────────────

    @Test
    fun anEmergencyPillThisCycle_widensTheWindowToAWeekEachWay() {
        val starts = every(28, 8)
        val today = starts.last() + 12
        val normal = forecast(starts, today).prediction!!
        val f = forecast(starts, today, pills = setOf(today - 1))
        assertTrue(f.emergencyPill)
        with(f.prediction!!) {
            assertEquals("the average shift is small, so the middle stays", normal.likelyStartEpochDay, likelyStartEpochDay)
            assertTrue(likelyStartEpochDay - earliestStartEpochDay >= 7)
            assertTrue(latestStartEpochDay - likelyStartEpochDay >= 7)
            assertEquals(PredictionConfidence.LOW, confidence)
        }
    }

    @Test
    fun bleedingSoonAfterAnEmergencyPill_doesntEndTheCaution() {
        val starts = every(28, 8)
        val pill = starts.last() + 12
        val f = forecast(starts + (pill + 5), pill + 10, pills = setOf(pill))
        assertTrue(f.emergencyPill)
        assertEquals(PredictionConfidence.LOW, f.prediction!!.confidence)
    }

    @Test
    fun emergencyPillAdvice_lastsUntilALongCyclesPeriodHasCome() {
        val starts = every(38, 6)
        val pill = starts.last() + 3
        assertTrue(forecast(starts, starts.last() + 50, pills = setOf(pill)).emergencyPillAdvice)
        assertEquals(false, forecast(starts + (starts.last() + 41), starts.last() + 50, pills = setOf(pill)).emergencyPillAdvice)
        assertTrue("one period only", forecast(listOf(day0), day0 + 45, pills = setOf(day0 + 5)).emergencyPillAdvice)
        assertTrue("without any period logged", forecast(emptyList(), day0, pills = setOf(day0 - 20)).emergencyPillAdvice)
        val implant = use(day0 - 500, method = ContraceptionType.IMPLANT)
        assertEquals(false, forecast(starts, starts.last() + 200, implant, pills = setOf(pill)).emergencyPillAdvice)
    }

    @Test
    fun anEmergencyPillOnAPack_widensThePackWindow() {
        val f = forecast(every(28, 4, first = day0 + 23), day0 + 115, use(day0, schedule = PackSchedule.DAYS_21_7), pills = setOf(day0 + 113))
        assertEquals(day0 + 135, f.prediction!!.likelyStartEpochDay)
        assertEquals(7, f.prediction!!.latestStartEpochDay - f.prediction!!.likelyStartEpochDay)
    }

    @Test
    fun anEmergencyPillInAnEarlierCycle_onlyLeavesThatCycleOut() {
        val starts = every(28, 5) + (day0 + 112 + 45)
        val f = forecast(starts, starts.last() + 5, pills = setOf(day0 + 120))
        assertEquals(false, f.emergencyPill)
        assertEquals(4, f.prediction!!.basedOnCycleCount)
        assertEquals(28, f.prediction!!.expectedCycleLengthDays)
    }

    @Test
    fun everyForecastIsARangeOrAReason_neverNeither() {
        val methods = ContraceptionType.entries.filter { it != ContraceptionType.NONE }
        for (m in methods) for (s in PackSchedule.entries + null) for (start in listOf(null, day0, day0 + 77)) {
            for (count in 0..6) for (late in listOf(0, 20, 60, 400)) {
                val starts = every(29, count)
                val today = maxOf(day0 + 77, starts.lastOrNull() ?: 0L) + late
                val f = forecast(starts, today, use(start, schedule = s, method = m))
                assertEquals("$m $s $start $count $late", f.prediction == null, f.noForecast != null)
                f.prediction?.let {
                    assertTrue(it.latestStartEpochDay - it.earliestStartEpochDay >= 4)
                    assertNotNull(it.reason)
                }
            }
        }
    }
}
