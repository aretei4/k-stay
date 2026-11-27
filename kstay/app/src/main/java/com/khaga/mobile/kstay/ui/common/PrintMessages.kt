package com.khaga.mobile.kstay.ui.common

import android.content.Context
import com.khaga.mobile.kstay.R
import com.khaga.mobile.kstay.data.print.PrinterSettings
import com.khaga.mobile.kstay.data.print.PrinterType
import com.khaga.mobile.kstay.domain.print.PrintError

/**
 * The one place a [PrintError] becomes something a front-desk clerk can act on
 * (requirements section 9). Every message names the fix, not the fault.
 *
 * The same error means different things down different cables, so the wording
 * follows the printer in use: "check the cable" is useless advice about a
 * Bluetooth printer, and so is "pair it" about one plugged into the phone.
 */
fun PrintError.message(context: Context, settings: PrinterSettings): String = when (this) {
    PrintError.NOT_CONFIGURED -> context.getString(R.string.print_err_not_configured)

    PrintError.PERMISSION_DENIED -> context.getString(
        if (settings.type == PrinterType.USB) R.string.print_err_usb_permission
        else R.string.print_err_permission,
    )

    PrintError.BLUETOOTH_OFF -> context.getString(R.string.print_err_bluetooth_off)

    PrintError.DEVICE_NOT_FOUND -> context.getString(
        if (settings.type == PrinterType.USB) R.string.print_err_usb_not_found
        else R.string.print_err_device_not_found,
    )

    PrintError.CONNECTION_TIMEOUT -> when (settings.type) {
        // A Wi-Fi printer can say which address failed, which is usually the answer.
        PrinterType.NETWORK -> context.getString(R.string.print_err_network, settings.ip)
        PrinterType.USB -> context.getString(R.string.print_err_usb)
        else -> context.getString(R.string.print_err_timeout)
    }

    PrintError.PRINTER_ERROR -> context.getString(R.string.print_err_printer)
    PrintError.CANCELLED -> context.getString(R.string.print_err_cancelled)
}
