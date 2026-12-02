package de.etiketten.studio

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Own barcode encoders: Code 128 (sets B and C), Code 39, EAN-13, EAN-8, UPC-A and
 * Interleaved 2 of 5. Output is a row of modules (true = bar).
 */
class BarCode(
    val modules: BooleanArray,
    /** Modules that belong to EAN/UPC guard bars (drawn longer). */
    val guard: BooleanArray,
    val text: String,
    /** EAN/UPC: text pieces between the guard bars (start module, end module, text). */
    val segments: List<Triple<Int, Int, String>> = emptyList(),
)

class BarcodeError(msg: String) : Exception(msg)

/** Bars and plain-text boxes of a barcode inside its box (px). [textScale] shrinks the wanted text size. */
class BarcodeLayout(val bars: List<Area>, val texts: List<Pair<Area, String>>, val textScale: Float)

/** EAN/UPC digits go below all bars when they would have to shrink further than this to fit between the guards. */
private const val MIN_SEGMENT_SCALE = 0.75f

/** Whole pixels per module where there is room, so the bars stay crisp. */
private fun moduleWidth(w: Float, modules: Int) = (w / modules).let { if (it >= 1f) floor(it) else it }

/**
 * Places bars and plain text in a w×h box so that the text never covers a bar.
 * [lineHeight] and [textWidth] describe the text at its wanted size, [toPrint] is printer dots per pixel.
 */
fun layoutBarcode(
    code: BarCode, w: Float, h: Float, pos: TextPos, longGuards: Boolean,
    lineHeight: Float, toPrint: Float = 1f, textWidth: (String) -> Float,
): BarcodeLayout {
    val n = max(code.modules.size, 1)
    val mw = moduleWidth(w, n)
    val x0 = floor((w - mw * n) / 2f)
    fun segmentRoom(module: Float) = code.segments.minOf { (from, to, text) -> (to - from) * module / textWidth(text) }
    // Decided at the printer's resolution, so the editor shows the arrangement that gets printed.
    val segmented = longGuards && pos == TextPos.Below && code.segments.isNotEmpty() &&
        segmentRoom(moduleWidth(w * toPrint, n) / toPrint) >= MIN_SEGMENT_SCALE
    // The bars keep at least half of the height.
    val scale = if (pos == TextPos.None) 1f
        else minOf(1f, if (segmented) segmentRoom(mw) else w / textWidth(code.text), h / 2f / lineHeight)
    val textH = if (pos == TextPos.None) 0f else min(ceil(lineHeight * scale), floor(h / 2f))
    val barTop = if (pos == TextPos.Above) textH else 0f
    val barBottom = if (pos == TextPos.Below) h - textH else h
    val guardBottom = if (segmented) barBottom + textH / 2f else barBottom
    val bars = code.modules.indices.filter { code.modules[it] }.map { i ->
        Area(x0 + i * mw, barTop, mw, (if (code.guard[i]) guardBottom else barBottom) - barTop)
    }
    val textTop = if (pos == TextPos.Below) barBottom else 0f
    val texts = when {
        pos == TextPos.None -> emptyList()
        segmented -> code.segments.map { (from, to, text) -> Area(x0 + from * mw, textTop, (to - from) * mw, textH) to text }
        else -> listOf(Area(0f, textTop, w, textH) to code.text)
    }
    return BarcodeLayout(bars, texts, scale)
}

object Barcodes {
    private val C128 = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212",
        "221213", "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221",
        "223211", "221132", "221231", "213212", "223112", "312131", "311222", "321122", "321221",
        "312212", "322112", "322211", "212123", "212321", "232121", "111323", "131123", "131321",
        "112313", "132113", "132311", "211313", "231113", "231311", "112133", "112331", "132131",
        "113123", "113321", "133121", "313121", "211331", "231131", "213113", "213311", "213131",
        "311123", "311321", "331121", "312113", "312311", "332111", "314111", "221411", "431111",
        "111224", "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
        "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111", "111242",
        "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311",
        "113141", "114131", "311141", "411131", "211412", "211214", "211232", "2331112",
    )
    private val EAN_L = arrayOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
    private val EAN_G = arrayOf("0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111")
    private val EAN_R = arrayOf("1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100", "1001000", "1110100")
    private val EAN_PARITY = arrayOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
    private const val C39_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. *\$/+%"
    private val C39 = arrayOf(
        "nnnwwnwnn", "wnnwnnnnw", "nnwwnnnnw", "wnwwnnnnn", "nnnwwnnnw", "wnnwwnnnn", "nnwwwnnnn",
        "nnnwnnwnw", "wnnwnnwnn", "nnwwnnwnn", "wnnnnwnnw", "nnwnnwnnw", "wnwnnwnnn", "nnnnwwnnw",
        "wnnnwwnnn", "nnwnwwnnn", "nnnnnwwnw", "wnnnnwwnn", "nnwnnwwnn", "nnnnwwwnn", "wnnnnnnww",
        "nnwnnnnww", "wnwnnnnwn", "nnnnwnnww", "wnnnwnnwn", "nnwnwnnwn", "nnnnnnwww", "wnnnnnwwn",
        "nnwnnnwwn", "nnnnwnwwn", "wwnnnnnnw", "nwwnnnnnw", "wwwnnnnnn", "nwnnwnnnw", "wwnnwnnnn",
        "nwwnwnnnn", "nwnnnnwnw", "wwnnnnwnn", "nwwnnnwnn", "nwnnwnwnn", "nwnwnwnnn", "nwnwnnnwn",
        "nwnnnwnwn", "nnnwnwnwn",
    )
    private val ITF = arrayOf("nnwwn", "wnnnw", "nwnnw", "wwnnn", "nnwnw", "wnwnn", "nwwnn", "nnnww", "wnnwn", "nwnwn")

    /** Quiet modules left of an EAN-13 / UPC-A symbol that hold the leading digit. */
    private const val LEAD = 7

    private fun pushWidths(out: MutableList<Boolean>, widths: String) {
        var bar = true
        for (ch in widths) {
            repeat(ch.digitToIntOrNull() ?: 1) { out.add(bar) }
            bar = !bar
        }
    }

    private fun pushBits(m: MutableList<Boolean>, g: MutableList<Boolean>, bits: String, isGuard: Boolean) {
        for (ch in bits) {
            m.add(ch == '1'); g.add(isGuard)
        }
    }

    private fun digits(s: String): IntArray =
        s.filter { !it.isWhitespace() }.map { it.digitToIntOrNull() ?: throw BarcodeError("Nur Ziffern erlaubt") }.toIntArray()

    /** GS1 check digit: weights 3,1,3,... from the rightmost data digit. */
    fun gs1Check(d: IntArray): Int {
        var sum = 0
        for ((i, v) in d.reversed().withIndex()) sum += if (i % 2 == 0) v * 3 else v
        return (10 - sum % 10) % 10
    }

    private fun withCheck(s: String, dataLen: Int): IntArray {
        val d = digits(s)
        return when (d.size) {
            dataLen -> d + gs1Check(d)
            dataLen + 1 -> {
                val c = gs1Check(d.copyOf(dataLen))
                if (c != d[dataLen]) throw BarcodeError("Prüfziffer falsch (richtig wäre $c)")
                d
            }
            else -> throw BarcodeError("Bitte $dataLen Ziffern eingeben")
        }
    }

    private fun digitStr(d: IntArray, from: Int, to: Int) = d.copyOfRange(from, to).joinToString("")

    private fun ean13(d: IntArray): BarCode {
        val m = MutableList(LEAD) { false }
        val g = MutableList(LEAD) { false }
        pushBits(m, g, "101", true)
        val parity = EAN_PARITY[d[0]]
        for (i in 1..6) pushBits(m, g, if (parity[i - 1] == 'L') EAN_L[d[i]] else EAN_G[d[i]], false)
        pushBits(m, g, "01010", true)
        for (i in 7..12) pushBits(m, g, EAN_R[d[i]], false)
        pushBits(m, g, "101", true)
        val seg = listOf(
            Triple(0, LEAD, digitStr(d, 0, 1)),
            Triple(LEAD + 3, LEAD + 45, digitStr(d, 1, 7)),
            Triple(LEAD + 50, LEAD + 92, digitStr(d, 7, 13)),
        )
        return BarCode(m.toBooleanArray(), g.toBooleanArray(), d.joinToString(""), seg)
    }

    private fun ean8(d: IntArray): BarCode {
        val m = mutableListOf<Boolean>()
        val g = mutableListOf<Boolean>()
        pushBits(m, g, "101", true)
        for (i in 0..3) pushBits(m, g, EAN_L[d[i]], false)
        pushBits(m, g, "01010", true)
        for (i in 4..7) pushBits(m, g, EAN_R[d[i]], false)
        pushBits(m, g, "101", true)
        val seg = listOf(Triple(3, 31, digitStr(d, 0, 4)), Triple(36, 64, digitStr(d, 4, 8)))
        return BarCode(m.toBooleanArray(), g.toBooleanArray(), d.joinToString(""), seg)
    }

    private fun upcA(d: IntArray): BarCode {
        val c = ean13(intArrayOf(0) + d)
        val m = c.modules.toMutableList().apply { repeat(LEAD) { add(false) } }
        val g = c.guard.toMutableList().apply { repeat(LEAD) { add(false) } }
        val end = m.size
        val seg = listOf(
            Triple(0, LEAD, digitStr(d, 0, 1)),
            Triple(LEAD + 3, LEAD + 45, digitStr(d, 1, 6)),
            Triple(LEAD + 50, LEAD + 92, digitStr(d, 6, 11)),
            Triple(end - LEAD, end, digitStr(d, 11, 12)),
        )
        return BarCode(m.toBooleanArray(), g.toBooleanArray(), d.joinToString(""), seg)
    }

    private fun code128(s: String): BarCode {
        if (s.isEmpty()) throw BarcodeError("Bitte Inhalt eingeben")
        val values = mutableListOf<Int>()
        if (s.all { it in '0'..'9' } && s.length >= 4 && s.length % 2 == 0) {
            values.add(105) // Start C
            for (i in s.indices step 2) values.add((s[i] - '0') * 10 + (s[i + 1] - '0'))
        } else {
            values.add(104) // Start B
            for (c in s) {
                if (c.code !in 32..126) throw BarcodeError("Zeichen '$c' geht in Code 128 nicht")
                values.add(c.code - 32)
            }
        }
        var sum = values[0]
        for (i in 1 until values.size) sum += values[i] * i
        values.add(sum % 103)
        val m = mutableListOf<Boolean>()
        values.forEach { pushWidths(m, C128[it]) }
        pushWidths(m, C128[106])
        return BarCode(m.toBooleanArray(), BooleanArray(m.size), s)
    }

    private fun code39(s: String): BarCode {
        val up = s.uppercase()
        if (up.isEmpty()) throw BarcodeError("Bitte Inhalt eingeben")
        val full = "*$up*"
        val m = mutableListOf<Boolean>()
        for ((k, c) in full.withIndex()) {
            if (c == '*' && k != 0 && k != full.length - 1) throw BarcodeError("'*' ist nicht erlaubt")
            val idx = C39_CHARS.indexOf(c)
            if (idx < 0) throw BarcodeError("Zeichen '$c' geht in Code 39 nicht")
            var bar = true
            for (e in C39[idx]) {
                repeat(if (e == 'w') 3 else 1) { m.add(bar) }
                bar = !bar
            }
            m.add(false)
        }
        m.removeAt(m.size - 1)
        return BarCode(m.toBooleanArray(), BooleanArray(m.size), up)
    }

    private fun itf(s: String): BarCode {
        var d = digits(s)
        if (d.isEmpty()) throw BarcodeError("Bitte Ziffern eingeben")
        if (d.size % 2 == 1) d = intArrayOf(0) + d
        val m = mutableListOf<Boolean>()
        pushWidths(m, "1111")
        for (i in d.indices step 2) {
            val a = ITF[d[i]]
            val b = ITF[d[i + 1]]
            for (k in 0 until 5) {
                repeat(if (a[k] == 'w') 3 else 1) { m.add(true) }
                repeat(if (b[k] == 'w') 3 else 1) { m.add(false) }
            }
        }
        pushWidths(m, "311")
        return BarCode(m.toBooleanArray(), BooleanArray(m.size), d.joinToString(""))
    }

    fun encode(format: BarFormat, data: String): BarCode = when (format) {
        BarFormat.Code128 -> code128(data)
        BarFormat.Code39 -> code39(data)
        BarFormat.Ean13 -> ean13(withCheck(data, 12))
        BarFormat.Ean8 -> ean8(withCheck(data, 7))
        BarFormat.UpcA -> upcA(withCheck(data, 11))
        BarFormat.Itf -> itf(data)
    }

    fun problem(format: BarFormat, data: String): String? =
        try { encode(format, data); null } catch (e: BarcodeError) { e.message }
}
