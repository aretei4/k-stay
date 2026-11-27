package com.khaga.mobile.kstay.data.print

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** How the bill reaches paper (PR-3, PR-4, PR-5, and USB over OTG). */
enum class PrinterType { BLUETOOTH, NETWORK, USB, ANDROID }

/** Receipt width, in the only unit a thermal printer cares about: characters. */
enum class PaperWidth(val chars: Int, val label: String) {
    MM_58(32, "58 mm"),
    MM_80(48, "80 mm"),
}

/** PdfDocument works in points at 72 dpi. */
enum class PdfPaperSize(val widthPt: Int, val heightPt: Int, val label: String) {
    A4(595, 842, "A4"),
    A5(420, 595, "A5"),
}

/**
 * "Rs." is the default: the rupee sign is absent from almost every thermal
 * printer's built-in code page and prints as a stray glyph.
 */
enum class CurrencyStyle(val symbol: String, val label: String) {
    RS("Rs.", "Rs."),
    RUPEE_SIGN("\u20B9", "\u20B9"),
}

/**
 * Printer and bill-content choices (PR-6). Immutable; [PrinterSettingsStore]
 * owns the stored copy.
 *
 * [codePage] null means "leave the printer on its own default" — the safest
 * choice, and the reason the currency style exists.
 */
data class PrinterSettings(
    val type: PrinterType = PrinterType.ANDROID,
    val bluetoothAddress: String = "",
    val bluetoothName: String = "",
    val ip: String = "",
    val port: Int = DEFAULT_PORT,
    /**
     * A USB printer is remembered by vendor and product id, not by the device
     * name: `/dev/bus/usb/001/004` changes every time the cable is pulled, and
     * the owner would have to pick their printer again after each replug.
     */
    val usbVendorId: Int = 0,
    val usbProductId: Int = 0,
    val usbName: String = "",
    val paperWidth: PaperWidth = PaperWidth.MM_58,
    val pdfPaperSize: PdfPaperSize = PdfPaperSize.A5,
    val copies: Int = 1,
    /**
     * Reserved for PR-11, and not wired up: there is nowhere to put a logo yet.
     * The hotel profile stores a name, address, phone and GSTIN but no image, so
     * raster printing has nothing to send. Kept here so the ESC/POS raster
     * command has an owner when a logo is added to the profile; deliberately
     * absent from the settings screen rather than offered as a switch that does
     * nothing.
     */
    val printLogo: Boolean = false,
    val printGstin: Boolean = true,
    val maskGuestMobile: Boolean = false,
    val currency: CurrencyStyle = CurrencyStyle.RS,
    val codePage: Int? = null,
    val footerText: String = DEFAULT_FOOTER,
    val cutPaper: Boolean = true,
    /** Per cent, inclusive in the total. From settings, never hard-coded (§6). */
    val gstRatePercent: Double = DEFAULT_GST_RATE,
) {
    /** True when this destination has everything it needs to be tried. */
    val configured: Boolean
        get() = when (type) {
            PrinterType.BLUETOOTH -> bluetoothAddress.isNotBlank()
            PrinterType.NETWORK -> ip.isNotBlank() && port in 1..65535
            PrinterType.USB -> usbConfigured
            // The Android print dialog needs nothing set up in advance.
            PrinterType.ANDROID -> true
        }

    /** A vendor id of 0 is not a real device, so it means "nothing picked yet". */
    val usbConfigured: Boolean get() = usbVendorId != 0

    /** Everything that speaks ESC/POS on a roll of paper. */
    val isThermal: Boolean
        get() = type == PrinterType.BLUETOOTH || type == PrinterType.NETWORK || type == PrinterType.USB

    companion object {
        const val DEFAULT_PORT = 9100
        const val DEFAULT_FOOTER = "Thank you, visit again"
        const val DEFAULT_GST_RATE = 12.0
        const val MAX_COPIES = 3
    }
}

/**
 * The stored printer settings.
 *
 * These live in SharedPreferences rather than in `app_meta`, which is a
 * deliberate departure from the requirements' §8.6 note: a Bluetooth MAC and a
 * LAN address belong to *this phone*, and `app_meta` travels inside the
 * encrypted backup. Restoring a hotel onto a new phone would otherwise hand it
 * a printer address that is not paired and an IP that is not on its network,
 * which is also the plainest reading of PR-12 ("remember the last used printer
 * per phone").
 *
 * Nothing here is a credential, so [com.khaga.mobile.kstay.util.SecurePrefs] and
 * its keystore round-trip would buy nothing.
 */
@Singleton
class PrinterSettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("kstay_printer", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<PrinterSettings> = _settings.asStateFlow()

    val current: PrinterSettings get() = _settings.value

    fun save(value: PrinterSettings) {
        prefs.edit()
            .putString(KEY_TYPE, value.type.name)
            .putString(KEY_BT_ADDRESS, value.bluetoothAddress)
            .putString(KEY_BT_NAME, value.bluetoothName)
            .putString(KEY_IP, value.ip)
            .putInt(KEY_PORT, value.port)
            .putInt(KEY_USB_VENDOR, value.usbVendorId)
            .putInt(KEY_USB_PRODUCT, value.usbProductId)
            .putString(KEY_USB_NAME, value.usbName)
            .putString(KEY_PAPER, value.paperWidth.name)
            .putString(KEY_PDF_SIZE, value.pdfPaperSize.name)
            .putInt(KEY_COPIES, value.copies.coerceIn(1, PrinterSettings.MAX_COPIES))
            .putBoolean(KEY_LOGO, value.printLogo)
            .putBoolean(KEY_GSTIN, value.printGstin)
            .putBoolean(KEY_MASK_MOBILE, value.maskGuestMobile)
            .putString(KEY_CURRENCY, value.currency.name)
            .putInt(KEY_CODE_PAGE, value.codePage ?: NO_CODE_PAGE)
            .putString(KEY_FOOTER, value.footerText)
            .putBoolean(KEY_CUT, value.cutPaper)
            .putFloat(KEY_GST_RATE, value.gstRatePercent.toFloat())
            .apply()
        _settings.value = value
    }

    private fun read(): PrinterSettings {
        val defaults = PrinterSettings()
        if (!prefs.contains(KEY_TYPE)) return defaults
        return PrinterSettings(
            type = prefs.enum(KEY_TYPE, defaults.type),
            bluetoothAddress = prefs.getString(KEY_BT_ADDRESS, "").orEmpty(),
            bluetoothName = prefs.getString(KEY_BT_NAME, "").orEmpty(),
            ip = prefs.getString(KEY_IP, "").orEmpty(),
            port = prefs.getInt(KEY_PORT, defaults.port),
            usbVendorId = prefs.getInt(KEY_USB_VENDOR, defaults.usbVendorId),
            usbProductId = prefs.getInt(KEY_USB_PRODUCT, defaults.usbProductId),
            usbName = prefs.getString(KEY_USB_NAME, "").orEmpty(),
            paperWidth = prefs.enum(KEY_PAPER, defaults.paperWidth),
            pdfPaperSize = prefs.enum(KEY_PDF_SIZE, defaults.pdfPaperSize),
            copies = prefs.getInt(KEY_COPIES, defaults.copies).coerceIn(1, PrinterSettings.MAX_COPIES),
            printLogo = prefs.getBoolean(KEY_LOGO, defaults.printLogo),
            printGstin = prefs.getBoolean(KEY_GSTIN, defaults.printGstin),
            maskGuestMobile = prefs.getBoolean(KEY_MASK_MOBILE, defaults.maskGuestMobile),
            currency = prefs.enum(KEY_CURRENCY, defaults.currency),
            codePage = prefs.getInt(KEY_CODE_PAGE, NO_CODE_PAGE).takeIf { it != NO_CODE_PAGE },
            footerText = prefs.getString(KEY_FOOTER, defaults.footerText).orEmpty(),
            cutPaper = prefs.getBoolean(KEY_CUT, defaults.cutPaper),
            gstRatePercent = prefs.getFloat(KEY_GST_RATE, defaults.gstRatePercent.toFloat()).toDouble(),
        )
    }

    /** A stored name that no longer parses falls back rather than crashing. */
    private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, fallback: T): T =
        runCatching { enumValueOf<T>(getString(key, null) ?: return fallback) }.getOrDefault(fallback)

    private companion object {
        const val NO_CODE_PAGE = -1

        const val KEY_TYPE = "type"
        const val KEY_BT_ADDRESS = "bt_address"
        const val KEY_BT_NAME = "bt_name"
        const val KEY_IP = "ip"
        const val KEY_PORT = "port"
        const val KEY_USB_VENDOR = "usb_vendor"
        const val KEY_USB_PRODUCT = "usb_product"
        const val KEY_USB_NAME = "usb_name"
        const val KEY_PAPER = "paper"
        const val KEY_PDF_SIZE = "pdf_size"
        const val KEY_COPIES = "copies"
        const val KEY_LOGO = "logo"
        const val KEY_GSTIN = "gstin"
        const val KEY_MASK_MOBILE = "mask_mobile"
        const val KEY_CURRENCY = "currency"
        const val KEY_CODE_PAGE = "code_page"
        const val KEY_FOOTER = "footer"
        const val KEY_CUT = "cut"
        const val KEY_GST_RATE = "gst_rate"
    }
}
