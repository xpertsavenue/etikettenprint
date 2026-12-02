package de.etiketten.studio.printer

import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What the app knows about the printer; null = not reported yet. */
data class PrinterStatus(
    val connected: Boolean = false,
    val model: PrinterModel? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val paper: Boolean? = null,
    val coverOpen: Boolean? = null,
    val overheated: Boolean? = null,
    val firmware: String? = null,
    val serial: String? = null,
)

enum class PrintError(val message: String) {
    NotConnected("Drucker ist nicht verbunden. Schalte ihn ein und verbinde ihn erneut."),
    CoverOpen("Deckel ist offen. Schließ den Deckel und drucke erneut."),
    Overheated("Druckkopf ist zu heiß. Lass ihn kurz abkühlen und drucke erneut."),
    NoPaper("Kein Papier erkannt. Leg eine Etikettenrolle ein und drucke erneut."),
    Cancelled("Drucker hat den Druck abgebrochen. Prüf Papier und Deckel und drucke erneut."),
    Timeout("Drucker meldet kein Ende. Prüf Papier und Deckel und drucke erneut."),
    Disconnected("Verbindung zum Drucker abgebrochen. Verbinde ihn erneut und drucke dann."),
}

/**
 * One open RFCOMM link (docs/druckerprotokoll.md §2): one writer thread sends whole buffers from a
 * queue, one reader thread feeds [ResponseParser] and keeps [status] current. Android-free, so the
 * caller opens the socket and passes its streams; [onClose] closes the socket.
 */
class PrinterConnection(
    private val input: InputStream,
    private val output: OutputStream,
    val driver: PrinterDriver,
    model: PrinterModel?,
    private val status: MutableStateFlow<PrinterStatus> = MutableStateFlow(PrinterStatus()),
    private val printTimeoutMs: Long = 30_000,
    private val batteryIntervalMs: Long = 60_000,
    private val onClose: () -> Unit = {},
) {
    val state: StateFlow<PrinterStatus> get() = status

    private val queue = LinkedBlockingQueue<ByteArray>()
    private val closed = AtomicBoolean(false)
    private val printLock = Any()
    @Volatile private var pending: CompletableFuture<PrintError?>? = null

    val isOpen get() = !closed.get()

    init {
        status.value = PrinterStatus(connected = true, model = model)
        (driver.handshake() + driver.readSerial() + driver.readBattery()).forEach(queue::add)
        Thread(::writeLoop, "printer-write").apply { isDaemon = true }.start()
        Thread(::readLoop, "printer-read").apply { isDaemon = true }.start()
    }

    /**
     * Blocks until the printer reports the end of the job (at most [printTimeoutMs]); jobs run one
     * after another. Call it off the main thread. [jobDriver] lets unknown printers use the current
     * generic settings. Returns null when the label was printed.
     */
    fun print(image: PrintImage, copies: Int, jobDriver: PrinterDriver = driver): PrintError? = synchronized(printLock) {
        val s = status.value
        when {
            closed.get() || !s.connected -> return PrintError.NotConnected
            s.coverOpen == true -> return PrintError.CoverOpen
            s.overheated == true -> return PrintError.Overheated
            s.paper == false -> return PrintError.NoPaper
        }
        val job = jobDriver.printJob(image, copies)
        // shortcut: generic printers report nothing, so the call returns once the bytes are queued.
        if (!jobDriver.confirmsPrint) { job.forEach(queue::add); return null }
        val result = CompletableFuture<PrintError?>()
        pending = result
        if (closed.get()) result.complete(PrintError.Disconnected) // closed between the check and here
        job.forEach(queue::add)
        try {
            result.get(printTimeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            PrintError.Timeout
        } finally {
            pending = null
        }
    }

    /** Queues setting commands behind whatever is waiting; false when the link is closed. */
    fun send(commands: List<ByteArray>): Boolean {
        if (closed.get()) return false
        commands.forEach(queue::add)
        return true
    }

    /** Ends the link and resets the status; safe to call more than once. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        status.value = PrinterStatus()
        pending?.complete(PrintError.Disconnected)
        queue.clear()
        queue.add(STOP)
        runCatching { onClose() }
        runCatching { input.close() }
        runCatching { output.close() }
    }

    private fun writeLoop() {
        var nextBattery = System.currentTimeMillis() + batteryIntervalMs
        try {
            while (!closed.get()) {
                val wait = nextBattery - System.currentTimeMillis()
                val bytes = if (wait > 0) queue.poll(wait, TimeUnit.MILLISECONDS) else null
                if (bytes === STOP) break
                if (bytes != null) {
                    output.write(bytes)
                    output.flush()
                } else if (System.currentTimeMillis() >= nextBattery) {
                    nextBattery += batteryIntervalMs
                    if (pending == null) driver.readBattery().forEach(queue::add) // not in the middle of a job
                }
            }
        } catch (e: Exception) {
            // write failed: the printer is gone
        }
        close()
    }

    private fun readLoop() {
        val parser = ResponseParser()
        val buf = ByteArray(1024)
        try {
            while (!closed.get()) {
                val n = input.read(buf)
                if (n < 0) break
                parser.feed(buf.copyOf(n)).forEach(::handle)
            }
        } catch (e: Exception) {
            // read failed: the printer is gone
        }
        close()
    }

    private fun handle(e: PrinterEvent) {
        if (closed.get()) return
        when (e) {
            is PrinterEvent.Temperature -> status.update { it.copy(overheated = e.overheated) }
            is PrinterEvent.Battery -> status.update { it.copy(battery = e.percent ?: it.battery, charging = e.percent == null) }
            is PrinterEvent.Cover -> status.update { it.copy(coverOpen = e.open) }
            is PrinterEvent.Paper -> status.update { it.copy(paper = e.present) }
            is PrinterEvent.Firmware -> status.update { it.copy(firmware = e.version) }
            is PrinterEvent.SerialNumber -> status.update { it.copy(serial = e.value) }
            PrinterEvent.PrintDone -> pending?.complete(null)
            PrinterEvent.PrintCancelled -> {
                queue.clear() // as in the original: drop what is still waiting
                pending?.complete(PrintError.Cancelled)
            }
            else -> Unit
        }
    }

    private companion object {
        val STOP = ByteArray(0)
    }
}
