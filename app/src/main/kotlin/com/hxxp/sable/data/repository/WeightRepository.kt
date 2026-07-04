package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.WeightDao
import com.hxxp.sable.data.db.entity.WeightLogEntity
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

/**
 * The gateway for body-weight logging (Task 5). Weight is stored canonically in whole grams
 * ([WeightLogEntity.weightGrams]) inside the SQLCipher-encrypted DB (Part E); unit conversion for
 * display is a UI concern (see WeightUnit). One measurement per day: [setWeight] upserts, so re-logging
 * today just corrects the value rather than piling up rows.
 *
 * DESIGN (matches [SettingsRepository]/[CycleRepositoryImpl]): the DAO is a LAZY PROVIDER resolved only
 * inside [io], so the encrypted DB never opens on the main thread; a write [Mutex] serialises the
 * check-then-write upsert so two rapid saves for the same day can't both insert and hit the unique index.
 */
class WeightRepository(
    private val weightDaoProvider: () -> WeightDao,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    private val writeMutex = Mutex()

    /** All weight logs, oldest→newest — the series the chart and trend stats consume. Reactive. */
    fun observeAll(): Flow<List<WeightLogEntity>> =
        flow { emitAll(weightDaoProvider().observeAll()) }.flowOn(io)

    suspend fun getForDate(epochDay: Long): WeightLogEntity? = withContext(io) {
        weightDaoProvider().getForDate(epochDay)
    }

    /**
     * Record [grams] as the weight for [epochDay], replacing any existing entry for that day (upsert),
     * preserving the original created_at. Serialised via [writeMutex] to avoid a duplicate-insert race.
     */
    suspend fun setWeight(epochDay: Long, grams: Int) = writeMutex.withLock {
        withContext(io) {
            val dao = weightDaoProvider()
            val now = time.nowEpochMillis()
            val existing = dao.getForDate(epochDay)
            if (existing == null) {
                dao.insert(WeightLogEntity(date = epochDay, weightGrams = grams, createdAt = now, updatedAt = now))
            } else {
                dao.update(existing.copy(weightGrams = grams, updatedAt = now))
            }
        }
    }

    suspend fun deleteForDate(epochDay: Long) = writeMutex.withLock {
        withContext(io) { weightDaoProvider().deleteForDate(epochDay) }
    }
}
