package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.contraception.ContraceptionDateRules.Verdict
import com.hxxp.sable.domain.contraception.ContraceptionUse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContraceptionRepositoryTest {

    private lateinit var db: SableDatabase
    private lateinit var repo: ContraceptionRepository
    private val today = 1_000L

    private val time = object : TimeProvider {
        override fun todayEpochDay(): Long = today
        override fun nowEpochMillis(): Long = 42L
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SableDatabase::class.java).build()
        repo = ContraceptionRepository({ db }, SettingsRepository({ db.userProfileDao() }, { db.profileAvatarDao() }, time), time)
    }

    @After
    fun tearDown() = db.close()

    private fun use(method: ContraceptionType, start: Long?, end: Long? = null, id: Long = 0, schedule: PackSchedule? = null) =
        ContraceptionUse(id, method, schedule, start, end)

    private suspend fun savedMethod() = db.userProfileDao().get(1)?.contraceptionTypeCode

    @Test
    fun switching_endsTheOldMethodTheDayBefore_andKeepsIt() = runBlocking {
        assertEquals(Verdict.OK, repo.save(use(ContraceptionType.IMPLANT, null)))
        assertEquals(Verdict.OK, repo.save(use(ContraceptionType.COMBINED_PILL, 900L, schedule = PackSchedule.DAYS_24_4)))
        val rows = repo.observeUses().first()
        assertEquals(listOf<Long?>(899L, null), rows.map { it.endDate })
        assertEquals(PackSchedule.DAYS_24_4.code, rows.last().scheduleCode)
        assertEquals(ContraceptionType.COMBINED_PILL.code, savedMethod())
    }

    @Test
    fun switchingFromAnInjection_needsTheDayOfTheLastOne() = runBlocking {
        repo.save(use(ContraceptionType.INJECTION, 500L))
        val iud = use(ContraceptionType.COPPER_IUD, 900L)
        assertEquals(Verdict.NEEDS_LAST_INJECTION, repo.save(iud))
        assertEquals(Verdict.END_BEFORE_START, repo.save(iud, lastInjection = 499L))
        assertEquals(Verdict.OVERLAPS_ANOTHER, repo.save(iud, lastInjection = 950L))
        assertEquals(1, repo.observeUses().first().size)
        assertEquals(Verdict.OK, repo.save(iud, lastInjection = 830L))
        assertEquals(listOf<Long?>(830L, null), repo.observeUses().first().map { it.endDate })
    }

    @Test
    fun aMethodStartedTheDayAnotherEnded_takesThatDay() = runBlocking {
        repo.save(use(ContraceptionType.IMPLANT, 500L, 900L))
        assertEquals(Verdict.OK, repo.save(use(ContraceptionType.RING, 900L)))
        assertEquals(listOf<Long?>(899L, null), repo.observeUses().first().map { it.endDate })
    }

    @Test
    fun aPastMethodThatEndedTheDayTheNextBegan_canBeAddedAfterwards() = runBlocking {
        repo.save(use(ContraceptionType.COPPER_IUD, 900L))
        assertEquals(Verdict.OK, repo.save(use(ContraceptionType.COMBINED_PILL, 500L, 900L)))
        assertEquals(listOf<Long?>(899L, null), repo.observeUses().first().map { it.endDate })
    }

    @Test
    fun aRefusedSwitch_writesNothing() = runBlocking {
        repo.save(use(ContraceptionType.IMPLANT, 500L))
        val before = repo.observeUses().first()
        assertEquals(Verdict.NEEDS_START, repo.save(use(ContraceptionType.RING, null)))
        assertEquals(Verdict.OVERLAPS_ANOTHER, repo.save(use(ContraceptionType.RING, 400L)))
        assertEquals(Verdict.IN_FUTURE, repo.save(use(ContraceptionType.RING, today + 1)))
        assertEquals(before, repo.observeUses().first())
    }

    @Test
    fun editing_changesTheSameEntry_andDropsAScheduleTheMethodCannotHave() = runBlocking {
        repo.save(use(ContraceptionType.PATCH, 500L, schedule = PackSchedule.DAYS_21_7))
        val id = repo.observeUses().first().single().id
        assertEquals(
            Verdict.OK,
            repo.save(use(ContraceptionType.COPPER_IUD, 480L, id = id, schedule = PackSchedule.DAYS_21_7)),
        )
        val row = repo.observeUses().first().single()
        assertEquals(id, row.id)
        assertEquals(480L, row.startDate)
        assertNull(row.scheduleCode)
    }

    @Test
    fun aPastMethod_canBeAddedWhileAnotherIsInUse() = runBlocking {
        repo.save(use(ContraceptionType.IMPLANT, 500L))
        assertEquals(Verdict.OK, repo.save(use(ContraceptionType.RING, 100L, 499L)))
        assertEquals(Verdict.OVERLAPS_ANOTHER, repo.save(use(ContraceptionType.RING, 450L, 600L)))
        assertEquals(ContraceptionType.IMPLANT.code, savedMethod())
    }

    @Test
    fun stoppingMeansNone_butDeletingTheOnlyEntryMeansNotAnswered() = runBlocking {
        repo.save(use(ContraceptionType.IMPLANT, 500L))
        val id = repo.observeUses().first().single().id
        repo.save(use(ContraceptionType.IMPLANT, 500L, 900L, id = id))
        assertEquals(ContraceptionType.NONE.code, savedMethod())
        repo.delete(id)
        assertNull(savedMethod())
    }
}
