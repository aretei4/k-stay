package com.khaga.mobile.kstay.data.print

import android.app.Activity
import com.khaga.mobile.kstay.domain.print.PrintError
import com.khaga.mobile.kstay.domain.print.PrintResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wi-Fi / LAN thermal printers, raw ESC/POS over TCP (PR-4, section 8.4).
 *
 * Port 9100 is the JetDirect convention and what every receipt printer with an
 * Ethernet or Wi-Fi module listens on. There is no protocol above the socket:
 * bytes in, paper out.
 */
@Singleton
class NetworkEscPosPrinter @Inject constructor() : BillPrinter {

    override val typeTag = "NET_ESC_POS"

    override suspend fun print(
        document: PrintDocument,
        settings: PrinterSettings,
        activity: Activity?,
    ): PrintResult {
        if (settings.ip.isBlank() || settings.port !in 1..65535) {
            return PrintResult.Failed(PrintError.NOT_CONFIGURED)
        }

        val bytes = EscPos.document(document.receipt, settings)

        return withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(settings.ip, settings.port), CONNECT_TIMEOUT_MS)
                    socket.soTimeout = READ_TIMEOUT_MS
                    socket.getOutputStream().let { stream ->
                        repeat(settings.copies.coerceIn(1, PrinterSettings.MAX_COPIES)) {
                            EscPos.writeSlowly(stream, bytes) { Thread.sleep(it) }
                        }
                    }
                }
                PrintResult.Success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (timeout: SocketTimeoutException) {
                PrintResult.Failed(PrintError.CONNECTION_TIMEOUT, timeout.message)
            } catch (io: IOException) {
                PrintResult.Failed(PrintError.CONNECTION_TIMEOUT, io.message)
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val READ_TIMEOUT_MS = 5_000
    }
}
