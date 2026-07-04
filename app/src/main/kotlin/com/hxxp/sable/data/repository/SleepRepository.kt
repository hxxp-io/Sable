package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.SleepDao
import com.hxxp.sable.data.db.entity.DataSource
import com.hxxp.sable.data.db.entity.SleepSessionEntity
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
 * Sleep-session ingest (Task 7): opt-in, read-only, foreground reads from Health Connect (phone sensors
 * or any third-party provider). No manual entry — sleep is sensor/provider-sourced.
 *
 * DESIGN (matches [WeightRepository]/[BbtRepository]): lazy DAO provider resolved only inside [io]; a
 * write [Mutex] serialises the ingest. Dedup is by Health Connect `Metadata.id` (the `hc_record_id`
 * UNIQUE index + IGNORE insert), so re-syncing an overlapping window never duplicates a session.
 *
 * NOTE: ingest is import-once — a session already stored (same `Metadata.id`) is IGNOREd, so if a
 * provider later EDITS that session in Health Connect the change is not re-pulled. Sleep sessions are
 * treated as immutable historical facts; this is deliberate (and keeps ingest idempotent/cheap).
 */
class SleepRepository(
    private val sleepDaoProvider: () -> SleepDao,
    private val gateway: HealthConnectGateway,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    private val writeMutex = Mutex()

    /** All sessions oldest→newest. Reactive. */
    fun observeAll(): Flow<List<SleepSessionEntity>> =
        flow { emitAll(sleepDaoProvider().observeAll()) }.flowOn(io)

    /**
     * Ingest sleep sessions from Health Connect in [from]..[to] (explicit, foreground, user-triggered).
     * No-op returning 0 if SLEEP isn't granted. Deduped by hc_record_id. Returns the number of NEW
     * sessions inserted (duplicates are ignored).
     */
    suspend fun syncFromHealthConnect(from: Instant, to: Instant): Int = writeMutex.withLock {
        withContext(io) {
            if (HcType.SLEEP !in gateway.grantedReadTypes()) return@withContext 0
            val dao = sleepDaoProvider()
            val now = time.nowEpochMillis()
            var inserted = 0
            for (r in gateway.readSleepSessions(from, to)) {
                val rowId = dao.insertIgnore(
                    SleepSessionEntity(
                        startAt = r.startEpochSecond,
                        endAt = r.endEpochSecond,
                        durationSeconds = r.durationSeconds,
                        sourceCode = DataSource.HEALTH_CONNECT.code,
                        hcRecordId = r.hcRecordId,
                        startZoneOffsetSeconds = r.startZoneOffsetSeconds,
                        endZoneOffsetSeconds = r.endZoneOffsetSeconds,
                        awakeSeconds = r.awakeSeconds,
                        lightSeconds = r.lightSeconds,
                        deepSeconds = r.deepSeconds,
                        remSeconds = r.remSeconds,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                if (rowId != -1L) inserted++ // -1 = IGNOREd duplicate hc_record_id
            }
            inserted
        }
    }

    /** Opt-out purge: remove only Health-Connect-sourced sessions. */
    suspend fun purgeHealthConnect() = writeMutex.withLock {
        withContext(io) { sleepDaoProvider().deleteBySource(DataSource.HEALTH_CONNECT.code) }
    }
}
