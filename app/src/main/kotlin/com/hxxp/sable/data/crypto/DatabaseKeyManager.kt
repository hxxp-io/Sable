package com.hxxp.sable.data.crypto

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Manages the SQLCipher database passphrase under the mandatory key architecture
 * (CLAUDE.md §B.1, Part E, Part F).
 *
 * WHAT THIS DOES
 *  • The SQLCipher passphrase is a CSPRNG-generated 256-bit key ([PASSPHRASE_BYTES] bytes).
 *  • That passphrase is WRAPPED (AES-256-GCM) by a hardware-backed key held in the Android
 *    Keystore (StrongBox when available, TEE otherwise). Only the WRAPPED (ciphertext) form is
 *    persisted — to a dedicated SharedPreferences file. The raw passphrase and the wrapping key
 *    NEVER touch disk in plaintext. (Storing the *wrapped* key in prefs is safe; storing a *raw*
 *    key there would violate §B.1 — we do not.)
 *
 * HARD RULES ENCODED HERE (Part F.4 — the silent key-loss vector):
 *  • The wrapping key is NOT user-authentication-bound (no setUserAuthenticationRequired(true))
 *    and NOT biometric-bound (no setInvalidatedByBiometricEnrollment). Auth-bound keys are wiped
 *    when the user changes their lock screen / enrolls a new fingerprint — which would orphan the
 *    ENTIRE database. App-lock is a SEPARATE mechanism (a distinct key), never this one.
 *  • Key creation is ONE-TIME and existence-guarded. We NEVER regenerate/overwrite an existing
 *    wrapping key or passphrase while a database exists — doing so permanently orphans the DB.
 *  • Inconsistent state (key present but blob missing, or vice-versa) while a DB file EXISTS is
 *    reported as [DatabaseKeyUnrecoverableException] — we FAIL SAFE (surface it), never silently
 *    wipe or re-key over recoverable data.
 *
 * TRUE-DELETE (CLAUDE.md §B.4): [deleteKeyMaterial] destroys the wrapping key and the wrapped
 * blob, rendering the ciphertext DB unrecoverable — the airtight wipe.
 *
 * Passphrase lifetime (MASVS-CRYPTO — stated honestly): the returned ByteArray is handed to
 * SQLCipher's SupportOpenHelperFactory, which RETAINS it to operate the open database. The current
 * net.zetetic:sqlcipher-android SupportOpenHelperFactory does NOT auto-zero the passphrase (that
 * clearPassphrase behaviour belonged to the older, deprecated android-database-sqlcipher artifact),
 * and we do not zero it ourselves — an encrypted database cannot be operated without its key
 * resident in memory, so the key necessarily lives in the heap for the life of the open DB and is
 * released only when the process ends. The MASVS-CRYPTO guarantees that DO hold: the raw key is
 * NEVER written to disk (only the wrapped AES-GCM ciphertext blob is persisted) and is never logged.
 * See [com.hxxp.sable.data.db.SableDatabaseFactory].
 */
class DatabaseKeyManager(
    context: Context,
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE),
) {

    /**
     * Returns the SQLCipher passphrase (32 raw bytes), creating and wrapping a fresh one only when
     * it is SAFE to do so.
     *
     * @param databaseFileExists whether the encrypted DB file already exists on disk. When true, we
     *   must be able to RECOVER the existing passphrase; any inconsistency throws rather than
     *   creating new key material that could orphan the DB. When false (first run / clean install),
     *   creating fresh material is safe.
     *
     * @throws DatabaseKeyUnrecoverableException if a DB exists but its key material can't be recovered.
     */
    @Synchronized
    fun getOrCreatePassphrase(databaseFileExists: Boolean): ByteArray {
        val blob = readWrappedBlob()
        val keyPresent = keystore.containsAlias(WRAP_KEY_ALIAS)

        return when {
            // Normal path: both the wrapping key and the wrapped blob are present → recover.
            blob != null && keyPresent -> unwrap(blob)

            // No DB file to protect (a genuine first run, OR a crash during first-run init that left
            // partial material behind): it is SAFE to (re)initialize. Clear any partial material
            // first so we never leave a half-key, then create fresh. Guarded by !databaseFileExists,
            // this branch can never destroy recoverable data.
            !databaseFileExists -> {
                if (blob != null || keyPresent) clearKeyMaterialInternal()
                createWrapAndPersist()
            }

            // A DB file EXISTS but its key material is not fully recoverable — missing entirely (the
            // Part F.2 key-loss vector) or only partially present (inconsistent state). Do NOT create
            // or overwrite key material: fail safe so the app can offer an honest recovery path
            // instead of orphaning the DB / crash-looping.
            else -> throw DatabaseKeyUnrecoverableException(
                "Encrypted database exists but its key material is not fully recoverable " +
                    "(wrappedBlobPresent=${blob != null}, keystoreKeyPresent=$keyPresent). " +
                    "Refusing to create or overwrite key material — failing safe to protect user data.",
            )
        }
    }

    /**
     * Best-effort report of whether the wrapping key is held in secure hardware (StrongBox/TEE).
     * Used for diagnostics/self-audit (Part E.3 #2). Never throws.
     */
    fun isWrappingKeyHardwareBacked(): Boolean = try {
        val key = (keystore.getEntry(WRAP_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: return false
        val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
        val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // securityLevel replaces the deprecated isInsideSecureHardware on API 31+.
            info.securityLevel != KeyProperties.SECURITY_LEVEL_SOFTWARE
        } else {
            @Suppress("DEPRECATION")
            info.isInsideSecureHardware
        }
    } catch (_: Exception) {
        false
    }

    /**
     * TRUE-DELETE of key material (CLAUDE.md §B.4). After this, any existing ciphertext DB is
     * permanently unrecoverable. The caller is responsible for deleting the DB file(s) too.
     */
    @Synchronized
    fun deleteKeyMaterial() = clearKeyMaterialInternal()

    // ─────────────────────────────────────────────────────────────────────────
    // Internals
    // ─────────────────────────────────────────────────────────────────────────

    private val keystore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun createWrapAndPersist(): ByteArray {
        val passphrase = ByteArray(PASSPHRASE_BYTES).also { java.security.SecureRandom().nextBytes(it) }
        val wrappingKey = getOrCreateWrappingKey()
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply { init(Cipher.ENCRYPT_MODE, wrappingKey) }
        val iv = cipher.iv // GCM: cipher-generated 12-byte IV; never reuse an IV with the same key.
        val ciphertext = cipher.doFinal(passphrase)
        // commit(), NOT apply(). apply() writes asynchronously, which opens a small but real
        // data-loss window: the caller creates the DATABASE FILE immediately after this returns, so if
        // the process is killed before the async write lands, the next launch sees a database with no
        // key material — the Part F.2 orphan state, and the user's first session is unrecoverable.
        // A synchronous write here costs a few milliseconds, once, on first run only.
        val persisted = prefs.edit()
            .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString(PREF_WRAPPED, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .commit()
        if (!persisted) {
            // Never let a DB be created against a key we could not store. Roll back the half-state so
            // the next launch takes the clean first-run branch instead of the unrecoverable one.
            clearKeyMaterialInternal()
            throw DatabaseKeyUnrecoverableException(
                "Could not persist the wrapped database key; refusing to create a database that " +
                    "could not be reopened.",
            )
        }
        return passphrase
    }

    private fun unwrap(blob: WrappedBlob): ByteArray {
        val wrappingKey = (keystore.getEntry(WRAP_KEY_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, blob.iv))
        }
        return cipher.doFinal(blob.ciphertext)
    }

    /**
     * Returns the existing wrapping key, or creates it (StrongBox-preferred, TEE fallback).
     * Existence-guarded: only generates when the alias is absent (Part F.4).
     */
    private fun getOrCreateWrappingKey(): SecretKey {
        (keystore.getEntry(WRAP_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return generateWrappingKey(useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    }

    private fun generateWrappingKey(useStrongBox: Boolean): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            WRAP_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_BITS)
            // DELIBERATELY NOT auth/biometric-bound (Part F.4). Do not add
            // setUserAuthenticationRequired(true) or setInvalidatedByBiometricEnrollment(true) here.
            .apply {
                if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setIsStrongBoxBacked(true)
                }
            }
            .build()

        return try {
            generator.init(spec)
            generator.generateKey()
        } catch (e: Exception) {
            // StrongBox may be advertised but unavailable/limited on some devices. Fall back to TEE.
            // StrongBoxUnavailableException is API 28+ (minSdk is 26), so the class must only be
            // referenced under an explicit SDK_INT >= P guard — otherwise older devices risk a
            // verify/NoClassDefFound error when this catch runs. (useStrongBox already implies >= P,
            // but the guard must be explicit for both the runtime and the lint NewApi check.)
            val isStrongBoxProblem = useStrongBox && (
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && e is StrongBoxUnavailableException) ||
                    e is ProviderException
                )
            if (isStrongBoxProblem) {
                // Remove any partial alias before retrying without StrongBox (never leave a half-key).
                runCatching { keystore.deleteEntry(WRAP_KEY_ALIAS) }
                generateWrappingKey(useStrongBox = false)
            } else {
                throw e
            }
        }
    }

    private fun readWrappedBlob(): WrappedBlob? {
        val ivB64 = prefs.getString(PREF_IV, null) ?: return null
        val ctB64 = prefs.getString(PREF_WRAPPED, null) ?: return null
        return try {
            WrappedBlob(
                iv = Base64.decode(ivB64, Base64.NO_WRAP),
                ciphertext = Base64.decode(ctB64, Base64.NO_WRAP),
            )
        } catch (_: IllegalArgumentException) {
            null // corrupt base64 → treat as missing; handled by the inconsistency branch.
        }
    }

    private fun clearKeyMaterialInternal() {
        prefs.edit().remove(PREF_IV).remove(PREF_WRAPPED).apply()
        runCatching { if (keystore.containsAlias(WRAP_KEY_ALIAS)) keystore.deleteEntry(WRAP_KEY_ALIAS) }
    }

    private data class WrappedBlob(val iv: ByteArray, val ciphertext: ByteArray)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"

        /**
         * Keystore alias for the DB-wrapping key. Versioned so a future re-wrap to new parameters
         * (Part F.4) can introduce a new alias without discarding the key that can still open the DB.
         */
        private const val WRAP_KEY_ALIAS = "sable_db_wrap_key_v1"

        /** Dedicated prefs file for the wrapped blob only; excluded from cloud backup (Part F.5). */
        private const val PREFS_FILE_NAME = "sable_key_wrap"
        private const val PREF_IV = "wrap_iv"
        private const val PREF_WRAPPED = "wrapped_db_key"

        private const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        private const val AES_KEY_BITS = 256
        private const val GCM_TAG_BITS = 128
        const val PASSPHRASE_BYTES = 32 // 256-bit SQLCipher key
    }
}

/**
 * Thrown when an encrypted database exists but its key material cannot be recovered
 * (Part F.2 key-loss vector). We surface this rather than wiping or re-keying, so the app can
 * offer the user an honest recovery path (import a prior encrypted export, or an explicit,
 * consented fresh start) instead of silently destroying data.
 */
class DatabaseKeyUnrecoverableException(message: String) : Exception(message)
