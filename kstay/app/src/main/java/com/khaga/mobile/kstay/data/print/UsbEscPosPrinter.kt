package com.khaga.mobile.kstay.data.print

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.khaga.mobile.kstay.domain.print.PrintError
import com.khaga.mobile.kstay.domain.print.PrintResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** A USB printer as the settings screen offers it. */
data class UsbPrinter(
    val name: String,
    val vendorId: Int,
    val productId: Int,
    /** True when the device declares the standard printer class rather than a vendor one. */
    val printerClass: Boolean,
) {
    /** `1a86:7584` — what the device is called when it has no product name. */
    val idLabel: String get() = "%04x:%04x".format(vendorId, productId)
}

/**
 * ESC/POS over USB, for a printer plugged into the phone through an OTG cable.
 *
 * The bytes are identical to the Bluetooth and Wi-Fi paths; only the pipe
 * differs. USB bulk transfer has real flow control, so unlike Bluetooth SPP
 * this does not need to dribble the receipt out in paced chunks — the host
 * controller will not overrun the device.
 *
 * USB permission is granted per device and is lost when the cable is pulled,
 * so it is requested at print time rather than once at setup.
 */
@Singleton
class UsbEscPosPrinter @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillPrinter {

    override val typeTag = "USB_ESC_POS"

    override suspend fun print(
        document: PrintDocument,
        settings: PrinterSettings,
        activity: Activity?,
    ): PrintResult {
        if (!settings.usbConfigured) return PrintResult.Failed(PrintError.NOT_CONFIGURED)

        val manager = usbManager() ?: return PrintResult.Failed(PrintError.DEVICE_NOT_FOUND)
        val device = device(settings)
            ?: return PrintResult.Failed(PrintError.DEVICE_NOT_FOUND)

        if (!manager.hasPermission(device) && !requestPermission(device)) {
            return PrintResult.Failed(PrintError.PERMISSION_DENIED)
        }

        val bytes = EscPos.document(document.receipt, settings)
        val copies = settings.copies.coerceIn(1, PrinterSettings.MAX_COPIES)

        return withContext(Dispatchers.IO) { write(manager, device, bytes, copies) }
    }

    private fun write(
        manager: UsbManager,
        device: UsbDevice,
        bytes: ByteArray,
        copies: Int,
    ): PrintResult {
        val target = bulkOut(device)
            ?: return PrintResult.Failed(PrintError.PRINTER_ERROR, "No bulk output endpoint")

        val connection: UsbDeviceConnection = runCatching { manager.openDevice(device) }.getOrNull()
            // openDevice returns null when permission was revoked between the
            // check above and here, which a replug does.
            ?: return PrintResult.Failed(PrintError.PERMISSION_DENIED)

        return try {
            if (!connection.claimInterface(target.first, true)) {
                return PrintResult.Failed(PrintError.PRINTER_ERROR, "Printer is in use")
            }
            repeat(copies) {
                var offset = 0
                while (offset < bytes.size) {
                    val size = minOf(CHUNK_BYTES, bytes.size - offset)
                    val sent = connection.bulkTransfer(target.second, bytes, offset, size, TIMEOUT_MS)
                    if (sent < 0) {
                        return PrintResult.Failed(PrintError.CONNECTION_TIMEOUT, "Transfer failed")
                    }
                    // A short write is normal; carry on from where it stopped.
                    offset += sent
                }
            }
            PrintResult.Success
        } finally {
            runCatching { connection.releaseInterface(target.first) }
            runCatching { connection.close() }
        }
    }

    /* ---------------- device discovery ---------------- */

    /**
     * Everything plugged in that could take a receipt.
     *
     * Devices declaring the standard printer class come first, but vendor-class
     * devices are listed too: plenty of inexpensive ESC/POS printers describe
     * themselves as vendor-specific and still accept the same bytes on a bulk
     * endpoint.
     */
    fun attachedPrinters(): List<UsbPrinter> =
        usbManager()?.deviceList?.values.orEmpty()
            .filter { bulkOut(it) != null }
            .map { device ->
                UsbPrinter(
                    name = device.productName?.takeIf { it.isNotBlank() }
                        ?: device.manufacturerName?.takeIf { it.isNotBlank() }
                        ?: "USB printer",
                    vendorId = device.vendorId,
                    productId = device.productId,
                    printerClass = hasPrinterInterface(device),
                )
            }
            .sortedWith(compareByDescending<UsbPrinter> { it.printerClass }.thenBy { it.name })

    fun usbAvailable(): Boolean =
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST)

    fun hasPermission(settings: PrinterSettings): Boolean {
        val manager = usbManager() ?: return false
        val device = device(settings) ?: return false
        return manager.hasPermission(device)
    }

    fun isAttached(settings: PrinterSettings): Boolean = device(settings) != null

    private fun device(settings: PrinterSettings): UsbDevice? =
        usbManager()?.deviceList?.values?.firstOrNull {
            it.vendorId == settings.usbVendorId && it.productId == settings.usbProductId
        }

    private fun usbManager(): UsbManager? =
        ContextCompat.getSystemService(context, UsbManager::class.java)

    private fun hasPrinterInterface(device: UsbDevice): Boolean =
        (0 until device.interfaceCount).any {
            device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_PRINTER
        }

    /** The interface and endpoint the receipt goes out on, printer class first. */
    private fun bulkOut(device: UsbDevice): Pair<UsbInterface, UsbEndpoint>? {
        val interfaces = (0 until device.interfaceCount).map { device.getInterface(it) }
        val ordered = interfaces.sortedByDescending { it.interfaceClass == UsbConstants.USB_CLASS_PRINTER }
        ordered.forEach { intf ->
            (0 until intf.endpointCount)
                .map { intf.getEndpoint(it) }
                .firstOrNull {
                    it.direction == UsbConstants.USB_DIR_OUT &&
                        it.type == UsbConstants.USB_ENDPOINT_XFER_BULK
                }
                ?.let { return intf to it }
        }
        return null
    }

    /* ---------------- permission ---------------- */

    /**
     * Asks the system for access to this device and waits for the answer.
     *
     * The PendingIntent must be mutable: the framework fills in the device and
     * the result before broadcasting it back, and an immutable one silently
     * never reports an answer.
     */
    suspend fun requestPermission(device: UsbDevice): Boolean {
        val manager = usbManager() ?: return false
        if (manager.hasPermission(device)) return true

        return suspendCancellableCoroutine { continuation ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.action != ACTION_USB_PERMISSION) return
                    runCatching { context.unregisterReceiver(this) }
                    if (continuation.isActive) {
                        continuation.resume(
                            intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false),
                        )
                    }
                }
            }

            val filter = IntentFilter(ACTION_USB_PERMISSION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            continuation.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }

            val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            runCatching { manager.requestPermission(device, pending) }
                .onFailure {
                    runCatching { context.unregisterReceiver(receiver) }
                    if (continuation.isActive) continuation.resume(false)
                }
        }
    }

    /** The attached device matching these settings, for a permission request. */
    fun deviceFor(settings: PrinterSettings): UsbDevice? = device(settings)

    private companion object {
        const val ACTION_USB_PERMISSION = "com.khaga.mobile.kstay.USB_PERMISSION"

        /** USB bulk has flow control, so this is about responsiveness, not safety. */
        const val CHUNK_BYTES = 4096
        const val TIMEOUT_MS = 5_000
    }
}
