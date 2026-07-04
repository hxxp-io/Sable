package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.BbtDao
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.DataSource
import com.hxxp.sable.data.health.HcType
import com.hxxp.sable.data.health.HealthConnectGateway
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Basal body-temperature logging (Task 6): manual entry AND opt-in, read-only, foreground ingest from
 * Health Connect. Temperature is canonical milli-Celsius (see [BbtLogEntity]); one row per day.
 *
 * DESIGN (matches [WeightRepository]): the DAO is a lazy provider resolved only inside [io]; a write
 * [Mutex] serialises every mutation (manual upsert and the multi-step HC merge) so they cannot interleave.
 *
 * MERGE PRECEDENCE [JUDGMENT — product decision, documented so an HC re-sync never clobbers a typed value]:
 *   1. A MANUAL row for a day is authoritative — HC never overwrites it.
 *   2. An HC record already imported (same [BbtReading.hcRecordId]) is skipped — idempotent re-sync.
 *   3. Otherwise the earliest reading of the day (the basal/waking temperature) is used, replacing an
 *      older HC row in place or inserting a new one.
 */
class BbtRepository(
    private val bbtDaoProvider: () -> BbtDao,
    private val gateway: HealthConnectGateway,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    private val writeMutex = Mutex()

    /** All BBT logs oldest→newest — the series a chart/trend consumes. Reactive. */
    fun observeAll(): Flow<List<BbtLogEntity>> =
        flow { emitAll(bbtDaoProvider().observeAll()) }.flowOn(io)

    suspend fun getForDate(epochDay: Long): BbtLogEntity? = withContext(io) {
        bbtDaoProvider().getForDate(epochDay)
    }

    /**
     * Record a MANUALLY-entered BBT for [epochDay] (canonical milli-Celsius). Overwrites any existing
     * entry for that day (manual is authoritative), clearing any HC provenance; preserves created_at.
     */
    suspend fun setManualBbt(epochDay: Long, tempMilliC: Int, measurementLocationCode: Int? = null) =
        writeMutex.withLock {
            withContext(io) {
                val dao = bbtDaoProvider()
                val now = time.nowEpochMillis()
                val existing = dao.getForDate(epochDay)
                if (existing == null) {
                    dao.insert(
                        BbtLogEntity(
                            date = epochDay,
                            tempMilliC = tempMilliC,
                            sourceCode = DataSource.MANUAL.code,
                            hcRecordId = null,
                            measuredAt = null,
                            measurementLocationCode = measurementLocationCode,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                } else {
                    dao.update(
                        existing.copy(
                            tempMilliC = tempMilliC,
                            sourceCode = DataSource.MANUAL.code,
                            hcRecordId = null,
                            measuredAt = null,
                            measurementLocationCode = measurementLocationCode,
                            updatedAt = now,
                        ),
                    )
                }
            }
        }

    suspend fun deleteForDate(epochDay: Long) = writeMutex.withLock {
        withContext(io) { bbtDaoProvider().deleteForDate(epochDay) }
    }

    /**
     * Ingest BBT readings from Health Connect in [from]..[to] (an explicit, foreground, user-triggered
     * sync — never a background job). No-op returning 0 if BBT isn't granted. Applies the merge precedence
     * above. Returns the number of days inserted or updated.
     */
    suspend fun syncFromHealthConnect(from: Instant, to: Instant): Int = writeMutex.withLock {
        withContext(io) {
            if (HcType.BBT !in gateway.grantedReadTypes()) return@withContext 0
            val dao = bbtDaoProvider()
            val now = time.nowEpochMillis()

            // One reading per local day: the earliest (waking/basal) measurement.
            val earliestPerDay = gateway.readBasalBodyTemperatures(from, to)
                .groupBy { it.dayEpochDay }
                .mapValues { (_, readings) -> readings.minByOrNull { it.measuredAtEpochMillis }!! }

            var changed = 0
            for ((day, reading) in earliestPerDay) {
                if (dao.getByHcRecordId(reading.hcRecordId) != null) continue // idempotent
                val existing = dao.getForDate(day)
                when {
                    existing == null -> {
                        dao.insert(
                            BbtLogEntity(
                                date = day,
                                tempMilliC = reading.temperatureMilliC,
                                sourceCode = DataSource.HEALTH_CONNECT.code,
                                hcRecordId = reading.hcRecordId,
                                measuredAt = reading.measuredAtEpochMillis,
                                measurementLocationCode = reading.measurementLocationCode,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                        changed++
                    }
                    existing.sourceCode == DataSource.MANUAL.code -> Unit // manual authoritative — keep
                    else -> {
                        dao.update(
                            existing.copy(
                                tempMilliC = reading.temperatureMilliC,
                                sourceCode = DataSource.HEALTH_CONNECT.code,
                                hcRecordId = reading.hcRecordId,
                                measuredAt = reading.measuredAtEpochMillis,
                                measurementLocationCode = reading.measurementLocationCode,
                                updatedAt = now,
                            ),
                        )
                        changed++
                    }
                }
            }
            changed
        }
    }

    /** Opt-out purge: remove only the Health-Connect-sourced rows (manual entries are kept). */
    suspend fun purgeHealthConnect() = writeMutex.withLock {
        withContext(io) { bbtDaoProvider().deleteBySource(DataSource.HEALTH_CONNECT.code) }
    }
}
