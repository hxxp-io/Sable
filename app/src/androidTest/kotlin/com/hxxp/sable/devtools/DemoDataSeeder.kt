package com.hxxp.sable.devtools

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.ProductType
import com.hxxp.sable.data.db.entity.TrackerOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * A DEVELOPER TOOL, not a test: fills the app's encrypted database with a year of plausible demo data
 * (2025-07-01 → 2026-06-30) so every surface — Cycle, Calendar, Insights, the doctor export, and the
 * flow colour/texture logs — has something real to show.
 *
 * WHY IT LIVES IN androidTest: the database is SQLCipher-encrypted under a Keystore-wrapped key, so
 * there is deliberately no way to write to it from outside the app. Instrumentation runs in the app's
 * own process, so going through the real repositories is the only honest route in — and it exercises the
 * same write paths the UI uses, rather than a back door that could drift from them.
 *
 * IT DOES NOT RUN IN A NORMAL TEST RUN. `assumeTrue` skips it unless you pass the flag, so
 * `am instrument -w <pkg>/…AndroidJUnitRunner` (the whole suite) leaves your data alone:
 *
 *   adb shell am instrument -w \
 *     -e class com.hxxp.sable.devtools.DemoDataSeeder \
 *     -e seedDemo true \
 *     com.hxxp.sable.test/androidx.test.runner.AndroidJUnitRunner
 *
 * ⚠ IT REPLACES EXISTING DATA. It wipes periods, flow logs and tracker selections first so repeated runs
 * are deterministic rather than cumulative. Debug builds / emulator only — never point it at a device
 * holding real logs.
 */
@RunWith(AndroidJUnit4::class)
class DemoDataSeeder {

    @Test
    fun seedTwelveMonthsOfDemoData() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(
            "Skipped: pass -e seedDemo true to write demo data (this REPLACES existing data).",
            args.getString("seedDemo") == "true",
        )

        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as SableApplication
        val db = app.database
        val cycles = app.cycleRepository
        val tracker = app.trackerRepository

        // Deterministic reset — a second run must reproduce the same DB, not stack another year on top.
        db.periodDao().deleteAll()
        db.flowLogDao().deleteAll()
        db.trackerDao().deleteAll()
        db.weightDao().deleteAll()
        db.bbtDao().deleteAll()

        // Age drives the age-banded regularity threshold and the life-stage framing.
        app.settingsRepository.setBirthYear(BIRTH_YEAR)

        var start = FIRST_PERIOD
        var index = 0
        var seededCycles = 0

        while (start.isBefore(WINDOW_END)) {
            val length = CYCLE_LENGTHS[index % CYCLE_LENGTHS.size]
            val duration = DURATIONS[index % DURATIONS.size]
            // One deliberately heavy cycle so the PBAC/HMB screen has something to say; the rest sit
            // comfortably inside the normal range so the Insights flags stay quiet, which is the honest
            // default (an empty flag list is the common, healthy outcome).
            val heavy = index == HEAVY_CYCLE_INDEX

            seedOneCycle(cycles, tracker, start, duration, heavy)
            seededCycles++

            start = start.plusDays(length.toLong())
            index++
        }

        // Weight + basal temperature, so those Today cards and their charts aren't empty either.
        seedWeightAndTemperature(app)

        // Prove it landed, so a silent no-op can't masquerade as success.
        val periodCount = db.periodDao().count()
        val flowCount = db.flowLogDao().getAll().size
        val trackerCount = db.trackerDao().getAll().size
        assertTrue("expected ~12 months of cycles, got $periodCount", periodCount >= 11)
        assertTrue("expected flow logs, got $flowCount", flowCount > 40)
        assertTrue("expected tracker logs, got $trackerCount", trackerCount > 40)

        println(
            "SEEDED demo data: $seededCycles cycles, $periodCount periods, $flowCount flow logs, " +
                "$trackerCount tracker selections, ${db.weightDao().getAll().size} weights, " +
                "${db.bbtDao().getAll().size} temperatures.",
        )
    }

    /** One period: start, end, per-day flow tier, PBAC detail, and the new colour/texture logs. */
    private suspend fun seedOneCycle(
        cycles: com.hxxp.sable.data.repository.CycleRepository,
        tracker: com.hxxp.sable.data.repository.TrackerRepository,
        start: LocalDate,
        durationDays: Int,
        heavy: Boolean,
    ) {
        val result = cycles.logPeriodStart(start.toEpochDay())
        val periodId = when (result) {
            is com.hxxp.sable.data.repository.LogPeriodResult.Inserted -> result.id
            is com.hxxp.sable.data.repository.LogPeriodResult.AlreadyExists -> result.id
        }
        cycles.setPeriodEnd(periodId, start.plusDays((durationDays - 1).toLong()).toEpochDay())

        for (dayIndex in 0 until durationDays) {
            val day = start.plusDays(dayIndex.toLong()).toEpochDay()

            // Flow tapers over the period; the heavy cycle runs one tier stronger at its peak.
            val intensity = when (dayIndex) {
                0 -> if (heavy) FlowIntensity.HEAVY else FlowIntensity.MEDIUM
                1 -> if (heavy) FlowIntensity.FLOODING else FlowIntensity.HEAVY
                2 -> FlowIntensity.MEDIUM
                durationDays - 1 -> FlowIntensity.SPOTTING
                else -> FlowIntensity.LIGHT
            }
            cycles.setFlow(day, intensity.code)

            // PBAC-style detail: products, clots and leaks. These are what actually feed the HMB screen.
            cycles.setFlowDetail(
                epochDay = day,
                clotSizeCode = when {
                    heavy && dayIndex <= 1 -> ClotSize.LARGE.code
                    dayIndex <= 1 -> ClotSize.SMALL.code
                    else -> ClotSize.NONE.code
                },
                productTypeCode = if (dayIndex % 2 == 0) ProductType.PAD.code else ProductType.TAMPON.code,
                productCount = when (dayIndex) {
                    0, 1 -> if (heavy) 6 else 4
                    2 -> 3
                    else -> 2
                },
                floodingCount = if (heavy && dayIndex == 1) 2 else 0,
            )

            // Flow COLOUR — one per day (single-select), following the oxidation progression people
            // actually describe: brighter early, deeper and browner as the period tails off.
            val color = when (dayIndex) {
                0 -> if (dayIndex == 0 && durationDays > 4) TrackerOption.FLOW_COLOR_PINK
                else TrackerOption.FLOW_COLOR_BRIGHT_RED
                1 -> TrackerOption.FLOW_COLOR_BRIGHT_RED
                2 -> TrackerOption.FLOW_COLOR_MAROON
                durationDays - 1 -> TrackerOption.FLOW_COLOR_BROWN
                else -> if (heavy) TrackerOption.FLOW_COLOR_BLACK else TrackerOption.FLOW_COLOR_MAROON
            }
            tracker.toggle(day, color)

            // Flow TEXTURE — multi-select, so a day can legitimately carry more than one word.
            val textures = when (dayIndex) {
                0 -> listOf(TrackerOption.FLOW_TEXTURE_THICK)
                1 -> if (heavy) {
                    listOf(TrackerOption.FLOW_TEXTURE_THICK, TrackerOption.FLOW_TEXTURE_CLOTTY)
                } else {
                    listOf(TrackerOption.FLOW_TEXTURE_CLOTTY)
                }
                2 -> listOf(TrackerOption.FLOW_TEXTURE_THICK)
                durationDays - 1 -> listOf(TrackerOption.FLOW_TEXTURE_STRINGY)
                else -> listOf(TrackerOption.FLOW_TEXTURE_WATERY)
            }
            textures.forEach { tracker.toggle(day, it) }

            // A few symptoms and moods clustered around the bleed, so the tracker isn't empty either.
            if (dayIndex <= 1) {
                tracker.toggle(day, TrackerOption.SYMPTOM_CRAMPS)
                tracker.toggle(day, TrackerOption.SYMPTOM_FATIGUE)
                tracker.toggle(day, TrackerOption.MOOD_LOW)
            }
        }

        // Premenstrual days before the NEXT period would be the interesting window for a mood pattern;
        // seed the two days before this start so the luteal side has data too.
        for (back in 1..2) {
            val day = start.minusDays(back.toLong()).toEpochDay()
            tracker.toggle(day, TrackerOption.MOOD_IRRITABLE)
            tracker.toggle(day, TrackerOption.SYMPTOM_BLOATING)
        }
    }

    /** A gently drifting weight series and a biphasic-ish temperature series across the window. */
    private suspend fun seedWeightAndTemperature(app: SableApplication) {
        var day = FIRST_PERIOD
        var i = 0
        while (day.isBefore(WINDOW_END)) {
            // Weight every 3 days: a slow drift plus a small oscillation. Grams (the canonical unit).
            val grams = 64_000 + (i * 7) + ((i % 9) - 4) * 120
            app.weightRepository.setWeight(day.toEpochDay(), grams)

            // Basal temperature in milli-Celsius: a follicular baseline with a post-ovulatory lift, so
            // the temperature chart shows the shape it exists to show.
            val cycleDay = i * 3 % 29
            val milliC = if (cycleDay < 14) 36_400 + (cycleDay % 3) * 30 else 36_750 + (cycleDay % 3) * 30
            app.bbtRepository.setManualBbt(day.toEpochDay(), milliC)

            day = day.plusDays(3)
            i++
        }
    }

    private companion object {
        /** The window the demo data covers. */
        val FIRST_PERIOD: LocalDate = LocalDate.of(2025, 7, 3)
        val WINDOW_END: LocalDate = LocalDate.of(2026, 6, 30)

        /** Puts the user in the 26–41 age band, so the ≤7-day regularity threshold applies. */
        const val BIRTH_YEAR = 1994

        /**
         * Cycle lengths in days. Mean ≈ 29 with a realistic spread, all inside the FIGO 24–38 normal
         * band, plus one longer cycle so outlier handling and the "did a period go un-logged?" paths
         * have something to chew on without tripping a flag.
         */
        val CYCLE_LENGTHS = listOf(29, 27, 30, 28, 31, 26, 29, 34, 28, 27, 30, 29, 28)

        /** Bleeding durations, all within the ≤8-day normal bound. */
        val DURATIONS = listOf(5, 4, 6, 5, 4, 5, 5, 6, 4, 5, 6, 4, 5)

        /**
         * Which cycle is the heavy one. It must be the most recent SCORABLE cycle, not just the most
         * recent one: PbacCalculator scores start-to-start pairs, so the final period (which has no
         * following start yet) is never scored, and the Insights HMB card reads `pbacScores.last()`.
         * Putting the heavy cycle anywhere earlier leaves the HMB screen quiet and untestable.
         * Index 11 = the 2026-05-18 cycle, closed by the 2026-06-16 start.
         */
        const val HEAVY_CYCLE_INDEX = 11
    }
}
