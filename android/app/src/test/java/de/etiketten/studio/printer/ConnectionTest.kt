package de.etiketten.studio.printer

import java.io.File
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

/** Records every write+flush as one block, like the RFCOMM socket sees it. */
private class FakeOut : OutputStream() {
    val blocks = LinkedBlockingQueue<String>()
    private var current = java.io.ByteArrayOutputStream()
    override fun write(b: Int) = current.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = current.write(b, off, len)
    override fun flush() { blocks.add(hex(current.toByteArray())); current = java.io.ByteArrayOutputStream() }
    fun next(): String = blocks.poll(2, TimeUnit.SECONDS) ?: error("nothing written")
}

class ConnectionTest {
    private val printer = PipedOutputStream()
    private val input = PipedInputStream(printer, 4096)
    private val out = FakeOut()
    private val img = image(48, 16) { x, _ -> x < 8 }
    private var conn: PrinterConnection? = null

    private fun open(timeoutMs: Long = 2_000, batteryMs: Long = 60_000) =
        PrinterConnection(input, out, M108TADriver(), null, printTimeoutMs = timeoutMs, batteryIntervalMs = batteryMs).also { conn = it }

    private fun answer(h: String) { printer.write(bytes(h)); printer.flush() }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 2_000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timed out: $what" }; Thread.sleep(5) }
    }

    /** Runs print on another thread, as the app does, and returns a handle to its result. */
    private fun printAsync(c: PrinterConnection): LinkedBlockingQueue<Any> {
        val r = LinkedBlockingQueue<Any>()
        Thread { r.add(c.print(img, 1) ?: "ok") }.start()
        return r
    }

    @After fun tearDown() { conn?.close() }

    @Test fun driverChoiceFollowsTheModelTable() {
        val models = PrinterModels(File("src/main/assets/printers.json").readText())
        val generic = GenericEscPosDriver(384, true)
        assertTrue(driverFor(models.forBluetoothName("Q828G63R7830146")) { generic } is M108TADriver)
        val m110 = driverFor(models.forBluetoothName("M002ABC")) { generic }
        assertEquals(M110Driver::class, m110::class)
        assertTrue(driverFor(models.forBluetoothName("JBL Flip 5")) { generic } === generic)
        assertTrue(driverFor(models.forBluetoothName("M110C123")) { generic } === generic) // own flow, not analysed
    }

    @Test fun sendsHandshakeSerialAndBatteryOneByOne() {
        open()
        assertEquals(listOf("1F 11 38", "1F 11 12", "1F 11 13", "1F 11 07", "1F 11 09", "1F 11 08"), List(6) { out.next() })
    }

    @Test fun statusFollowsTheAnswers() {
        val c = open()
        answer("1A 17 03 1A 05 98 1A 03 A8 1A 07 02 04 08")
        answer("1A 08 " + "Q828G63R7830146".map { "%02X".format(it.code) }.joinToString(" ") + " 1A 04 58 1A 06 89")
        waitFor("status") { c.state.value.battery == 88 && c.state.value.paper == true }
        assertEquals(
            PrinterStatus(true, null, 88, false, paper = true, coverOpen = false, overheated = false, firmware = "2.4.8", serial = "Q828G63R7830146"),
            c.state.value,
        )
        answer("1A 04 A4")
        waitFor("charging") { c.state.value.charging }
        assertEquals(88, c.state.value.battery)
    }

    @Test fun printWaitsForDone() {
        val c = open()
        repeat(6) { out.next() }
        val r = printAsync(c)
        assertEquals(listOf("1F 11 35 00", "1B 40", "1F 11 21 01", hex(Raster.pack(img))), List(4) { out.next() })
        assertNull("must still wait", r.poll(200, TimeUnit.MILLISECONDS))
        answer("1A 0F 0C")
        assertEquals("ok", r.poll(2, TimeUnit.SECONDS))
    }

    @Test fun nextJobStartsOnlyAfterTheFirstIsDone() {
        val c = open()
        repeat(6) { out.next() }
        val first = printAsync(c)
        repeat(4) { out.next() }
        val second = printAsync(c)
        assertNull("second job sent too early", out.blocks.poll(300, TimeUnit.MILLISECONDS))
        answer("1A 0F 0C")
        assertEquals("ok", first.poll(2, TimeUnit.SECONDS))
        assertEquals("1F 11 35 00", out.next())
        answer("1A 0F 0C")
        assertEquals("ok", second.poll(2, TimeUnit.SECONDS))
    }

    @Test fun timeoutAndCancel() {
        val c = open(timeoutMs = 300)
        assertEquals(PrintError.Timeout, c.print(img, 1))
        val r = printAsync(c)
        waitFor("second job sent") { out.blocks.size >= 14 } // 6 queries + 2 jobs of 4
        answer("1A 0B B8")
        assertEquals(PrintError.Cancelled, r.poll(2, TimeUnit.SECONDS))
        assertTrue(c.isOpen)
    }

    @Test fun errorStatusBlocksThePrint() {
        val c = open()
        repeat(6) { out.next() }
        for ((msg, err) in listOf("1A 05 99" to PrintError.CoverOpen, "1A 03 A9" to PrintError.Overheated, "1A 06 88" to PrintError.NoPaper)) {
            answer(msg)
            waitFor(msg) { c.state.value.run { coverOpen == true || overheated == true || paper == false } }
            assertEquals(err, c.print(img, 1))
            answer("1A 05 98 1A 03 A8 1A 06 89") // back to good
            waitFor("ok") { c.state.value.run { coverOpen == false && overheated == false && paper == true } }
        }
        assertNull("blocked jobs must send nothing", out.blocks.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test fun brokenLinkResetsStatusAndEndsTheJob() {
        val c = open()
        answer("1A 04 58")
        waitFor("battery") { c.state.value.battery == 88 }
        val r = printAsync(c)
        waitFor("job sent") { out.blocks.size >= 10 }
        printer.close() // printer switched off
        assertEquals(PrintError.Disconnected, r.poll(2, TimeUnit.SECONDS))
        waitFor("closed") { !c.isOpen }
        assertEquals(PrinterStatus(), c.state.value)
        assertFalse(c.state.value.connected)
        assertEquals(PrintError.NotConnected, c.print(img, 1))
    }

    @Test fun settingsAreQueuedOnlyWhileOpen() {
        val c = open()
        repeat(6) { out.next() }
        assertTrue(c.send(c.driver.calibratePaper()))
        assertEquals("1B 4E 10", out.next())
        c.close()
        assertFalse(c.send(c.driver.calibratePaper()))
    }

    @Test fun batteryIsAskedAgain() {
        open(batteryMs = 150)
        repeat(6) { out.next() }
        assertEquals("1F 11 08", out.next())
        assertEquals("1F 11 08", out.next())
    }
}
