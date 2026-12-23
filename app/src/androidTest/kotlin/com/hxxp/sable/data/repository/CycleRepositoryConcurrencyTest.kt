package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for the concurrent read-then-insert race that a Pass-1 review flagged as a HIGH
 * crash risk: two rapid mutations (e.g. a double-tapped CTA, or two flow chips) could both read
 * "no row" then both insert, and the second insert would hit the unique index (OnConflictStrategy.
 * ABORT) and throw an uncaught SQLiteConstraintException → app crash.
 *
 * Uses a REAL (in-memory) Room DB so the unique indexes are actually enforced (the JVM fakes cannot
 * reproduce this), and hammers the repository from many threads. With the repository's write Mutex,
 * exactly one row is created and NO exception escapes; without it, awaitAll() would rethrow the
 * constraint violation and fail the test.
 */
@RunWith(AndroidJUnit4::class)
class CycleRepositoryConcurrencyTest {

    private lateinit var db: SableDatabase
    private lateinit var repo: CycleRepositoryImpl

    private val fixedTime = object : TimeProvider {
        override fun todayEpochDay(): Long = 1_000L
        override fun nowEpochMillis(): Long = 42L
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, SableDatabase::class.java)
            .build()
        repo = CycleRepositoryImpl(
            periodDaoProvider = { db.periodDao() },
            flowLogDaoProvider = { db.flowLogDao() },
            time = fixedTime,
            transactions = TransactionRunner.NONE, // these tests exercise the mutex, not transactions
            io = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun concurrentLogPeriodStart_sameDay_createsExactlyOneRow_noCrash() = runBlocking {
        val day = 1_000L
        val results = (1..40).map {
            async(Dispatchers.Default) { repo.logPeriodStart(day) }
        }.awaitAll()

        val inserted = results.count { it is LogPeriodResult.Inserted }
        val already = results.count { it is LogPeriodResult.AlreadyExists }
        assertEquals(1, inserted)
        assertEquals(39, already)
        assertEquals(1, db.periodDao().count())
    }

    @Test
    fun concurrentSetFlow_sameDay_upsertsToSingleRow_noCrash() = runBlocking {
        val day = 1_000L
        val intensities = FlowIntensity.entries
        (1..40).map { i ->
            async(Dispatchers.Default) { repo.setFlow(day, intensities[i % intensities.size].code) }
        }.awaitAll()

        // Exactly one flow row for the day (upsert, not duplicate), and it decodes to a valid intensity.
        assertEquals(1, db.flowLogDao().getBetween(day, day).size)
        val row = db.flowLogDao().getForDate(day)
        assertEquals(true, row != null && FlowIntensity.fromCode(row.intensityCode) != null)
    }
}
