package com.khaga.mobile.kstay.data.print

import com.khaga.mobile.kstay.domain.print.Align
import com.khaga.mobile.kstay.domain.print.ReceiptLine
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.charset.CharsetEncoder
import java.nio.charset.CodingErrorAction

/**
 * ESC/POS, the lingua franca of cheap thermal printers (section 8.2).
 *
 * Receipt lines arrive as text plus an intention (centre this, embolden that)
 * and leave as bytes. Nothing here talks to a device: the same byte array goes
 * over Bluetooth SPP or a TCP socket, which is what makes the two printers
 * differ only in how they open a stream.
 */
object EscPos {

    private val ESC = 0x1B.toByte()
    private val GS = 0x1D.toByte()

    private val INIT = byteArrayOf(ESC, 0x40)
    private val BOLD_ON = byteArrayOf(ESC, 0x45, 0x01)
    private val BOLD_OFF = byteArrayOf(ESC, 0x45, 0x00)
    private val SIZE_DOUBLE = byteArrayOf(GS, 0x21, 0x11)
    private val SIZE_NORMAL = byteArrayOf(GS, 0x21, 0x00)
    private val CUT_PARTIAL = byteArrayOf(GS, 0x56, 0x42, 0x00)

    private fun align(align: Align) = byteArrayOf(
        ESC,
        0x61,
        when (align) {
            Align.LEFT -> 0x00
            Align.CENTER -> 0x01
            Align.RIGHT -> 0x02
        },
    )

    private fun feed(lines: Int) = byteArrayOf(ESC, 0x64, lines.toByte())

    private fun codePage(n: Int) = byteArrayOf(ESC, 0x74, n.toByte())

    /** A whole receipt, ready to write to a printer. */
    fun document(lines: List<ReceiptLine>, settings: PrinterSettings): ByteArray {
        val out = ByteArrayOutputStream()
        val encoder = encoderFor(settings.codePage)

        out.write(INIT)
        settings.codePage?.let { out.write(codePage(it)) }

        var currentAlign = Align.LEFT
        lines.forEach { line ->
            if (line.align != currentAlign) {
                out.write(align(line.align))
                currentAlign = line.align
            }
            if (line.bold) out.write(BOLD_ON)
            if (line.doubleHeight) out.write(SIZE_DOUBLE)

            // A renderer line may itself have wrapped onto several printed lines.
            line.text.lines().forEach { printed ->
                out.write(encode(printed, encoder))
                out.write(NEWLINE)
            }

            if (line.doubleHeight) out.write(SIZE_NORMAL)
            if (line.bold) out.write(BOLD_OFF)
        }

        if (currentAlign != Align.LEFT) out.write(align(Align.LEFT))
        // Clear the tear-off bar before cutting, or the last lines stay inside.
        out.write(feed(FEED_LINES))
        if (settings.cutPaper) out.write(CUT_PARTIAL)
        return out.toByteArray()
    }

    /**
     * Writes in small chunks with a pause between them.
     *
     * Cheap Bluetooth printers have a few hundred bytes of buffer and no flow
     * control worth the name: sent a whole receipt at once they drop the middle
     * of it and print the ends. This is the single most important detail in
     * getting these devices to work.
     */
    fun writeSlowly(stream: OutputStream, bytes: ByteArray, onPause: (Long) -> Unit) {
        var offset = 0
        while (offset < bytes.size) {
            val size = minOf(CHUNK_BYTES, bytes.size - offset)
            stream.write(bytes, offset, size)
            stream.flush()
            offset += size
            if (offset < bytes.size) onPause(CHUNK_PAUSE_MS)
        }
    }

    /**
     * The charset for a code page, falling back to Latin-1.
     *
     * Unmappable characters become `?` rather than throwing: a rupee sign on a
     * printer that has never heard of one must not fail the whole bill.
     */
    private fun encoderFor(codePage: Int?): CharsetEncoder {
        val charset = when (codePage) {
            437 -> charsetOrNull("IBM437")
            850 -> charsetOrNull("IBM850")
            852 -> charsetOrNull("IBM852")
            858 -> charsetOrNull("IBM00858")
            860 -> charsetOrNull("IBM860")
            863 -> charsetOrNull("IBM863")
            865 -> charsetOrNull("IBM865")
            1252 -> charsetOrNull("windows-1252")
            else -> null
        } ?: Charsets.ISO_8859_1
        return charset.newEncoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
    }

    private fun charsetOrNull(name: String): Charset? = runCatching { Charset.forName(name) }.getOrNull()

    private fun encode(text: String, encoder: CharsetEncoder): ByteArray {
        val buffer = encoder.reset().encode(java.nio.CharBuffer.wrap(text))
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    private val NEWLINE = byteArrayOf(0x0A)

    private const val FEED_LINES = 4
    private const val CHUNK_BYTES = 512
    private const val CHUNK_PAUSE_MS = 30L
}
