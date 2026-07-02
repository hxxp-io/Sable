package com.hxxp.sable.data.backup

import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The at-rest crypto for a USER-PORTABLE encrypted backup (CLAUDE.md §B.4/§B.5, Part E.3).
 *
 * This is deliberately SEPARATE from the on-device SQLCipher key: that key is Keystore-wrapped and
 * cannot leave the device, so it is useless for moving data to a new phone. A backup is instead
 * sealed under a passphrase the USER chooses, so it is portable yet still opaque to anyone without
 * the passphrase (the whole point — the file may live in cloud storage the user picks; Sable itself
 * never uploads it).
 *
 * Construction (all standard, vetted primitives — no home-rolled crypto, Part E.3):
 *   • KDF   : PBKDF2-HMAC-SHA256, [PBKDF2_ITERATIONS] iterations, random [SALT_LEN]-byte salt → 256-bit key.
 *             (Argon2id is preferred by the spec but needs a native lib; PBKDF2 is JDK-native — zero
 *             new dependencies / attack surface — and the spec explicitly permits it "if Argon2 is
 *             impractical". Iteration count is stored in the envelope so it can be raised later.)
 *   • Cipher: AES-256/GCM/NoPadding, random [IV_LEN]-byte IV, [GCM_TAG_BITS]-bit auth tag.
 *
 * The envelope is JSON: the salt/iv/iterations are NOT secret (standard practice) and travel in the
 * clear; every byte of actual health data is inside [ENV_CIPHERTEXT], authenticated by GCM. A wrong
 * passphrase or ANY tampering makes GCM's tag check fail → [WrongPassphraseOrCorruptException]. There
 * is no way to decrypt without the passphrase — that is the safety guarantee, and it means a
 * forgotten passphrase is unrecoverable (the UI warns of this).
 *
 * SECURITY HYGIENE: nothing here logs; the caller's passphrase array is never mutated (PBEKeySpec
 * copies it); the derived key bytes are best-effort zeroed after use.
 */
object BackupCrypto {

    /** Encrypt [plaintext] under [passphrase]; returns the UTF-8 bytes of the JSON envelope to store. */
    fun encrypt(plaintext: ByteArray, passphrase: CharArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }

        val keyBytes = deriveKey(passphrase, salt, PBKDF2_ITERATIONS)
        val cipherText = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(plaintext)
        } finally {
            keyBytes.fill(0)
        }

        val b64 = Base64.getEncoder()
        val envelope = JSONObject()
            .put(ENV_FORMAT, FORMAT_ID)
            .put(ENV_VERSION, ENVELOPE_VERSION)
            .put(ENV_KDF, KDF_NAME)
            .put(ENV_ITERATIONS, PBKDF2_ITERATIONS)
            .put(ENV_SALT, b64.encodeToString(salt))
            .put(ENV_IV, b64.encodeToString(iv))
            .put(ENV_CIPHERTEXT, b64.encodeToString(cipherText))
        return envelope.toString().toByteArray(Charsets.UTF_8)
    }

    /**
     * Decrypt an envelope produced by [encrypt]. Returns the original plaintext.
     * @throws MalformedBackupException if [envelopeBytes] isn't a recognisable Sable envelope.
     * @throws WrongPassphraseOrCorruptException if the passphrase is wrong or the data was altered.
     */
    fun decrypt(envelopeBytes: ByteArray, passphrase: CharArray): ByteArray {
        val root = try {
            JSONObject(String(envelopeBytes, Charsets.UTF_8))
        } catch (e: JSONException) {
            throw MalformedBackupException("This file isn't a Sable backup.", e)
        }

        if (root.optString(ENV_FORMAT) != FORMAT_ID) {
            throw MalformedBackupException("This file isn't a Sable backup.")
        }

        val iterations: Int
        val salt: ByteArray
        val iv: ByteArray
        val cipherText: ByteArray
        try {
            iterations = root.getInt(ENV_ITERATIONS)
            val b64 = Base64.getDecoder()
            salt = b64.decode(root.getString(ENV_SALT))
            iv = b64.decode(root.getString(ENV_IV))
            cipherText = b64.decode(root.getString(ENV_CIPHERTEXT))
        } catch (e: JSONException) {
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        } catch (e: IllegalArgumentException) {
            // Base64.decode on non-base64 content.
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        }
        // Bound the iteration count from the (untrusted) file: reject <=0 AND an absurdly large value,
        // which would otherwise make PBKDF2 hang the import (a slow-KDF denial-of-service on a crafted
        // file). The ceiling is far above any legitimate value we write.
        if (iterations !in 1..MAX_ITERATIONS) {
            throw MalformedBackupException("This backup file is incomplete or damaged.")
        }

        val keyBytes = deriveKey(passphrase, salt, iterations)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherText)
        } catch (e: GeneralSecurityException) {
            // AEADBadTagException (wrong key/tampered) and any other crypto failure land here.
            throw WrongPassphraseOrCorruptException()
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF_NAME).generateSecret(spec).encoded
        } finally {
            spec.clearPassword() // clears PBEKeySpec's internal copy (not the caller's array)
        }
    }

    // ── Constants ────────────────────────────────────────────────────────────
    /** OWASP-2023 floor for PBKDF2-HMAC-SHA256; stored in the envelope so it can be raised later. */
    const val PBKDF2_ITERATIONS = 600_000

    /** Upper bound accepted from an untrusted backup file's header (DoS guard on a crafted iteration count). */
    private const val MAX_ITERATIONS = 10_000_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12          // 96-bit IV is the GCM-recommended size
    private const val GCM_TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val KDF_NAME = "PBKDF2WithHmacSHA256"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** Envelope schema. [FORMAT_ID] tags the file as ours; [ENVELOPE_VERSION] versions the container. */
    private const val FORMAT_ID = "sable.backup"
    private const val ENVELOPE_VERSION = 1
    private const val ENV_FORMAT = "format"
    private const val ENV_VERSION = "envelopeVersion"
    private const val ENV_KDF = "kdf"
    private const val ENV_ITERATIONS = "iterations"
    private const val ENV_SALT = "salt"
    private const val ENV_IV = "iv"
    private const val ENV_CIPHERTEXT = "ciphertext"
}
