package com.hxxp.sable.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.DataSource
import com.hxxp.sable.data.health.BbtReading
import com.hxxp.sable.data.health.FakeHealthConnectGateway
import com.hxxp.sable.data.health.HcType
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Verifies [BbtRepository] against a REAL in-memory Room DB (unique indexes enforced) + a fake gateway:
 * manual upsert-by-day, and the HC merge precedence (manual-authoritative, idempotent-by-hc_record_id,
 * update-on-new-id, earliest-of-day), plus the opt-in gate and opt-out purge.
 */
@RunWith(AndroidJUnit4::class)
class BbtRepositoryTest {

    private lateinit var db: SableDatabase
    private lateinit var gateway: FakeHealthConnectGateway
    private lateinit var repo: BbtRepository

    private var now = 1_000L
    private val time = object : TimeProvider {
        override fun todayEpochDay(): Long = 500L
        override fun nowEpochMillis(): Long = now
    }
    private val from = Instant.ofEpochSecond(0)
    private val to = Instant.ofEpochSecond(10_000_000)

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, SableDatabase::class.java).build()
        gateway = FakeHealthConnectGateway()
        repo = BbtRepository(bbtDaoProvider = { db.bbtDao() }, gateway = gateway, time = time, io = Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun manual_upsertsByDay_preservingCreatedAt() = runBlocking {
        now = 1_000L
        repo.setManualBbt(500L, 36_500)
        val first = repo.getForDate(500L)!!
        assertEquals(36_500, first.tempMilliC)
        assertEquals(DataSource.MANUAL.code, first.sourceCode)
        assertNull(first.hcRecordId)

        now = 2_000L
        repo.setManualBbt(500L, 36_620)
        val second = repo.getForDate(500L)!!
        assertEquals(1, db.bbtDao().getAll().size)
        assertEquals(36_620, second.tempMilliC)
        assertEquals(first.createdAt, second.createdAt)
        assertEquals(2_000L, second.updatedAt)
    }

    @Test
    fun sync_insertsHcRows_pickingEarliestPerDay() = runBlocking {
        gateway.bbtReadings = listOf(
            // two readings on day 500 — the earlier (measuredAt 100) is the basal/waking one.
            BbtReading("hc-a", dayEpochDay = 500L, temperatureMilliC = 36_400, measuredAtEpochMillis = 100L, measurementLocationCode = 4),
            BbtReading("hc-b", dayEpochDay = 500L, temperatureMilliC = 36_900, measuredAtEpochMillis = 500L, measurementLocationCode = 4),
            BbtReading("hc-c", dayEpochDay = 501L, temperatureMilliC = 36_550, measuredAtEpochMillis = 100L, measurementLocationCode = 10),
        )
        val changed = repo.syncFromHealthConnect(from, to)
        assertEquals(2, changed)
        assertEquals(36_400, repo.getForDate(500L)!!.tempMilliC) // earliest of day 500
        assertEquals("hc-a", repo.getForDate(500L)!!.hcRecordId)
        assertEquals(36_550, repo.getForDate(501L)!!.tempMilliC)
    }

    @Test
    fun sync_isIdempotent_forSameHcRecordId() = runBlocking {
        gateway.bbtReadings = listOf(
            BbtReading("hc-a", 500L, 36_400, 100L, 4),
        )
        assertEquals(1, repo.syncFromHealthConnect(from, to))
        // Re-sync the exact same record → no change (dedup by hc_record_id).
        assertEquals(0, repo.syncFromHealthConnect(from, to))
        assertEquals(1, db.bbtDao().getAll().size)
    }

    @Test
    fun sync_doesNotOverwriteManualEntry() = runBlocking {
        repo.setManualBbt(500L, 36_500)
        gateway.bbtReadings = listOf(BbtReading("hc-x", 500L, 36_999, 100L, 4))
        assertEquals(0, repo.syncFromHealthConnect(from, to)) // manual authoritative
        val row = repo.getForDate(500L)!!
        assertEquals(36_500, row.tempMilliC)
        assertEquals(DataSource.MANUAL.code, row.sourceCode)
    }

    @Test
    fun sync_replacesOlderHcRowWithNewRecord() = runBlocking {
        gateway.bbtReadings = listOf(BbtReading("hc-old", 500L, 36_400, 100L, 4))
        repo.syncFromHealthConnect(from, to)
        // A newer sync for the same day carries a different HC record id → replace in place.
        gateway.bbtReadings = listOf(BbtReading("hc-new", 500L, 36_700, 120L, 4))
        assertEquals(1, repo.syncFromHealthConnect(from, to))
        assertEquals(1, db.bbtDao().getAll().size)
        val row = repo.getForDate(500L)!!
        assertEquals(36_700, row.tempMilliC)
        assertEquals("hc-new", row.hcRecordId)
    }

    @Test
    fun sync_returnsZero_whenBbtNotGranted() = runBlocking {
        gateway.granted = setOf(HcType.SLEEP) // BBT not granted
        gateway.bbtReadings = listOf(BbtReading("hc-a", 500L, 36_400, 100L, 4))
        assertEquals(0, repo.syncFromHealthConnect(from, to))
        assertEquals(0, db.bbtDao().getAll().size)
    }

    @Test
    fun manual_overwritesExistingHcRow_clearingHcRecordId() = runBlocking {
        // An HC row exists for the day; the user then types a value → becomes MANUAL, hc_record_id NULLed
        // (must not trip the hc_record_id UNIQUE index), single row for the day.
        gateway.bbtReadings = listOf(BbtReading("hc-a", 500L, 36_400, 100L, 4))
        repo.syncFromHealthConnect(from, to)
        repo.setManualBbt(500L, 36_650)
        val row = repo.getForDate(500L)!!
        assertEquals(1, db.bbtDao().getAll().size)
        assertEquals(36_650, row.tempMilliC)
        assertEquals(DataSource.MANUAL.code, row.sourceCode)
        assertNull(row.hcRecordId)
    }

    @Test
    fun sync_skipsRecordAlreadyImportedOnADifferentDay() = runBlocking {
        // Import hc-a on day 500.
        gateway.bbtReadings = listOf(BbtReading("hc-a", 500L, 36_400, 100L, 4))
        repo.syncFromHealthConnect(from, to)
        // Same record id re-appears mapped to a DIFFERENT day (e.g. a timezone re-bucket). The idempotent
        // getByHcRecordId check must skip it — otherwise the update/insert would violate the hc_record_id
        // UNIQUE index and throw. No crash, no change.
        gateway.bbtReadings = listOf(BbtReading("hc-a", 501L, 36_400, 100L, 4))
        assertEquals(0, repo.syncFromHealthConnect(from, to))
        assertEquals(1, db.bbtDao().getAll().size)
        assertNull(repo.getForDate(501L)) // not inserted on the new day
    }

    @Test
    fun purgeHealthConnect_removesOnlyHcRows() = runBlocking {
        repo.setManualBbt(500L, 36_500) // manual
        gateway.bbtReadings = listOf(BbtReading("hc-a", 501L, 36_600, 100L, 4))
        repo.syncFromHealthConnect(from, to) // HC row on day 501
        assertEquals(2, db.bbtDao().getAll().size)

        repo.purgeHealthConnect()
        val remaining = db.bbtDao().getAll()
        assertEquals(1, remaining.size)
        assertEquals(DataSource.MANUAL.code, remaining.first().sourceCode)
    }
}
