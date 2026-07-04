package com.hxxp.sable

import android.app.Application
import com.hxxp.sable.data.backup.BackupRepository
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.SableDatabaseFactory
import java.io.File
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.CycleRepositoryImpl
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.repository.WeightRepository
import com.hxxp.sable.data.time.SystemTimeProvider
import com.hxxp.sable.data.time.TimeProvider

/**
 * Application entry point. Holds the app-wide singletons with simple manual dependency injection
 * (adequate for the current scope; a DI framework can be introduced later if the graph grows).
 *
 * PRIVACY: no analytics/crash SDK is initialized here or anywhere (CLAUDE.md §B.0/§4). There is no
 * network client. The only heavy singleton is the encrypted database.
 */
class SableApplication : Application() {

    /**
     * The encrypted database. Lazily created on first access.
     *
     * THREADING: first access opens the SQLCipher DB (disk I/O and possibly a migration) and must
     * therefore happen OFF the main thread. Repositories only resolve the DAOs inside IO contexts
     * (see [CycleRepositoryImpl]), so the first touch is naturally off-main. Do not access this
     * property directly from the main thread.
     */
    val database: SableDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SableDatabaseFactory.create(this)
    }

    /** Injectable clock/calendar source (real, system-backed). */
    val timeProvider: TimeProvider = SystemTimeProvider()

    /**
     * The on-device, deterministic, self-correcting period-prediction engine (SCIENCE-FRAMEWORK §1,
     * DATA-INTERCONNECTIONS §3A). Pure — no state, no DB, no clock — so it is a simple shared instance.
     */
    val periodPredictionEngine: com.hxxp.sable.domain.prediction.PeriodPredictionEngine =
        com.hxxp.sable.domain.prediction.PeriodPredictionEngineImpl()

    /**
     * The cycle data gateway. Constructing this is main-thread-safe: it captures the DAOs as lazy
     * providers ([database] is NOT touched here), so the encrypted DB opens only when the repository
     * first reads/writes on an IO dispatcher.
     */
    val cycleRepository: CycleRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CycleRepositoryImpl(
            periodDaoProvider = { database.periodDao() },
            flowLogDaoProvider = { database.flowLogDao() },
            time = timeProvider,
        )
    }

    /** Profile, appearance (theme), and avatar settings — also main-thread-safe (lazy DAO providers). */
    val settingsRepository: SettingsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SettingsRepository(
            userProfileDaoProvider = { database.userProfileDao() },
            avatarDaoProvider = { database.profileAvatarDao() },
            time = timeProvider,
        )
    }

    /**
     * The unified daily-tracker gateway (Tasks 2–4: mood/discharge/sex-drive/symptoms/digestion/stool,
     * activity/tests, fitness). Main-thread-safe to construct — captures [database] as a lazy provider
     * and only touches it inside an IO dispatcher.
     */
    val trackerRepository: TrackerRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        TrackerRepository(
            databaseProvider = { database },
            time = timeProvider,
        )
    }

    /** Body-weight logging (Task 5). Main-thread-safe to construct (lazy DAO provider). */
    val weightRepository: WeightRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        WeightRepository(
            weightDaoProvider = { database.weightDao() },
            time = timeProvider,
        )
    }

    /**
     * User-initiated encrypted backup / restore (Phase 5.3). Main-thread-safe to construct: it
     * captures [database] as a lazy provider and only touches it inside an IO dispatcher.
     */
    val backupRepository: BackupRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BackupRepository(databaseProvider = { database })
    }

    /**
     * Total on-disk size of the encrypted database (main file + its -wal/-shm sidecars), in bytes —
     * for the Storage settings page. A cheap file stat; call OFF the main thread. Does not open the DB.
     */
    fun databaseTotalSizeBytes(): Long {
        val base = getDatabasePath(SableDatabase.DB_FILE_NAME)
        val parent = base.parentFile
        return listOf(
            base,
            File(parent, base.name + "-wal"),
            File(parent, base.name + "-shm"),
        ).filter { it.exists() }.sumOf { it.length() }
    }
}
