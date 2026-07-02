package com.example.sable

import android.app.Application
import com.example.sable.data.db.SableDatabase
import com.example.sable.data.db.SableDatabaseFactory

/**
 * Application entry point. Holds the app-wide singletons with simple manual dependency injection
 * (adequate for the Phase-1 foundation; a DI framework can be introduced later if the graph grows).
 *
 * PRIVACY: no analytics/crash SDK is initialized here or anywhere (CLAUDE.md §B.0/§4). There is no
 * network client. The only heavy singleton is the encrypted database.
 */
class SableApplication : Application() {

    /**
     * The encrypted database. Lazily created on first access.
     *
     * THREADING: first access opens the SQLCipher DB (disk I/O and possibly a migration) and must
     * therefore happen OFF the main thread. Repositories perform all DB work on an IO dispatcher, so
     * the first touch is naturally off-main. Do not access this from the main thread during startup.
     */
    val database: SableDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SableDatabaseFactory.create(this)
    }
}
