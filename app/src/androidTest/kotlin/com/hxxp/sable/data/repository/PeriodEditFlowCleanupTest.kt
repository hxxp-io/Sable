package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.dao.FlowLogDao
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Editing a period's dates clears flow on the days it gives up — against REAL Room, with the same
 * Room-transaction wiring SableApplication uses, so the "all or nothing" claim is tested where it
 * actually holds (the JVM tests only use fakes).
 */
@RunWith(AndroidJUnit4::class)
class PeriodEditFlowCleanupTest {

    private lateinit var db: SableDatabase

    private val fixedTime = object : TimeProvider {
        override fun todayEpochDay(): Long = 1_000L
        override fun nowEpochMillis(): Long = 42L
    }

    private val roomTransactions = object : TransactionRunner {
        override suspend fun <R> run(block: suspend () -> R): R = db.withTransaction { block() }
    }

    private fun repo(flowDao: () -> FlowLogDao = { db.flowLogDao() }) = CycleRepositoryImpl(
        periodDaoProvider = { db.periodDao() },
        flowLogDaoProvider = flowDao,
        time = fixedTime,
        transactions = roomTransactions,
        io = Dispatchers.IO,
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SableDatabase::class.java).build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun shortenedPeriod_losesFlowOnTheGivenUpDays_only() = runBlocking {
        val r = repo()
        val id = (r.logPeriodStart(900L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 905L)
        listOf(890L, 900L, 902L, 904L, 905L).forEach { r.setFlow(it, FlowIntensity.MEDIUM.code) }

        assertEquals(UpdatePeriodResult.Updated, r.updatePeriodDates(id, 902L, 904L))
        assertEquals(listOf(890L, 902L, 904L), db.flowLogDao().getAll().map { it.date })
        assertEquals(902L, db.periodDao().getById(id)!!.startDate)
    }

    @Test
    fun aFailedCleanup_rollsBackTheNewDatesToo() = runBlocking {
        val failing = object : FlowLogDao by db.flowLogDao() {
            override suspend fun deleteBetween(fromEpochDay: Long, toEpochDay: Long): Int = error("disk full")
        }
        val r = repo(flowDao = { failing })
        val id = (r.logPeriodStart(900L) as LogPeriodResult.Inserted).id
        r.setPeriodEnd(id, 905L)
        r.setFlow(905L, FlowIntensity.MEDIUM.code)

        val thrown = runCatching { r.updatePeriodDates(id, 900L, 903L) }.exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
        assertEquals(905L, db.periodDao().getById(id)!!.endDate) // the date change was rolled back
        assertEquals(listOf(905L), db.flowLogDao().getAll().map { it.date })
    }
}
