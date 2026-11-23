package com.khaga.mobile.kstay

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The overlap rule from the design doc, as plain integer maths:
 * `[in, out)` clashes with `[otherIn, otherOut)` when
 * `in < otherOut AND out > otherIn`. The check-out day stays free for the
 * next arrival, which is the whole point of the half-open interval.
 *
 * The same expression is what the SQL in BookingDao runs, so this test pins the
 * behaviour the DAO query has to keep.
 */
class OverlapRuleTest {

    private fun clashes(inA: Long, outA: Long, inB: Long, outB: Long): Boolean =
        inA < outB && outA > inB

    @Test
    fun `same dates clash`() {
        assertThat(clashes(10, 12, 10, 12)).isTrue()
    }

    @Test
    fun `arrival on the departure day is free`() {
        // Guest A leaves on day 12, guest B arrives on day 12.
        assertThat(clashes(12, 14, 10, 12)).isFalse()
        assertThat(clashes(10, 12, 12, 14)).isFalse()
    }

    @Test
    fun `a stay fully inside another clashes`() {
        assertThat(clashes(11, 12, 10, 14)).isTrue()
    }

    @Test
    fun `a stay that swallows another clashes`() {
        assertThat(clashes(8, 20, 10, 14)).isTrue()
    }

    @Test
    fun `overlapping tail clashes`() {
        assertThat(clashes(13, 16, 10, 14)).isTrue()
    }

    @Test
    fun `non overlapping stays are free`() {
        assertThat(clashes(1, 3, 10, 14)).isFalse()
        assertThat(clashes(20, 22, 10, 14)).isFalse()
    }
}
