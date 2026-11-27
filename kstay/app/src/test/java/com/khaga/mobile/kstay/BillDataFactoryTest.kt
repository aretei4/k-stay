package com.khaga.mobile.kstay

import com.khaga.mobile.kstay.data.local.dao.BookingListItem
import com.khaga.mobile.kstay.data.local.entity.BookingEntity
import com.khaga.mobile.kstay.data.local.entity.BookingStatus
import com.khaga.mobile.kstay.data.local.entity.ChargeEntity
import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.GuestEntity
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.local.entity.RoomEntity
import com.khaga.mobile.kstay.data.local.entity.RoomType
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.domain.print.BillDataFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * PN-5 is the point of this file: the bill must total exactly what the booking
 * list and the check-out screen total, for every shape of charge.
 */
class BillDataFactoryTest {

    @Test
    fun theBillTotalEqualsTheGrossShownEverywhereElse() {
        val detail = detail(
            charges = listOf(
                charge(ChargeType.FOOD, 60_000),
                charge(ChargeType.LAUNDRY, 20_000),
                charge(ChargeType.DISCOUNT, -20_000),
            ),
        )
        val bill = build(detail)

        assertEquals(360_000, detail.gross)
        assertEquals(detail.gross, bill.total)
    }

    @Test
    fun theBalanceEqualsTheBalanceOnTheBooking() {
        val detail = detail(
            charges = listOf(charge(ChargeType.FOOD, 60_000)),
            payments = listOf(payment(180_000)),
        )
        val bill = build(detail)

        assertEquals(detail.balance, bill.balance)
        assertEquals(180_000, bill.balance)
    }

    @Test
    fun aBillWithNoExtrasIsJustTheRoom() {
        val bill = build(detail())
        assertEquals(300_000, bill.total)
        assertEquals(1, bill.lines.size)
    }

    /**
     * Discounts are stored negative. If one were ever stored positive, the bill
     * must still agree with the screen rather than quietly differ by twice the
     * discount — which is the whole reason the factory negates instead of
     * taking an absolute value.
     */
    @Test
    fun aDiscountWithTheWrongSignStillMatchesTheScreen() {
        val detail = detail(charges = listOf(charge(ChargeType.DISCOUNT, 20_000)))
        val bill = build(detail)
        assertEquals(detail.gross, bill.total)
    }

    @Test
    fun theRoomLineCountsNightsTimesRooms() {
        val detail = detail(
            rooms = listOf(room("101"), room("102")),
            nights = 2,
        )
        val bill = build(detail)
        // 2 nights across 2 rooms is 4 room-nights.
        assertTrue(bill.lines.first().label.startsWith("Room 4 x "))
    }

    @Test
    fun multipleRoomsAllAppearOnTheStayLine() {
        val bill = build(detail(rooms = listOf(room("101"), room("102"))))
        assertEquals(listOf("101", "102"), bill.stay.roomNumbers)
    }

    /* ---------------- GST (T9) ---------------- */

    @Test
    fun gstIsBrokenOutOfTheTotalRatherThanAddedToIt() {
        val detail = detail(gstInvoice = true)
        val bill = build(detail)

        assertEquals(2, bill.taxes.size)
        // Inclusive: the parts add back up to the total, which is unchanged.
        assertEquals(300_000, bill.total)
        assertEquals(bill.total, bill.taxes.sumOf { it.amount })
        assertTrue(bill.taxes[1].label.contains("12%"))
    }

    @Test
    fun noTaxLinesWithoutAGstInvoice() {
        assertTrue(build(detail(gstInvoice = false)).taxes.isEmpty())
    }

    @Test
    fun noTaxLinesWhenTheHotelHasNoGstin() {
        val bill = build(detail(gstInvoice = true), hotel = hotel(gstin = null))
        assertTrue(bill.taxes.isEmpty())
    }

    @Test
    fun theTaxRateComesFromSettings() {
        val bill = build(detail(gstInvoice = true), settings = PrinterSettings(gstRatePercent = 5.0))
        assertTrue(bill.taxes[1].label.contains("5%"))
    }

    /* ---------------- masking ---------------- */

    @Test
    fun theMobileIsMaskedOnlyWhenAsked() {
        val plain = build(detail())
        val masked = build(detail(), settings = PrinterSettings(maskGuestMobile = true))
        assertEquals("9876543210", plain.guest.mobile)
        assertEquals("98XXXXXX10", masked.guest.mobile)
    }

    @Test
    fun maskingLeavesAShortNumberAlone() {
        assertEquals("123", BillDataFactory.mask("123"))
    }

    /* ---------------- fixtures ---------------- */

    private fun build(
        detail: BookingDetail,
        hotel: HotelEntity = hotel(),
        settings: PrinterSettings = PrinterSettings(),
    ) = BillDataFactory.build(
        hotel = hotel,
        detail = detail,
        settings = settings,
        billNo = "KS-2611-0001",
        printedAt = 1_764_046_500_000L,
        duplicate = false,
    )

    private fun hotel(gstin: String? = "21AAAAA0000A1Z5") = HotelEntity(
        name = "Sea View Residency",
        address = "Station Road",
        phone = "9000000000",
        gstin = gstin,
        checkInTime = "12:00",
        checkOutTime = "11:00",
        createdAt = 0,
    )

    private fun detail(
        charges: List<ChargeEntity> = emptyList(),
        payments: List<PaymentEntity> = emptyList(),
        rooms: List<RoomEntity> = listOf(room("102")),
        nights: Int = 2,
        gstInvoice: Boolean = false,
    ): BookingDetail {
        val checkIn = LocalDate.of(2026, 11, 20).toEpochDay()
        val booking = BookingEntity(
            id = 1,
            bookingNo = "BK26-0001",
            sourceId = 1,
            otaRef = null,
            guestId = 1,
            checkInDate = checkIn,
            checkOutDate = checkIn + nights,
            adults = 2,
            children = 0,
            status = BookingStatus.CHECKED_OUT,
            totalAmount = 300_000,
            advanceAmount = 0,
            notes = null,
            gstInvoice = gstInvoice,
            createdBy = 1,
            createdAt = 0,
            updatedAt = 0,
        )
        return BookingDetail(
            item = BookingListItem(
                booking = booking,
                guestName = "Anil Das",
                guestMobile = "9876543210",
                sourceName = "Direct",
                sourceIsOta = false,
                roomNumbers = rooms.joinToString { it.roomNo },
                paidAmount = payments.sumOf { it.amount },
                chargesAmount = charges.sumOf { it.amount },
            ),
            guest = GuestEntity(id = 1, name = "Anil Das", mobile = "9876543210"),
            rooms = rooms,
            charges = charges,
            payments = payments,
        )
    }

    private fun room(number: String) = RoomEntity(
        roomNo = number,
        type = RoomType.STANDARD,
        baseRate = 150_000,
        maxGuests = 2,
    )

    private fun charge(type: ChargeType, amount: Long) =
        ChargeEntity(bookingId = 1, type = type, amount = amount, createdAt = 0)

    private fun payment(amount: Long) = PaymentEntity(
        bookingId = 1,
        amount = amount,
        mode = PaymentMode.UPI,
        paidAt = 1_763_000_000_000L,
    )
}
