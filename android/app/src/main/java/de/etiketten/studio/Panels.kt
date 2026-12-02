package de.etiketten.studio

import androidx.compose.ui.text.font.FontFamily
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.FlipToFront
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

val decimalKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)

@Composable
fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
/** [font] shows each entry in its own typeface (font pickers). */
fun <T> Dropdown(current: String, items: List<T>, name: (T) -> String, modifier: Modifier = Modifier, font: ((String) -> FontFamily)? = null, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(current, Modifier.weight(1f), maxLines = 1, fontFamily = font?.invoke(current))
            Icon(Icons.Outlined.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item -> DropdownMenuItem(text = { Text(name(item), fontFamily = font?.invoke(name(item))) }, onClick = { open = false; onPick(item) }) }
        }
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, step: Float = 0f, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(format(value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = { v -> onChange(if (step > 0f) (v / step).roundToInt() * step else v) },
            valueRange = range,
            onValueChangeFinished = onDone,
            modifier = Modifier.height(32.dp),
        )
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

/** A number field in mm that writes back when the text is a valid number. */
@Composable
fun NumberField(label: String, value: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    var text by remember(value) { mutableStateOf(mm(value)) }
    OutlinedTextField(
        text,
        { t -> text = t; t.replace(',', '.').toFloatOrNull()?.let(onChange) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = decimalKeyboard,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextStyleEditor(st: EditorState, t: TextStyle, el: Element, text: String?) {
    val ctx = LocalContext.current
    // Same objects after an edit, so without this the picker keeps showing the old font.
    @Suppress("UNUSED_VARIABLE") val rev = st.rev
    var fontsRev by remember { mutableStateOf(0) }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = Fonts.add(ctx, uri)
            if (name == null) st.message = "Diese Schriftdatei konnte nicht gelesen werden"
            else { t.font = name; fontsRev++; st.changed() }
        }
    }
    Section("Schrift")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val names = remember(fontsRev) { Fonts.names() }
        Dropdown(t.font, names, { it }, Modifier.weight(1f), Fonts::family) { t.font = it; st.changed() }
        OutlinedButton(onClick = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")) }) { Text("Laden …") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            t.sizePt = SIZE_STEPS.lastOrNull { it < t.sizePt - 0.01f } ?: SIZE_STEPS.first(); st.changed()
        }) { Text("A−") }
        Text("${mm(t.sizePt)} pt", Modifier.width(70.dp).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = {
            t.sizePt = SIZE_STEPS.firstOrNull { it > t.sizePt + 0.01f } ?: SIZE_STEPS.last(); st.changed()
        }) { Text("A+") }
        Spacer(Modifier.width(8.dp))
        IconToggleButton(t.bold, { t.bold = it; st.changed() }) { Icon(Icons.Outlined.FormatBold, "Fett", tint = if (t.bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        IconToggleButton(t.italic, { t.italic = it; st.changed() }) { Icon(Icons.Outlined.FormatItalic, "Kursiv", tint = if (t.italic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        IconToggleButton(t.underline, { t.underline = it; st.changed() }) { Icon(Icons.Outlined.FormatUnderlined, "Unterstrichen", tint = if (t.underline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        IconToggleButton(t.strike, { t.strike = it; st.changed() }) { Icon(Icons.Outlined.StrikethroughS, "Durchgestrichen", tint = if (t.strike) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    SliderRow("Schriftgröße", t.sizePt, 4f..96f, { "${mm(it)} pt" }, 0.5f, { t.sizePt = it; st.changed(false) }, { st.commit() })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Align.entries.forEach { a -> FilterChip(t.align == a, { t.align = a; st.changed() }, label = { Text(a.title) }) }
    }
    SliderRow("Zeichenabstand", t.letterSpacing, 0f..3f, { "${String.format(Locale.GERMANY, "%.2f", it)} mm" }, 0.05f, { t.letterSpacing = it; st.changed(false) }, { st.commit() })
    SliderRow("Zeilenabstand", t.lineSpacing, 0.5f..3f, { String.format(Locale.GERMANY, "%.2f", it) }, 0.05f, { t.lineSpacing = it; st.changed(false) }, { st.commit() })
    SwitchRow("Weiß auf Schwarz", t.invert) { t.invert = it; st.changed() }
    // A table has no single text whose height the box could follow.
    if (text != null) OutlinedButton(onClick = { el.h = Render.textHeightMm(t, text, el.w); st.changed() }) { Text("Höhe an den Text anpassen") }
}

/** − value + for a small whole number. */
@Composable
private fun CountRow(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange(value - 1) }, enabled = value > range.first, modifier = Modifier.semantics { contentDescription = "Weniger $title" }) { Text("−") }
        Text("$value", Modifier.width(48.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        OutlinedButton(onClick = { onChange(value + 1) }, enabled = value < range.last, modifier = Modifier.semantics { contentDescription = "Mehr $title" }) { Text("+") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ElementPanel(st: EditorState, el: Element, onPickPhoto: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val rev = st.rev
    val ctx = LocalContext.current
    // Lower while the keyboard is open, so the label stays visible above the panel.
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val maxH = (LocalConfiguration.current.screenHeightDp * if (keyboard) 0.2f else 0.46f).dp
    Surface(shadowElevation = 10.dp, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(el.kind.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { st.duplicate() }) { Icon(Icons.Outlined.ContentCopy, "Duplizieren") }
                IconButton(onClick = { st.toFront() }) { Icon(Icons.Outlined.FlipToFront, "Nach vorne") }
                IconButton(onClick = { st.toBack() }) { Icon(Icons.Outlined.FlipToBack, "Nach hinten") }
                IconButton(onClick = { st.delete() }) { Icon(Icons.Outlined.Delete, "Löschen", tint = MaterialTheme.colorScheme.error) }
                IconButton(onClick = { st.commit(); st.selected = null }) { Icon(Icons.Outlined.Close, "Fertig") }
            }
            HorizontalDivider()
            Column(Modifier.heightIn(max = maxH).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
                when (val k = el.kind) {
                    is Kind.Text -> {
                        Section("Inhalt")
                        OutlinedTextField(k.text, { k.text = it; st.changed(false) }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 4)
                        TextStyleEditor(st, k.style, el, k.text)
                    }
                    is Kind.Time -> {
                        Section("Datum / Uhrzeit")
                        OutlinedTextField(k.prefix, { k.prefix = it; st.changed(false) }, label = { Text("Vortext (z. B. „Haltbar bis: “)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(Modifier.height(6.dp))
                        Dropdown(
                            Render.formatTime(k.format, k.live, k.timestamp, k.offsetDays),
                            TIME_FORMATS, { Render.formatTime(it, k.live, k.timestamp, k.offsetDays) }, Modifier.fillMaxWidth(),
                        ) { k.format = it; st.changed() }
                        SwitchRow("Immer das aktuelle Datum", k.live) { k.live = it; if (!it) k.timestamp = System.currentTimeMillis() / 1000; st.changed() }
                        if (!k.live) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    val c = Calendar.getInstance().apply { timeInMillis = k.timestamp * 1000 }
                                    DatePickerDialog(ctx, { _, y, m, d ->
                                        c.set(y, m, d); k.timestamp = c.timeInMillis / 1000; st.changed()
                                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                                }) { Text("Datum wählen") }
                                OutlinedButton(onClick = {
                                    val c = Calendar.getInstance().apply { timeInMillis = k.timestamp * 1000 }
                                    TimePickerDialog(ctx, { _, h, mi ->
                                        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, mi); k.timestamp = c.timeInMillis / 1000; st.changed()
                                    }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                                }) { Text("Uhrzeit wählen") }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Tage dazu (z. B. Haltbarkeit)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { k.offsetDays -= 1; st.changed() }) { Text("−") }
                            Text("${k.offsetDays}", Modifier.width(48.dp).padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(onClick = { k.offsetDays += 1; st.changed() }) { Text("+") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 7, 30, 90, 180, 365).forEach { d -> FilterChip(k.offsetDays == d, { k.offsetDays = d; st.changed() }, label = { Text(if (d == 0) "heute" else "+$d") }) }
                        }
                        TextStyleEditor(st, k.style, el, Render.timeText(k))
                    }
                    is Kind.Barcode -> {
                        Section("Barcode")
                        Dropdown(k.format.title, BarFormat.entries.toList(), { it.title }, Modifier.fillMaxWidth()) { f ->
                            k.format = f
                            if (Barcodes.problem(f, k.data) != null) k.data = f.sample
                            st.changed()
                        }
                        OutlinedTextField(k.data, { k.data = it; st.changed(false) }, label = { Text("Inhalt") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Text(k.format.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Section("Klartext")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextPos.entries.forEach { p -> FilterChip(k.textPos == p, { k.textPos = p; st.changed() }, label = { Text(p.title) }) }
                        }
                        if (k.textPos != TextPos.None) {
                            SliderRow("Textgröße", k.textSizePt, 4f..24f, { "${mm(it)} pt" }, 0.5f, { k.textSizePt = it; st.changed(false) }, { st.commit() })
                            Dropdown(k.font, Fonts.names(), { it }, Modifier.fillMaxWidth(), Fonts::family) { k.font = it; st.changed() }
                        }
                        if (k.format in listOf(BarFormat.Ean13, BarFormat.Ean8, BarFormat.UpcA)) {
                            SwitchRow("Lange Randstriche", k.longGuards) { k.longGuards = it; st.changed() }
                        }
                    }
                    is Kind.Qr -> {
                        Section("Inhalt des QR-Codes")
                        OutlinedTextField(k.data, { k.data = it; st.changed(false) }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "Webseite" to "https://www.example.com",
                                "WLAN" to "WIFI:T:WPA;S:MeinNetz;P:Passwort;;",
                                "Telefon" to "tel:+49123456789",
                                "E-Mail" to "mailto:name@example.com",
                                "Kontakt" to "BEGIN:VCARD\nVERSION:3.0\nN:Muster;Maria\nTEL:+49123456789\nEND:VCARD",
                            ).forEach { (n, v) -> FilterChip(false, { k.data = v; st.changed() }, label = { Text(n) }) }
                        }
                        Section("Fehlerkorrektur")
                        Dropdown(k.ecc.title, Ecc.entries.toList(), { it.title }, Modifier.fillMaxWidth()) { k.ecc = it; st.changed() }
                    }
                    is Kind.Icon -> {
                        Section("Icon")
                        var picking by remember { mutableStateOf(false) }
                        if (k.material.isNotEmpty()) Text(k.material, style = MaterialTheme.typography.bodyLarge)
                        FilledTonalButton(onClick = { picking = true }) { Text("Alle Icons durchsuchen") }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconKind.entries.forEach { ic ->
                                val bmp = remember(ic) { Render.preview(newIcon(ic), 10f, 10f, 10f) }
                                ChoiceTile(ic.title, bmp, 1f, small = true, selected = k.material.isEmpty() && k.icon == ic) { k.icon = ic; k.material = ""; st.changed() }
                            }
                        }
                        SwitchRow("Nur Umriss", k.outline) { k.outline = it; st.changed() }
                        if (picking) IconPickerDialog(onDismiss = { picking = false }) { picked ->
                            picking = false; k.icon = picked.icon; k.material = picked.material; st.changed()
                        }
                    }
                    is Kind.Shape -> {
                        Section("Form")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShapeKind.entries.forEach { s -> FilterChip(k.shape == s, { k.shape = s; st.changed() }, label = { Text(s.title) }) }
                        }
                        if (k.shape != ShapeKind.Line) SwitchRow("Ausgefüllt", k.filled) { k.filled = it; st.changed() }
                        if (!k.filled || k.shape == ShapeKind.Line) {
                            SliderRow("Linienstärke", k.strokeMm, 0.1f..4f, { "${String.format(Locale.GERMANY, "%.2f", it)} mm" }, 0.05f, { k.strokeMm = it; st.changed(false) }, { st.commit() })
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LineStyle.entries.forEach { s -> FilterChip(k.style == s, { k.style = s; st.changed() }, label = { Text(s.title) }) }
                            }
                        }
                        if (k.shape == ShapeKind.RoundRect) {
                            SliderRow("Eckenradius", k.cornerMm, 0f..20f, { "${mm(it)} mm" }, 0.1f, { k.cornerMm = it; st.changed(false) }, { st.commit() })
                        }
                    }
                    is Kind.Frame -> {
                        Section("Rahmen")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FrameStyle.entries.forEach { f ->
                                val bmp = remember(f) { Render.preview(newFrame(f), 30f, 20f, 4f) }
                                ChoiceTile(f.title, bmp, 1.5f, selected = k.style == f) { k.style = f; st.changed() }
                            }
                        }
                        SliderRow("Linienstärke", k.strokeMm, 0.1f..3f, { "${String.format(Locale.GERMANY, "%.2f", it)} mm" }, 0.05f, { k.strokeMm = it; st.changed(false) }, { st.commit() })
                        OutlinedButton(onClick = { el.x = 0f; el.y = 0f; el.w = st.label.widthMm; el.h = st.label.heightMm; el.rotation = 0f; st.changed() }) {
                            Text("An das Etikett anpassen")
                        }
                    }
                    is Kind.Table -> {
                        Section("Tabelle")
                        CountRow("Zeilen", k.rows, 1..MAX_TABLE_ROWS) { k.rows = it; st.changed() }
                        CountRow("Spalten", k.cols, 1..MAX_TABLE_COLS) { k.cols = it; st.changed() }
                        SliderRow("Linienstärke", k.strokeMm, 0.1f..1.5f, { "${String.format(Locale.GERMANY, "%.2f", it)} mm" }, 0.05f, { k.strokeMm = it; st.changed(false) }, { st.commit() })
                        Section("Zellen (Zeile · Spalte)")
                        for (row in 0 until k.rows) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (col in 0 until k.cols) OutlinedTextField(
                                k.cell(row, col), { k.setCell(row, col, it); st.changed(false) },
                                label = { Text("${row + 1} · ${col + 1}", maxLines = 1) },
                                modifier = Modifier.weight(1f), maxLines = 3,
                            )
                        }
                        TextStyleEditor(st, k.style, el, null)
                    }
                    is Kind.Image -> {
                        Section("Foto")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val thumb = remember(k.path) { Render.source(k.path)?.let { android.graphics.Bitmap.createScaledBitmap(it, 96, (96f * it.height / it.width).roundToInt().coerceAtLeast(1), true).asImageBitmap() } }
                            if (thumb != null) Image(thumb, null, Modifier.size(56.dp), filterQuality = FilterQuality.Medium)
                            Text(if (k.path.isEmpty()) "Beispielbild" else "Eigenes Foto", Modifier.padding(horizontal = 10.dp).weight(1f))
                            FilledTonalButton(onClick = onPickPhoto) { Text("Foto wählen") }
                        }
                        Section("Umwandlung für den Druck")
                        ImgMode.entries.forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                RadioButton(k.mode == m, { k.mode = m; st.changed() })
                                Column {
                                    Text(m.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(m.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (k.mode == ImgMode.Threshold) {
                            SliderRow("Schwelle", k.threshold.toFloat(), 1f..254f, { it.roundToInt().toString() }, 1f, { k.threshold = it.roundToInt(); st.changed(false) }, { st.commit() })
                        }
                        SliderRow("Helligkeit", k.brightness, -100f..100f, { it.roundToInt().toString() }, 1f, { k.brightness = it; st.changed(false) }, { st.commit() })
                        SliderRow("Kontrast", k.contrast, -100f..100f, { it.roundToInt().toString() }, 1f, { k.contrast = it; st.changed(false) }, { st.commit() })
                        SwitchRow("Umkehren (Negativ)", k.invert) { k.invert = it; st.changed() }
                        SwitchRow("Seitenverhältnis behalten", k.keepAspect) { k.keepAspect = it; st.changed() }
                        OutlinedButton(onClick = { k.threshold = 127; k.brightness = 0f; k.contrast = 0f; k.invert = false; st.changed() }) { Text("Zurücksetzen") }
                    }
                }

                Render.problem(el)?.let { Text("Hinweis: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }

                Section("Position und Größe (mm)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("X", el.x, Modifier.weight(1f)) { el.x = it; st.changed() }
                    NumberField("Y", el.y, Modifier.weight(1f)) { el.y = it; st.changed() }
                    NumberField("Breite", el.w, Modifier.weight(1f)) { if (it >= 0.5f) { el.w = it; st.changed() } }
                    NumberField("Höhe", el.h, Modifier.weight(1f)) { if (it >= 0.3f) { el.h = it; st.changed() } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { el.rotation = ((el.rotation - 90f) % 360f + 360f) % 360f; st.changed() }) { Text("↺ 90°") }
                    OutlinedButton(onClick = { el.rotation = (el.rotation + 90f) % 360f; st.changed() }) { Text("↻ 90°") }
                    OutlinedButton(onClick = { el.x = (st.label.widthMm - el.w) / 2f; st.changed() }) { Text("Waagrecht mittig") }
                    OutlinedButton(onClick = { el.y = (st.label.heightMm - el.h) / 2f; st.changed() }) { Text("Senkrecht mittig") }
                }
                SliderRow("Drehung", el.rotation, 0f..359f, { "${it.roundToInt()}°" }, 1f, { el.rotation = it; st.changed(false) }, { st.commit() })
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
