package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies [WeightRepository] upsert semantics against a REAL (in-memory) Room DB, so the unique index
 * on weight_logs.log_date is actually enforced. Proves: one row per day (re-logging updates, not
 * appends), created_at is preserved on update, and rapid concurrent same-day saves never crash on the
 * unique index (the write-mutex race the sibling flow upsert also guards).
 */
@RunWith(AndroidJUnit4::class)
class WeightRepositoryTest {

    private lateinit var db: SableDatabase
    private lateinit var repo: WeightRepository

    private var now = 1_000L
    private val advancingTime = object : TimeProvider {
        override fun todayEpochDay(): Long = 500L
        override fun nowEpochMillis(): Long = now
    }

    private val day = 500L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, SableDatabase::class.java).build()
        repo = WeightRepository(weightDaoProvider = { db.weightDao() }, time = advancingTime, io = Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun setWeight_sameDayTwice_updatesInPlace_andPreservesCreatedAt() = runBlocking {
        now = 1_000L
        repo.setWeight(day, 65_000)
        val first = repo.getForDate(day)!!
        assertEquals(65_000, first.weightGrams)

        now = 2_000L
        repo.setWeight(day, 66_400) // correcting today's value
        val second = repo.getForDate(day)!!

        // Exactly one row for the day; value updated; id + createdAt preserved; updatedAt advanced.
        assertEquals(1, db.weightDao().getAll().size)
        assertEquals(66_400, second.weightGrams)
        assertEquals(first.id, second.id)
        assertEquals(first.createdAt, second.createdAt)
        assertEquals(2_000L, second.updatedAt)
    }

    @Test
    fun setWeight_differentDays_keepsSeparateRows() = runBlocking {
        repo.setWeight(day, 65_000)
        repo.setWeight(day + 1, 65_300)
        repo.setWeight(day + 2, 64_800)
        val all = db.weightDao().getAll()
        assertEquals(3, all.size)
        assertEquals(listOf(64_800, 65_000, 65_300).sorted(), all.map { it.weightGrams }.sorted())
    }

    @Test
    fun observeAll_isOrderedOldestToNewest_andReflectsWrites() = runBlocking {
        repo.setWeight(day + 2, 3)
        repo.setWeight(day, 1)
        repo.setWeight(day + 1, 2)
        val dates = repo.observeAll().first().map { it.date }
        assertEquals(listOf(day, day + 1, day + 2), dates)
    }

    @Test
    fun deleteForDate_removesOnlyThatDay() = runBlocking {
        repo.setWeight(day, 65_000)
        repo.setWeight(day + 1, 65_500)
        repo.deleteForDate(day)
        assertEquals(null, repo.getForDate(day))
        assertEquals(65_500, repo.getForDate(day + 1)!!.weightGrams)
    }

    @Test
    fun concurrentSetWeight_sameDay_upsertsToSingleRow_noCrash() = runBlocking {
        (1..40).map { i ->
            async(Dispatchers.Default) { repo.setWeight(day, 60_000 + i * 100) }
        }.awaitAll()
        // Exactly one row despite 40 racing same-day saves (mutex + unique index), no exception escaped.
        assertEquals(1, db.weightDao().getAll().size)
    }
}
