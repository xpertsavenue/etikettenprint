package de.etiketten.studio.printer

/** Paper types and their byte in `1F 11 cc` (docs/druckerprotokoll.md §3.3). */
enum class PaperType(val code: Int) {
    Continuous(0x0B),
    Gap(0x0A),
    /** Black mark or transparent labels. */
    Mark(0x26),
}

/**
 * Turns actions into the bytes of one printer family. Nothing is sent here: the caller writes
 * every element of the returned list, in order, as one write each.
 */
interface PrinterDriver {
    /** True if the printer reports `1A 0F 0C`/`1A 0B B8` after a job, so the next job waits for it. */
    val confirmsPrint: Boolean get() = true
    /** Queries to send once after connecting. */
    fun handshake(): List<ByteArray>
    fun printJob(image: PrintImage, copies: Int): List<ByteArray>
    /** [n] = 0 yields nothing, as in the original. The valid range is not known yet. */
    fun setDensity(n: Int): List<ByteArray>
    fun setPaperType(type: PaperType): List<ByteArray>
    /** The unit of [n] is not known yet. */
    fun setAutoOff(n: Int): List<ByteArray>
    fun readBattery(): List<ByteArray>
    fun readSerial(): List<ByteArray>
    fun calibratePaper(): List<ByteArray>
}
