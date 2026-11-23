package com.khaga.mobile.kstay.util

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The PIN is never stored (NFR-8). We keep a PBKDF2 hash plus a per-user salt,
 * and compare in constant time.
 *
 * The same derivation also produces the AES key that encrypts a backup, mixed
 * with the hotel id so two hotels with the same PIN get different keys.
 */
object PinHasher {

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    fun newSalt(): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun hash(pin: String, salt: String): String =
        Base64.encodeToString(derive(pin, Base64.decode(salt, Base64.NO_WRAP)), Base64.NO_WRAP)

    fun verify(pin: String, salt: String, expectedHash: String): Boolean =
        MessageDigest.isEqual(
            hash(pin, salt).toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8),
        )

    /** AES-256 key material for a backup zip: PIN + hotel id, never stored. */
    fun backupKey(pin: String, hotelId: Long): ByteArray =
        derive(pin, "kstay-backup-$hotelId".toByteArray(Charsets.UTF_8))

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun isValidPin(pin: String): Boolean = pin.length in 4..6 && pin.all { it.isDigit() }
}
