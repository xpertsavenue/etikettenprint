package de.etiketten.studio

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun roundTrip(label: Label): Label = Label.fromJson(label.toJson()).also { assertEquals(label.toJson(), it.toJson()) }

class LabelModelTest {
    @Test fun materialIconNameSurvivesJson() {
        val label = Label().apply { push(1f, 1f, 8f, 8f, newMaterialIcon("LocalShipping").apply { outline = true }) }
        val icon = roundTrip(label).elements.single().kind as Kind.Icon
        assertEquals("LocalShipping", icon.material)
        assertTrue(icon.outline)
    }

    @Test fun tableSurvivesJsonAndKeepsHiddenCells() {
        val table = Kind.Table(rows = 2, cols = 3, strokeMm = 0.5f, style = TextStyle(sizePt = 7f, bold = true))
        table.setCell(0, 0, "Menge")
        table.setCell(1, 2, "3 Stück\nfrisch")
        // Shrinking hides cells; growing again must bring their text back, also after saving.
        table.cols = 1
        val label = Label().apply { push(1f, 1f, 30f, 10f, table) }
        val back = roundTrip(label).elements.single().kind as Kind.Table
        assertEquals(2, back.rows)
        assertEquals(1, back.cols)
        assertEquals(0.5f, back.strokeMm)
        assertTrue(back.style.bold)
        back.cols = 3
        assertEquals("Menge", back.cell(0, 0))
        assertEquals("3 Stück\nfrisch", back.cell(1, 2))
        assertEquals("", back.cell(5, 5))
    }

    @Test fun tableFromASharedFileStaysSmall() {
        val grid = JSONArray()
        repeat(500) { grid.put(JSONArray().also { row -> repeat(500) { row.put("x") } }) }
        val t = Kind.fromJson(JSONObject().put("type", "Table").put("rows", 1_000_000).put("cols", -3).put("cells", grid)) as Kind.Table
        assertEquals(MAX_TABLE_ROWS, t.rows)
        assertEquals(1, t.cols)
        assertEquals(MAX_TABLE_ROWS, t.cells.size)
        assertEquals(MAX_TABLE_COLS, t.cells[0].size)
    }

    @Test fun tableLinesSpanTheBoxWithoutOverlap() {
        for (size in listOf(40, 111, 320)) for (cells in 1..MAX_TABLE_ROWS) {
            val line = 2
            val lines = gridLines(size, cells, line)
            assertEquals(cells + 1, lines.size)
            assertEquals(0, lines.first())
            assertEquals(size, lines.last() + line)
            // Cells differ by at most the rounding pixel.
            val gaps = lines.toList().zipWithNext { a, b -> b - a }
            assertTrue("$size/$cells: $gaps", gaps.max() - gaps.min() <= 1 && gaps.min() >= line)
        }
    }

    @Test fun mirrorSurvivesJsonAndKeepsThePrintableAreaInPlace() {
        assertTrue(roundTrip(Label(mirror = true)).mirror)
        for (width in listOf(20f, 33.5f, 50f, 70f)) {
            val a = printableArea(width, 30f)
            val sum = mirrorSumMm(width, 30f)
            // The area's right edge lands on its left edge and the other way round.
            assertEquals(a.left, sum - (a.left + a.width), 0.001f)
        }
        assertEquals(50f, mirrorSumMm(50f, 30f), 0.001f)
    }

    @Test fun oldLabelsLoadWithoutTheNewFields() {
        val kind = JSONObject().put("type", "Icon").put("icon", "Star").put("outline", false)
        val old = JSONObject().put("name", "Alt").put("width_mm", 40.0).put("height_mm", 30.0).put(
            "elements",
            JSONArray().put(JSONObject().put("id", 1).put("x", 2.0).put("y", 2.0).put("w", 8.0).put("h", 8.0).put("kind", kind)),
        )
        val label = Label.fromJson(old)
        assertEquals(false, label.mirror)
        val icon = label.elements.single().kind as Kind.Icon
        assertEquals(IconKind.Star, icon.icon)
        assertEquals("", icon.material)
    }
}
