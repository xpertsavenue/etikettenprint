package de.etiketten.studio

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import de.etiketten.studio.printer.DeviceSettings
import de.etiketten.studio.printer.GenericDriver
import de.etiketten.studio.printer.GenericEscPosDriver
import de.etiketten.studio.printer.PrintError
import de.etiketten.studio.printer.PrintImage
import de.etiketten.studio.printer.PrinterConnection
import de.etiketten.studio.printer.PrinterDriver
import de.etiketten.studio.printer.PrinterModel
import de.etiketten.studio.printer.PrinterModels
import de.etiketten.studio.printer.PrinterStatus
import de.etiketten.studio.printer.Raster
import de.etiketten.studio.printer.TsplDriver
import de.etiketten.studio.printer.driverFor
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Printing to thermal label printers over Bluetooth. Models from the table (printers.json) get
 * their own driver (printer/); unknown ones fall back to one of two common printer languages:
 *  * ESC/POS raster (GS v 0) - most mini/receipt-style thermal printers,
 *  * TSPL (SIZE/GAP/BITMAP/PRINT) - most label printers with a gap sensor.
 * Classic Bluetooth printers keep one serial port profile (SPP) link open, BLE printers
 * get each job written once to their first writable characteristic.
 */
enum class Protocol(val title: String) { EscPos("ESC/POS (Mini-/Bondrucker)"), Tspl("TSPL (Etikettendrucker)") }

class PrintSettings(
    var protocol: Protocol = Protocol.EscPos,
    /** Dots per mm: 8 = 203 dpi, 11.8 = 300 dpi. */
    var dpmm: Float = 8f,
    /** Printable width of the print head in mm (ESC/POS: 48 mm = 384 dots is typical). */
    var headWidthMm: Float = 48f,
    /** TSPL darkness 0..15. */
    var density: Int = 8,
    /** Gap between labels in mm (TSPL). */
    var gapMm: Float = 2f,
    /** ESC/POS: feed to the next label after printing. */
    var feedToGap: Boolean = true,
    /** Print the label turned by 90° (for printers that take the roll sideways). */
    var rotate: Boolean = false,
    var copies: Int = 1,
    var deviceAddress: String = "",
    var deviceName: String = "",
) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences("printer", Context.MODE_PRIVATE).edit()
            .putString("protocol", protocol.name).putFloat("dpmm", dpmm).putFloat("head", headWidthMm)
            .putInt("density", density).putFloat("gap", gapMm).putBoolean("feed", feedToGap)
            .putBoolean("rotate", rotate).putString("addr", deviceAddress).putString("name", deviceName).apply()
    }

    companion object {
        /** Settings of the known printer at [address]; they survive a restart. */
        fun device(ctx: Context, address: String) =
            DeviceSettings.decode(ctx.getSharedPreferences("printer", Context.MODE_PRIVATE).getString(DeviceSettings.key(address), null))

        fun saveDevice(ctx: Context, address: String, d: DeviceSettings) {
            ctx.getSharedPreferences("printer", Context.MODE_PRIVATE).edit().putString(DeviceSettings.key(address), d.encode()).apply()
        }

        fun load(ctx: Context): PrintSettings {
            val p = ctx.getSharedPreferences("printer", Context.MODE_PRIVATE)
            return PrintSettings(
                enumOr(p.getString("protocol", null), Protocol.EscPos), p.getFloat("dpmm", 8f), p.getFloat("head", 48f),
                p.getInt("density", 8), p.getFloat("gap", 2f), p.getBoolean("feed", true), p.getBoolean("rotate", false),
                1, p.getString("addr", "") ?: "", p.getString("name", "") ?: "",
            )
        }
    }
}

/** [model] = name from the printer table; [printer] = known model or a device that reports itself as a printer. */
data class FoundDevice(val address: String, val name: String, val ble: Boolean, val paired: Boolean, val model: String? = null, val printer: Boolean = false)

object PrintData {
    /** The label as a generic printer prints it: black/white, at the printer's resolution. */
    fun printBitmap(label: Label, s: PrintSettings): Bitmap {
        var bmp = Render.renderLabel(label, s.dpmm, true)
        if (s.rotate) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(90f) }, false)
        return bmp
    }

    /** [printBitmap], shrunk to the print head for ESC/POS. */
    private fun genericBitmap(label: Label, s: PrintSettings): Bitmap {
        var bmp = printBitmap(label, s)
        val head = (s.headWidthMm * s.dpmm).roundToInt().coerceAtLeast(8)
        if (s.protocol == Protocol.EscPos && bmp.width > head) {
            val f = head.toFloat() / bmp.width
            bmp = Bitmap.createScaledBitmap(bmp, head, (bmp.height * f).roundToInt().coerceAtLeast(1), false)
        }
        return bmp
    }

    /**
     * M110 family: only the printable area at 8 dots/mm - 1 mm off each side (at most 384 dots),
     * 1.5 mm off top and bottom (docs/druckerprotokoll.md §1).
     */
    // shortcut: margins fixed to the M110 series; read them from papers.json once A5 has it.
    fun printableBitmap(label: Label): Bitmap {
        val full = Render.renderLabel(label, 8f, true)
        val x = minOf(8, full.width / 2)
        val y = minOf(12, (full.height - 1) / 2)
        val w = minOf(Raster.printableWidthDots(label.widthMm), full.width - x).coerceAtLeast(1)
        return Bitmap.createBitmap(full, x, y, w, full.height - 2 * y)
    }

    fun genericDriver(s: PrintSettings): PrinterDriver = when (s.protocol) {
        Protocol.EscPos -> GenericEscPosDriver((s.headWidthMm * s.dpmm).roundToInt().coerceAtLeast(8), s.feedToGap)
        Protocol.Tspl -> TsplDriver(s.dpmm, s.gapMm, s.density)
    }

    /** All bytes of a job for a generic printer, in one buffer. */
    fun genericJob(label: Label, s: PrintSettings): ByteArray =
        genericDriver(s).printJob(genericBitmap(label, s).toPrintImage(), s.copies).single()

    private fun Bitmap.toPrintImage() = PrintImage(width, height, IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) })

    /** The image and driver for one job on an open connection. */
    fun job(c: PrinterConnection, label: Label, s: PrintSettings): Pair<PrintImage, PrinterDriver> =
        if (c.driver is GenericDriver) genericBitmap(label, s).toPrintImage() to genericDriver(s)
        else printableBitmap(label).toPrintImage() to c.driver
}

@SuppressLint("MissingPermission")
class BluetoothPrinter(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    val available get() = adapter != null
    val enabled get() = adapter?.isEnabled == true

    fun paired(): List<FoundDevice> = runCatching {
        adapter?.bondedDevices.orEmpty().map { device(it, it.name ?: it.address, it.type == BluetoothDevice.DEVICE_TYPE_LE, true) }
    }.getOrDefault(emptyList())

    private fun device(d: BluetoothDevice, name: String, ble: Boolean, paired: Boolean): FoundDevice {
        val model = models(ctx).forBluetoothName(name)?.displayName
        val imaging = runCatching { d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.IMAGING }.getOrDefault(false)
        return FoundDevice(d.address, name, ble, paired, model, model != null || imaging)
    }

    private var receiver: BroadcastReceiver? = null
    private var leCallback: ScanCallback? = null

    /** Looks for printers nearby (classic and BLE) for about 12 seconds. */
    fun scan(onFound: (FoundDevice) -> Unit, onDone: () -> Unit) {
        val a = adapter ?: return onDone()
        stopScan()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == BluetoothDevice.ACTION_FOUND) {
                    val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
                        i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    d?.let { runCatching { onFound(device(it, it.name ?: "", it.type == BluetoothDevice.DEVICE_TYPE_LE, it.bondState == BluetoothDevice.BOND_BONDED)) } }
                }
            }
        }
        receiver = r
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, IntentFilter(BluetoothDevice.ACTION_FOUND), Context.RECEIVER_EXPORTED)
        else ctx.registerReceiver(r, IntentFilter(BluetoothDevice.ACTION_FOUND))
        runCatching { a.startDiscovery() }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                val name = runCatching { d.name }.getOrNull() ?: result.scanRecord?.deviceName ?: return
                main.post { onFound(device(d, name, true, false)) }
            }
        }
        leCallback = cb
        runCatching { a.bluetoothLeScanner?.startScan(cb) }
        main.postDelayed({ stopScan(); onDone() }, 12000)
    }

    fun stopScan() {
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        leCallback?.let { cb -> runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) } }
        leCallback = null
        runCatching { adapter?.cancelDiscovery() }
    }

    /** Live state of the open connection; reset when it breaks. */
    val status: StateFlow<PrinterStatus> get() = linkStatus

    /** Opens the lasting connection on a background thread; [done] gets null or an error text. */
    fun connect(address: String, done: (String?) -> Unit) {
        val a = adapter ?: return done("Dieses Gerät hat kein Bluetooth")
        Thread { val err = ensureConnected(a, address); main.post { done(err) } }.start()
    }

    /** Connects again to the last printer, e.g. after the link broke. */
    fun reconnect(done: (String?) -> Unit) = lastAddress?.let { connect(it, done) } ?: done("Wähl zuerst einen Drucker.")

    fun disconnect() = synchronized(Companion) { connection?.close(); connection = null }

    /** The model from the printer table for a Bluetooth name, null for unknown printers. */
    fun modelFor(name: String): PrinterModel? = models(ctx).forBluetoothName(name)

    /** Sends setting commands in the driver of the printer at [address]; false when it is not connected. */
    fun send(address: String, commands: (PrinterDriver) -> List<ByteArray>): Boolean =
        connection?.takeIf { lastAddress == address }?.let { it.send(commands(it.driver)) } ?: false

    /**
     * Prints on a background thread over the lasting connection (classic) or sends once (BLE);
     * [done] gets null or an error text.
     */
    fun print(address: String, preferBle: Boolean, label: Label, s: PrintSettings, progress: (String) -> Unit, done: (String?) -> Unit) {
        val a = adapter ?: return done("Dieses Gerät hat kein Bluetooth")
        Thread {
            val dev = runCatching { a.getRemoteDevice(address) }.getOrNull()
            if (dev == null) { main.post { done("Drucker nicht gefunden") }; return@Thread }
            val type = runCatching { dev.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)
            val ble = { sendBle(dev, PrintData.genericJob(label, s)) { main.post { progress(it) } } }
            val err = if (preferBle || type == BluetoothDevice.DEVICE_TYPE_LE) ble()
            else {
                main.post { progress("Verbinde (Bluetooth) …") }
                val connErr = ensureConnected(a, address)
                if (connErr != null && type == BluetoothDevice.DEVICE_TYPE_DUAL) ble()
                else connErr ?: connection.let { c ->
                    if (c == null) return@let PrintError.NotConnected.message
                    main.post { progress("Drucke …") }
                    val (img, driver) = PrintData.job(c, label, s)
                    c.print(img, s.copies, driver)?.message
                }
            }
            main.post { done(err) }
        }.start()
    }

    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    /** Keeps an open link to the same printer, otherwise opens a new one (§2). Blocks. */
    private fun ensureConnected(a: BluetoothAdapter, address: String): String? = synchronized(Companion) {
        connection?.let { if (it.isOpen && lastAddress == address) return null; it.close() }
        connection = null
        val dev = runCatching { a.getRemoteDevice(address) }.getOrNull() ?: return "Drucker nicht gefunden"
        runCatching { a.cancelDiscovery() }
        Thread.sleep(100)
        val socket = runCatching { dev.createRfcommSocketToServiceRecord(SPP).also { it.connect() } }.getOrNull()
            ?: runCatching { dev.createInsecureRfcommSocketToServiceRecord(SPP).also { it.connect() } }.getOrNull()
            ?: return "Verbindung zum Drucker fehlgeschlagen. Schalte ihn ein und prüf, ob er gekoppelt ist."
        val model = runCatching { dev.name }.getOrNull()?.let { models(ctx).forBluetoothName(it) }
        val driver = driverFor(model) { PrintData.genericDriver(PrintSettings.load(ctx)) }
        connection = runCatching {
            PrinterConnection(socket.inputStream, socket.outputStream, driver, model, linkStatus, onClose = { socket.close() })
        }.getOrElse { runCatching { socket.close() }; return "Verbindung zum Drucker fehlgeschlagen: ${it.message}" }
        lastAddress = address
        // What the user set for this printer, in case it does not keep it after switching off.
        connection?.send(PrintSettings.device(ctx, address).commands(driver))
        null
    }

    companion object {
        // One link for the whole app, so it outlives the print screen.
        private val linkStatus = MutableStateFlow(PrinterStatus())
        @Volatile private var connection: PrinterConnection? = null
        @Volatile private var lastAddress: String? = null
        @Volatile private var modelTable: PrinterModels? = null

        private fun models(ctx: Context) = modelTable
            ?: PrinterModels(ctx.assets.open("printers.json").bufferedReader().use { it.readText() }).also { modelTable = it }
    }

    private val PREFERRED = listOf("0000ff00", "0000ffe0", "000018f0", "49535343", "e7810a71", "0000ae30", "0000ff80")

    private fun sendBle(dev: BluetoothDevice, data: ByteArray, progress: (String) -> Unit): String? {
        progress("Verbinde (Bluetooth LE) …")
        val connected = CountDownLatch(1)
        val discovered = CountDownLatch(1)
        val mtuDone = CountDownLatch(1)
        var mtu = 23
        var writeLatch = CountDownLatch(1)
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) connected.countDown()
            }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { discovered.countDown() }
            override fun onMtuChanged(g: BluetoothGatt, m: Int, status: Int) { if (status == BluetoothGatt.GATT_SUCCESS) mtu = m; mtuDone.countDown() }
            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { writeLatch.countDown() }
        }
        val gatt = dev.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE) ?: return "Bluetooth LE nicht möglich"
        try {
            if (!connected.await(12, TimeUnit.SECONDS)) return "Drucker antwortet nicht (Bluetooth LE)"
            gatt.discoverServices()
            if (!discovered.await(10, TimeUnit.SECONDS)) return "Drucker antwortet nicht (Dienste)"
            gatt.requestMtu(247)
            mtuDone.await(3, TimeUnit.SECONDS)
            val writable = gatt.services.filter { s ->
                val u = s.uuid.toString().lowercase()
                !u.startsWith("00001800") && !u.startsWith("00001801") && !u.startsWith("0000180a")
            }.flatMap { s -> s.characteristics.map { s to it } }.filter { (_, c) ->
                c.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
            val pick = writable.firstOrNull { (s, _) -> PREFERRED.any { s.uuid.toString().lowercase().startsWith(it) } } ?: writable.firstOrNull()
                ?: return "Kein Druckkanal am Drucker gefunden"
            val ch = pick.second
            val noResp = ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
            val type = if (noResp) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            val chunk = (mtu - 3).coerceIn(20, 244)
            var i = 0
            var fails = 0
            while (i < data.size) {
                val n = minOf(chunk, data.size - i)
                val part = data.copyOfRange(i, i + n)
                writeLatch = CountDownLatch(1)
                val ok = if (Build.VERSION.SDK_INT >= 33) gatt.writeCharacteristic(ch, part, type) == BluetoothGatt.GATT_SUCCESS
                else @Suppress("DEPRECATION") run { ch.writeType = type; ch.value = part; gatt.writeCharacteristic(ch) }
                if (!ok) {
                    if (++fails > 300) return "Drucker nimmt keine Daten an"
                    Thread.sleep(30); continue
                }
                writeLatch.await(2, TimeUnit.SECONDS)
                if (noResp) Thread.sleep(8)
                i += n
                if ((i / n) % 20 == 0) progress("Sende … ${i * 100 / data.size} %")
            }
            Thread.sleep(1000)
            return null
        } catch (e: Exception) {
            return "Übertragung abgebrochen: ${e.message}"
        } finally {
            runCatching { gatt.disconnect(); gatt.close() }
        }
    }
}
