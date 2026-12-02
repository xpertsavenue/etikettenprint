package de.etiketten.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun overlap(a: Area, b: Area) =
    a.left < b.left + b.width && b.left < a.left + a.width && a.top < b.top + b.height && b.top < a.top + a.height

/** Text like 7 pt at the printer's resolution: about 11 px per character, 23 px high. */
private fun width(text: String) = text.length * 11f
private const val LINE = 23f

class BarcodeLayoutTest {
    private fun layout(code: BarCode, w: Float, h: Float, pos: TextPos = TextPos.Below, guards: Boolean = true, toPrint: Float = 1f) =
        layoutBarcode(code, w, h, pos, guards, LINE, toPrint, ::width)

    @Test fun plainTextNeverCoversABar() {
        // From a box far too small to one with plenty of room.
        val boxes = listOf(60f to 20f, 144f to 80f, 256f to 84f, 306f to 120f, 640f to 240f)
        for (format in BarFormat.entries) for ((w, h) in boxes) for (pos in TextPos.entries) for (guards in listOf(true, false))
            for (toPrint in listOf(1f, 0.5f, 2f)) {
                val case = "$format $w×$h $pos guards=$guards toPrint=$toPrint"
                val l = layout(Barcodes.encode(format, format.sample), w, h, pos, guards, toPrint)
                assertEquals(case, pos == TextPos.None, l.texts.isEmpty())
                assertTrue(case, l.bars.isNotEmpty())
                for ((box, text) in l.texts) {
                    assertTrue("$case: Text außerhalb $box", box.top >= 0f && box.top + box.height <= h)
                    assertTrue("$case: $text zu breit für $box", width(text) * l.textScale <= box.width + 0.01f)
                    assertTrue("$case: $text zu hoch für $box", LINE * l.textScale <= box.height + 0.01f)
                    for (bar in l.bars) assertTrue("$case: $text $box liegt auf $bar", !overlap(box, bar))
                }
                for (bar in l.bars) assertTrue("$case: Strich $bar", bar.height >= h / 2f - 1f && bar.top + bar.height <= h)
            }
    }

    @Test fun wideEanKeepsDigitsBetweenLongGuards() {
        val l = layout(Barcodes.encode(BarFormat.Ean13, BarFormat.Ean13.sample), 306f, 120f)
        assertEquals(listOf("4", "006381", "333931"), l.texts.map { it.second })
        assertTrue(l.bars.maxOf { it.height } > l.bars.minOf { it.height })
    }

    @Test fun narrowEanPutsOneLineUnderAllBars() {
        // One printer dot per module: six digits would need half again the room between the guards.
        val l = layout(Barcodes.encode(BarFormat.Ean13, BarFormat.Ean13.sample), 144f, 80f)
        assertEquals(listOf("4006381333931"), l.texts.map { it.second })
        assertEquals(1, l.bars.map { it.height }.distinct().size)
        assertTrue(l.bars.all { it.top + it.height <= l.texts[0].first.top })
    }

    @Test fun editorResolutionUsesTheArrangementThatGetsPrinted() {
        val code = Barcodes.encode(BarFormat.Ean13, BarFormat.Ean13.sample)
        // The same narrow box drawn at 1.5× the printer's resolution, text size scaled along.
        val editor = layoutBarcode(code, 216f, 120f, TextPos.Below, true, LINE * 1.5f, 1f / 1.5f) { width(it) * 1.5f }
        assertEquals(1, editor.texts.size)
    }
}
