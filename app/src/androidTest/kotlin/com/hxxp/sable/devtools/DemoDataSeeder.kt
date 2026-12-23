package com.hxxp.sable.devtools

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.ProductType
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * A DEVELOPER TOOL, not a test: fills the app's encrypted database with plausible demo data running
 * from January 2025 up to the end of LAST month, so every surface — Cycle, Calendar, Insights, the
 * doctor export, and the flow colour/texture logs — has something real to show.
 *
 * THE WINDOW END IS RELATIVE TO "TODAY", NOT HARDCODED: it is the last day of the month before the
 * current one, so a seed run in any month yields the same shape — a long, complete history that stops
 * one clean month short of today. That trailing gap is deliberate: it leaves the newest cycle
 * un-closed, which is what exercises the "period is late / prediction overdue" states rather than the
 * always-tidy case. Pass `-e windowEnd YYYY-MM-DD` to pin it instead (reproducible screenshots).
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
    fun seedDemoDataWindow() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(
            "Skipped: pass -e seedDemo true to write demo data (this REPLACES existing data).",
            args.getString("seedDemo") == "true",
        )

        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as SableApplication
        val db = app.database
        val cycles = app.cycleRepository
        // Entries are stamped as if logged at the time. Stamped "now", they
        // would all count as filled in from memory and the symptom patterns would rightly ignore them.
        val clock = LoggedOnTheDay()
        val tracker = TrackerRepository({ db }, clock)

        // Deterministic reset — a second run must reproduce the same DB, not stack another year on top.
        db.periodDao().deleteAll()
        db.flowLogDao().deleteAll()
        db.trackerDao().deleteAll()
        db.weightDao().deleteAll()
        db.bbtDao().deleteAll()
        db.contraceptionDao().deleteAll()

        // Age drives the age-banded regularity threshold and the life-stage framing.
        app.settingsRepository.setBirthYear(BIRTH_YEAR)

        // Lay the whole window out FIRST. The heavy cycle has to sit at a position defined relative to
        // the end of the window (see [heavyIndex]), which is not knowable while still walking forward.
        val windowEnd = resolveWindowEnd(args.getString("windowEnd"), app.timeProvider)
        val schedule = buildSchedule(windowEnd)

        // One deliberately heavy cycle so the PBAC/HMB screen has something to say; the rest sit
        // comfortably inside the normal range so the Insights flags stay quiet, which is the honest
        // default (an empty flag list is the common, healthy outcome).
        //
        // It must be the most recent SCORABLE cycle, not simply the most recent one: PbacCalculator
        // scores start-to-start PAIRS (`for (i in 0 until starts.size - 1)`), so the final period —
        // which has no following start yet — is never scored, and the Insights HMB card reads
        // `pbacScores.last()`. Hence second-from-last. Deriving it from the schedule rather than
        // hardcoding an index means moving the window can never silently leave the HMB screen quiet.
        val heavyIndex = (schedule.size - 2).coerceAtLeast(0)

        schedule.forEachIndexed { index, spec ->
            clock.day = spec.start.minusDays(7) // the cycle's first entry; later ones only look early
            seedOneCycle(cycles, tracker, spec.start, spec.durationDays, heavy = index == heavyIndex)
        }
        val seededCycles = schedule.size

        // Weight + basal temperature, so those Today cards and their charts aren't empty either.
        seedWeightAndTemperature(app, windowEnd)

        // Prove it landed, so a silent no-op can't masquerade as success. Expectations are DERIVED from
        // the schedule, so they keep their teeth if the window moves again.
        val periodCount = db.periodDao().count()
        val flowCount = db.flowLogDao().getAll().size
        val trackerCount = db.trackerDao().getAll().size
        assertEquals("one period per scheduled cycle", seededCycles, periodCount)
        assertEquals("one flow log per bleed day", schedule.sumOf { it.durationDays }, flowCount)
        // Each cycle writes ≥18 tracker rows (≥2/bleed-day + 6 symptom/mood + 4 premenstrual); a 10×
        // floor asserts real breadth without re-deriving the exact per-day branching.
        assertTrue(
            "expected tracker logs across $seededCycles cycles, got $trackerCount",
            trackerCount >= seededCycles * 10,
        )

        println(
            "SEEDED demo data ($FIRST_PERIOD → $windowEnd): $seededCycles cycles, $periodCount periods, " +
                "$flowCount flow logs, $trackerCount tracker selections, " +
                "${db.weightDao().getAll().size} weights, ${db.bbtDao().getAll().size} temperatures.",
        )
    }

    /** A clock that sits on [day]. */
    private class LoggedOnTheDay(var day: LocalDate = FIRST_PERIOD) : TimeProvider {
        override fun todayEpochDay(): Long = day.toEpochDay()
        override fun nowEpochMillis(): Long = day.atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** One scheduled cycle: when it starts and how many days it bleeds. */
    private data class CycleSpec(val start: LocalDate, val durationDays: Int)

    /**
     * The last day the demo window covers: the final day of the month BEFORE the current one, unless
     * [override] pins it. Derived from the app's own [TimeProvider] rather than `LocalDate.now()` so the
     * seeder and the app agree on what "today" is (they share the device zone).
     */
    private fun resolveWindowEnd(override: String?, time: TimeProvider): LocalDate {
        if (override != null) return LocalDate.parse(override)
        // First of this month, step back one day → last day of last month. Handles year rollover
        // (2026-01-15 → 2025-12-31) and short months without any month-length arithmetic.
        return LocalDate.ofEpochDay(time.todayEpochDay()).withDayOfMonth(1).minusDays(1)
    }

    /**
     * Walks [FIRST_PERIOD] forward to [windowEnd], cycling through [CYCLE_LENGTHS]/[DURATIONS].
     * A cycle is included if it STARTS inside the window; its bleed may tail a few days past the end,
     * which is exactly how a real half-logged final period looks.
     */
    private fun buildSchedule(windowEnd: LocalDate): List<CycleSpec> {
        val out = mutableListOf<CycleSpec>()
        var start = FIRST_PERIOD
        var index = 0
        while (start.isBefore(windowEnd)) {
            out += CycleSpec(start, DURATIONS[index % DURATIONS.size])
            start = start.plusDays(CYCLE_LENGTHS[index % CYCLE_LENGTHS.size].toLong())
            index++
        }
        return out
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
            // The schedule never overlaps periods, so this means the seeder itself is broken.
            is com.hxxp.sable.data.repository.LogPeriodResult.InsideExistingPeriod ->
                error("Demo schedule overlaps the period that started on day ${result.startEpochDay}")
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

        // Ordinary days in the week before and the days after, so the "Around your period" card has fair
        // weeks to compare; the odd headache lands on both sides and should NOT be called a pattern.
        for (offset in listOf(-7L, -5L, -3L, 4L, 6L, 8L, 10L)) {
            tracker.toggle(start.plusDays(offset).toEpochDay(), TrackerOption.MOOD_CALM)
        }
        for (offset in listOf(-5L, 8L)) {
            tracker.toggle(start.plusDays(offset).toEpochDay(), TrackerOption.SYMPTOM_HEADACHE)
        }
    }

    /** A gently drifting weight series and a biphasic-ish temperature series across the window. */
    private suspend fun seedWeightAndTemperature(app: SableApplication, windowEnd: LocalDate) {
        var day = FIRST_PERIOD
        var i = 0
        while (day.isBefore(windowEnd)) {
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
        /**
         * Where the demo history begins: January 2025. Fixed, so the window only ever GROWS as time
         * passes — a re-seed months from now still shows the same early history, just with more of it.
         * The end of the window is relative to today (see `resolveWindowEnd`).
         */
        val FIRST_PERIOD: LocalDate = LocalDate.of(2025, 1, 3)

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
    }
}
