package com.khaga.mobile.kstay.data.backup

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A backup zip is AES-256-GCM encrypted with a key derived from the owner PIN
 * and the hotel id, so a file pulled out of Drive is unreadable on its own.
 *
 * File layout: 5 magic bytes, 1 version byte, a 12-byte IV, then the ciphertext.
 */
object BackupCrypto {

    private val MAGIC = "KSTAY".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(source: File, target: File, key: ByteArray) {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        }
        FileOutputStream(target).use { raw ->
            raw.write(MAGIC)
            raw.write(byteArrayOf(FORMAT_VERSION))
            raw.write(iv)
            CipherOutputStream(raw, cipher).use { out ->
                FileInputStream(source).use { it.copyTo(out) }
            }
        }
    }

    /** @return false when the key is wrong or the file is not one of ours. */
    fun decrypt(source: File, target: File, key: ByteArray): Boolean {
        return try {
            FileInputStream(source).use { raw ->
                val magic = ByteArray(MAGIC.size)
                if (raw.read(magic) != MAGIC.size || !magic.contentEquals(MAGIC)) return false
                if (raw.read() != FORMAT_VERSION.toInt()) return false
                val iv = ByteArray(IV_BYTES)
                if (raw.read(iv) != IV_BYTES) return false

                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                }
                CipherInputStream(raw, cipher).use { input ->
                    FileOutputStream(target).use { input.copyTo(it) }
                }
            }
            true
        } catch (e: GeneralSecurityException) {
            target.delete()
            false
        } catch (e: java.io.IOException) {
            // A GCM tag mismatch surfaces as an IOException from CipherInputStream.
            target.delete()
            false
        }
    }
}
