package com.hxxp.sable.data.db.migration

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
 * PROCESS for the next migration (N→N+1): bump SableDatabase.VERSION and change the entities; build
 * once so Room regenerates app/schemas/…/{N+1}.json (COMMIT it); write MIGRATION_N_Np1 so its SQL
 * matches that schema exactly (runMigrationsAndValidate fails loudly otherwise); register it in
 * [ALL_MIGRATIONS]; add a MigrationTestHelper survival test.
 */
object Migrations {

    /**
     * v1 → v2 (Settings & Theming). PURELY ADDITIVE — no data is read, moved, or dropped, so every
     * existing row survives untouched (Part F). SQL matches Room's generated 2.json exactly (see
     * app/schemas/…/2.json); `runMigrationsAndValidate` in the survival test fails loudly on any drift.
     *   • user_profile: 4 new nullable columns (display_name, theme_id, dark_mode_code, dynamic_color_enabled).
     *     ALTER TABLE ADD COLUMN appends physically; Room validates by column NAME, not order, so this matches.
     *   • profile_avatar: new singleton table for the optional (encrypted) profile picture.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `display_name` TEXT")
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `theme_id` TEXT")
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `dark_mode_code` INTEGER")
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `dynamic_color_enabled` INTEGER")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `profile_avatar` " +
                    "(`id` INTEGER NOT NULL, `image` BLOB, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
        }
    }

    /**
     * v2 → v3 (Daily trackers, Tasks 2–4). PURELY ADDITIVE — creates the new `tracker_logs` table and
     * its two indices; no existing table is read, altered, or dropped, so every prior row survives
     * untouched (Part F). SQL is copied VERBATIM from Room's generated 3.json (`${TABLE_NAME}` expanded
     * to the literal name); `runMigrationsAndValidate` in the survival test fails loudly on any drift.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `tracker_logs` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `log_date` INTEGER NOT NULL, " +
                    "`category_code` INTEGER NOT NULL, `option_code` INTEGER NOT NULL, " +
                    "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_tracker_logs_log_date_category_code_option_code` " +
                    "ON `tracker_logs` (`log_date`, `category_code`, `option_code`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_tracker_logs_log_date` ON `tracker_logs` (`log_date`)",
            )
        }
    }

    /**
     * v3 → v4 (Weight tracking, Task 5). PURELY ADDITIVE — creates the new `weight_logs` table + its
     * unique index and adds one nullable column to `user_profile`; no existing table is read or dropped,
     * so every prior row survives untouched (Part F). SQL copied VERBATIM from Room's generated 4.json;
     * `runMigrationsAndValidate` in the survival test fails loudly on any drift. `ALTER TABLE ADD COLUMN`
     * appends physically; Room validates columns by NAME, not order, so this matches the entity.
     */
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `weight_logs` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `log_date` INTEGER NOT NULL, " +
                    "`weight_grams` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_weight_logs_log_date` ON `weight_logs` (`log_date`)",
            )
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `weight_unit_code` INTEGER")
        }
    }

    /**
     * v4 → v5 (Health Connect BBT + sleep, Tasks 6/7). PURELY ADDITIVE — creates two new tables + their
     * indices and adds two nullable columns to `user_profile`; no existing table is read or dropped, so
     * every prior row survives untouched (Part F). SQL copied VERBATIM from Room's generated 5.json;
     * `runMigrationsAndValidate` in the survival test fails loudly on any drift. Both hc_record_id unique
     * indexes rely on SQLite treating NULLs as DISTINCT, so manual (null-id) rows are never blocked.
     */
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `bbt_logs` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `log_date` INTEGER NOT NULL, " +
                    "`temp_milli_c` INTEGER NOT NULL, `source_code` INTEGER NOT NULL, `hc_record_id` TEXT, " +
                    "`measured_at` INTEGER, `measurement_location_code` INTEGER, " +
                    "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bbt_logs_log_date` ON `bbt_logs` (`log_date`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bbt_logs_hc_record_id` ON `bbt_logs` (`hc_record_id`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sleep_sessions` " +
                    "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `start_at` INTEGER NOT NULL, " +
                    "`end_at` INTEGER NOT NULL, `duration_seconds` INTEGER NOT NULL, `source_code` INTEGER NOT NULL, " +
                    "`hc_record_id` TEXT, `start_zone_offset_seconds` INTEGER, `end_zone_offset_seconds` INTEGER, " +
                    "`awake_seconds` INTEGER, `light_seconds` INTEGER, `deep_seconds` INTEGER, `rem_seconds` INTEGER, " +
                    "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_sleep_sessions_hc_record_id` ON `sleep_sessions` (`hc_record_id`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_sleep_sessions_start_at` ON `sleep_sessions` (`start_at`)",
            )

            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `temp_unit_code` INTEGER")
            db.execSQL("ALTER TABLE `user_profile` ADD COLUMN `health_connect_enabled` INTEGER")
        }
    }

    /** All migrations, applied by [com.hxxp.sable.data.db.SableDatabaseFactory]. Chain 1→N must be complete. */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
    )
}
