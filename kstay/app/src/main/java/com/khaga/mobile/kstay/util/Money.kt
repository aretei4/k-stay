package com.khaga.mobile.kstay.util

import java.text.NumberFormat
import java.util.Locale

/**
 * Money is stored as paise so totals stay exact (NFR / schema note).
 * Everything the user types is rupees; everything the DB holds is paise.
 */
object Money {

    private val INDIA = Locale.Builder().setLanguage("en").setRegion("IN").build()

    fun rupeesToPaise(rupees: String): Long {
        val cleaned = rupees.replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty()) return 0
        val value = cleaned.toDoubleOrNull() ?: return 0
        return Math.round(value * 100)
    }

    fun rupeesToPaise(rupees: Long): Long = rupees * 100

    fun paiseToRupees(paise: Long): Double = paise / 100.0

    /** "₹1,500" — no decimals when the amount is whole rupees, which it usually is. */
    fun format(paise: Long): String {
        val nf = NumberFormat.getCurrencyInstance(INDIA)
        nf.maximumFractionDigits = if (paise % 100L == 0L) 0 else 2
        nf.minimumFractionDigits = nf.maximumFractionDigits
        return nf.format(paiseToRupees(paise))
    }

    /** "1500" / "1500.50" — for pre-filling an editable amount field. */
    fun editable(paise: Long): String =
        if (paise % 100L == 0L) (paise / 100).toString() else String.format(INDIA, "%.2f", paiseToRupees(paise))

    /** Plain digits and a dot, for CSV where a currency symbol would get in the way. */
    fun plain(paise: Long): String = String.format(Locale.US, "%.2f", paiseToRupees(paise))
}
