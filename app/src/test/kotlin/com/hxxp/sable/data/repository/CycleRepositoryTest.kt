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
        override suspend fun deleteAll() { rows.value = emptyList() }
    }

    private fun repo(
        periodDao: FakePeriodDao = FakePeriodDao(),
        flowDao: FakeFlowLogDao = FakeFlowLogDao(),
        time: FakeTime = FakeTime(),
    ): Triple<CycleRepositoryImpl, FakePeriodDao, FakeFlowLogDao> {
        val r = CycleRepositoryImpl(
            periodDaoProvider = { periodDao },
            flowLogDaoProvider = { flowDao },
            time = time,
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
