package de.etiketten.studio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.print.PrintHelper
import de.etiketten.studio.printer.DeviceSettings
import de.etiketten.studio.printer.PaperType
import de.etiketten.studio.printer.PrinterDriver
import de.etiketten.studio.printer.StatusItem
import de.etiketten.studio.printer.StatusKind
import de.etiketten.studio.printer.Tone
import de.etiketten.studio.printer.statusItems
import kotlin.math.roundToInt

/** A small label for a test print from the start screen. */
fun testLabel(): Label = Label("Testdruck", 40f, 30f).apply {
    push(0f, 0f, 40f, 30f, newFrame(FrameStyle.Single))
    push(2f, 2f, 36f, 8f, Kind.Text("Testdruck", TextStyle(sizePt = 14f, bold = true, align = Align.Center)))
    push(2f, 10.5f, 36f, 5f, Kind.Time(style = TextStyle(sizePt = 8f, align = Align.Center), format = TIME_FORMATS[1]))
    push(9f, 16f, 22f, 12f, newBarcode(BarFormat.Code128).apply { data = "TEST-123" })
}

private fun neededPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

private val PAPER_NAMES = listOf(PaperType.Gap to "Lückenetikett", PaperType.Continuous to "Endlospapier", PaperType.Mark to "Schwarzmarke")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrintScreen(label: Label, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val bt = remember { BluetoothPrinter(ctx) }
    val s = remember { PrintSettings.load(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    fun changed() { s.save(ctx); rev++ }
    var granted by remember {
        mutableStateOf(neededPermissions().all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED })
    }
    val found = remember { mutableStateListOf<FoundDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var copies by remember { mutableIntStateOf(1) }
    var showAll by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); message = null } }

    val status by bt.status.collectAsState()
    val model = remember(s.deviceName, rev) { bt.modelFor(s.deviceName) }
    val known = model != null
    var dev by remember(s.deviceAddress, rev) { mutableStateOf(PrintSettings.device(ctx, s.deviceAddress)) }

    fun refreshPaired() {
        if (!granted) return
        bt.paired().forEach { d -> if (found.none { it.address == d.address }) found.add(d) }
    }
    fun startScan() {
        if (!granted || scanning) return
        scanning = true
        refreshPaired()
        bt.scan(onFound = { d ->
            if (d.name.isNotBlank() && found.none { it.address == d.address }) found.add(d)
        }, onDone = { scanning = false })
    }
    fun connect() {
        if (s.deviceAddress.isEmpty() || !granted || !bt.enabled || connecting) return
        connecting = true
        error = null
        bt.connect(s.deviceAddress) { err -> connecting = false; error = err }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res.values.all { it }
        if (granted) startScan() else error = "Ohne Bluetooth-Erlaubnis kann die App nicht drucken. Erlaube Bluetooth und versuch es erneut."
    }
    DisposableEffect(Unit) {
        refreshPaired()
        onDispose { bt.stopScan() }
    }
    // Known printers report their state, so connect as soon as the page opens.
    LaunchedEffect(s.deviceAddress, granted, known) { if (known) connect() }

    fun print(what: Label, n: Int) {
        if (s.deviceAddress.isEmpty()) { error = "Wähl unten zuerst einen Drucker."; return }
        if (!granted) { permLauncher.launch(neededPermissions()); return }
        if (!bt.enabled) { error = "Bluetooth ist aus. Schalte Bluetooth ein und drucke erneut."; return }
        bt.stopScan(); scanning = false
        s.copies = n
        busy = true
        error = null
        progress = "Bereite Druck vor …"
        val ble = found.firstOrNull { it.address == s.deviceAddress }?.ble == true
        bt.print(s.deviceAddress, ble, what, s, progress = { progress = it }) { err ->
            busy = false
            progress = null
            error = err
            if (err == null) message = "Gedruckt"
        }
    }

    /** Saves the printer's settings and sends [commands] for what changed, if it is connected. */
    fun setDevice(d: DeviceSettings, commands: (PrinterDriver) -> List<ByteArray>) {
        dev = d
        PrintSettings.saveDevice(ctx, s.deviceAddress, d)
        if (!bt.send(s.deviceAddress, commands)) message = "Gespeichert. Die App sendet es beim nächsten Verbinden."
    }

    val preview = remember(rev, known, label.toJson().toString()) {
        (if (known) PrintData.printableBitmap(label) else PrintData.printBitmap(label, s)).asImageBitmap()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Zurück") } },
                title = { Text("Drucken") },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(Space.s4).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            if (known && granted) PrinterStatusView(statusItems(status), connecting, ::connect)

            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium).padding(Space.s4), contentAlignment = Alignment.Center) {
                Image(
                    preview, "Druckvorschau",
                    Modifier.heightIn(max = 220.dp).aspectRatio(preview.width.toFloat() / preview.height).border(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    filterQuality = FilterQuality.None,
                )
            }
            Text(
                "${label.name} · ${mm(label.widthMm)} × ${mm(label.heightMm)} mm · ${preview.width} × ${preview.height} Punkte",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Exemplare", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                OutlinedIconButton(onClick = { copies = (copies - 1).coerceAtLeast(1) }, enabled = copies > 1) { Icon(Icons.Outlined.Remove, "Ein Exemplar weniger") }
                Text("$copies", Modifier.width(Space.s7).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                OutlinedIconButton(onClick = { copies = (copies + 1).coerceAtMost(99) }, enabled = copies < 99) { Icon(Icons.Outlined.Add, "Ein Exemplar mehr") }
            }

            Button(onClick = { print(label, copies) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Print, null)
                Spacer(Modifier.width(Space.s3))
                Text(if (s.deviceAddress.isEmpty()) "Etikett drucken" else "Drucken auf ${s.deviceName}")
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                progress?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

            Section("Drucker")
            if (!bt.available) Text("Dieses Gerät hat kein Bluetooth.", color = MaterialTheme.colorScheme.error)
            else {
                if (!granted) {
                    FilledTonalButton(onClick = { permLauncher.launch(neededPermissions()) }) { Text("Bluetooth erlauben") }
                } else {
                    if (!bt.enabled) {
                        OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) { Text("Bluetooth einschalten") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { startScan() }, enabled = !scanning) {
                            Icon(Icons.Outlined.BluetoothSearching, null)
                            Spacer(Modifier.width(Space.s2))
                            Text(if (scanning) "Suche läuft …" else "Drucker suchen")
                        }
                        if (scanning) CircularProgressIndicator(Modifier.padding(start = Space.s3).size(20.dp), strokeWidth = 2.dp)
                    }
                }
                // Only printers by default; the rest (headphones, phones …) behind a link.
                val visible = found.filter { showAll || it.printer || it.address == s.deviceAddress }
                val hidden = found.size - visible.size
                if (visible.isEmpty() && granted) Text("Noch kein Drucker gefunden. Schalte den Drucker ein und tippe auf „Drucker suchen“.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                visible.sortedWith(compareByDescending<FoundDevice> { it.address == s.deviceAddress }.thenByDescending { it.printer }.thenByDescending { it.paired }).forEach { d ->
                    val sel = d.address == s.deviceAddress
                    Card(
                        Modifier.fillMaxWidth().clickable { s.deviceAddress = d.address; s.deviceName = d.name.ifBlank { d.address }; changed() },
                        colors = CardDefaults.cardColors(containerColor = if (sel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(Modifier.padding(Space.s3), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (sel) Icons.Filled.Bluetooth else Icons.Outlined.Bluetooth, if (sel) "Gewählter Drucker" else "Bluetooth-Gerät",
                                tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(Modifier.padding(start = Space.s3).weight(1f)) {
                                Text(d.name.ifBlank { "Unbekanntes Gerät" }, style = if (sel) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                                Text(
                                    listOfNotNull(d.model, d.address, if (d.ble) "Bluetooth LE" else "Bluetooth", if (d.paired) "gekoppelt" else null).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (sel) Text("gewählt", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (hidden > 0) TextButton(onClick = { showAll = true }) { Text("$hidden weitere Bluetooth-Geräte zeigen") }
                else if (showAll) TextButton(onClick = { showAll = false }) { Text("Nur Drucker zeigen") }
            }

            if (known) {
                Section("Papiertyp")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    PAPER_NAMES.forEach { (t, name) ->
                        FilterChip(
                            dev.paperType == t, { setDevice(dev.copy(paperType = t)) { it.setPaperType(t) } }, label = { Text(name) },
                            leadingIcon = if (dev.paperType == t) { { Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) } } else null,
                        )
                    }
                }
                Hint("Ohne Auswahl bleibt die Einstellung des Druckers.")

                Section("Druckdichte")
                SwitchRow("Dichte selbst einstellen", dev.density != null) { on ->
                    if (on) setDevice(dev.copy(density = DEFAULT_LEVEL)) { it.setDensity(DEFAULT_LEVEL) } else setDevice(dev.copy(density = null)) { emptyList() }
                }
                dev.density?.let { d ->
                    SliderRow("Dichte", d.toFloat(), DeviceSettings.LEVELS.first.toFloat()..DeviceSettings.LEVELS.last.toFloat(), { it.roundToInt().toString() }, 1f,
                        { dev = dev.copy(density = it.roundToInt()) }, { setDevice(dev) { drv -> drv.setDensity(dev.density ?: d) } })
                } ?: Hint("Der Drucker druckt mit seiner eigenen Dichte.")

                Section("Automatisch ausschalten")
                SwitchRow("Stufe selbst einstellen", dev.autoOff != null) { on ->
                    if (on) setDevice(dev.copy(autoOff = DEFAULT_AUTO_OFF)) { it.setAutoOff(DEFAULT_AUTO_OFF) } else setDevice(dev.copy(autoOff = null)) { emptyList() }
                }
                dev.autoOff?.let { a ->
                    SliderRow("Stufe", a.toFloat(), DeviceSettings.LEVELS.first.toFloat()..DeviceSettings.LEVELS.last.toFloat(), { it.roundToInt().toString() }, 1f,
                        { dev = dev.copy(autoOff = it.roundToInt()) }, { setDevice(dev) { drv -> drv.setAutoOff(dev.autoOff ?: a) } })
                }
                Hint("Was eine Stufe in Minuten bedeutet, ist noch nicht bekannt. Am A421 gemessen: Stufe 4.")

                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.padding(top = Space.s2)) {
                    // Only for models that can measure their paper; the A421 ignores the command.
                    if (model?.paperLearn == true) FilledTonalButton(onClick = {
                        message = if (bt.send(s.deviceAddress) { it.calibratePaper() }) "Drucker misst das Papier ein" else "Verbinde zuerst den Drucker."
                    }, enabled = !busy) { Text("Papier einmessen") }
                    OutlinedButton(onClick = { print(testLabel(), 1) }, enabled = !busy) { Text("Testdruck") }
                }
            } else {
                Section("Druckersprache")
                Protocol.entries.forEach { p ->
                    FilterChip(s.protocol == p, { s.protocol = p; changed() }, label = { Text(p.title) })
                }
                Hint("Welche Sprache dein Drucker spricht, steht meist in seiner Anleitung. Kommt nichts oder Zeichensalat heraus, probier die andere.")
                Section("Auflösung")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    FilterChip(s.dpmm == 8f, { s.dpmm = 8f; changed() }, label = { Text("203 dpi") })
                    FilterChip(s.dpmm != 8f, { s.dpmm = 11.81f; changed() }, label = { Text("300 dpi") })
                }
                if (s.protocol == Protocol.EscPos) {
                    SliderRow("Druckbreite des Druckers", s.headWidthMm, 20f..110f, { "${it.roundToInt()} mm" }, 1f, { s.headWidthMm = it; rev++ }, { changed() })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        listOf(48f, 72f, 104f).forEach { w -> FilterChip(s.headWidthMm == w, { s.headWidthMm = w; changed() }, label = { Text("${w.roundToInt()} mm") }) }
                    }
                    SwitchRow("Nach dem Druck zum nächsten Etikett vorschieben", s.feedToGap) { s.feedToGap = it; changed() }
                } else {
                    SliderRow("Druckdichte", s.density.toFloat(), 0f..15f, { it.roundToInt().toString() }, 1f, { s.density = it.roundToInt(); rev++ }, { changed() })
                    SliderRow("Abstand zwischen Etiketten", s.gapMm, 0f..10f, { "${mm(it)} mm" }, 0.5f, { s.gapMm = it; rev++ }, { changed() })
                }
                SwitchRow("Um 90° gedreht drucken", s.rotate) { s.rotate = it; changed() }
            }

            Section("Andere Wege")
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                OutlinedButton(onClick = {
                    PrintHelper(ctx).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }.printBitmap(label.name, PrintData.printBitmap(label, s))
                }) { Text("Android-Druckdienst") }
                TextButton(onClick = { Storage.sharePng(ctx, PrintData.printBitmap(label, s), label.name) }) { Text("Als Bild teilen") }
            }
            Spacer(Modifier.height(Space.s5))
        }
    }
}

private const val DEFAULT_LEVEL = 8
private const val DEFAULT_AUTO_OFF = 4

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun StatusItem.icon(): ImageVector = when (kind) {
    StatusKind.Ready -> Icons.Outlined.Print
    StatusKind.Battery -> if (tone == Tone.Hint) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull
    StatusKind.Charging -> Icons.Outlined.BatteryChargingFull
    StatusKind.Cover, StatusKind.Paper -> Icons.Outlined.ErrorOutline
    StatusKind.Heat -> Icons.Outlined.Thermostat
    StatusKind.Disconnected -> Icons.Outlined.BluetoothDisabled
}

/** D2: ready values as chips, hints and problems as banners that say what to do. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrinterStatusView(items: List<StatusItem>, connecting: Boolean, onReconnect: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        items.filter { it.tone != Tone.Ok }.forEach { item ->
            val (bg, fg) = if (item.tone == Tone.Error) c.errorContainer to c.onErrorContainer else c.tertiaryContainer to c.onTertiaryContainer
            Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = Space.s4, vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
                    Icon(item.icon(), if (item.tone == Tone.Error) "Fehler" else "Hinweis")
                    Text(item.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = Space.s3).weight(1f))
                    if (item.kind == StatusKind.Disconnected) {
                        if (connecting) CircularProgressIndicator(Modifier.size(20.dp), color = fg, strokeWidth = 2.dp)
                        else TextButton(onClick = onReconnect) { Text("Neu verbinden", color = fg) }
                    }
                }
            }
        }
        val ok = items.filter { it.tone == Tone.Ok }
        if (ok.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            ok.forEach { item ->
                Surface(color = c.secondaryContainer, contentColor = c.onSecondaryContainer, shape = MaterialTheme.shapes.small) {
                    Row(Modifier.height(32.dp).padding(horizontal = Space.s3), verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.icon(), "Status", Modifier.size(18.dp))
                        Text(item.text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = Space.s2))
                    }
                }
            }
        }
    }
}
