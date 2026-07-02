package com.example.sable.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom

/**
 * Migration harness (Part F.6). Runs on a device/emulator (Keystore + native SQLCipher required).
 *
 * At schema VERSION 1 there is no migration to exercise yet, so this asserts the committed v1 schema
 * JSON is valid and an ENCRYPTED v1 DB can be created against it (via SQLCipher's
 * SupportOpenHelperFactory as the openFactory). When the first schema change lands, add a
 * migrate-and-survive test following the template at the bottom.
 *
 * NOTE: MigrationTestHelper constructor overloads have varied across Room versions; this uses the
 * (Instrumentation, databaseClassName, openFactory) form verified for the current Room line. If the
 * signature differs in your Room build, adjust accordingly.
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

    companion object {
        private const val TEST_DB = "sable-migration-test.db"

        init {
            // Load the SQLCipher native library once before any factory opens a DB.
            System.loadLibrary("sqlcipher")
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TEMPLATE — the first real migration's survival test (Part F.6). Uncomment and adapt when
    // SableDatabase.VERSION becomes 2 and Migrations.MIGRATION_1_2 exists.
    //
    // Note: the current net.zetetic:sqlcipher-android SupportOpenHelperFactory RETAINS the passphrase
    // (it does not auto-zero it — unlike the old android-database-sqlcipher SupportFactory), so
    // opening the DB more than once with the same Rule factory (createDatabase at v1, then
    // runMigrationsAndValidate to v2) reuses the same key with no clearPassphrase workaround needed.
    // Confirm this behaviour against your exact sqlcipher-android version at build time.
    // ─────────────────────────────────────────────────────────────────────────
    /*
    @Test
    fun migrate1To2_preservesRows() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO periods (start_date, end_date, created_at, updated_at) " +
                    "VALUES (20000, 20004, 1000, 1000)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 2, /* validateDroppedTables = */ true, Migrations.MIGRATION_1_2,
        )
        db.query("SELECT start_date, end_date FROM periods").use { c ->
            org.junit.Assert.assertTrue("row must survive the migration", c.moveToFirst())
            org.junit.Assert.assertEquals(20000L, c.getLong(0))
            org.junit.Assert.assertEquals(20004L, c.getLong(1))
        }
    }
    */
}
