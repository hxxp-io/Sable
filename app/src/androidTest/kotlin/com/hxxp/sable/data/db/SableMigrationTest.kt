package com.hxxp.sable.data.db

import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.data.db.migration.Migrations
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom

/**
 * Migration harness (Part F.6). Runs on a device/emulator (Keystore + native SQLCipher required) and
 * exercises migrations on an ENCRYPTED (SQLCipher) test DB — proving both that the schema validates
 * and that existing rows SURVIVE each step (and the full 1→N chain).
 */
@RunWith(AndroidJUnit4::class)
class SableMigrationTest {

    private val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SableDatabase::class.java.canonicalName!!,
        SupportOpenHelperFactory(passphrase.copyOf()),
    )

    @Test
    fun createV1EncryptedSchema_validates() {
        // Creates the DB at v1 from the committed schema JSON and validates it — encrypted.
        helper.createDatabase(TEST_DB, 1).close()
    }

    /**
     * v1 → v2 (Settings & Theming). Seeds real rows at v1, runs [Migrations.MIGRATION_1_2], and asserts
     * every row SURVIVES intact and the new schema (added columns + profile_avatar table) is present.
     * `runMigrationsAndValidate` also fails if the migration SQL doesn't match Room's generated v2 schema.
     * At v2 this single step IS the full 1→N chain.
     */
    @Test
    fun migrate1To2_preservesRows_andAddsSettingsSchema() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (20000, 20004, 1000, 1000)",
            )
            execSQL(
                "INSERT INTO user_profile (id, birth_year, contraception_type_code, created_at, updated_at) " +
                    "VALUES (1, 1990, 2, 1000, 1000)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            /* validateDroppedTables = */ true,
            Migrations.MIGRATION_1_2,
        )

        // The period row survives untouched.
        db.query("SELECT start_date, end_date FROM periods").use { c ->
            assertTrue("period row must survive the migration", c.moveToFirst())
            assertEquals(20000L, c.getLong(0))
            assertEquals(20004L, c.getLong(1))
        }

        // The profile survives, its original columns intact, and the 4 new columns exist and are null.
        db.query(
            "SELECT birth_year, contraception_type_code, display_name, theme_id, " +
                "dark_mode_code, dynamic_color_enabled FROM user_profile WHERE id = 1",
        ).use { c ->
            assertTrue("profile row must survive the migration", c.moveToFirst())
            assertEquals(1990, c.getInt(0))
            assertEquals(2, c.getInt(1))
            assertTrue("display_name is a new nullable column", c.isNull(2))
            assertTrue("theme_id is a new nullable column", c.isNull(3))
            assertTrue("dark_mode_code is a new nullable column", c.isNull(4))
            assertTrue("dynamic_color_enabled is a new nullable column", c.isNull(5))
        }

        // The new profile_avatar table exists and is empty (querying it would throw if it didn't exist).
        db.query("SELECT COUNT(*) FROM profile_avatar").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    /**
     * v2 → v3 (Daily trackers). Seeds real rows at v2, runs [Migrations.MIGRATION_2_3], and asserts the
     * pre-existing rows SURVIVE and the new `tracker_logs` table exists with its unique index enforced.
     * `runMigrationsAndValidate` also fails if the migration SQL drifts from Room's generated v3 schema.
     */
    @Test
    fun migrate2To3_preservesRows_andAddsTrackerLogsTable() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (20000, 20004, 1000, 1000)",
            )
            execSQL(
                "INSERT INTO user_profile (id, birth_year, display_name, theme_id, created_at, updated_at) " +
                    "VALUES (1, 1990, 'Sam', 'forest', 1000, 1000)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            /* validateDroppedTables = */ true,
            Migrations.MIGRATION_2_3,
        )

        // The pre-existing period + profile rows survive untouched.
        db.query("SELECT start_date, end_date FROM periods").use { c ->
            assertTrue("period row must survive the migration", c.moveToFirst())
            assertEquals(20000L, c.getLong(0))
            assertEquals(20004L, c.getLong(1))
        }
        db.query("SELECT display_name, theme_id FROM user_profile WHERE id = 1").use { c ->
            assertTrue("profile row must survive the migration", c.moveToFirst())
            assertEquals("Sam", c.getString(0))
            assertEquals("forest", c.getString(1))
        }

        // The new tracker_logs table exists and is empty…
        db.query("SELECT COUNT(*) FROM tracker_logs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        // …and its unique index (date, category, option) is enforced: a duplicate must be rejected.
        db.execSQL(
            "INSERT INTO tracker_logs (log_date, category_code, option_code, created_at, updated_at) " +
                "VALUES (20000, 1, 1, 1000, 1000)",
        )
        var duplicateRejected = false
        try {
            db.execSQL(
                "INSERT INTO tracker_logs (log_date, category_code, option_code, created_at, updated_at) " +
                    "VALUES (20000, 1, 1, 1001, 1001)",
            )
        } catch (e: Exception) {
            duplicateRejected = true
        }
        assertTrue("unique index on (log_date, category_code, option_code) must reject duplicates", duplicateRejected)
        db.close()
    }

    /**
     * v3 → v4 (Weight tracking). Seeds real rows at v3 (including a tracker_log so we prove the v3 table
     * carries through), runs [Migrations.MIGRATION_3_4], and asserts rows SURVIVE, the new `weight_logs`
     * table exists with its unique index enforced, and the new `user_profile.weight_unit_code` column is
     * present and nullable.
     */
    @Test
    fun migrate3To4_preservesRows_andAddsWeightSchema() {
        helper.createDatabase(TEST_DB, 3).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (20000, 20004, 1000, 1000)",
            )
            execSQL(
                "INSERT INTO user_profile (id, birth_year, created_at, updated_at) VALUES (1, 1990, 1000, 1000)",
            )
            execSQL(
                "INSERT INTO tracker_logs (log_date, category_code, option_code, created_at, updated_at) " +
                    "VALUES (20000, 1, 1, 1000, 1000)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            /* validateDroppedTables = */ true,
            Migrations.MIGRATION_3_4,
        )

        // Pre-existing rows survive.
        db.query("SELECT start_date FROM periods").use { c ->
            assertTrue("period row must survive the migration", c.moveToFirst())
            assertEquals(20000L, c.getLong(0))
        }
        db.query("SELECT COUNT(*) FROM tracker_logs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        // New nullable profile column exists and is null for the pre-existing row.
        db.query("SELECT weight_unit_code FROM user_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue("weight_unit_code is a new nullable column", c.isNull(0))
        }
        // New weight_logs table exists, empty, unique index enforced.
        db.query("SELECT COUNT(*) FROM weight_logs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.execSQL("INSERT INTO weight_logs (log_date, weight_grams, created_at, updated_at) VALUES (20000, 70000, 1, 1)")
        var duplicateRejected = false
        try {
            db.execSQL("INSERT INTO weight_logs (log_date, weight_grams, created_at, updated_at) VALUES (20000, 71000, 2, 2)")
        } catch (e: Exception) {
            duplicateRejected = true
        }
        assertTrue("unique index on weight_logs.log_date must reject duplicates", duplicateRejected)
        db.close()
    }

    /**
     * v4 → v5 (Health Connect BBT + sleep). Seeds v4 rows (incl. weight to prove the v4 table carries
     * through), runs [Migrations.MIGRATION_4_5], and asserts rows SURVIVE, the two new tables exist, the
     * two new profile columns are present + nullable, AND the nullable-UNIQUE hc_record_id index behaves:
     * two NULL ids coexist (manual rows) but two equal non-null ids are rejected (idempotent re-import).
     */
    @Test
    fun migrate4To5_preservesRows_andAddsHealthSchema() {
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL("INSERT INTO periods (start_date, end_date, created_at, updated_at) VALUES (20000, 20004, 1000, 1000)")
            execSQL("INSERT INTO user_profile (id, birth_year, created_at, updated_at) VALUES (1, 1990, 1000, 1000)")
            execSQL("INSERT INTO weight_logs (log_date, weight_grams, created_at, updated_at) VALUES (20000, 65000, 1000, 1000)")
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            5,
            /* validateDroppedTables = */ true,
            Migrations.MIGRATION_4_5,
        )

        // Pre-existing rows survive.
        db.query("SELECT start_date FROM periods").use { c ->
            assertTrue("period row must survive", c.moveToFirst()); assertEquals(20000L, c.getLong(0))
        }
        db.query("SELECT weight_grams FROM weight_logs").use { c ->
            assertTrue("weight row must survive", c.moveToFirst()); assertEquals(65000L, c.getLong(0))
        }
        // New nullable profile columns exist and are null for the pre-existing row.
        db.query("SELECT temp_unit_code, health_connect_enabled FROM user_profile WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue("temp_unit_code is new + nullable", c.isNull(0))
            assertTrue("health_connect_enabled is new + nullable", c.isNull(1))
        }
        // New tables exist and are empty.
        db.query("SELECT COUNT(*) FROM bbt_logs").use { c -> assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM sleep_sessions").use { c -> assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0)) }

        // Nullable-unique index: two MANUAL rows (null hc_record_id) on different days BOTH succeed…
        db.execSQL("INSERT INTO bbt_logs (log_date, temp_milli_c, source_code, created_at, updated_at) VALUES (20000, 36500, 1, 1, 1)")
        db.execSQL("INSERT INTO bbt_logs (log_date, temp_milli_c, source_code, created_at, updated_at) VALUES (20001, 36600, 1, 1, 1)")
        // …but two rows with the SAME non-null hc_record_id are rejected (idempotent HC re-import).
        db.execSQL("INSERT INTO bbt_logs (log_date, temp_milli_c, source_code, hc_record_id, created_at, updated_at) VALUES (20002, 36700, 2, 'hc-1', 1, 1)")
        var bbtDupRejected = false
        try {
            db.execSQL("INSERT INTO bbt_logs (log_date, temp_milli_c, source_code, hc_record_id, created_at, updated_at) VALUES (20003, 36800, 2, 'hc-1', 1, 1)")
        } catch (e: Exception) { bbtDupRejected = true }
        assertTrue("duplicate non-null bbt hc_record_id must be rejected", bbtDupRejected)

        // Same guarantee for sleep_sessions.
        db.execSQL("INSERT INTO sleep_sessions (start_at, end_at, duration_seconds, source_code, hc_record_id, created_at, updated_at) VALUES (100, 200, 100, 2, 'sleep-1', 1, 1)")
        var sleepDupRejected = false
        try {
            db.execSQL("INSERT INTO sleep_sessions (start_at, end_at, duration_seconds, source_code, hc_record_id, created_at, updated_at) VALUES (300, 400, 100, 2, 'sleep-1', 1, 1)")
        } catch (e: Exception) { sleepDupRejected = true }
        assertTrue("duplicate non-null sleep hc_record_id must be rejected", sleepDupRejected)
        db.close()
    }

    /**
     * The FULL 1 → N chain (Part F.6): create at v1 with real data, run the entire migration chain
     * (1→2→3→4→5) at once, and assert the original row survives all the way through.
     */
    @Test
    fun migrate5To6_keepsEveryRow_andTurnsTheSavedMethodIntoAnUndatedEntry() {
        val expected = mapOf("NULL" to null, "1" to null, "2" to 2, "6" to 6, "99" to 99)
        for ((code, method) in expected) {
            val name = "$TEST_DB-$code"
            helper.createDatabase(name, 5).apply {
                execSQL("INSERT INTO periods (start_date, end_date, created_at, updated_at) VALUES (20000, 20004, 1000, 1000)")
                execSQL(
                    "INSERT INTO tracker_logs (log_date, category_code, option_code, created_at, updated_at) " +
                        "VALUES (20001, 1, 2, 1000, 1000)",
                )
                execSQL(
                    "INSERT INTO user_profile (id, birth_year, contraception_type_code, display_name, created_at, updated_at) " +
                        "VALUES (1, 1990, $code, 'Sam', 1000, 2000)",
                )
                close()
            }

            val db = helper.runMigrationsAndValidate(name, 6, true, Migrations.MIGRATION_5_6)

            db.query("SELECT start_date, end_date FROM periods").use { c ->
                assertTrue("period row must survive", c.moveToFirst())
                assertEquals(20000L, c.getLong(0))
                assertEquals(20004L, c.getLong(1))
            }
            db.query("SELECT log_date, option_code FROM tracker_logs").use { c ->
                assertTrue("tracker row must survive", c.moveToFirst())
                assertEquals(20001L, c.getLong(0))
                assertEquals(2, c.getInt(1))
            }
            db.query("SELECT birth_year, contraception_type_code, display_name FROM user_profile").use { c ->
                assertTrue("profile row must survive", c.moveToFirst())
                assertEquals(1990, c.getInt(0))
                assertEquals(code, if (c.isNull(1)) "NULL" else c.getString(1))
                assertEquals("Sam", c.getString(2))
            }
            db.query("SELECT method_code, schedule_code, start_date, end_date FROM contraception_uses").use { c ->
                assertEquals("entries for code $code", if (method == null) 0 else 1, c.count)
                if (method != null) {
                    c.moveToFirst()
                    assertEquals(method, c.getInt(0))
                    for (i in 1..3) assertTrue("Sable was never told this, so it must stay unknown", c.isNull(i))
                }
            }
            db.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
        }
    }

    @Test
    fun migrate1To6_fullChain_preservesRows() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (19000, 19005, 500, 500)",
            )
            execSQL(
                "INSERT INTO user_profile (id, birth_year, contraception_type_code, created_at, updated_at) " +
                    "VALUES (1, 1990, 5, 500, 500)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            6,
            /* validateDroppedTables = */ true,
            *Migrations.ALL_MIGRATIONS,
        )

        db.query("SELECT start_date, end_date FROM periods").use { c ->
            assertTrue("period row must survive the full 1→6 chain", c.moveToFirst())
            assertEquals(19000L, c.getLong(0))
            assertEquals(19005L, c.getLong(1))
        }
        // The later tables (v3 tracker_logs, v4 weight_logs, v5 bbt_logs + sleep_sessions) all exist.
        for (table in listOf("tracker_logs", "weight_logs", "bbt_logs", "sleep_sessions")) {
            db.query("SELECT COUNT(*) FROM $table").use { c ->
                assertTrue("$table must exist at end of chain", c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        }
        db.query("SELECT method_code FROM contraception_uses").use { c ->
            assertTrue("the method chosen at v1 must reach v6", c.moveToFirst())
            assertEquals(5, c.getInt(0))
        }
        db.close()
    }

    companion object {
        private const val TEST_DB = "sable-migration-test.db"

        // Referenced so the Migration import is meaningful even if the array is edited; harmless.
        @Suppress("unused")
        private val allMigrations: Array<Migration> = Migrations.ALL_MIGRATIONS

        init {
            // Load the SQLCipher native library once before any factory opens a DB.
            System.loadLibrary("sqlcipher")
        }
    }
}
