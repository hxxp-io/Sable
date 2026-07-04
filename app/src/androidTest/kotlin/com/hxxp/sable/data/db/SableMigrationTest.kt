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
     * The FULL 1 → N chain (Part F.6): create at v1 with real data, run the entire migration chain
     * (1→2→3→4) at once, and assert the original row survives all the way through.
     */
    @Test
    fun migrate1To4_fullChain_preservesRows() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (19000, 19005, 500, 500)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            /* validateDroppedTables = */ true,
            *Migrations.ALL_MIGRATIONS,
        )

        db.query("SELECT start_date, end_date FROM periods").use { c ->
            assertTrue("period row must survive the full 1→4 chain", c.moveToFirst())
            assertEquals(19000L, c.getLong(0))
            assertEquals(19005L, c.getLong(1))
        }
        // Both later tables (v3 tracker_logs, v4 weight_logs) are present at the end of the chain.
        db.query("SELECT COUNT(*) FROM tracker_logs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM weight_logs").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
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
