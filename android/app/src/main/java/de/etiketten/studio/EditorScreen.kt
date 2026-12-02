package de.etiketten.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.print.PrintHelper
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Tool(val title: String, val icon: ImageVector) {
    Text("Text", Icons.Outlined.TextFields),
    Time("Zeit", Icons.Outlined.Schedule),
    Barcode("Barcode", Icons.Outlined.ViewWeek),
    Qr("QR-Code", Icons.Outlined.QrCode2),
    Photo("Foto", Icons.Outlined.Image),
    Icon("Icons", Icons.Outlined.StarOutline),
    Shape("Formen", Icons.Outlined.Category),
    Frame("Rahmen", Icons.Outlined.CropSquare),
    Line("Linie", Icons.Outlined.HorizontalRule),
    Table("Tabelle", Icons.Outlined.TableChart),
    Layers("Ebenen", Icons.Outlined.Layers),
    Label("Etikett", Icons.Outlined.AspectRatio),
}

/** Corners of an element on screen (rotated), in the order top-left, top-right, bottom-right, bottom-left. */
private fun corners(el: Element, origin: Offset, scale: Float): List<Offset> {
    val cx = origin.x + (el.x + el.w / 2f) * scale
    val cy = origin.y + (el.y + el.h / 2f) * scale
    val a = Math.toRadians(el.rotation.toDouble())
    val c = cos(a).toFloat(); val s = sin(a).toFloat()
    val hw = el.w * scale / 2f; val hh = el.h * scale / 2f
    return listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh).map { (x, y) -> Offset(cx + x * c - y * s, cy + x * s + y * c) }
}

/** Point in the element's own (unrotated) mm coordinates. */
private fun toLocal(el: Element, p: Offset, origin: Offset, scale: Float): Offset {
    val cx = origin.x + (el.x + el.w / 2f) * scale
    val cy = origin.y + (el.y + el.h / 2f) * scale
    val a = Math.toRadians(-el.rotation.toDouble())
    val c = cos(a).toFloat(); val s = sin(a).toFloat()
    val dx = p.x - cx; val dy = p.y - cy
    return Offset((dx * c - dy * s) / scale + el.w / 2f, (dx * s + dy * c) / scale + el.h / 2f)
}

private fun hit(label: Label, p: Offset, origin: Offset, scale: Float, slopMm: Float): Element? =
    label.elements.asReversed().firstOrNull { el ->
        val l = toLocal(el, p, origin, scale)
        l.x >= -slopMm && l.y >= -slopMm && l.x <= el.w + slopMm && l.y <= el.h + slopMm
    }

private enum class Drag { None, Move, Resize, Rotate, Pan }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(st: EditorState, onBack: () -> Unit, onPrint: () -> Unit) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val rev = st.rev
    var chooser by remember { mutableStateOf<Tool?>(null) }
    var menu by remember { mutableStateOf(false) }
    var replacePhotoFor by remember { mutableStateOf<Long?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(st.message) { st.message?.let { snack.showSnackbar(it); st.message = null } }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = replacePhotoFor
        replacePhotoFor = null
        if (uri == null) return@rememberLauncherForActivityResult
        val path = Storage.importImage(ctx, uri)
        val bmp = path?.let { Render.source(it) }
        if (path == null || bmp == null) { st.message = "Dieses Bild konnte nicht gelesen werden"; return@rememberLauncherForActivityResult }
        val el = st.label.find(target)
        val k = el?.kind
        if (el != null && k is Kind.Image) {
            k.path = path
            if (k.keepAspect) el.h = el.w * bmp.height / bmp.width
            st.changed()
        } else {
            val aspect = bmp.width.toFloat() / bmp.height
            val lw = st.label.widthMm; val lh = st.label.heightMm
            var h = lh * 0.8f
            var w = h * aspect
            if (w > lw * 0.8f) { w = lw * 0.8f; h = w / aspect }
            st.addCentered(newImage(path), w, h)
        }
    }
    val pickPhoto: (Long?) -> Unit = { id ->
        replacePhotoFor = id
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun addTool(t: Tool) {
        val lw = st.label.widthMm; val lh = st.label.heightMm
        when (t) {
            Tool.Text -> st.addCentered(newText(), min(lw * 0.7f, 40f), 7f)
            Tool.Time -> st.addCentered(newTime(), min(lw * 0.7f, 32f), 5f)
            Tool.Qr -> { val s = min(lh * 0.6f, 20f); st.addCentered(newQr("https://www.example.com"), s, s) }
            Tool.Line -> st.addCentered(newShape(ShapeKind.Line), min(lw * 0.7f, 40f), 1.5f)
            Tool.Photo -> pickPhoto(null)
            Tool.Table -> st.addCentered(newTable(), min(lw * 0.8f, 40f), min(lh * 0.5f, 14f))
            else -> chooser = t
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Zurück") } },
                title = {
                    Column(Modifier.clickable { chooser = Tool.Label }) {
                        Text(st.label.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text("${mm(st.label.widthMm)} × ${mm(st.label.heightMm)} mm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { st.undo() }, enabled = st.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Rückgängig") }
                    IconButton(onClick = { st.redo() }, enabled = st.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Wiederholen") }
                    IconButton(onClick = { st.mono = !st.mono }) {
                        Icon(if (st.mono) Icons.Filled.Contrast else Icons.Outlined.Contrast, "Druckansicht", tint = if (st.mono) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onPrint) { Icon(Icons.Outlined.Print, "Drucken", tint = MaterialTheme.colorScheme.primary) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Mehr") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Etikett-Größe und Name") }, onClick = { menu = false; chooser = Tool.Label })
                            DropdownMenuItem(text = { Text("Ebenen") }, onClick = { menu = false; chooser = Tool.Layers })
                            DropdownMenuItem(
                                text = { Text("Etikett spiegeln") },
                                trailingIcon = { if (st.label.mirror) Icon(Icons.Outlined.Check, "Eingeschaltet") },
                                onClick = { menu = false; st.label.mirror = !st.label.mirror; st.changed() },
                            )
                            DropdownMenuItem(text = { Text("Als Bild in der Galerie speichern") }, onClick = {
                                menu = false
                                val ok = Storage.savePng(ctx, Render.renderLabel(st.label, 12f, st.mono), st.label.name)
                                st.message = if (ok) "Bild gespeichert (Bilder/Etiketten)" else "Speichern fehlgeschlagen"
                            })
                            DropdownMenuItem(text = { Text("Als Bild teilen") }, onClick = {
                                menu = false; Storage.sharePng(ctx, Render.renderLabel(st.label, 12f, st.mono), st.label.name)
                            })
                            DropdownMenuItem(text = { Text("Entwurf teilen") }, onClick = { menu = false; Storage.shareDesign(ctx, st.label) })
                            DropdownMenuItem(text = { Text("Über Android-Druckdienst drucken") }, onClick = {
                                menu = false
                                PrintHelper(ctx).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                                    .printBitmap(st.label.name, Render.renderLabel(st.label, 11.8f, true))
                            })
                        }
                    }
                },
            )
        },
    ) { pad ->
        // The panel's fields must stay above the keyboard.
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            LabelCanvas(st, Modifier.weight(1f).fillMaxWidth())
            val sel = st.selectedElement
            if (sel != null) {
                ElementPanel(st, sel, onPickPhoto = { pickPhoto(sel.id) })
            } else {
                ToolBar(onTool = { addTool(it) })
            }
        }
    }

    when (val c = chooser) {
        Tool.Barcode -> ChooserDialog("Barcode-Art", onDismiss = { chooser = null }) {
            BarFormat.entries.forEach { f ->
                ChoiceTile(f.title, Render.preview(newBarcode(f), 30f, 14f, 6f), 30f / 14f) {
                    chooser = null; st.addCentered(newBarcode(f), min(st.label.widthMm * 0.8f, 36f), min(st.label.heightMm * 0.6f, 15f))
                }
            }
        }
        Tool.Icon -> IconPickerDialog(onDismiss = { chooser = null }) { kind ->
            chooser = null; val s = min(st.label.heightMm * 0.5f, 12f); st.addCentered(kind, s, s)
        }
        Tool.Shape -> ChooserDialog("Formen", onDismiss = { chooser = null }) {
            ShapeKind.entries.forEach { k ->
                ChoiceTile(k.title, Render.preview(newShape(k), 16f, 11f, 8f), 16f / 11f) {
                    chooser = null
                    if (k == ShapeKind.Line) st.addCentered(newShape(k), min(st.label.widthMm * 0.7f, 40f), 1.5f)
                    else st.addCentered(newShape(k), min(st.label.widthMm * 0.4f, 20f), min(st.label.heightMm * 0.5f, 14f))
                }
            }
        }
        Tool.Frame -> ChooserDialog("Rahmen", onDismiss = { chooser = null }) {
            FrameStyle.entries.forEach { k ->
                ChoiceTile(k.title, Render.preview(newFrame(k), 30f, 20f, 5f), 1.5f) {
                    chooser = null
                    // Frames go behind everything else and cover the whole label.
                    val id = st.label.push(0f, 0f, st.label.widthMm, st.label.heightMm, newFrame(k))
                    st.label.find(id)?.let { f -> st.label.elements.remove(f); st.label.elements.add(0, f) }
                    st.selected = id
                    st.changed()
                }
            }
        }
        Tool.Layers -> LayersDialog(st, onDismiss = { chooser = null })
        Tool.Label -> SizeDialog(
            title = "Etikett", initialW = st.label.widthMm, initialH = st.label.heightMm, initialName = st.label.name,
            onDismiss = { chooser = null },
            onOk = { name, w, h ->
                chooser = null
                st.label.name = name
                // Frames that covered the whole label grow with it.
                st.label.elements.forEach { el ->
                    if (el.kind is Kind.Frame && abs(el.w - st.label.widthMm) < 0.6f && abs(el.h - st.label.heightMm) < 0.6f) { el.w = w; el.h = h }
                }
                st.label.widthMm = w; st.label.heightMm = h
                st.changed()
            },
        )
        else -> {}
    }
}

@Composable
private fun ToolBar(onTool: (Tool) -> Unit) {
    Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Tool.entries.forEach { t ->
                Column(
                    Modifier.width(68.dp).clickable { onTool(t) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Tools that add an element stand out from the two that open a dialog.
                    val adds = t < Tool.Layers
                    Box(
                        Modifier.size(42.dp).background(if (adds) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(t.icon, null, tint = if (adds) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(t.title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChooserDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@Composable
fun ChoiceTile(title: String, bmp: android.graphics.Bitmap, aspect: Float, small: Boolean = false, selected: Boolean = false, onClick: () -> Unit) {
    val w = if (small) 64.dp else 112.dp
    Column(
        Modifier.width(w).clickable(onClick = onClick)
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val img = remember(bmp) { bmp.asImageBitmap() }
        Image(img, title, Modifier.fillMaxWidth().aspectRatio(aspect), filterQuality = FilterQuality.Medium)
        Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun LayersDialog(st: EditorState, onDismiss: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val rev = st.rev
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ebenen (oben = vorne)") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(st.label.elements.asReversed().toList(), key = { it.id }) { el ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (el.id == st.selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { st.selected = el.id; onDismiss() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(el.kind.title, style = MaterialTheme.typography.titleSmall)
                            Text(el.summary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { st.moveLayer(el, true) }) { Icon(Icons.Outlined.KeyboardArrowUp, "Nach vorne") }
                        IconButton(onClick = { st.moveLayer(el, false) }) { Icon(Icons.Outlined.KeyboardArrowDown, "Nach hinten") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
    )
}

@Composable
private fun LabelCanvas(st: EditorState, modifier: Modifier) {
    val rev = st.rev
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize(1, 1)) }
    val density = LocalDensity.current
    val handleR = with(density) { 14.dp.toPx() }
    val rotateGap = with(density) { 30.dp.toPx() }

    val lw = st.label.widthMm
    val lh = st.label.heightMm
    val margin = with(density) { 28.dp.toPx() }
    val fit = max(0.5f, min((size.width - 2 * margin) / lw, (size.height - 2 * margin) / lh))
    val scale = fit * zoom
    val origin = Offset((size.width - lw * scale) / 2f, (size.height - lh * scale) / 2f) + pan
    // Render at a resolution close to the screen's (stepped so zooming doesn't re-render all the time).
    val ppm = min(24f, max(4f, ceil(scale / 2f) * 2f))
    val bmp = remember(rev, ppm, st.mono, lw, lh) { Render.renderLabel(st.label, ppm, st.mono).asImageBitmap() }

    val accent = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.tertiary
    val edge = MaterialTheme.colorScheme.outlineVariant
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { size = it }
                .pointerInput(st) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val s0 = currentScale(st, size, zoom, margin)
                        val o0 = currentOrigin(st, size, s0, pan)
                        val start = unmirrored(st.label, down.position, o0, s0)
                        var mode = Drag.None
                        val sel = st.selectedElement
                        if (sel != null) {
                            val cs = corners(sel, o0, s0)
                            val topMid = Offset((cs[0].x + cs[1].x) / 2f, (cs[0].y + cs[1].y) / 2f)
                            val center = Offset((cs[0].x + cs[2].x) / 2f, (cs[0].y + cs[2].y) / 2f)
                            val dir = (topMid - center).let { val l = it.getDistance().coerceAtLeast(1f); Offset(it.x / l, it.y / l) }
                            val rotHandle = topMid + dir * rotateGap
                            if ((start - cs[2]).getDistance() < handleR * 1.8f) mode = Drag.Resize
                            else if ((start - rotHandle).getDistance() < handleR * 1.8f) mode = Drag.Rotate
                        }
                        if (mode == Drag.None) {
                            val h = hit(st.label, start, o0, s0, 1.2f)
                            if (h != null) {
                                if (st.selected != h.id) st.commit()
                                st.selected = h.id; mode = Drag.Move
                            } else {
                                if (st.selected != null) st.commit()
                                st.selected = null; mode = Drag.Pan
                            }
                        }
                        var moved = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val z = ev.calculateZoom()
                                val p = ev.calculatePan()
                                zoom = (zoom * z).coerceIn(0.4f, 8f)
                                pan += p
                                mode = Drag.Pan
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            val ch = pressed.first()
                            val drag = ch.positionChange()
                            if (drag == Offset.Zero) continue
                            moved = true
                            val s = currentScale(st, size, zoom, margin)
                            val o = currentOrigin(st, size, s, pan)
                            // Movement and position as the label's own coordinates see them.
                            val d = if (st.label.mirror) Offset(-drag.x, drag.y) else drag
                            val at = unmirrored(st.label, ch.position, o, s)
                            val el = st.selectedElement
                            when (mode) {
                                Drag.Move -> if (el != null) {
                                    el.x += d.x / s; el.y += d.y / s
                                    snap(el, st.label)
                                    st.changed(commit = false)
                                }
                                Drag.Resize -> if (el != null) {
                                    val a = Math.toRadians(-el.rotation.toDouble())
                                    val c = cos(a).toFloat(); val sn = sin(a).toFloat()
                                    val dw = (d.x * c - d.y * sn) / s
                                    val dh = (d.x * sn + d.y * c) / s
                                    val nw = max(1f, el.w + dw)
                                    val nh = max(0.5f, el.h + dh)
                                    val rw = nw - el.w; val rh = nh - el.h
                                    val ra = Math.toRadians(el.rotation.toDouble())
                                    val rc = cos(ra).toFloat(); val rs = sin(ra).toFloat()
                                    val cx = el.x + el.w / 2f + (rw / 2f * rc - rh / 2f * rs)
                                    val cy = el.y + el.h / 2f + (rw / 2f * rs + rh / 2f * rc)
                                    el.w = nw; el.h = nh; el.x = cx - nw / 2f; el.y = cy - nh / 2f
                                    st.changed(commit = false)
                                }
                                Drag.Rotate -> if (el != null) {
                                    val cx = o.x + (el.x + el.w / 2f) * s
                                    val cy = o.y + (el.y + el.h / 2f) * s
                                    var deg = Math.toDegrees(atan2((at.y - cy).toDouble(), (at.x - cx).toDouble())).toFloat() + 90f
                                    deg = ((deg % 360f) + 360f) % 360f
                                    val near = (deg / 90f).roundToInt() * 90f
                                    if (abs(deg - near) < 5f) deg = near % 360f
                                    el.rotation = deg.roundToInt().toFloat()
                                    st.changed(commit = false)
                                }
                                Drag.Pan -> pan += drag
                                Drag.None -> {}
                            }
                            ch.consume()
                        }
                        if (moved && mode != Drag.Pan) st.commit()
                    }
                }
        ) {
            // Label with a soft shadow.
            drawRect(Color(0x22000000), origin + Offset(3f, 4f), Size(lw * scale, lh * scale))
            drawImage(
                bmp,
                dstOffset = androidx.compose.ui.unit.IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize((lw * scale).roundToInt(), (lh * scale).roundToInt()),
                filterQuality = if (scale / ppm > 1.5f) FilterQuality.None else FilterQuality.Low,
            )
            drawRect(edge, origin, Size(lw * scale, lh * scale), style = Stroke(1f))
            // Dashed guide: only what is inside gets printed.
            val area = printableArea(lw, lh)
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            drawRect(edge, origin + Offset(area.left * scale, area.top * scale), Size(area.width * scale, area.height * scale), style = Stroke(1.dp.toPx(), pathEffect = dash))
            // The picture is already mirrored; the selection is drawn mirrored to match it.
            val axis = origin.x + mirrorSumMm(lw, lh) / 2f * scale
            // Centre guides while moving near the middle.
            val el = st.selectedElement ?: return@Canvas
            scale(if (st.label.mirror) -1f else 1f, 1f, Offset(axis, 0f)) {
                val cs = corners(el, origin, scale)
                val path = Path().apply { moveTo(cs[0].x, cs[0].y); cs.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                drawPath(path, accent, style = Stroke(2.5f))
                if (abs(el.x + el.w / 2f - lw / 2f) < 0.01f) drawLine(guide, Offset(origin.x + lw * scale / 2f, origin.y), Offset(origin.x + lw * scale / 2f, origin.y + lh * scale), 1.5f)
                if (abs(el.y + el.h / 2f - lh / 2f) < 0.01f) drawLine(guide, Offset(origin.x, origin.y + lh * scale / 2f), Offset(origin.x + lw * scale, origin.y + lh * scale / 2f), 1.5f)
                drawCircle(Color.White, handleR, cs[2]); drawCircle(accent, handleR, cs[2], style = Stroke(4f))
                val topMid = Offset((cs[0].x + cs[1].x) / 2f, (cs[0].y + cs[1].y) / 2f)
                val center = Offset((cs[0].x + cs[2].x) / 2f, (cs[0].y + cs[2].y) / 2f)
                val dir = (topMid - center).let { val l = it.getDistance().coerceAtLeast(1f); Offset(it.x / l, it.y / l) }
                val rh = topMid + dir * rotateGap
                drawLine(accent, topMid, rh, 2f)
                drawCircle(accent, handleR * 0.8f, rh)
                drawCircle(Color.White, handleR * 0.35f, rh)
            }
        }
        Text(
            (if (st.mono) "Druckansicht (Schwarz-Weiß)" else "${mm(lw)} × ${mm(lh)} mm") + if (st.label.mirror) " · gespiegelt" else "",
            Modifier.align(Alignment.BottomCenter).padding(6.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (zoom != 1f || pan != Offset.Zero) {
            TextButton(onClick = { zoom = 1f; pan = Offset.Zero }, modifier = Modifier.align(Alignment.BottomEnd)) { Text("Einpassen") }
        }
    }
}

private fun currentScale(st: EditorState, size: IntSize, zoom: Float, margin: Float): Float =
    max(0.5f, min((size.width - 2 * margin) / st.label.widthMm, (size.height - 2 * margin) / st.label.heightMm)) * zoom

private fun currentOrigin(st: EditorState, size: IntSize, scale: Float, pan: Offset) =
    Offset((size.width - st.label.widthMm * scale) / 2f, (size.height - st.label.heightMm * scale) / 2f) + pan

/** A screen point as it would be on the unmirrored label, so editing works the same on mirrored ones. */
private fun unmirrored(l: Label, p: Offset, origin: Offset, scale: Float) =
    if (l.mirror) Offset(2 * origin.x + mirrorSumMm(l.widthMm, l.heightMm) * scale - p.x, p.y) else p

/** Light snapping to the label's centre lines and edges. */
private fun snap(el: Element, l: Label) {
    if (el.rotation != 0f) return
    val t = 0.6f
    val cx = el.x + el.w / 2f
    val cy = el.y + el.h / 2f
    if (abs(cx - l.widthMm / 2f) < t) el.x = l.widthMm / 2f - el.w / 2f
    if (abs(cy - l.heightMm / 2f) < t) el.y = l.heightMm / 2f - el.h / 2f
    if (abs(el.x) < t) el.x = 0f
    if (abs(el.y) < t) el.y = 0f
    if (abs(el.x + el.w - l.widthMm) < t) el.x = l.widthMm - el.w
    if (abs(el.y + el.h - l.heightMm) < t) el.y = l.heightMm - el.h
}
