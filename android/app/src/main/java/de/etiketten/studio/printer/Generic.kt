package de.etiketten.studio.printer

import java.io.ByteArrayOutputStream
import java.util.Locale

/** Picks the driver for a model from the table; [generic] is the fallback for unknown printers. */
fun driverFor(model: PrinterModel?, generic: () -> PrinterDriver): PrinterDriver = when (model?.type) {
    "M108TA" -> M108TADriver()
    // M110C and M110SA have print flows of their own (§4) and stay generic until they are analysed.
    "M110", "M108", "M110S", "M150", "M100" -> M110Driver()
    else -> generic()
}

/** Base for printers whose protocol is unknown: no queries, no settings, no answers. */
abstract class GenericDriver : PrinterDriver {
    override val confirmsPrint get() = false
    override fun handshake() = emptyList<ByteArray>()
    override fun setDensity(n: Int) = emptyList<ByteArray>()
    override fun setPaperType(type: PaperType) = emptyList<ByteArray>()
    override fun setAutoOff(n: Int) = emptyList<ByteArray>()
    override fun readBattery() = emptyList<ByteArray>()
    override fun readSerial() = emptyList<ByteArray>()
    override fun calibratePaper() = emptyList<ByteArray>()

    /** Rows of 1-bit pixels, 8 per byte, most significant bit first; 1 = black unless [zeroIsBlack]. */
    protected fun pack(img: PrintImage, width: Int, offsetX: Int, zeroIsBlack: Boolean): Pair<Int, ByteArray> {
        val wb = (width + 7) / 8
        val out = ByteArray(wb * img.height)
        for (y in 0 until img.height) for (x in 0 until img.width) {
            val tx = x + offsetX
            if (tx < 0 || tx >= width) continue
            val black = (img.pixels[y * img.width + x] shr 16 and 0xFF) < 128
            if (black) out[y * wb + tx / 8] = (out[y * wb + tx / 8].toInt() or (0x80 ushr (tx % 8))).toByte()
        }
        if (zeroIsBlack) for (i in out.indices) out[i] = out[i].toInt().inv().toByte()
        return wb to out
    }
}

/** ESC/POS raster (GS v 0) for mini/receipt-style printers; the image must not be wider than [headDots]. */
class GenericEscPosDriver(private val headDots: Int, private val feedToGap: Boolean) : GenericDriver() {
    override fun printJob(image: PrintImage, copies: Int): List<ByteArray> {
        val offset = (headDots - image.width) / 2
        val (wb, data) = pack(image, headDots, offset, false)
        val out = ByteArrayOutputStream()
        repeat(copies.coerceIn(1, 99)) {
            out.write(byteArrayOf(0x1B, 0x40)) // ESC @ – reset
            var y = 0
            while (y < image.height) {
                val band = minOf(255, image.height - y)
                out.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, (wb and 0xFF).toByte(), (wb shr 8).toByte(), (band and 0xFF).toByte(), (band shr 8).toByte()))
                out.write(data, y * wb, band * wb)
                y += band
            }
            if (feedToGap) out.write(byteArrayOf(0x1D, 0x0C)) else out.write(byteArrayOf(0x1B, 0x64, 0x03))
        }
        return listOf(out.toByteArray())
    }
}

/** TSPL (SIZE/GAP/BITMAP/PRINT) for label printers with a gap sensor. */
class TsplDriver(private val dpmm: Float, private val gapMm: Float, private val density: Int) : GenericDriver() {
    override fun printJob(image: PrintImage, copies: Int): List<ByteArray> {
        val (wb, data) = pack(image, image.width, 0, true)
        val out = ByteArrayOutputStream()
        fun cmd(t: String) = out.write((t + "\r\n").toByteArray(Charsets.US_ASCII))
        cmd("SIZE ${fmt(image.width / dpmm)} mm,${fmt(image.height / dpmm)} mm")
        cmd("GAP ${fmt(gapMm)} mm,0 mm")
        cmd("DIRECTION 1,0")
        cmd("DENSITY ${density.coerceIn(0, 15)}")
        cmd("CLS")
        out.write("BITMAP 0,0,$wb,${image.height},0,".toByteArray(Charsets.US_ASCII))
        out.write(data)
        out.write("\r\n".toByteArray())
        cmd("PRINT ${copies.coerceIn(1, 99)},1")
        return listOf(out.toByteArray())
    }

    private fun fmt(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
}
