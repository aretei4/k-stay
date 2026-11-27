package com.khaga.mobile.kstay.data.print

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.khaga.mobile.kstay.domain.print.PrintError
import com.khaga.mobile.kstay.domain.print.PrintResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bluetooth Classic thermal printers over SPP (PR-3, section 8.3).
 *
 * Only *paired* devices are used, which is the whole reason this needs no
 * `BLUETOOTH_SCAN` and therefore no location permission: the owner pairs the
 * printer once in Android settings and picks it here.
 */
@Singleton
class BluetoothEscPosPrinter @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillPrinter {

    override val typeTag = "BT_ESC_POS"

    override suspend fun print(
        document: PrintDocument,
        settings: PrinterSettings,
        activity: Activity?,
    ): PrintResult {
        if (settings.bluetoothAddress.isBlank()) return PrintResult.Failed(PrintError.NOT_CONFIGURED)
        if (!hasConnectPermission()) return PrintResult.Failed(PrintError.PERMISSION_DENIED)

        val adapter = adapter() ?: return PrintResult.Failed(PrintError.DEVICE_NOT_FOUND)
        if (!adapter.isEnabled) return PrintResult.Failed(PrintError.BLUETOOTH_OFF)

        val device = pairedDevices(adapter).firstOrNull { it.address == settings.bluetoothAddress }
            ?: return PrintResult.Failed(PrintError.DEVICE_NOT_FOUND)

        val bytes = EscPos.document(document.receipt, settings)

        return withContext(Dispatchers.IO) {
            var socket: BluetoothSocket? = null
            try {
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                val open = socket
                // BluetoothSocket.connect() ignores interruption, so the timeout
                // closes the socket to make the blocking call return.
                try {
                    withTimeout(CONNECT_TIMEOUT_MS) { open.connect() }
                } catch (timeout: TimeoutCancellationException) {
                    runCatching { open.close() }
                    return@withContext PrintResult.Failed(PrintError.CONNECTION_TIMEOUT)
                }

                open.outputStream.use { stream ->
                    repeat(settings.copies.coerceIn(1, PrinterSettings.MAX_COPIES)) {
                        EscPos.writeSlowly(stream, bytes) { Thread.sleep(it) }
                    }
                    // Let the printer finish pulling paper before the socket goes.
                    Thread.sleep(SETTLE_MS)
                }
                PrintResult.Success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (io: IOException) {
                PrintResult.Failed(PrintError.CONNECTION_TIMEOUT, io.message)
            } catch (denied: SecurityException) {
                PrintResult.Failed(PrintError.PERMISSION_DENIED, denied.message)
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    /** Paired printers, for the chooser in printer settings. */
    fun pairedPrinters(): List<PairedPrinter> {
        if (!hasConnectPermission()) return emptyList()
        val adapter = adapter() ?: return emptyList()
        return pairedDevices(adapter).map { PairedPrinter(it.name ?: it.address, it.address) }
    }

    fun bluetoothAvailable(): Boolean = adapter() != null

    fun bluetoothOn(): Boolean = adapter()?.isEnabled == true

    fun hasConnectPermission(): Boolean =
        // BLUETOOTH_CONNECT is only a runtime permission from Android 12; before
        // that the install-time BLUETOOTH permission covers this.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            true
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        }

    private fun adapter(): BluetoothAdapter? =
        ContextCompat.getSystemService(context, BluetoothManager::class.java)?.adapter

    private fun pairedDevices(adapter: BluetoothAdapter): List<BluetoothDevice> =
        runCatching { adapter.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())

    companion object {
        /** The serial port profile every ESC/POS printer exposes. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CONNECT_TIMEOUT_MS = 10_000L
        private const val SETTLE_MS = 300L
    }
}

data class PairedPrinter(val name: String, val address: String)
