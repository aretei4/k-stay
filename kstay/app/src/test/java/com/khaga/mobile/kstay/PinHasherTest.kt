package com.khaga.mobile.kstay

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.khaga.mobile.kstay.util.PinHasher
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs under Robolectric because PinHasher uses android.util.Base64.
 * NFR-8: the PIN itself is never stored, only a salted hash.
 */
@RunWith(AndroidJUnit4::class)
class PinHasherTest {

    @Test
    fun `the right pin verifies`() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("1234", salt)
        assertThat(PinHasher.verify("1234", salt, hash)).isTrue()
    }

    @Test
    fun `a wrong pin does not verify`() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("1234", salt)
        assertThat(PinHasher.verify("4321", salt, hash)).isFalse()
    }

    @Test
    fun `the same pin hashes differently under different salts`() {
        val hashA = PinHasher.hash("1234", PinHasher.newSalt())
        val hashB = PinHasher.hash("1234", PinHasher.newSalt())
        assertThat(hashA).isNotEqualTo(hashB)
    }

    @Test
    fun `the hash is not the pin`() {
        val salt = PinHasher.newSalt()
        assertThat(PinHasher.hash("1234", salt)).doesNotContain("1234")
    }

    @Test
    fun `pin length is enforced`() {
        assertThat(PinHasher.isValidPin("123")).isFalse()
        assertThat(PinHasher.isValidPin("1234")).isTrue()
        assertThat(PinHasher.isValidPin("123456")).isTrue()
        assertThat(PinHasher.isValidPin("1234567")).isFalse()
        assertThat(PinHasher.isValidPin("12a4")).isFalse()
    }

    @Test
    fun `the backup key depends on the hotel id`() {
        assertThat(PinHasher.backupKey("1234", 1L)).isNotEqualTo(PinHasher.backupKey("1234", 2L))
    }
}
