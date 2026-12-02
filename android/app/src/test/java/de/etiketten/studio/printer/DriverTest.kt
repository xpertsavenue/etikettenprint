package de.etiketten.studio.printer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

private fun List<ByteArray>.hex() = map { block -> block.joinToString(" ") { "%02X".format(it) } }

class DriverTest {
    private val img = image(320, 240) { x, y -> x == y }
    private val raster = listOf(Raster.pack(img)).hex().single()

    @Test fun a421JobIsExactlyTheFourBlocks() {
        assertEquals(listOf("1F 11 35 00", "1B 40", "1F 11 21 03", raster), M108TADriver().printJob(img, 3).hex())
    }

    @Test fun m110SendsInitAndImageOncePerCopy() {
        assertEquals(List(2) { "1B 40 $raster" }, M110Driver().printJob(img, 2).hex())
    }

    @Test fun settingsAndQueries() {
        val d: PrinterDriver = M108TADriver()
        assertEquals(listOf("1F 11 38", "1F 11 12", "1F 11 13", "1F 11 07"), d.handshake().hex())
        assertEquals(listOf("1F 11 02 08"), d.setDensity(8).hex())
        assertEquals(emptyList<String>(), d.setDensity(0).hex())
        assertEquals(listOf("1F 11 0B"), d.setPaperType(PaperType.Continuous).hex())
        assertEquals(listOf("1F 11 0A"), d.setPaperType(PaperType.Gap).hex())
        assertEquals(listOf("1F 11 26"), d.setPaperType(PaperType.Mark).hex())
        assertEquals(listOf("1B 4E 07 04"), d.setAutoOff(4).hex())
        assertEquals(listOf("1F 11 08"), d.readBattery().hex())
        assertEquals(listOf("1B 4E 10"), d.calibratePaper().hex())
    }

    @Test fun rejectsValuesThatDoNotFitIntoAByte() {
        for (d in listOf(M110Driver(), M108TADriver())) {
            for (copies in listOf(0, -1, 256)) {
                assertThrows(IllegalArgumentException::class.java) { d.printJob(img, copies) }
            }
            assertThrows(IllegalArgumentException::class.java) { d.setDensity(256) }
            assertThrows(IllegalArgumentException::class.java) { d.setAutoOff(-1) }
        }
    }
}
