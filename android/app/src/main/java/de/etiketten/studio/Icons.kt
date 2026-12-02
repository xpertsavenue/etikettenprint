package de.etiketten.studio

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Own vector icons, drawn in a unit square (0..1) and scaled to the box. */
object LabelIcons {
    private sealed class Part {
        class Fill(val p: Path) : Part()
        class Line(val p: Path, val w: Float) : Part()
        class Erase(val p: Path, val w: Float = 0f) : Part()
    }

    private fun poly(vararg pts: Float, close: Boolean = true): Path = Path().apply {
        moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
        if (close) close()
    }

    private fun circle(cx: Float, cy: Float, r: Float) = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }

    private fun star(cx: Float, cy: Float, ro: Float, ri: Float, n: Int): Path {
        val pts = FloatArray(n * 4)
        for (i in 0 until n * 2) {
            val r = if (i % 2 == 0) ro else ri
            val a = -PI / 2 + i * PI / n
            pts[i * 2] = cx + r * cos(a).toFloat()
            pts[i * 2 + 1] = cy + r * sin(a).toFloat()
        }
        return poly(*pts)
    }

    private fun parts(icon: IconKind): List<Part> {
        val p = mutableListOf<Part>()
        fun fill(path: Path) = p.add(Part.Fill(path))
        when (icon) {
            IconKind.Heart -> fill(Path().apply {
                moveTo(0.5f, 0.9f)
                cubicTo(0.15f, 0.65f, 0.02f, 0.45f, 0.06f, 0.28f)
                cubicTo(0.1f, 0.1f, 0.38f, 0.04f, 0.5f, 0.26f)
                cubicTo(0.62f, 0.04f, 0.9f, 0.1f, 0.94f, 0.28f)
                cubicTo(0.98f, 0.45f, 0.85f, 0.65f, 0.5f, 0.9f)
                close()
            })
            IconKind.Star -> fill(star(0.5f, 0.54f, 0.48f, 0.2f, 5))
            IconKind.House -> {
                fill(poly(0.5f, 0.06f, 0.95f, 0.48f, 0.82f, 0.48f, 0.82f, 0.94f, 0.18f, 0.94f, 0.18f, 0.48f, 0.05f, 0.48f))
                p.add(Part.Erase(poly(0.41f, 0.62f, 0.59f, 0.62f, 0.59f, 0.94f, 0.41f, 0.94f)))
            }
            IconKind.Bolt -> fill(poly(0.58f, 0.02f, 0.18f, 0.56f, 0.46f, 0.56f, 0.38f, 0.98f, 0.82f, 0.4f, 0.53f, 0.4f))
            IconKind.Arrow -> fill(poly(0.05f, 0.38f, 0.55f, 0.38f, 0.55f, 0.15f, 0.95f, 0.5f, 0.55f, 0.85f, 0.55f, 0.62f, 0.05f, 0.62f))
            IconKind.Drop -> fill(Path().apply {
                moveTo(0.5f, 0.04f)
                cubicTo(0.36f, 0.3f, 0.18f, 0.48f, 0.18f, 0.64f)
                cubicTo(0.18f, 0.84f, 0.33f, 0.96f, 0.5f, 0.96f)
                cubicTo(0.67f, 0.96f, 0.82f, 0.84f, 0.82f, 0.64f)
                cubicTo(0.82f, 0.48f, 0.64f, 0.3f, 0.5f, 0.04f)
                close()
            })
            IconKind.Pin -> {
                fill(Path().apply {
                    moveTo(0.5f, 0.97f)
                    cubicTo(0.36f, 0.75f, 0.16f, 0.6f, 0.16f, 0.38f)
                    cubicTo(0.16f, 0.18f, 0.31f, 0.04f, 0.5f, 0.04f)
                    cubicTo(0.69f, 0.04f, 0.84f, 0.18f, 0.84f, 0.38f)
                    cubicTo(0.84f, 0.6f, 0.64f, 0.75f, 0.5f, 0.97f)
                    close()
                })
                p.add(Part.Erase(circle(0.5f, 0.37f, 0.13f)))
            }
            IconKind.Cloud -> {
                fill(circle(0.32f, 0.58f, 0.2f)); fill(circle(0.55f, 0.45f, 0.25f)); fill(circle(0.76f, 0.6f, 0.18f))
                fill(Path().apply { addRect(0.3f, 0.6f, 0.78f, 0.78f, Path.Direction.CW) })
            }
            IconKind.Moon -> {
                fill(circle(0.48f, 0.5f, 0.42f))
                p.add(Part.Erase(circle(0.68f, 0.36f, 0.36f)))
            }
            IconKind.Sun -> {
                fill(circle(0.5f, 0.5f, 0.22f))
                for (i in 0 until 8) {
                    val a = i * PI / 4
                    val c = cos(a).toFloat(); val s = sin(a).toFloat()
                    p.add(Part.Line(poly(0.5f + c * 0.32f, 0.5f + s * 0.32f, 0.5f + c * 0.46f, 0.5f + s * 0.46f, close = false), 0.08f))
                }
            }
            IconKind.Leaf -> {
                fill(Path().apply {
                    moveTo(0.12f, 0.88f)
                    cubicTo(0.08f, 0.4f, 0.4f, 0.1f, 0.92f, 0.08f)
                    cubicTo(0.9f, 0.6f, 0.6f, 0.92f, 0.12f, 0.88f)
                    close()
                })
                p.add(Part.Erase(poly(0.14f, 0.86f, 0.7f, 0.3f, close = false), 0.04f))
            }
            IconKind.Note -> {
                fill(Path().apply { addOval(RectF(0.13f, 0.62f, 0.49f, 0.9f), Path.Direction.CW) })
                fill(poly(0.42f, 0.74f, 0.42f, 0.06f, 0.5f, 0.06f, 0.5f, 0.74f))
                fill(Path().apply {
                    moveTo(0.5f, 0.06f)
                    cubicTo(0.62f, 0.16f, 0.86f, 0.22f, 0.82f, 0.48f)
                    cubicTo(0.76f, 0.32f, 0.62f, 0.3f, 0.5f, 0.28f)
                    close()
                })
            }
            IconKind.Phone -> fill(Path().apply {
                moveTo(0.2f, 0.08f); lineTo(0.36f, 0.08f); lineTo(0.44f, 0.3f); lineTo(0.34f, 0.4f)
                cubicTo(0.42f, 0.56f, 0.48f, 0.62f, 0.62f, 0.68f)
                lineTo(0.72f, 0.58f); lineTo(0.92f, 0.66f); lineTo(0.92f, 0.82f)
                cubicTo(0.9f, 0.9f, 0.84f, 0.94f, 0.76f, 0.92f)
                cubicTo(0.42f, 0.86f, 0.14f, 0.58f, 0.08f, 0.24f)
                cubicTo(0.06f, 0.16f, 0.12f, 0.1f, 0.2f, 0.08f)
                close()
            })
            IconKind.Check -> p.add(Part.Line(poly(0.1f, 0.52f, 0.38f, 0.8f, 0.9f, 0.2f, close = false), 0.14f))
            IconKind.Cross -> {
                p.add(Part.Line(poly(0.15f, 0.15f, 0.85f, 0.85f, close = false), 0.14f))
                p.add(Part.Line(poly(0.85f, 0.15f, 0.15f, 0.85f, close = false), 0.14f))
            }
            IconKind.Warning -> {
                fill(poly(0.5f, 0.08f, 0.95f, 0.9f, 0.05f, 0.9f))
                p.add(Part.Erase(poly(0.46f, 0.34f, 0.54f, 0.34f, 0.53f, 0.64f, 0.47f, 0.64f)))
                p.add(Part.Erase(circle(0.5f, 0.76f, 0.05f)))
            }
            IconKind.Clock -> {
                p.add(Part.Line(circle(0.5f, 0.5f, 0.42f), 0.09f))
                p.add(Part.Line(poly(0.5f, 0.22f, 0.5f, 0.5f, 0.7f, 0.62f, close = false), 0.08f))
            }
            IconKind.Mail -> {
                p.add(Part.Line(poly(0.06f, 0.2f, 0.94f, 0.2f, 0.94f, 0.8f, 0.06f, 0.8f), 0.08f))
                p.add(Part.Line(poly(0.08f, 0.24f, 0.5f, 0.56f, 0.92f, 0.24f, close = false), 0.07f))
            }
            IconKind.Snow -> for (i in 0 until 3) {
                val a = i * PI / 3 + PI / 2
                val s = sin(a).toFloat(); val c = cos(a).toFloat()
                p.add(Part.Line(poly(0.5f - c * 0.44f, 0.5f - s * 0.44f, 0.5f + c * 0.44f, 0.5f + s * 0.44f, close = false), 0.07f))
                for (dir in floatArrayOf(-1f, 1f)) {
                    val tx = 0.5f + dir * c * 0.3f; val ty = 0.5f + dir * s * 0.3f
                    val ex = 0.5f + dir * c * 0.42f; val ey = 0.5f + dir * s * 0.42f
                    val nx = -s * 0.1f; val ny = c * 0.1f
                    p.add(Part.Line(poly(tx + nx, ty + ny, ex, ey, tx - nx, ty - ny, close = false), 0.06f))
                }
            }
            IconKind.Cart -> {
                p.add(Part.Line(poly(0.04f, 0.14f, 0.2f, 0.14f, 0.32f, 0.66f, 0.82f, 0.66f, 0.92f, 0.3f, 0.25f, 0.3f, close = false), 0.08f))
                fill(circle(0.38f, 0.84f, 0.08f)); fill(circle(0.76f, 0.84f, 0.08f))
            }
        }
        return p
    }

    /** Draws a Material icon centred in a w×h box, black on transparent, as a vector at the box's resolution. */
    fun drawMaterial(c: Canvas, w: Float, h: Float, icon: ImageVector) {
        val s = min(w / icon.viewportWidth, h / icon.viewportHeight)
        c.save()
        c.translate((w - icon.viewportWidth * s) / 2f, (h - icon.viewportHeight * s) / 2f)
        c.scale(s, s)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        // shortcut: group transforms and strokes are ignored; the filled and outlined Material icons have none.
        fun walk(group: VectorGroup) {
            for (node in group) when (node) {
                is VectorGroup -> walk(node)
                is VectorPath -> {
                    val path = node.pathData.toPath()
                    path.fillType = node.pathFillType
                    c.drawPath(path.asAndroidPath(), ink)
                }
            }
        }
        walk(icon.root)
        c.restore()
    }

    /** Draws the icon centred in a w×h box, black on transparent. */
    fun draw(c: Canvas, w: Float, h: Float, icon: IconKind, outline: Boolean) {
        val s = min(w, h)
        c.save()
        c.translate((w - s) / 2f, (h - s) / 2f)
        c.scale(s, s)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); strokeCap = Paint.Cap.ROUND }
        for (part in parts(icon)) when (part) {
            is Part.Fill -> {
                if (outline) { ink.style = Paint.Style.STROKE; ink.strokeWidth = 0.07f } else ink.style = Paint.Style.FILL
                c.drawPath(part.p, ink)
            }
            is Part.Line -> { ink.style = Paint.Style.STROKE; ink.strokeWidth = part.w; c.drawPath(part.p, ink) }
            is Part.Erase -> {
                if (outline) {
                    ink.style = Paint.Style.STROKE; ink.strokeWidth = 0.05f; c.drawPath(part.p, ink)
                } else if (part.w > 0f) {
                    erase.style = Paint.Style.STROKE; erase.strokeWidth = part.w; c.drawPath(part.p, erase)
                } else {
                    erase.style = Paint.Style.FILL; c.drawPath(part.p, erase)
                }
            }
        }
        c.restore()
    }
}
