package de.etiketten.studio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private typealias Obj = Map<String, Any?>

/** Android's org.json is only a stub in JVM tests, so a small strict reader stands in for it. */
private class Json(private val s: String) {
    private var i = 0

    fun document(): Any? = value().also { skip(); check(i == s.length) { "Text nach dem JSON-Ende bei $i" } }

    private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun next(c: Char): Boolean { skip(); return if (i < s.length && s[i] == c) { i++; true } else false }
    private fun expect(c: Char) = check(next(c)) { "'$c' erwartet bei $i" }

    private fun value(): Any? {
        skip()
        if (next('{')) {
            val m = LinkedHashMap<String, Any?>()
            if (next('}')) return m
            do { val k = string(); expect(':'); check(k !in m) { "Doppelter Schlüssel $k" }; m[k] = value() } while (next(','))
            expect('}'); return m
        }
        if (next('[')) {
            val l = ArrayList<Any?>()
            if (next(']')) return l
            do { l.add(value()) } while (next(','))
            expect(']'); return l
        }
        if (s[i] == '"') return string()
        val word = Regex("true|false|null|-?\\d+(\\.\\d+)?").matchAt(s, i)?.value ?: error("Unerwartetes Zeichen bei $i")
        i += word.length
        return when (word) { "true" -> true; "false" -> false; "null" -> null; else -> word.toDouble() }
    }

    private fun string(): String {
        expect('"')
        val b = StringBuilder()
        while (s[i] != '"') {
            if (s[i] == '\\') {
                i++
                b.append(when (s[i]) { 'n' -> '\n'; '"' -> '"'; '\\' -> '\\'; else -> error("Escape \\${s[i]} nicht unterstützt") })
            } else b.append(s[i])
            i++
        }
        i++
        return b.toString()
    }
}

@Suppress("UNCHECKED_CAST")
private fun obj(v: Any?) = v as Obj

@Suppress("UNCHECKED_CAST")
private fun list(v: Any?) = v as List<Any?>

// Gradle runs unit tests in the module directory.
private fun read(path: String) = Json(File(path).readText()).document()

private fun Obj.num(key: String) = (getValue(key) as Double).toFloat()

class TemplatesTest {
    private val files = File("src/main/assets/templates").listFiles()!!.sortedBy { it.name }
    private val papers = list(read("src/main/assets/papers.json")).map(::obj)
    private val a421 = papers.filter { it["series"] == "M110/M120/M100" }


    @Test fun a421PapersHaveTheTenSizesAndTheFixedMargins() {
        val sizes = a421.map { it.num("width").toInt() to it.num("height").toInt() }.toSet()
        assertEquals(
            setOf(50 to 80, 50 to 50, 50 to 30, 40 to 60, 40 to 40, 40 to 30, 30 to 30, 30 to 20, 20 to 20, 20 to 10),
            sizes,
        )
        for (p in a421) {
            assertEquals(listOf(MARGIN_X_MM, MARGIN_X_MM, MARGIN_Y_MM, MARGIN_Y_MM), listOf("leftOffset", "rightOffset", "topOffset", "bottomOffset").map { p.num(it) })
            assertTrue(p.num("width") in CUSTOM_WIDTH_MM)
        }
    }

    @Test fun printableAreaKeepsMarginsAndHeadWidth() {
        assertEquals(Area(1f, 1.5f, 48f, 27f), printableArea(50f, 30f))
        assertEquals(Area(1f, 1.5f, 18f, 7f), printableArea(20f, 10f))
        // Own widths are cut to whole mm, older wider labels to the 48 mm head, both from the left.
        assertEquals(Area(1f, 1.5f, 31f, 27f), printableArea(33.5f, 30f))
        assertEquals(Area(1f, 1.5f, 48f, 27f), printableArea(70f, 30f))
    }

    @Test fun thereAreEightToTwelveTemplatesWithUniqueNames() {
        assertTrue("${files.size} Vorlagen", files.size in 8..12)
        val names = files.map { obj(read(it.path))["name"] as String }
        assertEquals(names, names.distinct())
        assertTrue(names.none { it.isBlank() })
    }

    @Test fun everyTemplateUsesAnA421PaperSize() {
        for (f in files) {
            val t = obj(read(f.path))
            assertTrue(f.name, a421.any { it.num("width") == t.num("width_mm") && it.num("height") == t.num("height_mm") })
        }
    }

    @Test fun everyElementLiesInsideThePrintableArea() {
        for (f in files) {
            val t = obj(read(f.path))
            val a = printableArea(t.num("width_mm"), t.num("height_mm"))
            val elements = list(t["elements"]).map(::obj)
            assertTrue(f.name, elements.isNotEmpty())
            assertEquals(f.name, elements.size, elements.map { it["id"] }.distinct().size)
            assertTrue(f.name, t.num("next_id") > elements.maxOf { it.num("id") })
            for (e in elements) {
                val w = e.num("w"); val h = e.num("h")
                assertTrue("${f.name} ${e["id"]}", w > 0 && h > 0)
                // Bounding box of the rotated element around its centre.
                val r = Math.toRadians(e.num("rotation").toDouble())
                val hw = ((abs(w * cos(r)) + abs(h * sin(r))) / 2).toFloat()
                val hh = ((abs(w * sin(r)) + abs(h * cos(r))) / 2).toFloat()
                val cx = e.num("x") + w / 2; val cy = e.num("y") + h / 2
                val eps = 0.001f
                assertTrue(
                    "${f.name} Element ${e["id"]}: ${cx - hw}..${cx + hw} × ${cy - hh}..${cy + hh} außerhalb von $a",
                    cx - hw >= a.left - eps && cx + hw <= a.left + a.width + eps &&
                        cy - hh >= a.top - eps && cy + hh <= a.top + a.height + eps,
                )
            }
        }
    }

    /** The app's loader silently falls back to defaults, so typos must be caught here. */
    @Test fun everyKindUsesKnownKeysAndValues() {
        val style = setOf("font", "size_pt", "bold", "italic", "underline", "strike", "align", "letter_spacing", "line_spacing", "invert")
        val keys = mapOf(
            "Text" to style + "text",
            "Time" to setOf("prefix", "format", "live", "timestamp", "offset_days", "style"),
            "Barcode" to setOf("data", "format", "text_pos", "long_guards", "text_size_pt", "font"),
            "Qr" to setOf("data", "ecc"),
            "Icon" to setOf("icon", "outline"),
            "Shape" to setOf("shape", "filled", "stroke_mm", "style", "corner_mm"),
            "Frame" to setOf("style", "stroke_mm"),
        )
        fun <T : Enum<T>> known(values: List<T>, v: Any?) = assertTrue("Unbekannter Wert $v", values.any { it.name == v })
        for (f in files) for (e in list(obj(read(f.path))["elements"]).map(::obj)) {
            assertEquals(f.name, setOf("id", "x", "y", "w", "h", "rotation", "kind"), e.keys)
            val k = obj(e["kind"])
            val type = k["type"] as String
            val allowed = keys[type] ?: error("${f.name}: Typ $type")
            assertEquals("${f.name} $type", emptySet<String>(), k.keys - allowed - "type")
            val text = if (type == "Time") obj(k["style"]) else k
            if (type == "Time") assertEquals(f.name, emptySet<String>(), text.keys - style)
            if (type == "Text" || type == "Time") known(Align.entries, text["align"])
            when (type) {
                "Time" -> assertTrue(f.name, k["format"] in TIME_FORMATS)
                "Barcode" -> {
                    known(BarFormat.entries, k["format"]); known(TextPos.entries, k["text_pos"])
                    assertEquals(f.name, null, Barcodes.problem(BarFormat.valueOf(k["format"] as String), k["data"] as String))
                }
                "Qr" -> { known(Ecc.entries, k["ecc"]); QrCode.encodeText(k["data"] as String, Ecc.valueOf(k["ecc"] as String)) }
                "Icon" -> known(IconKind.entries, k["icon"])
                "Shape" -> { known(ShapeKind.entries, k["shape"]); known(LineStyle.entries, k["style"]) }
                "Frame" -> known(FrameStyle.entries, k["style"])
            }
        }
    }
}
