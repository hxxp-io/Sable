package com.example.sable.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The single registry of Room migrations for Sable (Part F.3).
 *
 * RULES (hard, Part F):
 *  • Every schema change bumps SableDatabase.VERSION and adds an explicit Migration here.
 *  • Migrations are forward-only and additive-preferred (add nullable columns / new tables rather
 *    than destructively reshaping). If data must be transformed, do it INSIDE the migration.
 *  • `fallbackToDestructiveMigration()` (and variants) are BANNED — see SableDatabaseFactory, which
 *    deliberately never calls them, even in debug.
 *  • No migration is "done" until a MigrationTestHelper test proves rows SURVIVE the step, on an
 *    encrypted (SQLCipher) test DB (Part F.6).
 *
 * [ALL_MIGRATIONS] is empty at VERSION 1 (nothing to migrate from yet). When the first schema
 * change lands, add the migration below and register it here, then add its survival test.
 */
object Migrations {

    /** All migrations, applied by [com.example.sable.data.db.SableDatabaseFactory]. */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        // e.g. MIGRATION_1_2,   // <-- register each new migration here (chain 1→N must be complete)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // TEMPLATE for the first real migration (additive example). This is COMMENTED OUT because there
    // is no v2 yet; it documents the exact, tested pattern to follow. When adding a table/column:
    //   1. Bump SableDatabase.VERSION to 2 and change the entity/schema.
    //   2. Build once so Room regenerates app/schemas/…/2.json (commit it).
    //   3. Uncomment/author the migration so its SQL matches Room's generated schema EXACTLY
    //      (runMigrationsAndValidate will fail loudly if it doesn't — that's the safety check).
    //   4. Register it in ALL_MIGRATIONS above.
    //   5. Add a MigrationTestHelper test (see androidTest MigrationTest) that seeds rows at v1 and
    //      asserts they survive to v2.
    // ─────────────────────────────────────────────────────────────────────────
    /*
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Example additive change: add an optional new table (no data loss).
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `cycle_notes` (
                    `id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                    `note_date` INTEGER NOT NULL,
                    `note` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_cycle_notes_note_date` " +
                    "ON `cycle_notes` (`note_date`)",
            )
        }
    }
    */

    // Referenced only to keep the import meaningful for the template above; no-op at v1.
    @Suppress("unused")
    private fun noOp(db: SupportSQLiteDatabase) = Unit
}
