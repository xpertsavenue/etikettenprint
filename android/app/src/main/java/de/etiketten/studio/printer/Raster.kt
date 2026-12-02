package de.etiketten.studio.printer

/** ARGB pixels row by row – the pure-Kotlin stand-in for android.graphics.Bitmap. */
class PrintImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0 && pixels.size.toLong() == width.toLong() * height) {
            "Bild ${width}×$height passt nicht zu ${pixels.size} Pixeln"
        }
    }
}

/** Raster format of the M110 family (docs/druckerprotokoll.md §5). */
object Raster {
    const val HEAD_BYTES = 48
    const val HEAD_DOTS = HEAD_BYTES * 8

    /** Image width for a label: 1 mm margin on each side, 8 dots/mm, whole bytes, at most the print head. */
    fun printableWidthDots(labelWidthMm: Float): Int =
        minOf((labelWidthMm - 2f) * 8f, HEAD_DOTS.toFloat()).toInt() / 8 * 8

    /**
     * The complete `GS v 0` packet, every row padded to [HEAD_BYTES]. A pixel is black if its red
     * channel is below 128 (alpha is ignored, so render onto white). Dots beyond the last full byte are dropped.
     */
    fun pack(image: PrintImage): ByteArray {
        require(image.width in 8..HEAD_DOTS) { "Bildbreite ${image.width} Punkte, erlaubt sind 8 bis $HEAD_DOTS" }
        require(image.height <= 0xFFFF) { "Bildhöhe ${image.height} Punkte, erlaubt sind höchstens 65535" }
        val wb = image.width / 8
        val pad = HEAD_BYTES - wb
        // As in the original: zeros go in front of the image unless the gap is only 1 or 2 bytes.
        val left = if (pad > 2) pad else 0
        val head = byteArrayOf(0x1D, 0x76, 0x30, 0x00, HEAD_BYTES.toByte(), 0, image.height.toByte(), (image.height shr 8).toByte())
        val out = head.copyOf(head.size + HEAD_BYTES * image.height)
        for (y in 0 until image.height) for (x in 0 until wb * 8) {
            val red = (image.pixels[y * image.width + x] shr 16) and 0xFF
            if (red < 128) {
                val i = head.size + y * HEAD_BYTES + left + x / 8
                out[i] = (out[i].toInt() or (0x80 ushr (x % 8))).toByte()
            }
        }
        return out
    }
}
