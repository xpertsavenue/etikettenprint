package de.etiketten.studio.printer

/** Messages of the printer (docs/druckerprotokoll.md §6). */
sealed interface PrinterEvent {
    data class Temperature(val overheated: Boolean) : PrinterEvent
    /** [percent] is null for the value that presumably means "charging". */
    data class Battery(val percent: Int?) : PrinterEvent
    // Measured on the A421: 98 = closed, 99 = open, the reverse of what §6 first read from the app.
    data class Cover(val open: Boolean) : PrinterEvent
    data class Paper(val present: Boolean) : PrinterEvent
    data class Firmware(val version: String) : PrinterEvent
    data class SerialNumber(val value: String) : PrinterEvent
    data class AutoOff(val value: Int) : PrinterEvent
    data class PaperTypeReport(val type: PaperType) : PrinterEvent
    data class Capabilities(val multiDensity: Boolean, val multiConnection: Boolean, val uid: Boolean) : PrinterEvent
    data object PrintDone : PrinterEvent
    data object PrintCancelled : PrinterEvent
    data object PaperCalibrated : PrinterEvent
}

/**
 * Splits the byte stream into messages `1A <code> <data>`. Packets may hold several messages or
 * only part of one, so use one parser per connection. Unknown bytes are skipped. Not thread-safe.
 */
class ResponseParser {
    private var buffer = ByteArray(0)

    fun feed(bytes: ByteArray): List<PrinterEvent> {
        buffer += bytes
        val events = mutableListOf<PrinterEvent>()
        var i = 0
        while (i < buffer.size) {
            if (buffer[i] != START) { i++; continue } // also skips the optional leading 1B
            if (i + 1 == buffer.size) break
            val code = buffer[i + 1].toInt() and 0xFF
            val from = i + 2
            val length = if (code == SERIAL) serialLength(from) else LENGTHS[code]
            if (length == null) { i++; continue }
            if (from + length > buffer.size) break // rest arrives with the next packet
            decode(code, buffer.copyOfRange(from, from + length))?.let(events::add)
            i = from + length
        }
        buffer = buffer.copyOfRange(i, buffer.size)
        return events
    }

    // shortcut: the serial number has "up to 15" characters and no end mark; a shorter one is only
    // reported once the next message starts. The A421 sends all 15.
    private fun serialLength(from: Int): Int {
        for (n in 0 until SERIAL_MAX) {
            val b = buffer.getOrNull(from + n) ?: break
            if (b == START || b == PREFIX) return n
        }
        return SERIAL_MAX
    }

    private fun decode(code: Int, data: ByteArray): PrinterEvent? {
        val v = data.firstOrNull()?.toInt()?.and(0xFF)
        return when (code) {
            0x03 -> when (v) { 0xA8 -> PrinterEvent.Temperature(false); 0xA9 -> PrinterEvent.Temperature(true); else -> null }
            0x04 -> PrinterEvent.Battery(when (v) { 0xA1 -> 10; 0xA2 -> 5; 0xA3 -> 3; 0xA4 -> null; else -> v })
            0x05 -> when (v) { 0x98 -> PrinterEvent.Cover(false); 0x99 -> PrinterEvent.Cover(true); else -> null }
            0x06 -> when (v) { 0x88 -> PrinterEvent.Paper(false); 0x89 -> PrinterEvent.Paper(true); else -> null }
            0x07 -> PrinterEvent.Firmware(data.joinToString(".") { (it.toInt() and 0xFF).toString() })
            SERIAL -> if (data.isEmpty()) null else PrinterEvent.SerialNumber(
                data.map { b -> b.toInt().toChar().takeIf { it in '0'..'9' || it in 'A'..'Z' } ?: '8' }.joinToString(""),
            )
            0x09 -> v?.let { PrinterEvent.AutoOff(it) }
            0x0B -> if (v == 0xB8) PrinterEvent.PrintCancelled else null
            0x0C -> PrinterEvent.PaperTypeReport(PaperType.entries.firstOrNull { it.code == v } ?: PaperType.Gap)
            0x0F -> if (v == 0x0C) PrinterEvent.PrintDone else null
            0x16 -> PrinterEvent.PaperCalibrated
            0x3B -> PrinterEvent.Capabilities(
                multiDensity = data[1].toInt() and 0x01 != 0,
                multiConnection = data[2].toInt() and 0x01 != 0,
                uid = data[3].toInt() and 0x10 != 0,
            )
            else -> null // known length, nothing the app needs
        }
    }

    private companion object {
        const val START: Byte = 0x1A
        const val PREFIX: Byte = 0x1B
        const val SERIAL = 0x08
        const val SERIAL_MAX = 15

        /** Data bytes per code. */
        // shortcut: firmware (07) is fixed to the 3 bytes the A421 sends; other models may differ.
        val LENGTHS = mapOf(
            0x03 to 1, 0x04 to 1, 0x05 to 1, 0x06 to 1, 0x07 to 3, 0x09 to 1, 0x0B to 1, 0x0C to 1,
            0x0F to 1, 0x15 to 3, 0x16 to 0, 0x17 to 1, 0x3B to 4, 0x5E to 1,
        )
    }
}
