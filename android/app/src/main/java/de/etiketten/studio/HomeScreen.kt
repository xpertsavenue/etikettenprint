package de.etiketten.studio

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun mm(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(Locale.GERMANY, "%.1f", v)

@Composable
fun LabelThumb(label: Label, modifier: Modifier = Modifier, maxPx: Int = 360) {
    // Drawn in the background so the start screen opens at once.
    val key = label.toJson().toString()
    val bmp by produceState<Bitmap?>(null, key) {
        value = withContext(Dispatchers.Default) {
            val ppm = (maxPx / maxOf(label.widthMm, label.heightMm)).coerceIn(2f, 12f)
            Render.renderLabel(Label.parse(key), ppm, false)
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(10.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(
            b.asImageBitmap(), null,
            Modifier.aspectRatio(label.widthMm / label.heightMm).border(1.dp, MaterialTheme.colorScheme.outlineVariant),
            filterQuality = FilterQuality.Medium,
        ) else Box(Modifier.aspectRatio(label.widthMm / label.heightMm).background(LabelPaper).border(1.dp, MaterialTheme.colorScheme.outlineVariant))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(refresh: Int, onOpen: (String, Label) -> Unit, onNew: (Label) -> Unit, onPrinter: () -> Unit) {
    val ctx = LocalContext.current
    var listRev by remember { mutableStateOf(0) }
    val saved = remember(refresh, listRev) { Storage.list(ctx) }
    var newDialog by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var appMenu by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var deleteAsk by remember { mutableStateOf<Delete?>(null) }
    val templates = remember(refresh, listRev) { Templates.list(ctx) }
    val templateRow = rememberLazyListState()
    var message by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); message = null } }
    // A new own template is first in the row, so bring the row back to its start.
    fun templateAdded(text: String) { listRev++; templateRow.requestScrollToItem(0); message = text }
    val printer = remember(refresh) { PrintSettings.load(ctx) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Storage.readDesign(ctx, uri)?.let { onNew(it) }
    }
    val templateImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (Templates.import(ctx, uri)) templateAdded("Vorlage importiert")
        else message = "Wähle eine Vorlage im .json-Format"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Text("Etiketten-Studio") },
                actions = {
                    IconButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                        Icon(Icons.Outlined.FolderOpen, "Entwurf öffnen")
                    }
                    IconButton(onClick = onPrinter) { Icon(Icons.Outlined.Bluetooth, "Drucker") }
                    Box {
                        IconButton(onClick = { appMenu = true }) { Icon(Icons.Outlined.MoreVert, "Mehr") }
                        DropdownMenu(expanded = appMenu, onDismissRequest = { appMenu = false }) {
                            DropdownMenuItem(text = { Text("Über") }, onClick = { appMenu = false; about = true })
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val bt = remember { BluetoothPrinter(ctx) }
                val status by bt.status.collectAsState()
                val known = remember(printer.deviceName) { bt.modelFor(printer.deviceName) != null }
                Card(
                    onClick = onPrinter,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Bluetooth, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Drucker", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (printer.deviceAddress.isEmpty()) "Noch kein Drucker gewählt – hier verbinden"
                                else if (!known) "${printer.deviceName} · ${printer.protocol.title}"
                                else if (!status.connected) "${printer.deviceName} · nicht verbunden"
                                else listOfNotNull(printer.deviceName, "verbunden", status.battery?.let { "Akku $it %" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(onClick = { newDialog = true }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Neues Etikett", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge)
                            Text("Größe wählen und loslegen", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Vorlagen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { templateImporter.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Vorlage importieren") }
                    }
                    LazyRow(state = templateRow, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(templates) { t ->
                            TemplateCard(
                                t,
                                onOpen = { onNew(t.label.copy()) },
                                onShare = { Storage.shareDesign(ctx, t.label) },
                                onDelete = { deleteAsk = Delete("Vorlage löschen?", t.label.name) { t.file?.delete() } },
                            )
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (saved.isEmpty()) "Meine Etiketten – noch keine gespeichert" else "Meine Etiketten",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(saved, key = { it.id }) { s ->
                Card(
                    onClick = { onOpen(s.id, s.label) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    LabelThumb(s.label, Modifier.fillMaxWidth().height(110.dp), 300)
                    Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(s.label.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${mm(s.label.widthMm)} × ${mm(s.label.heightMm)} mm · " +
                                    SimpleDateFormat("dd.MM.yy", Locale.GERMANY).format(Date(s.modified)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box {
                            IconButton(onClick = { menuFor = s.id }) { Icon(Icons.Outlined.MoreVert, "Mehr") }
                            DropdownMenu(expanded = menuFor == s.id, onDismissRequest = { menuFor = null }) {
                                DropdownMenuItem(text = { Text("Duplizieren") }, onClick = {
                                    menuFor = null
                                    val copy = s.label.copy().apply { name = "$name (Kopie)" }
                                    Storage.save(ctx, Storage.newId(), copy); listRev++
                                })
                                DropdownMenuItem(text = { Text("Als Vorlage speichern") }, onClick = {
                                    menuFor = null; Templates.save(ctx, s.label); templateAdded("Als Vorlage gespeichert")
                                })
                                DropdownMenuItem(text = { Text("Entwurf teilen") }, onClick = { menuFor = null; Storage.shareDesign(ctx, s.label) })
                                DropdownMenuItem(text = { Text("Löschen", color = MaterialTheme.colorScheme.error) }, onClick = {
                                    menuFor = null; deleteAsk = Delete("Etikett löschen?", s.label.name) { Storage.delete(ctx, s.id) }
                                })
                            }
                        }
                    }
                }
            }
        }
    }

    if (about) AlertDialog(
        onDismissRequest = { about = false },
        title = { Text("Etiketten-Studio") },
        text = {
            Text(
                "Design: Xprts Ave\n\nSchriften\nOverpass – SIL Open Font License 1.1\nRoboto – Apache License 2.0\n\n" +
                    "Google Fonts (mitgeliefert)\nAmatic SC, Anton, Bebas Neue, Caveat, Courier Prime, Dancing Script, Fredoka, " +
                    "Lobster, Nunito, Oswald, Pacifico, Patrick Hand, Playfair Display – SIL Open Font License 1.1\n" +
                    "Permanent Marker, Roboto Slab, Special Elite – Apache License 2.0\n" +
                    "Lizenztexte liegen in der App unter assets/fonts/lizenzen.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = { TextButton(onClick = { about = false }) { Text("Schließen") } },
    )
    deleteAsk?.let { d ->
        AlertDialog(
            onDismissRequest = { deleteAsk = null },
            title = { Text(d.title) },
            text = { Text("„${d.name}“ wird gelöscht.") },
            confirmButton = { TextButton(onClick = { d.run(); deleteAsk = null; listRev++ }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteAsk = null }) { Text("Abbrechen") } },
        )
    }
    if (newDialog) SizeDialog(
        title = "Neues Etikett",
        initialW = 50f, initialH = 30f, initialName = "Neues Etikett",
        onDismiss = { newDialog = false },
        onOk = { name, w, h -> newDialog = false; onNew(Label(name, w, h)) },
    )
}

/** A deletion waiting for confirmation. */
private class Delete(val title: String, val name: String, val run: () -> Unit)

/** An independent copy, so editing never changes the template or original. */
private fun Label.copy(): Label = Label.parse(toJson().toString())

@Composable
private fun TemplateCard(t: Templates.Template, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = Modifier.width(160.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        LabelThumb(t.label, Modifier.fillMaxWidth().height(96.dp), 240)
        Row(Modifier.height(56.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.label.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${mm(t.label.widthMm)} × ${mm(t.label.heightMm)}\u202Fmm",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Only own templates can be shared or deleted.
            if (t.file != null) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Mehr zur Vorlage ${t.label.name}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Vorlage teilen") }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Löschen", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/** Choose a label size: the printer's paper sizes or an own size in mm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SizeDialog(title: String, initialW: Float, initialH: Float, initialName: String, onDismiss: () -> Unit, onOk: (String, Float, Float) -> Unit) {
    val ctx = LocalContext.current
    val sizes = remember { paperSizes(ctx) }
    var name by remember { mutableStateOf(initialName) }
    var w by remember { mutableStateOf(mm(initialW)) }
    var h by remember { mutableStateOf(mm(initialH)) }
    val wf = w.replace(',', '.').toFloatOrNull()
    val hf = h.replace(',', '.').toFloatOrNull()
    // Labels saved with another width keep it, for example when only the name changes.
    val widthOk = wf != null && (wf in CUSTOM_WIDTH_MM || w == mm(initialW) && wf in 5f..300f)
    val heightOk = hf != null && hf in 5f..300f
    val widths = "${mm(CUSTOM_WIDTH_MM.start)} bis ${mm(CUSTOM_WIDTH_MM.endInclusive)}"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Papiergröße (Breite × Höhe in mm)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    sizes.forEach { (pw, ph) ->
                        FilterChip(
                            selected = wf == pw && hf == ph,
                            onClick = { w = mm(pw); h = mm(ph) },
                            label = { Text("${mm(pw)}×${mm(ph)}") },
                        )
                    }
                }
                Text("Eigene Größe: $widths\u202Fmm breit", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        w, { w = it }, label = { Text("Breite mm") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = decimalKeyboard,
                        isError = !widthOk,
                        supportingText = if (widthOk) null else { { Text("Gib $widths ein") } },
                    )
                    OutlinedTextField(
                        h, { h = it }, label = { Text("Höhe mm") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = decimalKeyboard,
                        isError = !heightOk,
                        supportingText = if (heightOk) null else { { Text("Gib 5 bis 300 ein") } },
                    )
                }
                Text(
                    "Rand ohne Druck: ${mm(MARGIN_X_MM)}\u202Fmm seitlich, ${mm(MARGIN_Y_MM)}\u202Fmm oben und unten",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { val t = w; w = h; h = t }) { Text("Hoch ↔ Quer") }
            }
        },
        confirmButton = { TextButton(enabled = widthOk && heightOk, onClick = { onOk(name.ifBlank { "Etikett" }, wf!!, hf!!) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
