package de.etiketten.studio.printer

/** M110, M108, M110s, M150 …; only commands from docs/druckerprotokoll.md §3.1. */
open class M110Driver : PrinterDriver {
    override fun handshake() = listOf(
        command(0x1F, 0x11, 0x38),
        command(0x1F, 0x11, 0x12),
        command(0x1F, 0x11, 0x13),
        command(0x1F, 0x11, 0x07),
    )

    /** Init and image in one block, written once per copy (§4). */
    override fun printJob(image: PrintImage, copies: Int): List<ByteArray> {
        checkCopies(copies)
        val block = command(0x1B, 0x40) + Raster.pack(image)
        return List(copies) { block }
    }

    override fun setDensity(n: Int) = if (n == 0) emptyList() else listOf(command(0x1F, 0x11, 0x02, n))

    override fun setPaperType(type: PaperType) = listOf(command(0x1F, 0x11, type.code))

    override fun setAutoOff(n: Int) = listOf(command(0x1B, 0x4E, 0x07, n))

    override fun readBattery() = listOf(command(0x1F, 0x11, 0x08))

    override fun readSerial() = listOf(command(0x1F, 0x11, 0x09))

    override fun calibratePaper() = listOf(command(0x1B, 0x4E, 0x10))

    protected fun checkCopies(copies: Int) = require(copies in 1..255) { "Exemplare $copies, erlaubt sind 1 bis 255" }

    /** Rejects values that do not fit into a byte instead of silently truncating them. */
    protected fun command(vararg values: Int) = ByteArray(values.size) {
        require(values[it] in 0..255) { "Wert ${values[it]} passt nicht in ein Byte" }
        values[it].toByte()
    }
}

/** A421: the printer repeats the label itself, so the image is sent only once (§4). */
class M108TADriver : M110Driver() {
    override fun printJob(image: PrintImage, copies: Int): List<ByteArray> {
        checkCopies(copies)
        return listOf(
            command(0x1F, 0x11, 0x35, 0x00),
            command(0x1B, 0x40),
            command(0x1F, 0x11, 0x21, copies),
            Raster.pack(image),
        )
    }
}
