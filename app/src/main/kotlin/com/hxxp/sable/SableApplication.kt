package com.hxxp.sable

import android.app.Application
import androidx.room.withTransaction
import com.hxxp.sable.data.backup.BackupRepository
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.SableDatabaseFactory
import java.io.File
import com.hxxp.sable.data.health.HealthConnectClientGateway
import com.hxxp.sable.data.health.HealthConnectGateway
import com.hxxp.sable.data.repository.BbtRepository
import com.hxxp.sable.data.repository.ContraceptionRepository
import com.hxxp.sable.data.repository.CycleRepository
import com.hxxp.sable.data.repository.CycleRepositoryImpl
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.repository.SleepRepository
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.repository.TransactionRunner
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
    private val databaseDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SableDatabaseFactory.create(this)
    }
    val database: SableDatabase by databaseDelegate

    /**
     * Closes the database ONLY if it has actually been opened.
     *
     * Deliberately not `database.close()`: touching the lazy property would OPEN the encrypted DB
     * (and run migrations) purely in order to close it again — and on a device whose key material is
     * unrecoverable that open THROWS. Used by the true-delete flow, which must not resurrect the very
     * database it is about to destroy.
     */
    fun closeDatabaseIfOpen() {
        if (databaseDelegate.isInitialized()) runCatching { database.close() }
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
            transactions = object : TransactionRunner {
                // Called only inside the repository's IO context, so the DB still never opens on main.
                override suspend fun <R> run(block: suspend () -> R): R = database.withTransaction { block() }
            },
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

    /** Birth control history. Main-thread-safe to construct (lazy database provider). */
    val contraceptionRepository: ContraceptionRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ContraceptionRepository(
            databaseProvider = { database },
            settings = settingsRepository,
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
     * The Health Connect gateway (Tasks 6/7) — the only object touching androidx.health.connect. Reads
     * are opt-in, read-only, and foreground-only (§B.1). Constructing it does no I/O; it resolves the
     * client lazily on first use. Uses the application context (no Activity leak).
     */
    val healthConnectGateway: HealthConnectGateway by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        HealthConnectClientGateway(appContext = this)
    }

    /** Basal body-temperature logging: manual entry + opt-in HC ingest (Task 6). */
    val bbtRepository: BbtRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BbtRepository(
            bbtDaoProvider = { database.bbtDao() },
            gateway = healthConnectGateway,
            time = timeProvider,
        )
    }

    /** Sleep-session ingest from Health Connect (Task 7). */
    val sleepRepository: SleepRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SleepRepository(
            sleepDaoProvider = { database.sleepDao() },
            gateway = healthConnectGateway,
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
