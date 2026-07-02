package com.example.sable.data.crypto

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sable.data.db.SableDatabase
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Instrumentation tests for the Part F key-survival rules (device/emulator required — real Android
 * Keystore). Directly exercises [DatabaseKeyManager]'s fail-safe branching, including the exact edge
 * case a validation pass flagged: an existing DB with missing key material must FAIL SAFE (throw),
 * never mint a new key over the ciphertext (which would orphan the data).
 *
 * A fresh [DatabaseKeyManager] is used per call to prove persistence lives in the Keystore + prefs
 * (not in-memory state).
 */
@RunWith(AndroidJUnit4::class)
class DatabaseKeyManagerTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun manager() = DatabaseKeyManager(context)

    @Before fun clean() = wipe()

    @After fun cleanup() = wipe()

    @Test
    fun firstRun_createsKey_andIsExistenceGuarded() {
        // First run (no DB): create a fresh 256-bit key.
        val first = manager().getOrCreatePassphrase(databaseFileExists = false)
        assertEquals(DatabaseKeyManager.PASSPHRASE_BYTES, first.size)

        // Existence-guarded (Part F.4): a subsequent call must RECOVER the same key, never regenerate.
        val recovered = manager().getOrCreatePassphrase(databaseFileExists = true)
        assertArrayEquals("key must be recovered, not regenerated over the DB", first, recovered)
    }

    @Test
    fun existingDbButNoKeyMaterial_failsSafe_doesNotReKey() {
        // No key material exists, yet a DB "exists" → the Part F.2 key-loss vector. Must throw rather
        // than create fresh key material (which would permanently orphan the encrypted DB).
        assertThrows(DatabaseKeyUnrecoverableException::class.java) {
            manager().getOrCreatePassphrase(databaseFileExists = true)
        }
    }

    private fun wipe() {
        runCatching { manager().deleteKeyMaterial() }
        val dir = context.getDatabasePath(SableDatabase.DB_FILE_NAME).parentFile
        listOf(
            SableDatabase.DB_FILE_NAME,
            SableDatabase.DB_FILE_NAME + "-wal",
            SableDatabase.DB_FILE_NAME + "-shm",
            SableDatabase.DB_FILE_NAME + "-journal",
        ).forEach { name -> runCatching { File(dir, name).delete() } }
    }
}
