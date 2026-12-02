package de.etiketten.studio

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** Text sizes offered in steps (pt); the original stores a size index, default 3. */
val SIZE_STEPS = floatArrayOf(6f, 7f, 8f, 10f, 12f, 14f, 16f, 18f, 20f, 24f, 28f, 32f, 36f, 48f, 60f, 72f)
const val DEFAULT_SIZE_INDEX = 3

/** Date formats for the time element ({WT} = weekday, {MON} = month name). */
val TIME_FORMATS = listOf(
    "dd.MM.yyyy", "dd.MM.yyyy HH:mm", "dd.MM.yy", "yyyy-MM-dd", "yyyy-MM-dd HH:mm",
    "HH:mm", "HH:mm:ss", "dd. {MON} yyyy", "{WT}, dd.MM.yyyy", "MM/yyyy",
)

/** Margins in mm that the original keeps free on every paper of the A421's series (assets/papers.json). */
// shortcut: same for all those papers; store them on the Label once a series with other margins is offered.
const val MARGIN_X_MM = 1f
const val MARGIN_Y_MM = 1.5f
/** The print head: 384 dots at 8 dots per mm. */
const val MAX_PRINT_WIDTH_MM = 48f
/** Widths that can be chosen for an own label size. */
val CUSTOM_WIDTH_MM = 20f..50f

/** A rectangle in mm on the label (in px inside the renderer). */
data class Area(val left: Float, val top: Float, val width: Float, val height: Float)

const val MAX_TABLE_ROWS = 12
const val MAX_TABLE_COLS = 6

/** Start pixels of the cells+1 grid lines, each [line] px thick, spread evenly over [size] px. */
fun gridLines(size: Int, cells: Int, line: Int): IntArray = IntArray(cells + 1) { (it * (size - line) / cells.toFloat()).roundToInt() }

/** The part of a label that gets printed: whole mm of width from the left margin, at most the head's. */
fun printableArea(widthMm: Float, heightMm: Float): Area {
    // Whole mm because the printer takes whole bytes of 8 dots.
    val w = floor((widthMm - 2 * MARGIN_X_MM).coerceIn(0f, MAX_PRINT_WIDTH_MM))
    return Area(MARGIN_X_MM, MARGIN_Y_MM, w, (heightMm - 2 * MARGIN_Y_MM).coerceAtLeast(0f))
}

/**
 * Mirroring maps x to this minus x (mm). The axis is the middle of the printable area, not of the
 * label, so that whatever gets printed stays inside it on labels with uneven margins.
 */
fun mirrorSumMm(widthMm: Float, heightMm: Float): Float = printableArea(widthMm, heightMm).let { 2 * it.left + it.width }

enum class Align(val title: String){ Left("Links"), Center("Mitte"), Right("Rechts") }

enum class BarFormat(val title: String, val sample: String, val hint: String) {
    Code128("Code 128", "ABC-12345", "Buchstaben, Ziffern und Zeichen"),
    Code39("Code 39", "CODE39", "A-Z, 0-9 und - . \$ / + % Leerzeichen"),
    Ean13("EAN-13", "400638133393", "12 Ziffern (Prüfziffer wird ergänzt)"),
    Ean8("EAN-8", "9638507", "7 Ziffern (Prüfziffer wird ergänzt)"),
    UpcA("UPC-A", "03600029145", "11 Ziffern (Prüfziffer wird ergänzt)"),
    Itf("ITF (2 aus 5)", "12345678", "nur Ziffern"),
}

enum class TextPos(val title: String) { None("Keiner"), Above("Oben"), Below("Unten") }

enum class Ecc(val title: String) { L("Niedrig (7 %)"), M("Mittel (15 %)"), Q("Hoch (25 %)"), H("Sehr hoch (30 %)") }

enum class IconKind(val title: String) {
    Heart("Herz"), Star("Stern"), House("Haus"), Check("Haken"), Cross("Kreuz"),
    Warning("Achtung"), Bolt("Blitz"), Clock("Uhr"), Mail("Brief"), Arrow("Pfeil"),
    Pin("Ort"), Drop("Tropfen"), Snow("Schnee"), Sun("Sonne"), Moon("Mond"),
    Cloud("Wolke"), Note("Musik"), Cart("Einkauf"), Leaf("Blatt"), Phone("Telefon"),
}

enum class ShapeKind(val title: String) {
    Rect("Rechteck"), RoundRect("Abgerundet"), Ellipse("Kreis / Ellipse"), Triangle("Dreieck"), Line("Linie"),
}

enum class LineStyle(val title: String) { Solid("Durchgezogen"), Dashed("Gestrichelt"), Dotted("Gepunktet") }

enum class FrameStyle(val title: String) {
    Single("Einfach"), Double("Doppelt"), Rounded("Abgerundet"), Dashed("Gestrichelt"),
    Dotted("Gepunktet"), Corners("Ecken"), Ornament("Verziert"), Scallop("Wellenrand"),
}

/** Order of the original's photo editor: 0 = dithering, 1 = grey, 2 = line art, then black/white. */
enum class ImgMode(val title: String, val hint: String) {
    Dither("Rasterung (Foto)", "Kontrast automatisch, Rasterpunkte für Fotos"),
    Gray("Graustufen", "Graustufen – der Drucker rastert sie beim Drucken"),
    Sketch("Strichzeichnung", "Nur Linien und Kanten, gut für Zeichnungen"),
    Threshold("Schwarz-Weiß", "Hell wird weiß, dunkel wird schwarz"),
}

inline fun <reified T : Enum<T>> enumOr(name: String?, def: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: def

class TextStyle(
    var font: String = Fonts.DEFAULT,
    var sizePt: Float = SIZE_STEPS[DEFAULT_SIZE_INDEX],
    var bold: Boolean = false,
    var italic: Boolean = false,
    var underline: Boolean = false,
    var strike: Boolean = false,
    var align: Align = Align.Left,
    /** Extra space between characters in mm (original default 0.3). */
    var letterSpacing: Float = 0.3f,
    /** Line spacing factor (original default 1.0). */
    var lineSpacing: Float = 1.0f,
    var invert: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("font", font).put("size_pt", sizePt.toDouble()).put("bold", bold).put("italic", italic)
        .put("underline", underline).put("strike", strike).put("align", align.name)
        .put("letter_spacing", letterSpacing.toDouble()).put("line_spacing", lineSpacing.toDouble())
        .put("invert", invert)

    companion object {
        fun fromJson(o: JSONObject) = TextStyle(
            o.optString("font", Fonts.DEFAULT), o.optDouble("size_pt", 10.0).toFloat(),
            o.optBoolean("bold"), o.optBoolean("italic"), o.optBoolean("underline"), o.optBoolean("strike"),
            enumOr(o.optString("align"), Align.Left), o.optDouble("letter_spacing", 0.3).toFloat(),
            o.optDouble("line_spacing", 1.0).toFloat(), o.optBoolean("invert"),
        )
    }
}

sealed class Kind {
    abstract val title: String
    abstract fun toJson(): JSONObject

    class Text(var text: String, val style: TextStyle = TextStyle()) : Kind() {
        override val title = "Text"
        override fun toJson(): JSONObject = style.toJson().put("type", "Text").put("text", text)
    }

    class Time(
        var prefix: String = "",
        var format: String = TIME_FORMATS[0],
        /** true: always the current time; false: fixed date. */
        var live: Boolean = true,
        var timestamp: Long = System.currentTimeMillis() / 1000,
        var offsetDays: Int = 0,
        val style: TextStyle = TextStyle(),
    ) : Kind() {
        override val title = "Zeit"
        override fun toJson(): JSONObject = JSONObject().put("type", "Time").put("prefix", prefix).put("format", format)
            .put("live", live).put("timestamp", timestamp).put("offset_days", offsetDays).put("style", style.toJson())
    }

    class Barcode(
        var data: String,
        var format: BarFormat,
        var textPos: TextPos = TextPos.Below,
        /** Longer guard bars on EAN/UPC (original "ShowLongLine" default true). */
        var longGuards: Boolean = true,
        var textSizePt: Float = 7f,
        var font: String = Fonts.DEFAULT,
    ) : Kind() {
        override val title = "Barcode"
        override fun toJson(): JSONObject = JSONObject().put("type", "Barcode").put("data", data).put("format", format.name)
            .put("text_pos", textPos.name).put("long_guards", longGuards).put("text_size_pt", textSizePt.toDouble())
            .put("font", font)
    }

    class Qr(var data: String, var ecc: Ecc = Ecc.M) : Kind() {
        override val title = "QR-Code"
        override fun toJson(): JSONObject = JSONObject().put("type", "Qr").put("data", data).put("ecc", ecc.name)
    }

    class Icon(
        var icon: IconKind,
        var outline: Boolean = false,
        /** Name of a Material icon; empty = the own icon [icon]. */
        var material: String = "",
    ) : Kind() {
        override val title = "Icon"
        override fun toJson(): JSONObject = JSONObject().put("type", "Icon").put("icon", icon.name).put("outline", outline)
            .put("material", material)
    }

    class Shape(
        var shape: ShapeKind,
        var filled: Boolean = false,
        var strokeMm: Float = 0.4f,
        var style: LineStyle = LineStyle.Solid,
        var cornerMm: Float = 2f,
    ) : Kind() {
        override val title get() = if (shape == ShapeKind.Line) "Linie" else "Form"
        override fun toJson(): JSONObject = JSONObject().put("type", "Shape").put("shape", shape.name).put("filled", filled)
            .put("stroke_mm", strokeMm.toDouble()).put("style", style.name).put("corner_mm", cornerMm.toDouble())
    }

    class Frame(var style: FrameStyle, var strokeMm: Float = 0.5f) : Kind() {
        override val title = "Rahmen"
        override fun toJson(): JSONObject = JSONObject().put("type", "Frame").put("style", style.name)
            .put("stroke_mm", strokeMm.toDouble())
    }

    class Table(
        var rows: Int = 2,
        var cols: Int = 2,
        var strokeMm: Float = 0.3f,
        /** Texts by row and column. May hold more than rows × cols, so shrinking the table loses nothing. */
        val cells: MutableList<MutableList<String>> = mutableListOf(),
        val style: TextStyle = TextStyle(sizePt = 8f, align = Align.Center),
    ) : Kind() {
        override val title = "Tabelle"

        fun cell(row: Int, col: Int) = cells.getOrNull(row)?.getOrNull(col).orEmpty()

        fun setCell(row: Int, col: Int, text: String) {
            while (cells.size <= row) cells.add(mutableListOf())
            while (cells[row].size <= col) cells[row].add("")
            cells[row][col] = text
        }

        override fun toJson(): JSONObject {
            val grid = JSONArray()
            for (row in cells) grid.put(JSONArray().also { a -> row.forEach { a.put(it) } })
            return JSONObject().put("type", "Table").put("rows", rows).put("cols", cols)
                .put("stroke_mm", strokeMm.toDouble()).put("cells", grid).put("style", style.toJson())
        }

        companion object {
            // Counts are clamped because shared files come from outside.
            fun fromJson(o: JSONObject): Table {
                val t = Table(
                    o.optInt("rows", 2).coerceIn(1, MAX_TABLE_ROWS), o.optInt("cols", 2).coerceIn(1, MAX_TABLE_COLS),
                    o.optDouble("stroke_mm", 0.3).toFloat(), style = TextStyle.fromJson(o.optJSONObject("style") ?: JSONObject()),
                )
                val grid = o.optJSONArray("cells") ?: JSONArray()
                for (r in 0 until min(grid.length(), MAX_TABLE_ROWS)) {
                    val row = grid.optJSONArray(r) ?: continue
                    for (c in 0 until min(row.length(), MAX_TABLE_COLS)) t.setCell(r, c, row.optString(c))
                }
                return t
            }
        }
    }

    class Image(
        /** Empty path = built-in sample picture. */
        var path: String,
        var mode: ImgMode = ImgMode.Dither,
        /** XBitmapUtil.threshold(): 127. */
        var threshold: Int = 127,
        var brightness: Float = 0f,
        var contrast: Float = 0f,
        var invert: Boolean = false,
        /** Keep the picture's proportions (original "FitXY" default false = keep). */
        var keepAspect: Boolean = true,
    ) : Kind() {
        override val title = "Bild"
        override fun toJson(): JSONObject = JSONObject().put("type", "Image").put("path", path).put("mode", mode.name)
            .put("threshold", threshold).put("brightness", brightness.toDouble()).put("contrast", contrast.toDouble())
            .put("invert", invert).put("keep_aspect", keepAspect)
    }

    companion object {
        fun fromJson(o: JSONObject): Kind = when (o.optString("type")) {
            "Time" -> Time(
                o.optString("prefix"), o.optString("format", TIME_FORMATS[0]), o.optBoolean("live", true),
                o.optLong("timestamp", System.currentTimeMillis() / 1000), o.optInt("offset_days"),
                TextStyle.fromJson(o.optJSONObject("style") ?: JSONObject()),
            )
            "Barcode" -> Barcode(
                o.optString("data"), enumOr(o.optString("format"), BarFormat.Code128),
                enumOr(o.optString("text_pos"), TextPos.Below), o.optBoolean("long_guards", true),
                o.optDouble("text_size_pt", 7.0).toFloat(), o.optString("font", Fonts.DEFAULT),
            )
            "Qr" -> Qr(o.optString("data"), enumOr(o.optString("ecc"), Ecc.M))
            "Icon" -> Icon(enumOr(o.optString("icon"), IconKind.Heart), o.optBoolean("outline"), o.optString("material"))
            "Shape" -> Shape(
                enumOr(o.optString("shape"), ShapeKind.Rect), o.optBoolean("filled"),
                o.optDouble("stroke_mm", 0.4).toFloat(), enumOr(o.optString("style"), LineStyle.Solid),
                o.optDouble("corner_mm", 2.0).toFloat(),
            )
            "Frame" -> Frame(enumOr(o.optString("style"), FrameStyle.Single), o.optDouble("stroke_mm", 0.5).toFloat())
            "Table" -> Table.fromJson(o)
            "Image" -> Image(
                o.optString("path"), enumOr(o.optString("mode"), ImgMode.Dither), o.optInt("threshold", 127),
                o.optDouble("brightness", 0.0).toFloat(), o.optDouble("contrast", 0.0).toFloat(),
                o.optBoolean("invert"), o.optBoolean("keep_aspect", true),
            )
            else -> Text(o.optString("text"), TextStyle.fromJson(o))
        }
    }
}

class Element(
    val id: Long,
    var x: Float,
    var y: Float,
    var w: Float,
    var h: Float,
    var rotation: Float = 0f,
    var kind: Kind,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("x", x.toDouble()).put("y", y.toDouble())
        .put("w", w.toDouble()).put("h", h.toDouble()).put("rotation", rotation.toDouble()).put("kind", kind.toJson())

    fun summary(): String = when (val k = kind) {
        is Kind.Text -> k.text.lineSequence().firstOrNull().orEmpty()
        is Kind.Time -> Render.timeText(k)
        is Kind.Barcode -> "${k.format.title} · ${k.data}"
        is Kind.Qr -> k.data.lineSequence().firstOrNull().orEmpty()
        is Kind.Icon -> k.material.ifEmpty { k.icon.title }
        is Kind.Shape -> k.shape.title
        is Kind.Frame -> k.style.title
        is Kind.Table -> "${k.rows} × ${k.cols}"
        is Kind.Image -> if (k.path.isEmpty()) "Beispielbild" else "Foto"
    }

    companion object {
        fun fromJson(o: JSONObject) = Element(
            o.optLong("id"), o.optDouble("x").toFloat(), o.optDouble("y").toFloat(),
            o.optDouble("w", 10.0).toFloat(), o.optDouble("h", 5.0).toFloat(), o.optDouble("rotation", 0.0).toFloat(),
            Kind.fromJson(o.optJSONObject("kind") ?: JSONObject()),
        )
    }
}

class Label(
    var name: String = "Neues Etikett",
    var widthMm: Float = 50f,
    var heightMm: Float = 30f,
    val elements: MutableList<Element> = mutableListOf(),
    var nextId: Long = 1,
    /** Print the whole label mirrored left to right (for transparent labels read from the back). */
    var mirror: Boolean = false,
) {
    fun push(x: Float, y: Float, w: Float, h: Float, kind: Kind): Long {
        val id = maxOf(nextId, 1)
        nextId = id + 1
        elements.add(Element(id, x, y, w, h, 0f, kind))
        return id
    }

    fun find(id: Long?): Element? = elements.firstOrNull { it.id == id }

    fun toJson(): JSONObject {
        val arr = JSONArray()
        elements.forEach { arr.put(it.toJson()) }
        return JSONObject().put("name", name).put("width_mm", widthMm.toDouble()).put("height_mm", heightMm.toDouble())
            .put("elements", arr).put("next_id", nextId).put("mirror", mirror)
    }

    companion object {
        fun fromJson(o: JSONObject): Label {
            val l = Label(o.optString("name", "Etikett"), o.optDouble("width_mm", 50.0).toFloat(), o.optDouble("height_mm", 30.0).toFloat())
            val arr = o.optJSONArray("elements") ?: JSONArray()
            for (i in 0 until arr.length()) l.elements.add(Element.fromJson(arr.getJSONObject(i)))
            l.nextId = maxOf(o.optLong("next_id", 1), (l.elements.maxOfOrNull { it.id } ?: 0) + 1)
            l.mirror = o.optBoolean("mirror")
            return l
        }

        fun parse(s: String): Label = fromJson(JSONObject(s))
    }
}

// ---------------------------------------------------------------- new elements

fun newText(text: String = "Text") = Kind.Text(text)
fun newTime() = Kind.Time()
fun newBarcode(format: BarFormat) = Kind.Barcode(format.sample, format)
fun newQr(data: String) = Kind.Qr(data)
fun newIcon(icon: IconKind) = Kind.Icon(icon)
fun newMaterialIcon(name: String) = Kind.Icon(IconKind.Heart, material = name)
fun newShape(shape: ShapeKind) = Kind.Shape(shape, strokeMm = if (shape == ShapeKind.Line) 0.3f else 0.4f)
fun newFrame(style: FrameStyle) = Kind.Frame(style)
fun newImage(path: String) = Kind.Image(path)
fun newTable() = Kind.Table()
