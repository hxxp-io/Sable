package com.example.sable

import android.app.Application
import com.example.sable.data.db.SableDatabase
import com.example.sable.data.db.SableDatabaseFactory
import com.example.sable.data.repository.CycleRepository
import com.example.sable.data.repository.CycleRepositoryImpl
import com.example.sable.data.time.SystemTimeProvider
import com.example.sable.data.time.TimeProvider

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
}
