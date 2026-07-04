package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.TrackerOption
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
 * Verifies the toggle semantics of [TrackerRepository] against a REAL (in-memory) Room DB, so the
 * unique index on (log_date, category_code, option_code) is actually enforced. Covers the two rules
 * the schema can't express: multi-select flips one option independently; single-select replaces the
 * whole group and can be toggled back off. Also checks the observe Flow and a concurrency hammer.
 */
@RunWith(AndroidJUnit4::class)
class TrackerRepositoryTest {

    private lateinit var db: SableDatabase
    private lateinit var repo: TrackerRepository

    private val fixedTime = object : TimeProvider {
        override fun todayEpochDay(): Long = 500L
        override fun nowEpochMillis(): Long = 42L
    }

    private val day = 500L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, SableDatabase::class.java).build()
        repo = TrackerRepository(databaseProvider = { db }, time = fixedTime, io = Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun multiSelect_togglesEachOptionIndependently() = runBlocking {
        repo.toggle(day, TrackerOption.MOOD_HAPPY)
        repo.toggle(day, TrackerOption.MOOD_ANXIOUS)
        assertEquals(
            setOf(TrackerOption.MOOD_HAPPY, TrackerOption.MOOD_ANXIOUS),
            repo.getSelectionsForDate(day),
        )

        // Toggling one OFF leaves the other untouched.
        repo.toggle(day, TrackerOption.MOOD_HAPPY)
        assertEquals(setOf(TrackerOption.MOOD_ANXIOUS), repo.getSelectionsForDate(day))
    }

    @Test
    fun singleSelect_replacesWithinCategory() = runBlocking {
        repo.toggle(day, TrackerOption.STOOL_TYPE_4)
        assertEquals(setOf(TrackerOption.STOOL_TYPE_4), repo.getSelectionsForDate(day))

        // Selecting a different option in the same single-select category REPLACES it (radio behaviour).
        repo.toggle(day, TrackerOption.STOOL_TYPE_6)
        assertEquals(setOf(TrackerOption.STOOL_TYPE_6), repo.getSelectionsForDate(day))
    }

    @Test
    fun singleSelect_tappingSelectedOption_clearsIt() = runBlocking {
        repo.toggle(day, TrackerOption.SEX_DRIVE_HIGH)
        assertEquals(setOf(TrackerOption.SEX_DRIVE_HIGH), repo.getSelectionsForDate(day))

        repo.toggle(day, TrackerOption.SEX_DRIVE_HIGH) // tap the already-selected one → empty group
        assertEquals(emptySet<TrackerOption>(), repo.getSelectionsForDate(day))
    }

    @Test
    fun selectionsAreScopedToTheirDay() = runBlocking {
        repo.toggle(day, TrackerOption.SYMPTOM_CRAMPS)
        repo.toggle(day + 1, TrackerOption.SYMPTOM_FATIGUE)
        assertEquals(setOf(TrackerOption.SYMPTOM_CRAMPS), repo.getSelectionsForDate(day))
        assertEquals(setOf(TrackerOption.SYMPTOM_FATIGUE), repo.getSelectionsForDate(day + 1))
    }

    @Test
    fun observeSelectionsForDate_reflectsCurrentState() = runBlocking {
        repo.toggle(day, TrackerOption.FITNESS_RUNNING)
        repo.toggle(day, TrackerOption.FITNESS_YOGA)
        assertEquals(
            setOf(TrackerOption.FITNESS_RUNNING, TrackerOption.FITNESS_YOGA),
            repo.observeSelectionsForDate(day).first(),
        )
    }

    @Test
    fun concurrentSingleSelectToggles_neverCrash_leaveConsistentState() = runBlocking {
        // Hammer the same single-select category from many coroutines. The transaction + unique index
        // must ensure no crash and at most one option selected in that category at the end.
        val options = TrackerOption.forCategory(TrackerOption.STOOL_TYPE_1.category)
        (1..40).map { i ->
            async(Dispatchers.Default) { repo.toggle(day, options[i % options.size]) }
        }.awaitAll()

        val stool = repo.getSelectionsForDate(day).filter { it.category == TrackerOption.STOOL_TYPE_1.category }
        assertEquals("single-select category must hold at most one option", true, stool.size <= 1)
    }
}
