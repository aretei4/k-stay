package com.khaga.mobile.kstay.domain.print

import com.khaga.mobile.kstay.data.local.entity.ChargeType
import com.khaga.mobile.kstay.data.local.entity.HotelEntity
import com.khaga.mobile.kstay.data.local.entity.PaymentMode
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.domain.model.BookingDetail
import com.khaga.mobile.kstay.util.Dates

/**
 * The one place a [BookingDetail] becomes a [BillData].
 *
 * Totals are deliberately derived the same way [com.khaga.mobile.kstay.data.local.dao.BookingListItem]
 * derives them, so the bill can never disagree with the booking list or the
 * check-out screen (PN-5):
 *
 *     subtotal - discount  ==  booking.totalAmount + chargesAmount  ==  grossAmount
 *
 * A discount stored with the wrong sign therefore still prints exactly what the
 * screen shows, which is the property worth protecting; a bill that quietly
 * differs from the screen by the size of a discount is much worse than one that
 * shows an odd-looking discount line.
 */
object BillDataFactory {

    fun build(
        hotel: HotelEntity,
        detail: BookingDetail,
        settings: PrinterSettings,
        billNo: String,
        printedAt: Long,
        duplicate: Boolean,
    ): BillData {
        val booking = detail.item.booking
        val nights = Dates.nights(booking.checkInDate, booking.checkOutDate).coerceAtLeast(1)
        val roomCount = detail.rooms.size.coerceAtLeast(1)
        val roomNights = nights * roomCount
        val perNight = booking.totalAmount / roomNights

        val extras = detail.charges.filter { it.type != ChargeType.DISCOUNT }
        val discounts = detail.charges.filter { it.type == ChargeType.DISCOUNT }

        val lines = buildList {
            add(
                BillLine(
                    label = "Room " + roomNights + " x " + BillRenderer.amount(perNight),
                    amount = booking.totalAmount,
                ),
            )
            extras.forEach { charge ->
                add(BillLine(charge.note?.takeIf { it.isNotBlank() } ?: charge.type.billLabel(), charge.amount))
            }
        }

        // Negation, not abs: whatever sign the charge carries, the printed total
        // stays equal to the gross the rest of the app shows.
        val discount = -discounts.sumOf { it.amount }
        val total = lines.sumOf { it.amount } - discount

        return BillData(
            hotel = HotelInfo(
                name = hotel.name,
                address = hotel.address,
                phone = hotel.phone,
                gstin = hotel.gstin,
            ),
            billNo = billNo,
            printedAt = printedAt,
            guest = GuestInfo(
                name = detail.guest.name,
                mobile = detail.guest.mobile.let { if (settings.maskGuestMobile) mask(it) else it },
                sourceName = detail.item.sourceName,
                otaRef = booking.otaRef,
            ),
            stay = StayInfo(
                roomNumbers = detail.rooms.map { it.roomNo },
                roomTypeLabel = roomTypeLabel(detail),
                checkInDay = booking.checkInDate,
                checkOutDay = booking.checkOutDate,
                arrivedAt = booking.arrivedAt,
                departedAt = booking.departedAt,
                nights = nights,
                guests = booking.adults + booking.children,
            ),
            lines = lines,
            discount = discount,
            taxes = taxes(booking.gstInvoice, hotel.gstin, settings, total),
            payments = detail.payments
                .sortedBy { it.paidAt }
                .map { PaymentLine(Dates.localDay(it.paidAt), it.mode.billLabel(), it.amount) },
            footer = settings.footerText,
            duplicate = duplicate,
        )
    }

    /**
     * GST is treated as already inside the total, which is how the app has always
     * shown it: the lines are a breakdown for the guest, not an extra charge.
     * Adding tax on top here would change what every existing bill totals to.
     */
    private fun taxes(
        gstInvoice: Boolean,
        gstin: String?,
        settings: PrinterSettings,
        total: Long,
    ): List<TaxLine> {
        if (!gstInvoice || gstin.isNullOrBlank() || settings.gstRatePercent <= 0.0) return emptyList()
        val taxable = Math.round(total / (1 + settings.gstRatePercent / 100.0))
        val tax = total - taxable
        val rate = if (settings.gstRatePercent % 1.0 == 0.0) {
            settings.gstRatePercent.toInt().toString()
        } else {
            settings.gstRatePercent.toString()
        }
        return listOf(
            TaxLine("Taxable value", taxable),
            TaxLine("GST @ " + rate + "%", tax),
        )
    }

    private fun roomTypeLabel(detail: BookingDetail): String {
        val types = detail.rooms.map { it.type }.distinct()
        if (types.size != 1) return ""
        return types.first().name.lowercase().replaceFirstChar { it.uppercase() }
    }

    /** `98XXXXXX21` — enough for the guest to recognise, not enough to dial. */
    internal fun mask(mobile: String): String {
        val digits = mobile.filter { it.isDigit() }
        if (digits.length < 6) return mobile
        return digits.take(2) + "X".repeat(digits.length - 4) + digits.takeLast(2)
    }
}

/** Charge types never print their enum name on a bill. */
fun ChargeType.billLabel(): String = when (this) {
    ChargeType.ROOM -> "Room"
    ChargeType.FOOD -> "Food"
    ChargeType.LAUNDRY -> "Laundry"
    ChargeType.EXTRA_BED -> "Extra bed"
    ChargeType.OTHER -> "Other"
    ChargeType.DISCOUNT -> "Discount"
}

fun PaymentMode.billLabel(): String = when (this) {
    PaymentMode.CASH -> "Cash"
    PaymentMode.UPI -> "UPI"
    PaymentMode.CARD -> "Card"
    PaymentMode.OTA_PREPAID -> "OTA prepaid"
}
