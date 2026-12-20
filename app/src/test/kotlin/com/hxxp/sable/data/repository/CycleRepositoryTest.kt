package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.FlowLogDao
import com.hxxp.sable.data.db.dao.PeriodDao
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CycleRepositoryTest {

    private class FakeTime(val today: Long = 100L, var now: Long = 1_000L) : TimeProvider {
        override fun todayEpochDay(): Long = today
        override fun nowEpochMillis(): Long = now
    }

    private class FakePeriodDao : PeriodDao {
        private val rows = MutableStateFlow<List<PeriodEntity>>(emptyList())
        private var nextId = 1L
        fun current() = rows.value
        override suspend fun insert(period: PeriodEntity): Long {
            val e = period.copy(id = nextId++)
            rows.value = (rows.value + e).sortedBy { it.startDate }
            return e.id
        }
        override suspend fun insertAll(periods: List<PeriodEntity>) {
            rows.value = (rows.value + periods).sortedBy { it.startDate } // preserves ids, like Room
        }
        override suspend fun update(period: PeriodEntity) {
            rows.value = rows.value.map { if (it.id == period.id) period else it }.sortedBy { it.startDate }
        }
        override suspend fun delete(period: PeriodEntity) {
            rows.value = rows.value.filterNot { it.id == period.id }
        }
        override fun observeAllOrderedByStart(): Flow<List<PeriodEntity>> = rows
        override suspend fun getAllOrderedByStart(): List<PeriodEntity> = rows.value
        override suspend fun getById(id: Long): PeriodEntity? = rows.value.firstOrNull { it.id == id }
        override suspend fun getMostRecent(): PeriodEntity? = rows.value.maxByOrNull { it.startDate }
        override fun observeMostRecent(): Flow<PeriodEntity?> = rows.map { it.maxByOrNull { p -> p.startDate } }
        override suspend fun getStartingBetween(fromEpochDay: Long, toEpochDay: Long): List<PeriodEntity> =
            rows.value.filter { it.startDate in fromEpochDay..toEpochDay }.sortedBy { it.startDate }
        override suspend fun count(): Int = rows.value.size
        override suspend fun deleteAll() { rows.value = emptyList() }
    }

    private class FakeFlowLogDao : FlowLogDao {
        private val rows = MutableStateFlow<List<FlowLogEntity>>(emptyList())
        private var nextId = 1L
        fun current() = rows.value
        override suspend fun insert(flowLog: FlowLogEntity): Long {
            val e = flowLog.copy(id = nextId++)
            rows.value = rows.value + e
            return e.id
        }
        override suspend fun insertAll(flowLogs: List<FlowLogEntity>) {
            rows.value = rows.value + flowLogs // preserves ids, like Room
        }
        override suspend fun update(flowLog: FlowLogEntity) {
            rows.value = rows.value.map { if (it.id == flowLog.id) flowLog else it }
        }
        override suspend fun delete(flowLog: FlowLogEntity) {
            rows.value = rows.value.filterNot { it.id == flowLog.id }
        }
        override suspend fun getForDate(epochDay: Long): FlowLogEntity? = rows.value.firstOrNull { it.date == epochDay }
        override fun observeForDate(epochDay: Long): Flow<FlowLogEntity?> = rows.map { list -> list.firstOrNull { it.date == epochDay } }
        override suspend fun getBetween(fromEpochDay: Long, toEpochDay: Long): List<FlowLogEntity> =
            rows.value.filter { it.date in fromEpochDay..toEpochDay }.sortedBy { it.date }
        override fun observeAll(): Flow<List<FlowLogEntity>> = rows
        override suspend fun getAll(): List<FlowLogEntity> = rows.value.sortedBy { it.date }
        override suspend fun deleteBetween(fromEpochDay: Long, toEpochDay: Long): Int {
            val gone = rows.value.count { it.date in fromEpochDay..toEpochDay }
            rows.value = rows.value.filterNot { it.date in fromEpochDay..toEpochDay }
            return gone
        }
        override suspend fun deleteAll() { rows.value = emptyList() }
    }

    private fun repo(
        periodDao: FakePeriodDao = FakePeriodDao(),
        flowDao: FakeFlowLogDao = FakeFlowLogDao(),
        time: FakeTime = FakeTime(),
        transactions: TransactionRunner = TransactionRunner.NONE,
    ): Triple<CycleRepositoryImpl, FakePeriodDao, FakeFlowLogDao> {
        val r = CycleRepositoryImpl(
            periodDaoProvider = { periodDao },
            flowLogDaoProvider = { flowDao },
            time = time,
            transactions = transactions,
            io = UnconfinedTestDispatcher(),
        )
        return Triple(r, periodDao, flowDao)
    }

    @Test
    fun logPeriodStart_insertsOnce_thenReportsAlreadyExists() = runTest {
        val (r, pDao, _) = repo()
        val first = r.logPeriodStart(100L)
        assertTrue(first is LogPeriodResult.Inserted)
        val insertedId = (first as LogPeriodResult.Inserted).id

        val second = r.logPeriodStart(100L)
        assertTrue(second is LogPeriodResult.AlreadyExists)
        assertEquals(insertedId, (second as LogPeriodResult.AlreadyExists).id)
        assertEquals(1, pDao.current().size) // not duplicated
    }

    @Test
    fun setPeriodEnd_validUpdates_invalidRejected_missingNotFound() = runTest {
        val (r, pDao, _) = repo()
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id

        assertEquals(SetEndResult.Updated, r.setPeriodEnd(id, 104L))
        assertEquals(104L, pDao.current().first { it.id == id }.endDate)

        assertEquals(SetEndResult.EndBeforeStart, r.setPeriodEnd(id, 99L))
        assertEquals(104L, pDao.current().first { it.id == id }.endDate) // unchanged

        assertEquals(SetEndResult.NotFound, r.setPeriodEnd(999L, 104L))
    }

    /**
     * Regression: a period the user forgot to close could be closed months later, because the only
     * validation was "end >= start". Tapping "End period here" on a much later day produced a
     * multi-month "bleed" that then entered the duration trend chart, the typical-duration median and
     * the prolonged-bleeding clinician flag as if it were real.
     */
    @Test
    fun setPeriodEnd_onOrAfterTheNextPeriodStart_isRefused() = runTest {
        val (r, pDao, _) = repo()
        val first = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.logPeriodStart(130L) // a later period exists; the first was never closed

        // Day 138 belongs to the LATER cycle - the first period cannot still be running.
        assertEquals(SetEndResult.EndAfterNextPeriod, r.setPeriodEnd(first, 138L))
        assertNull(pDao.current().first { it.id == first }.endDate) // untouched

        // The boundary itself is refused: an end ON the next start would overlap it.
        assertEquals(SetEndResult.EndAfterNextPeriod, r.setPeriodEnd(first, 130L))

        // The day before the next start is still legitimate.
        assertEquals(SetEndResult.Updated, r.setPeriodEnd(first, 129L))
        assertEquals(129L, pDao.current().first { it.id == first }.endDate)
    }

    /** The NEAREST following start bounds the end, not merely some later one. */
    @Test
    fun setPeriodEnd_usesTheNearestFollowingStart() = runTest {
        val (r, _, _) = repo()
        val first = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        // Inserted out of chronological order on purpose: the bound must not depend on row order.
        r.logPeriodStart(200L)
        r.logPeriodStart(130L)

        assertEquals(SetEndResult.EndAfterNextPeriod, r.setPeriodEnd(first, 135L))
        assertEquals(SetEndResult.Updated, r.setPeriodEnd(first, 129L))
    }

    // ── Starting a period inside an existing one ─────────────────────────────────────────────

    @Test
    fun logPeriodStart_insideAClosedPeriod_isRefused() = runTest {
        val (r, pDao, _) = repo(time = FakeTime(today = 200L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 104L)

        assertEquals(LogPeriodResult.InsideExistingPeriod(id, 100L), r.logPeriodStart(102L))
        assertEquals(LogPeriodResult.InsideExistingPeriod(id, 100L), r.logPeriodStart(104L)) // last day
        assertEquals(1, pDao.current().size) // nothing inserted

        assertTrue(r.logPeriodStart(105L) is LogPeriodResult.Inserted) // the day after is a new period
    }

    @Test
    fun logPeriodStart_insideAnOpenPeriod_isRefused_untilItsStaleBound() = runTest {
        val (r, pDao, _) = repo(time = FakeTime(today = 200L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id // never ended
        assertEquals(LogPeriodResult.InsideExistingPeriod(id, 100L), r.logPeriodStart(103L))
        // Past the stale bound the old row no longer covers the day, so a real new period can start.
        val firstFree = 100L + com.hxxp.sable.data.clinical.ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS
        assertTrue(r.logPeriodStart(firstFree) is LogPeriodResult.Inserted)
        assertEquals(2, pDao.current().size)
    }

    // ── Editing dates ────────────────────────────────────────────────────────────────────────

    @Test
    fun updatePeriodDates_changesStartAndEnd_onTheSameRow() = runTest {
        val time = FakeTime(today = 200L, now = 1_000L)
        val (r, pDao, _) = repo(time = time)
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 104L)
        time.now = 2_000L

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 98L, 103L))
        val row = pDao.current().single()
        assertEquals(id, row.id) // same row: an update, not delete + re-insert
        assertEquals(98L, row.startDate)
        assertEquals(103L, row.endDate)
        assertEquals(1_000L, row.createdAt)
        assertEquals(2_000L, row.updatedAt)
    }

    @Test
    fun updatePeriodDates_invalidEdit_writesNothing() = runTest {
        val (r, pDao, _) = repo(time = FakeTime(today = 200L))
        val first = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(first, 104L)
        val second = (r.logPeriodStart(130L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(second, 134L)
        val before = pDao.current()

        assertEquals(
            UpdatePeriodResult.Rejected(com.hxxp.sable.domain.cycle.PeriodDateRules.Verdict.OVERLAPS_NEXT),
            r.updatePeriodDates(first, 100L, 131L),
        )
        assertEquals(
            UpdatePeriodResult.Rejected(com.hxxp.sable.domain.cycle.PeriodDateRules.Verdict.OVERLAPS_PREVIOUS),
            r.updatePeriodDates(second, 103L, 134L),
        )
        assertEquals(
            UpdatePeriodResult.Rejected(com.hxxp.sable.domain.cycle.PeriodDateRules.Verdict.IN_FUTURE),
            r.updatePeriodDates(second, 130L, 201L),
        )
        assertEquals(before, pDao.current())
        assertEquals(UpdatePeriodResult.NotFound, r.updatePeriodDates(999L, 100L, 101L))
    }

    @Test
    fun updatePeriodDates_unchangedDates_doNotTouchUpdatedAt() = runTest {
        val time = FakeTime(today = 200L, now = 1_000L)
        val (r, pDao, _) = repo(time = time)
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        time.now = 5_000L
        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 100L, null))
        assertEquals(1_000L, pDao.current().single().updatedAt)
    }

    private suspend fun CycleRepositoryImpl.flowOn(vararg days: Long) =
        days.forEach { setFlow(it, FlowIntensity.MEDIUM.code) }

    @Test
    fun updatePeriodDates_shorteningTheEnd_clearsFlowOnTheGivenUpDays() = runTest {
        val (r, _, fDao) = repo(time = FakeTime(today = 200L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 105L)
        r.flowOn(100L, 101L, 102L, 103L, 104L, 105L)

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 100L, 103L))
        assertEquals(listOf(100L, 101L, 102L, 103L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun updatePeriodDates_movingTheStartLater_clearsTheHead_andKeepsSpottingThatWasNeverInThePeriod() = runTest {
        val (r, _, fDao) = repo(time = FakeTime(today = 200L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 104L)
        // 95 and 120 are spotting between periods - never part of this period, so never touched.
        r.flowOn(95L, 100L, 101L, 102L, 103L, 104L, 120L)

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 102L, 104L))
        assertEquals(listOf(95L, 102L, 103L, 104L, 120L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun updatePeriodDates_lengtheningOrUnchanged_clearsNothing() = runTest {
        val (r, _, fDao) = repo(time = FakeTime(today = 200L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 104L)
        r.flowOn(98L, 100L, 104L, 106L)

        r.updatePeriodDates(id, 100L, 104L) // unchanged
        r.updatePeriodDates(id, 98L, 106L) // wider on both sides
        assertEquals(listOf(98L, 100L, 104L, 106L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun updatePeriodDates_closingAnOpenPeriodEarly_clearsTheDaysItWasPaintedOver() = runTest {
        // An open period is painted up to today (here, day 106): ending it on 103 gives up 104–106.
        val (r, _, fDao) = repo(time = FakeTime(today = 106L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.flowOn(100L, 103L, 104L, 106L)

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 100L, 103L))
        assertEquals(listOf(100L, 103L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun movingAnOpenPeriodsStartEarlier_keepsFlowNearToday() = runTest {
        // Regression: an open period is painted to a stale bound tied to its start, so moving the start
        // earlier (the no-dialog "Move period start to this day" button) used to count today as given up
        // and silently delete today's flow.
        val (r, _, fDao) = repo(time = FakeTime(today = 109L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.flowOn(100L, 105L, 109L)

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 93L, null))
        assertEquals(listOf(100L, 105L, 109L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun setPeriodEnd_beforeThePaintedEnd_clearsFlowOnTheCutOffDays() = runTest {
        // Open since 100, painted to today (108). Ending it on 104 gives up 105–108.
        val (r, pDao, fDao) = repo(time = FakeTime(today = 108L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.flowOn(95L, 100L, 104L, 105L, 108L)

        assertEquals(SetEndResult.Updated, r.setPeriodEnd(id, 104L))
        assertEquals(104L, pDao.current().single().endDate)
        assertEquals(listOf(95L, 100L, 104L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun setPeriodEnd_today_orAfterAStaleBound_clearsNothing() = runTest {
        // Home's "period ended today": a period is never painted past today, so nothing is given up.
        val (r, _, fDao) = repo(time = FakeTime(today = 108L))
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.flowOn(100L, 108L)
        assertEquals(SetEndResult.Updated, r.setPeriodEnd(id, 108L))
        assertEquals(listOf(100L, 108L), fDao.current().map { it.date }.sorted())

        // A forgotten open period (painted only to 50 + 15 = 65) ended later than that: widened, not cut.
        val (r2, _, fDao2) = repo(time = FakeTime(today = 108L))
        val old = (r2.logPeriodStart(50L) as LogPeriodResult.Inserted).id
        r2.flowOn(50L, 60L)
        assertEquals(SetEndResult.Updated, r2.setPeriodEnd(old, 70L))
        assertEquals(listOf(50L, 60L), fDao2.current().map { it.date }.sorted())
    }

    @Test
    fun setPeriodEnd_refused_clearsNothing() = runTest {
        val (r, _, fDao) = repo(time = FakeTime(today = 200L))
        val first = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.logPeriodStart(130L)
        r.flowOn(100L, 110L)
        assertEquals(SetEndResult.EndBeforeStart, r.setPeriodEnd(first, 99L))
        assertEquals(SetEndResult.EndAfterNextPeriod, r.setPeriodEnd(first, 131L))
        assertEquals(listOf(100L, 110L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun updatePeriodDates_refusedEdit_clearsNothing() = runTest {
        val (r, _, fDao) = repo(time = FakeTime(today = 200L))
        val first = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(first, 104L)
        r.logPeriodStart(130L)
        r.flowOn(100L, 104L)

        // Would shrink the end, but runs the start into the next period: refused, so nothing moves.
        assertTrue(r.updatePeriodDates(first, 131L, 131L) is UpdatePeriodResult.Rejected)
        assertEquals(listOf(100L, 104L), fDao.current().map { it.date }.sorted())
    }

    @Test
    fun updatePeriodDates_writesTheDatesAndTheCleanupInOneTransaction() = runTest {
        val log = mutableListOf<String>()
        val pDao = FakePeriodDao()
        val fDao = FakeFlowLogDao()
        var inside = false
        val recording = object : TransactionRunner {
            override suspend fun <R> run(block: suspend () -> R): R {
                inside = true
                try { return block() } finally { inside = false; log += "commit" }
            }
        }
        val tracking = object : PeriodDao by pDao {
            override suspend fun update(period: PeriodEntity) { log += "update(inside=$inside)"; pDao.update(period) }
        }
        val trackingFlow = object : FlowLogDao by fDao {
            override suspend fun deleteBetween(fromEpochDay: Long, toEpochDay: Long): Int {
                log += "delete(inside=$inside)"
                return fDao.deleteBetween(fromEpochDay, toEpochDay)
            }
        }
        val r = CycleRepositoryImpl(
            periodDaoProvider = { tracking },
            flowLogDaoProvider = { trackingFlow },
            time = FakeTime(today = 200L),
            transactions = recording,
            io = UnconfinedTestDispatcher(),
        )
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 105L)
        r.flowOn(105L)
        log.clear()

        r.updatePeriodDates(id, 100L, 103L)
        assertEquals(listOf("update(inside=true)", "delete(inside=true)", "commit"), log)
        assertTrue(fDao.current().isEmpty())
    }

    /**
     * The point of the feature: an edited start or end must flow through to everything derived from
     * it. Nothing derived is stored, so this checks the real calculators recompute from the edited rows -
     * both cycles touching the moved start change length, the bleed's duration changes, and the
     * prediction (anchored on the latest start) moves with it.
     */
    @Test
    fun editedDates_recalculateEverythingDownstream() = runTest {
        val today = 300L
        val (r, pDao, _) = repo(time = FakeTime(today = today))
        val ids = listOf(100L, 128L, 156L, 184L, 212L).map { start ->
            (r.logPeriodStart(start) as LogPeriodResult.Inserted).id.also { r.setPeriodEnd(it, start + 4) }
        }
        val engine = com.hxxp.sable.domain.prediction.PeriodPredictionEngineImpl()
        fun history() = com.hxxp.sable.domain.cycle.CycleHistoryCalculator.compute(pDao.current(), today, ageYears = 30)
        fun prediction() = engine.predictNextPeriod(pDao.current().map { it.startDate }, 30, today)

        assertEquals(listOf(28, 28, 28, 28), history().cycleLengths.map { it.lengthDays })
        val before = prediction()!!

        // The third period actually started 3 days later and lasted 2 days longer than logged.
        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(ids[2], 159L, 165L))
        assertEquals(listOf(28, 31, 25, 28), history().cycleLengths.map { it.lengthDays })
        assertEquals(7, history().periodDurations.first { it.startEpochDay == 159L }.durationDays)

        // Moving the LATEST start moves the forecast with it.
        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(ids[4], 214L, 218L))
        val after = prediction()!!
        assertTrue(
            "prediction should move later with the later anchor (was ${before.likelyStartEpochDay}, now ${after.likelyStartEpochDay})",
            after.likelyStartEpochDay > before.likelyStartEpochDay,
        )
    }

    @Test
    fun clearPeriodEnd_reopensPeriod() = runTest {
        val (r, pDao, _) = repo()
        val id = (r.logPeriodStart(100L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 104L)
        r.clearPeriodEnd(id)
        assertNull(pDao.current().first { it.id == id }.endDate)
    }

    @Test
    fun removePeriodStartingOn_deletesThatPeriod() = runTest {
        val (r, pDao, _) = repo()
        r.logPeriodStart(100L)
        r.removePeriodStartingOn(100L)
        assertTrue(pDao.current().isEmpty())
    }

    @Test
    fun setFlow_upsertsSingleRowPerDay_thenClear() = runTest {
        val (r, _, fDao) = repo()
        r.setFlow(100L, FlowIntensity.LIGHT.code)
        assertEquals(1, fDao.current().size)
        assertEquals(FlowIntensity.LIGHT.code, fDao.current().first().intensityCode)

        r.setFlow(100L, FlowIntensity.HEAVY.code) // same day → update, not insert
        assertEquals(1, fDao.current().size)
        assertEquals(FlowIntensity.HEAVY.code, fDao.current().first().intensityCode)

        r.clearFlow(100L)
        assertTrue(fDao.current().isEmpty())
    }

    @Test
    fun setFlowDetail_writesPbacFields_andSurvivesAnIntensityRetap() = runTest {
        // The PBAC substrate (Phase 2.4): detail attaches to an existing flow log, and re-tapping an
        // intensity chip must NEVER wipe it (the old setFlow overwrote clot/product with null).
        val (r, _, fDao) = repo()
        r.setFlow(100L, FlowIntensity.HEAVY.code)
        r.setFlowDetail(
            epochDay = 100L,
            clotSizeCode = 3, // ClotSize.LARGE
            productTypeCode = 1, // ProductType.PAD
            productCount = 6,
            floodingCount = 2,
        )
        var row = fDao.current().single()
        assertEquals(6, row.productCount)
        assertEquals(2, row.floodingCount)
        assertEquals(3, row.clotSizeCode)
        assertEquals(1, row.productTypeCode)

        r.setFlow(100L, FlowIntensity.FLOODING.code) // intensity re-tap
        row = fDao.current().single()
        assertEquals(FlowIntensity.FLOODING.code, row.intensityCode)
        assertEquals("detail must survive an intensity change", 6, row.productCount)
        assertEquals(2, row.floodingCount)
        assertEquals(3, row.clotSizeCode)
        assertEquals(1, row.productTypeCode)
    }

    @Test
    fun setFlowDetail_withoutAFlowLog_isANoOp() = runTest {
        // Detail can't exist without an intensity (FlowLogEntity.intensityCode is non-null).
        val (r, _, fDao) = repo()
        r.setFlowDetail(100L, clotSizeCode = 2, productTypeCode = 1, productCount = 3, floodingCount = 0)
        assertTrue(fDao.current().isEmpty())
    }

    @Test
    fun setFlow_usesInjectedTimestamps() = runTest {
        val time = FakeTime(now = 4_242L)
        val (r, _, fDao) = repo(time = time)
        r.setFlow(100L, FlowIntensity.MEDIUM.code)
        val row = fDao.current().first()
        assertEquals(4_242L, row.createdAt)
        assertEquals(4_242L, row.updatedAt)
    }
}
