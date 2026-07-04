package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.DataSource
import com.hxxp.sable.data.health.FakeHealthConnectGateway
import com.hxxp.sable.data.health.HcType
import com.hxxp.sable.data.health.SleepReading
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Verifies [SleepRepository] against a REAL in-memory Room DB + fake gateway: HC ingest with dedup by
 * hc_record_id (re-sync is idempotent), the opt-in gate, stage-bucket persistence, and the opt-out purge.
 */
@RunWith(AndroidJUnit4::class)
class SleepRepositoryTest {

    private lateinit var db: SableDatabase
    private lateinit var gateway: FakeHealthConnectGateway
    private lateinit var repo: SleepRepository

    private val time = object : TimeProvider {
        override fun todayEpochDay(): Long = 500L
        override fun nowEpochMillis(): Long = 1_000L
    }
    private val from = Instant.ofEpochSecond(0)
    private val to = Instant.ofEpochSecond(10_000_000)

    private fun reading(id: String, start: Long, end: Long, awake: Long? = null, light: Long? = null, deep: Long? = null, rem: Long? = null) =
        SleepReading(
            hcRecordId = id, startEpochSecond = start, endEpochSecond = end, durationSeconds = end - start,
            startZoneOffsetSeconds = 3_600, endZoneOffsetSeconds = 3_600,
            awakeSeconds = awake, lightSeconds = light, deepSeconds = deep, remSeconds = rem,
        )

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, SableDatabase::class.java).build()
        gateway = FakeHealthConnectGateway()
        repo = SleepRepository(sleepDaoProvider = { db.sleepDao() }, gateway = gateway, time = time, io = Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun sync_insertsSessions_withStageBuckets() = runBlocking {
        gateway.sleepReadings = listOf(
            reading("s1", 1_000, 29_800, awake = 900, light = 12_600, deep = 9_000, rem = 6_300),
            reading("s2", 100_000, 120_000), // no stages → buckets null
        )
        assertEquals(2, repo.syncFromHealthConnect(from, to))
        val all = repo.observeAll().first()
        assertEquals(2, all.size)
        val s1 = all.first { it.hcRecordId == "s1" }
        assertEquals(28_800L, s1.durationSeconds)
        assertEquals(9_000L, s1.deepSeconds)
        assertEquals(DataSource.HEALTH_CONNECT.code, s1.sourceCode)
        val s2 = all.first { it.hcRecordId == "s2" }
        assertEquals(null, s2.deepSeconds)
    }

    @Test
    fun sync_isIdempotent_dedupByHcRecordId() = runBlocking {
        gateway.sleepReadings = listOf(reading("s1", 1_000, 29_800))
        assertEquals(1, repo.syncFromHealthConnect(from, to))
        // Re-sync an overlapping window with the same record → 0 new (deduped by the UNIQUE index).
        assertEquals(0, repo.syncFromHealthConnect(from, to))
        assertEquals(1, db.sleepDao().getAll().size)
    }

    @Test
    fun sync_returnsZero_whenSleepNotGranted() = runBlocking {
        gateway.granted = setOf(HcType.BBT) // SLEEP not granted
        gateway.sleepReadings = listOf(reading("s1", 1_000, 29_800))
        assertEquals(0, repo.syncFromHealthConnect(from, to))
        assertEquals(0, db.sleepDao().getAll().size)
    }

    @Test
    fun sync_returnsZero_whenProviderUnavailable() = runBlocking {
        gateway.availabilityState = com.hxxp.sable.data.health.HcAvailability.UNAVAILABLE
        gateway.sleepReadings = listOf(reading("s1", 1_000, 29_800))
        assertEquals(0, repo.syncFromHealthConnect(from, to))
    }

    @Test
    fun purgeHealthConnect_removesHcSessions() = runBlocking {
        gateway.sleepReadings = listOf(reading("s1", 1_000, 29_800), reading("s2", 100_000, 120_000))
        repo.syncFromHealthConnect(from, to)
        assertEquals(2, db.sleepDao().getAll().size)
        repo.purgeHealthConnect()
        assertEquals(0, db.sleepDao().getAll().size)
    }
}
