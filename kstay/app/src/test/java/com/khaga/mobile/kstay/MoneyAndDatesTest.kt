package com.khaga.mobile.kstay

import com.google.common.truth.Truth.assertThat
import com.khaga.mobile.kstay.util.Dates
import com.khaga.mobile.kstay.util.Money
import org.junit.Test
import java.time.LocalDate

class MoneyTest {

    @Test
    fun `rupees convert to paise`() {
        assertThat(Money.rupeesToPaise("1500")).isEqualTo(150_000)
        assertThat(Money.rupeesToPaise("1,500")).isEqualTo(150_000)
        assertThat(Money.rupeesToPaise("1500.50")).isEqualTo(150_050)
        assertThat(Money.rupeesToPaise("")).isEqualTo(0)
        assertThat(Money.rupeesToPaise("abc")).isEqualTo(0)
    }

    @Test
    fun `editable drops the decimals on whole rupees`() {
        assertThat(Money.editable(150_000)).isEqualTo("1500")
        assertThat(Money.editable(150_050)).isEqualTo("1500.50")
    }

    @Test
    fun `plain is csv friendly`() {
        assertThat(Money.plain(150_000)).isEqualTo("1500.00")
        assertThat(Money.plain(-20_000)).isEqualTo("-200.00")
    }

    @Test
    fun `totals stay exact in paise`() {
        // Three nights at 1,533.33 would drift as a Double.
        val nightly = Money.rupeesToPaise("1533.33")
        assertThat(nightly * 3).isEqualTo(459_999)
    }
}

class DatesTest {

    @Test
    fun `nights are the gap between epoch days`() {
        val checkIn = LocalDate.of(2026, 11, 22).toEpochDay()
        val checkOut = LocalDate.of(2026, 11, 24).toEpochDay()
        assertThat(Dates.nights(checkIn, checkOut)).isEqualTo(2)
    }

    @Test
    fun `a same day stay counts as zero nights`() {
        val day = LocalDate.of(2026, 11, 22).toEpochDay()
        assertThat(Dates.nights(day, day)).isEqualTo(0)
    }

    @Test
    fun `date picker millis round trip through epoch days`() {
        val day = LocalDate.of(2026, 11, 22).toEpochDay()
        assertThat(Dates.millisToEpochDay(Dates.epochDayToMillis(day))).isEqualTo(day)
    }
}
