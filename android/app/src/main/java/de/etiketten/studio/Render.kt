package de.etiketten.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws a label into a bitmap at a chosen resolution (pixels per mm): black ink on white. */
object Render {
    /** Printer resolution: 203 dpi = 8 dots per mm (estimated, typical for small label printers). */
    const val PRINT_DPMM = 8f

    private val elementCache = object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 80
    }
    private val sources = HashMap<String, Bitmap?>()
    private val processed = object : LinkedHashMap<String, IntArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IntArray>?) = size > 24
    }
    private val sample by lazy { ImageProc.samplePicture() }

    fun ptToPx(pt: Float, ppm: Float) = max(pt * 25.4f / 72f * ppm, 1f)

    // ------------------------------------------------------------ pictures

    @Synchronized
    fun source(path: String): Bitmap? {
        if (path.isEmpty()) return sample
        return sources.getOrPut(path) { loadPicture(path) }
    }

    @Synchronized
    fun forget(path: String) { sources.remove(path); processed.clear(); elementCache.clear() }

    private fun loadPicture(path: String): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var sampleSize = 1
        while (max(o.outWidth, o.outHeight) / sampleSize > 1600) sampleSize *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sampleSize }) ?: return null
        val rot = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rot == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
    }.getOrNull()

    // ------------------------------------------------------------ time

    private val WEEKDAYS = arrayOf("Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag")
    private val MONTHS = arrayOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")

    fun formatTime(format: String, live: Boolean, timestamp: Long, offsetDays: Int): String {
        val cal = Calendar.getInstance()
        if (!live) cal.timeInMillis = timestamp * 1000
        cal.add(Calendar.DAY_OF_MONTH, offsetDays)
        val f = format
            .replace("{WT}", "'${WEEKDAYS[cal.get(Calendar.DAY_OF_WEEK) - 1]}'")
            .replace("{MON}", "'${MONTHS[cal.get(Calendar.MONTH)]}'")
        return runCatching { SimpleDateFormat(f, Locale.GERMANY).format(cal.time) }.getOrDefault(format)
    }

    fun timeText(t: Kind.Time) = t.prefix + formatTime(t.format, t.live, t.timestamp, t.offsetDays)

    // ------------------------------------------------------------ text

    private fun textPaint(t: TextStyle, ppm: Float): Paint {
        val px = ptToPx(t.sizePt, ppm)
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Fonts.typeface(t.font, t.bold, t.italic)
            textSize = px
            letterSpacing = t.letterSpacing * ppm / px
            isSubpixelText = true
        }
    }

    private fun wrap(p: Paint, text: String, maxW: Float): List<String> {
        val lines = mutableListOf<String>()
        for (para in text.split('\n')) {
            if (para.isEmpty()) { lines.add(""); continue }
            var cur = ""
            for (word in para.split(' ')) {
                val cand = if (cur.isEmpty()) word else "$cur $word"
                if (cur.isEmpty() || p.measureText(cand) <= maxW) cur = cand else { lines.add(cur); cur = word }
            }
            lines.add(cur)
        }
        return lines
    }

    /** Height (mm) the text needs inside a box of the given width. */
    fun textHeightMm(t: TextStyle, text: String, widthMm: Float): Float {
        val ppm = PRINT_DPMM
        val p = textPaint(t, ppm)
        val lines = wrap(p, text, widthMm * ppm)
        val fm = p.fontMetrics
        val fontH = fm.descent - fm.ascent
        val lineH = (fontH + fm.leading) * max(t.lineSpacing, 0.3f)
        return (lineH * (max(lines.size, 1) - 1) + fontH) / ppm + 0.6f
    }

    /** Draws text into the box (bx, by, bw, bh), centred vertically. */
    fun drawText(c: Canvas, bx: Float, by: Float, bw: Float, bh: Float, t: TextStyle, text: String, ppm: Float) {
        val p = textPaint(t, ppm)
        val lines = wrap(p, text, bw)
        val fm = p.fontMetrics
        val fontH = fm.descent - fm.ascent
        val lineH = (fontH + fm.leading) * max(t.lineSpacing, 0.3f)
        val total = lineH * (max(lines.size, 1) - 1) + fontH
        val top = by + (bh - total) / 2f
        val deco = max(p.textSize * 0.06f, 1f)
        for ((i, line) in lines.withIndex()) {
            val lw = p.measureText(line)
            val x0 = when (t.align) {
                Align.Left -> bx
                Align.Center -> bx + (bw - lw) / 2f
                Align.Right -> bx + bw - lw
            }
            val baseline = top + i * lineH - fm.ascent
            c.drawText(line, x0, baseline, p)
            if (line.isNotEmpty() && t.underline) {
                val y = baseline + p.textSize * 0.1f
                c.drawRect(x0, y, x0 + lw, y + deco, p)
            }
            if (line.isNotEmpty() && t.strike) {
                val y = baseline + fm.ascent * 0.3f
                c.drawRect(x0, y, x0 + lw, y + deco, p)
            }
        }
    }

    // ------------------------------------------------------------ shapes and frames

    private fun stroke(width: Float, style: LineStyle): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        this.style = Paint.Style.STROKE
        strokeWidth = max(width, 1f)
        strokeJoin = Paint.Join.MITER
        when (style) {
            LineStyle.Solid -> {}
            LineStyle.Dashed -> pathEffect = DashPathEffect(floatArrayOf(strokeWidth * 4f, strokeWidth * 2.5f), 0f)
            LineStyle.Dotted -> {
                strokeCap = Paint.Cap.ROUND
                pathEffect = DashPathEffect(floatArrayOf(0.01f, strokeWidth * 2.2f), 0f)
            }
        }
    }

    private fun fillPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }

    private fun drawShape(c: Canvas, w: Float, h: Float, s: Kind.Shape, ppm: Float) {
        val sw = max(s.strokeMm * ppm, 1f)
        val inset = if (s.filled) 0f else sw / 2f
        val r = RectF(inset, inset, w - inset, h - inset)
        val path = Path()
        when (s.shape) {
            ShapeKind.Rect -> path.addRect(r, Path.Direction.CW)
            ShapeKind.RoundRect -> {
                val rad = min(s.cornerMm * ppm, min(r.width(), r.height()) / 2f)
                path.addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            ShapeKind.Ellipse -> path.addOval(r, Path.Direction.CW)
            ShapeKind.Triangle -> { path.moveTo(w / 2f, inset); path.lineTo(w - inset, h - inset); path.lineTo(inset, h - inset); path.close() }
            ShapeKind.Line -> { path.moveTo(0f, h / 2f); path.lineTo(w, h / 2f) }
        }
        c.drawPath(path, if (s.filled && s.shape != ShapeKind.Line) fillPaint() else stroke(sw, s.style))
    }

    private fun roundRect(w: Float, h: Float, inset: Float, radius: Float) = Path().apply {
        val r = RectF(inset, inset, w - inset, h - inset)
        val rad = min(radius, min(r.width(), r.height()) / 2f).coerceAtLeast(0f)
        addRoundRect(r, rad, rad, Path.Direction.CW)
    }

    private fun drawFrame(c: Canvas, w: Float, h: Float, f: Kind.Frame, ppm: Float) {
        val sw = max(f.strokeMm * ppm, 1f)
        val m = min(w, h)
        when (f.style) {
            FrameStyle.Single -> c.drawPath(roundRect(w, h, sw / 2f, 0f), stroke(sw, LineStyle.Solid))
            FrameStyle.Double -> {
                c.drawPath(roundRect(w, h, sw / 2f, 0f), stroke(sw, LineStyle.Solid))
                c.drawPath(roundRect(w, h, sw * 2.6f, 0f), stroke(max(sw * 0.5f, 1f), LineStyle.Solid))
            }
            FrameStyle.Rounded -> c.drawPath(roundRect(w, h, sw / 2f, m * 0.14f), stroke(sw, LineStyle.Solid))
            FrameStyle.Dashed -> c.drawPath(roundRect(w, h, sw / 2f, m * 0.06f), stroke(sw, LineStyle.Dashed))
            FrameStyle.Dotted -> c.drawPath(roundRect(w, h, sw, m * 0.06f), stroke(sw * 1.3f, LineStyle.Dotted))
            FrameStyle.Corners -> {
                val l = m * 0.22f
                val i = sw / 2f
                val p = Path()
                for ((cx, cy, d) in listOf(Triple(i, i, 1f to 1f), Triple(w - i, i, -1f to 1f), Triple(w - i, h - i, -1f to -1f), Triple(i, h - i, 1f to -1f))) {
                    p.moveTo(cx + d.first * l, cy); p.lineTo(cx, cy); p.lineTo(cx, cy + d.second * l)
                }
                c.drawPath(p, stroke(sw * 1.4f, LineStyle.Solid).apply { strokeCap = Paint.Cap.SQUARE })
            }
            FrameStyle.Ornament -> {
                val d = m * 0.07f
                c.drawPath(roundRect(w, h, d, 0f), stroke(sw, LineStyle.Solid))
                c.drawPath(roundRect(w, h, d + sw * 2.2f, 0f), stroke(max(sw * 0.5f, 1f), LineStyle.Solid))
                val p = Path()
                for ((cx, cy) in listOf(d to d, w - d to d, w - d to h - d, d to h - d)) {
                    val r = d * 0.95f
                    p.moveTo(cx, cy - r); p.lineTo(cx + r, cy); p.lineTo(cx, cy + r); p.lineTo(cx - r, cy); p.close()
                }
                c.drawPath(p, fillPaint())
            }
            FrameStyle.Scallop -> {
                val r = max(m * 0.05f, sw * 1.5f)
                val inset = r + sw / 2f
                val ix0 = inset; val iy0 = inset; val ix1 = w - inset; val iy1 = h - inset
                val nx = max(((ix1 - ix0) / (2f * r)).roundToInt(), 1)
                val ny = max(((iy1 - iy0) / (2f * r)).roundToInt(), 1)
                val sx = (ix1 - ix0) / nx
                val sy = (iy1 - iy0) / ny
                val k = 0.75f
                val p = Path()
                p.moveTo(ix0, iy0)
                for (i in 0 until nx) { val a = ix0 + i * sx; p.quadTo(a + sx / 2f, iy0 - sx * k, a + sx, iy0) }
                for (i in 0 until ny) { val a = iy0 + i * sy; p.quadTo(ix1 + sy * k, a + sy / 2f, ix1, a + sy) }
                for (i in 0 until nx) { val a = ix1 - i * sx; p.quadTo(a - sx / 2f, iy1 + sx * k, a - sx, iy1) }
                for (i in 0 until ny) { val a = iy1 - i * sy; p.quadTo(ix0 - sy * k, a - sy / 2f, ix0, a - sy) }
                p.close()
                c.drawPath(p, stroke(sw, LineStyle.Solid).apply { strokeJoin = Paint.Join.ROUND })
            }
        }
    }

    // ------------------------------------------------------------ tables

    private fun drawTable(c: Canvas, w: Int, h: Int, t: Kind.Table, ppm: Float) {
        val line = (t.strokeMm * ppm).roundToInt().coerceIn(1, min(w, h))
        val xs = gridLines(w, t.cols, line)
        val ys = gridLines(h, t.rows, line)
        val ink = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        for (x in xs) c.drawRect(x.toFloat(), 0f, (x + line).toFloat(), h.toFloat(), ink)
        for (y in ys) c.drawRect(0f, y.toFloat(), w.toFloat(), (y + line).toFloat(), ink)
        val pad = 0.4f * ppm
        for (row in 0 until t.rows) for (col in 0 until t.cols) {
            val text = t.cell(row, col)
            val left = (xs[col] + line).toFloat(); val right = xs[col + 1].toFloat()
            val top = (ys[row] + line).toFloat(); val bottom = ys[row + 1].toFloat()
            if (text.isEmpty() || right <= left || bottom <= top) continue
            c.save()
            c.clipRect(left, top, right, bottom)
            drawText(c, left + pad, top, right - left - 2 * pad, bottom - top, t.style, text, ppm)
            c.restore()
        }
    }

    // ------------------------------------------------------------ codes

    private fun drawBarcode(c: Canvas, bw: Float, bh: Float, b: Kind.Barcode, ppm: Float) {
        val code = Barcodes.encode(b.format, b.data)
        val text = textPaint(TextStyle(font = b.font, sizePt = b.textSizePt, letterSpacing = 0f), ppm)
        val fm = text.fontMetrics
        val layout = layoutBarcode(code, bw, bh, b.textPos, b.longGuards, fm.descent - fm.ascent, PRINT_DPMM / ppm) { text.measureText(it) }
        val p = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        for (r in layout.bars) c.drawRect(r.left, r.top, r.left + r.width, r.top + r.height, p)
        text.textSize *= layout.textScale
        // One line each: wrapped plain text would grow into the bars.
        for ((r, s) in layout.texts) {
            c.save()
            c.clipRect(r.left, r.top, r.left + r.width, r.top + r.height)
            c.drawText(s, r.left + (r.width - text.measureText(s)) / 2f, r.top - text.fontMetrics.ascent, text)
            c.restore()
        }
    }

    private fun drawQr(c: Canvas, w: Float, h: Float, q: Kind.Qr) {
        if (q.data.isEmpty()) throw BarcodeError("Bitte Inhalt eingeben")
        val code = QrCode.encodeText(q.data, q.ecc)
        val n = code.size.toFloat()
        val raw = min(w, h) / n
        val m = if (raw >= 1f) floor(raw) else raw
        val ox = floor((w - m * n) / 2f)
        val oy = floor((h - m * n) / 2f)
        val p = Paint().apply { color = Color.BLACK; isAntiAlias = false }
        for (y in 0 until code.size) for (x in 0 until code.size) if (code.get(x, y)) {
            c.drawRect(ox + x * m, oy + y * m, ox + (x + 1) * m, oy + (y + 1) * m, p)
        }
    }

    private fun drawError(c: Canvas, w: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = max(1f, min(w, h) * 0.03f) }
        c.drawRect(0f, 0f, w, h, p)
        c.drawLine(0f, 0f, w, h, p)
        c.drawLine(0f, h, w, 0f, p)
    }

    /** Problem with an element's content, to show in the panel. */
    fun problem(el: Element): String? = when (val k = el.kind) {
        is Kind.Barcode -> Barcodes.problem(k.format, k.data)
        is Kind.Qr -> if (k.data.isEmpty()) "Bitte Inhalt eingeben" else runCatching { QrCode.encodeText(k.data, k.ecc); null }.getOrElse { "Zu viel Text für einen QR-Code" }
        is Kind.Image -> if (source(k.path) == null) "Dieses Bild konnte nicht gelesen werden" else null
        is Kind.Icon -> if (k.material.isNotEmpty() && MaterialIcons.load(k.material, k.outline) == null) "Dieses Icon fehlt in dieser App, wähle ein anderes" else null
        else -> null
    }

    // ------------------------------------------------------------ elements

    private fun imageInk(p: Kind.Image, w: Int, h: Int): IntArray? {
        val key = "${p.toJson()}|${w}x$h"
        processed[key]?.let { return it }
        val src = source(p.path) ?: return null
        val ink = ImageProc.process(src, w, h, p)
        processed[key] = ink
        return ink
    }

    /** The element alone, unrotated, as black ink with alpha, w*ppm × h*ppm pixels. */
    @Synchronized
    fun renderElement(el: Element, ppm: Float): Bitmap? {
        val w = max((el.w * ppm).roundToInt(), 1)
        val h = max((el.h * ppm).roundToInt(), 1)
        if (w > 6000 || h > 6000) return null
        val extra = when (val k = el.kind) { is Kind.Time -> timeText(k); else -> "" }
        val key = "${el.kind.toJson()}|$extra|${w}x$h|$ppm"
        elementCache[key]?.let { return it }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fw = w.toFloat(); val fh = h.toFloat()
        var invert = false
        try {
            when (val k = el.kind) {
                is Kind.Text -> { drawText(c, 0f, 0f, fw, fh, k.style, k.text, ppm); invert = k.style.invert }
                is Kind.Time -> { drawText(c, 0f, 0f, fw, fh, k.style, timeText(k), ppm); invert = k.style.invert }
                is Kind.Barcode -> drawBarcode(c, fw, fh, k, ppm)
                is Kind.Qr -> drawQr(c, fw, fh, k)
                is Kind.Icon -> if (k.material.isEmpty()) LabelIcons.draw(c, fw, fh, k.icon, k.outline)
                    // An unknown name ends in the crossed box below.
                    else LabelIcons.drawMaterial(c, fw, fh, requireNotNull(MaterialIcons.load(k.material, k.outline)))
                is Kind.Shape -> drawShape(c, fw, fh, k, ppm)
                is Kind.Frame -> drawFrame(c, fw, fh, k, ppm)
                is Kind.Table -> { drawTable(c, w, h, k, ppm); invert = k.style.invert }
                is Kind.Image -> {
                    val ink = imageInk(k, w, h)
                    if (ink == null) drawError(c, fw, fh) else {
                        val px = IntArray(w * h) { Color.argb(ink[it], 0, 0, 0) }
                        bmp.setPixels(px, 0, w, 0, 0, w, h)
                    }
                }
            }
        } catch (e: Exception) {
            bmp.eraseColor(Color.TRANSPARENT)
            drawError(c, fw, fh)
        }
        if (invert) {
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            for (i in px.indices) px[i] = Color.argb(255 - Color.alpha(px[i]), 0, 0, 0)
            bmp.setPixels(px, 0, w, 0, 0, w, h)
        }
        elementCache[key] = bmp
        return bmp
    }

    /** Whole label on white. With [mono] every pixel is black or white as the printer prints it. */
    @Synchronized
    fun renderLabel(label: Label, ppm: Float, mono: Boolean): Bitmap {
        val w = (label.widthMm * ppm).roundToInt().coerceIn(1, 8000)
        val h = (label.heightMm * ppm).roundToInt().coerceIn(1, 8000)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.WHITE)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (label.mirror) {
            c.translate((mirrorSumMm(label.widthMm, label.heightMm) * ppm).roundToInt().toFloat(), 0f)
            c.scale(-1f, 1f)
        }
        for (el in label.elements) {
            val eb = renderElement(el, ppm) ?: continue
            val rot = ((el.rotation % 360f) + 360f) % 360f
            if (rot == 0f) {
                c.drawBitmap(eb, (el.x * ppm).roundToInt().toFloat(), (el.y * ppm).roundToInt().toFloat(), null)
            } else {
                c.save()
                c.translate((el.x + el.w / 2f) * ppm, (el.y + el.h / 2f) * ppm)
                c.rotate(rot)
                c.drawBitmap(eb, -eb.width / 2f, -eb.height / 2f, if (rot % 90f == 0f) null else paint)
                c.restore()
            }
        }
        if (mono) {
            // The printer step: grey, then Stucki error diffusion, black at grey <= 128.
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            val g = IntArray(w * h) { ImageProc.grey(Color.red(px[it]), Color.green(px[it]), Color.blue(px[it])) }
            val ink = ImageProc.stuckiPrint(g, w, h)
            for (i in px.indices) px[i] = if (ink[i] != 0) Color.BLACK else Color.WHITE
            out.setPixels(px, 0, w, 0, 0, w, h)
        }
        return out
    }

    /** Small preview of an element kind for choosers (icons, frames, shapes). */
    fun preview(kind: Kind, wMm: Float, hMm: Float, ppm: Float): Bitmap {
        val l = Label("", wMm, hMm)
        l.push(0f, 0f, wMm, hMm, kind)
        return renderLabel(l, ppm, false)
    }
}
