package de.etiketten.studio.printer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

fun image(width: Int, height: Int, black: (x: Int, y: Int) -> Boolean = { _, _ -> false }) =
    PrintImage(width, height, IntArray(width * height) { if (black(it % width, it / width)) BLACK else WHITE })

fun bytes(hex: String): ByteArray = hex.trim().split(" ").map { it.toInt(16).toByte() }.toByteArray()

class RasterTest {
    @Test fun example40x30IsByteExact() {
        // Left half of even rows and right half of odd rows black, so that rows and sides are told apart.
        val packet = Raster.pack(image(320, 240) { x, y -> (x < 160) == (y % 2 == 0) })
        val even = ByteArray(8) + ByteArray(20) { -1 } + ByteArray(20)
        val odd = ByteArray(8) + ByteArray(20) + ByteArray(20) { -1 }
        var expected = bytes("1D 76 30 00 30 00 F0 00")
        repeat(120) { expected += even + odd }
        assertArrayEquals(expected, packet)
    }

    @Test fun firstPixelIsMostSignificantBit() {
        val packet = Raster.pack(image(384, 1) { x, _ -> x == 0 || x == 9 || x == 383 })
        val row = packet.copyOfRange(8, packet.size)
        assertEquals(48, row.size)
        assertArrayEquals(bytes("80 40"), row.copyOfRange(0, 2))
        assertEquals(0x01.toByte(), row[47])
    }

    @Test fun onlyRedChannelBelow128IsBlack() {
        val pixels = intArrayOf(0xFF7F_FFFF.toInt(), 0xFF80_0000.toInt()) + IntArray(6) { WHITE }
        assertEquals(0x80.toByte(), Raster.pack(PrintImage(8, 1, pixels))[8 + 47])
    }

    @Test fun smallPadGoesBehindTheImage() {
        // wb = 46, pad = 2: image first, then zeros.
        val row = Raster.pack(image(368, 1) { _, _ -> true }).drop(8)
        assertEquals(List(46) { (-1).toByte() } + listOf<Byte>(0, 0), row)
        // wb = 45, pad = 3: zeros first.
        val row3 = Raster.pack(image(360, 1) { _, _ -> true }).drop(8)
        assertEquals(List<Byte>(3) { 0 } + List(45) { (-1).toByte() }, row3)
    }

    @Test fun dotsBehindTheLastFullByteAreDropped() {
        assertArrayEquals(Raster.pack(image(8, 1)), Raster.pack(image(15, 1) { x, _ -> x >= 8 }))
    }

    @Test fun label50mmPrints384DotsIn48Bytes() {
        val width = Raster.printableWidthDots(50f)
        assertEquals(384, width)
        val packet = Raster.pack(image(width, 100))
        assertArrayEquals(bytes("1D 76 30 00 30 00 64 00"), packet.copyOf(8))
        assertEquals(8 + 48 * 100, packet.size)
    }

    @Test fun printableWidthLeavesMarginsAndWholeBytes() {
        assertEquals(304, Raster.printableWidthDots(40f))
        assertEquals(144, Raster.printableWidthDots(20f))
        assertEquals(184, Raster.printableWidthDots(25.4f))
    }

    @Test fun heightIsLittleEndian() {
        assertArrayEquals(bytes("1D 76 30 00 30 00 90 01"), Raster.pack(image(8, 400)).copyOf(8))
    }

    @Test fun rejectsImagesThePrinterCannotTake() {
        for (width in listOf(385, 400, 7)) {
            assertThrows(IllegalArgumentException::class.java) { Raster.pack(image(width, 1)) }
        }
        assertThrows(IllegalArgumentException::class.java) { Raster.pack(image(8, 65536)) }
        assertThrows(IllegalArgumentException::class.java) { PrintImage(8, 2, IntArray(8)) }
    }
}
