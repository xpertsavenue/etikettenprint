package de.etiketten.studio.printer

import de.etiketten.studio.printer.PrinterEvent.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ResponsesTest {
    private val serial = "Q828G63R7830146"
    private val serialMessage = bytes("1A 08") + serial.toByteArray(Charsets.US_ASCII)

    private fun parse(hex: String) = ResponseParser().feed(bytes(hex))

    private fun assertParses(vararg cases: Pair<String, PrinterEvent?>) {
        for ((hex, event) in cases) assertEquals(hex, listOfNotNull(event), parse(hex))
    }

    @Test fun answersMeasuredOnTheA421() {
        assertParses(
            "1A 17 03" to null,
            "1A 05 98" to Cover(open = false),
            "1A 03 A8" to Temperature(overheated = false),
            "1A 07 02 04 08" to Firmware("2.4.8"),
            "1A 04 58" to Battery(88),
            "1A 09 04" to AutoOff(4),
        )
        assertEquals(listOf(SerialNumber(serial)), ResponseParser().feed(serialMessage))
    }

    @Test fun everyCodeOfTheTable() {
        assertParses(
            "1A 03 A9" to Temperature(overheated = true),
            "1A 04 A1" to Battery(10),
            "1A 04 A2" to Battery(5),
            "1A 04 A3" to Battery(3),
            "1A 04 A4" to Battery(null),
            "1A 04 64" to Battery(100),
            "1A 05 99" to Cover(open = true),
            "1A 06 88" to Paper(present = false),
            "1A 06 89" to Paper(present = true),
            "1A 0B B8" to PrintCancelled,
            "1A 0C 0B" to PaperTypeReport(PaperType.Continuous),
            "1A 0C 26" to PaperTypeReport(PaperType.Mark),
            "1A 0C 0A" to PaperTypeReport(PaperType.Gap),
            "1A 0F 0C" to PrintDone,
            "1A 16" to PaperCalibrated,
            "1B 1A 0F 0C" to PrintDone,
            "1A 3B 00 01 05 10" to Capabilities(multiDensity = true, multiConnection = true, uid = true),
            "1A 3B FF 00 04 00" to Capabilities(multiDensity = false, multiConnection = false, uid = false),
        )
    }

    @Test fun capabilitiesDirectlyFollowedByBatteryInOnePacket() {
        assertEquals(
            listOf(Capabilities(multiDensity = true, multiConnection = false, uid = false), Battery(88)),
            parse("1A 3B 00 01 00 00 1A 04 58"),
        )
    }

    @Test fun messageSplitOverTwoPackets() {
        val parser = ResponseParser()
        assertEquals(emptyList<PrinterEvent>(), parser.feed(bytes("1A 07 02")))
        assertEquals(listOf(Firmware("2.4.8"), PrintDone), parser.feed(bytes("04 08 1A 0F 0C")))
    }

    @Test fun anySplitGivesTheSameEvents() {
        val stream = bytes("1A 17 03 1A 07 02 04 08") + serialMessage + bytes("1B 1A 3B 00 01 00 00 1A 16 1A 04 58")
        val expected = listOf(
            Firmware("2.4.8"), SerialNumber(serial),
            Capabilities(multiDensity = true, multiConnection = false, uid = false), PaperCalibrated, Battery(88),
        )
        assertEquals(expected, ResponseParser().feed(stream))
        for (cut in 0..stream.size) {
            val p = ResponseParser()
            assertEquals("cut at $cut", expected, p.feed(stream.copyOf(cut)) + p.feed(stream.copyOfRange(cut, stream.size)))
        }
        val p = ResponseParser()
        assertEquals(expected, stream.flatMap { p.feed(byteArrayOf(it)) })
    }

    @Test fun unknownBytesAndCodesAreSkipped() {
        // Junk, an unknown code, an ignored RFID message holding 1A, an unknown value, a doubled start byte.
        assertEquals(
            listOf(Battery(88), PrintDone),
            parse("00 FF 1A 99 01 02 1A 15 00 1A 04 1A 05 00 1A 1A 04 58 1A 0F 0C"),
        )
    }

    @Test fun shortSerialEndsAtTheNextMessage() {
        val parser = ResponseParser()
        assertEquals(emptyList<PrinterEvent>(), parser.feed(bytes("1A 08 41 42 2D")))
        assertEquals(listOf(SerialNumber("AB8"), Battery(88)), parser.feed(bytes("1A 04 58")))
    }
}
