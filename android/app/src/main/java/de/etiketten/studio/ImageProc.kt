package de.etiketten.studio

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Turning photos into printable black ink (same rules as the desktop version):
 *  * Rasterung (default): white background, sharpen, grey, auto contrast (0.05 % clip),
 *    white cleanup with levels, light noise (±15) and Jarvis-Judice-Ninke dithering /48.
 *  * Graustufen: grey only; the printer step dithers it later.
 *  * Strichzeichnung: adaptive Gaussian threshold (block 61, C 20) AND sharpened grey > 120.
 *  * Schwarz-Weiß: grey > threshold (default 127) is white.
 * Results are ink values 0..255 (255 = black).
 */
object ImageProc {
    fun grey(r: Int, g: Int, b: Int): Int = ((r * 4899 + g * 9617 + b * 1868 + 8192) shr 14).coerceAtMost(255)

    private fun reflect101(i0: Int, n: Int): Int {
        if (n == 1) return 0
        var i = i0
        while (i < 0 || i >= n) {
            if (i < 0) i = -i
            if (i >= n) i = 2 * n - 2 - i
        }
        return i
    }

    private fun sharpen(src: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        fun at(x: Int, y: Int) = src[reflect101(y, h) * w + reflect101(x, w)]
        for (y in 0 until h) for (x in 0 until w) {
            val v = 5 * at(x, y) - at(x - 1, y) - at(x + 1, y) - at(x, y - 1) - at(x, y + 1)
            out[y * w + x] = v.coerceIn(0, 255)
        }
        return out
    }

    private fun gaussianKernel(ksize: Int, sigma: Double): DoubleArray {
        val r = ksize / 2
        val k = DoubleArray(ksize) { i -> val d = (i - r).toDouble(); exp(-(d * d) / (2 * sigma * sigma)) }
        val s = k.sum()
        for (i in k.indices) k[i] /= s
        return k
    }

    private fun gaussianBlur(src: IntArray, w: Int, h: Int, ksize: Int, sigma: Double, replicate: Boolean): IntArray {
        val k = gaussianKernel(ksize, sigma)
        val r = ksize / 2
        fun idx(i: Int, n: Int) = if (replicate) i.coerceIn(0, n - 1) else reflect101(i, n)
        val tmp = DoubleArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0.0
            for (j in k.indices) s += k[j] * src[y * w + idx(x + j - r, w)]
            tmp[y * w + x] = s
        }
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0.0
            for (j in k.indices) s += k[j] * tmp[idx(y + j - r, h) * w + x]
            out[y * w + x] = s.roundToInt().coerceIn(0, 255)
        }
        return out
    }

    private fun autoContrast(g: IntArray) {
        val total = g.size.toLong()
        val hist = LongArray(256)
        for (v in g) hist[v]++
        val cum = LongArray(256)
        var s = 0L
        for (i in 0 until 256) { s += hist[i]; cum[i] = s }
        val clip = (total * 0.05 / 100.0).toLong()
        val low = (0 until 256).firstOrNull { cum[it] > clip } ?: 0
        var high = -1
        for (k in 255 downTo 0) if (cum[k] < total - clip) { high = k; break }
        val range = if (high < 0) 255 - low else high - low
        if (range <= 0) return
        val scale = 255f / range
        val offset = -low * scale
        if (offset <= -300f) return
        for (i in g.indices) g[i] = (g[i] * scale + offset).roundToInt().coerceIn(0, 255)
    }

    private fun levels(g: IntArray, inLow0: Int, gamma0: Float, inHigh0: Int) {
        val gamma = gamma0.coerceIn(0.01f, 9.99f).toDouble()
        val inHigh = minOf(inHigh0, 255)
        val inLow = maxOf(inLow0, 0).coerceAtMost(inHigh - 2)
        val span = inHigh - inLow
        val lut = IntArray(256) { i ->
            val x = if (span != 0) ((i - inLow) * 255 / span).coerceIn(0, 255) else 0
            val y = ((x / 255.0).pow(1.0 / gamma) * 255.0).toInt()
            (255 * y / 255).coerceIn(0, 255)
        }
        for (i in g.indices) g[i] = lut[g[i]]
    }

    /** Uniform ±strength noise on pixels up to 240 (fixed seed keeps the preview steady). */
    private fun addNoise(g: IntArray, strength: Float) {
        var s = 0x9e3779b9.toInt()
        for (i in g.indices) {
            if (g[i] <= 240) {
                s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5)
                val r = (s.toLong() and 0xFFFFFFFFL).toFloat() / 4294967295f
                val n = (-strength + r * 2f * strength).coerceIn(-strength, strength)
                g[i] = (g[i] + n).roundToInt().coerceIn(0, 255)
            }
        }
    }

    private val JJN = arrayOf(
        intArrayOf(1, 0, 7), intArrayOf(2, 0, 5), intArrayOf(-2, 1, 3), intArrayOf(-1, 1, 5), intArrayOf(0, 1, 7),
        intArrayOf(1, 1, 5), intArrayOf(2, 1, 3), intArrayOf(-2, 2, 1), intArrayOf(-1, 2, 3), intArrayOf(0, 2, 5),
        intArrayOf(1, 2, 3), intArrayOf(2, 2, 1),
    )
    private val STUCKI = arrayOf(
        intArrayOf(1, 0, 8), intArrayOf(2, 0, 4), intArrayOf(-2, 1, 2), intArrayOf(-1, 1, 4), intArrayOf(0, 1, 8),
        intArrayOf(1, 1, 4), intArrayOf(2, 1, 2), intArrayOf(-2, 2, 1), intArrayOf(-1, 2, 2), intArrayOf(0, 2, 4),
        intArrayOf(1, 2, 2), intArrayOf(2, 2, 1),
    )

    /** Jarvis-Judice-Ninke /48, white at v >= 128; no error from the first column, last two columns or rows. */
    private fun jjnDither(g: IntArray, w: Int, h: Int) {
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val old = g[i]
            val q = (old shr 7) * 255
            g[i] = q
            if (x == 0 || x + 2 >= w || y + 2 >= h) continue
            val err = old - q
            for (k in JJN) {
                val nx = x + k[0]
                val ny = y + k[1]
                if (nx < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                g[j] = (g[j] + err * k[2] / 48).coerceIn(0, 255)
            }
        }
    }

    /** The printer step: Stucki /42, black when v <= 128. Returns ink (255 = black). */
    fun stuckiPrint(g: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val v = g[i]
            val black = v < 0x81
            out[i] = if (black) 255 else 0
            val err = if (black) v else v - 255
            if (err == 0) continue
            for (k in STUCKI) {
                val nx = x + k[0]
                val ny = y + k[1]
                if (nx < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                g[j] = (g[j] + err * k[2] / 42).coerceIn(0, 255)
            }
        }
        return out
    }

    private fun thinLine(g: IntArray, w: Int, h: Int): IntArray {
        val sigma = 0.3 * ((61.0 - 1.0) * 0.5 - 1.0) + 0.8
        val mean = gaussianBlur(g, w, h, 61, sigma, true)
        val sharp = sharpen(g, w, h)
        return IntArray(w * h) { i ->
            val adaptiveWhite = g[i] - mean[i] > -20
            val sharpWhite = sharp[i] > 120
            if (adaptiveWhite && sharpWhite) 0 else 255
        }
    }

    private fun enhanceAndDither(g0: IntArray, w: Int, h: Int): IntArray {
        var g = g0
        autoContrast(g)
        val whiteMask = IntArray(g.size) { if (g[it] >= 250) 255 else 0 }
        val whiteShare = whiteMask.count { it != 0 }.toDouble() / (w * h)
        if (whiteShare > 0.6) {
            levels(g, 0, 0.5f, 255)
            g = sharpen(g, w, h)
        }
        addNoise(g, 15f)
        val ksize = (3.0 * 3.0 * 2.0 + 1.0).roundToInt() or 1
        val alpha = gaussianBlur(whiteMask, w, h, ksize, 3.0, false)
        val lev = g.copyOf()
        levels(lev, 0, 1.0f, 240)
        for (i in g.indices) {
            val a = alpha[i] / 255f
            val v = (1f - a) * (g[i] / 255f) + a * (lev[i] / 255f)
            g[i] = (v.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        jjnDither(g, w, h)
        return g
    }

    /** Ink coverage 0..255 (255 = black), w*h values. */
    fun process(src: Bitmap, w: Int, h: Int, p: Kind.Image): IntArray {
        val ink = IntArray(w * h)
        if (w <= 0 || h <= 0 || src.width == 0 || src.height == 0) return ink
        val (tw, th) = if (p.keepAspect) {
            val s = minOf(w.toFloat() / src.width, h.toFloat() / src.height)
            (src.width * s).roundToInt().coerceIn(1, w) to (src.height * s).roundToInt().coerceIn(1, h)
        } else w to h
        val ox = (w - tw) / 2
        val oy = (h - th) / 2
        val scaled = Bitmap.createScaledBitmap(src, tw, th, true)
        val px = IntArray(tw * th)
        scaled.getPixels(px, 0, tw, 0, 0, tw, th)
        val n = tw * th
        var r = IntArray(n); var gg = IntArray(n); var b = IntArray(n)
        for (i in 0 until n) {
            val c = px[i]
            val a = Color.alpha(c) / 255f
            r[i] = (Color.red(c) * a + 255f * (1f - a)).roundToInt()
            gg[i] = (Color.green(c) * a + 255f * (1f - a)).roundToInt()
            b[i] = (Color.blue(c) * a + 255f * (1f - a)).roundToInt()
        }
        if (p.mode == ImgMode.Dither) {
            r = sharpen(r, tw, th); gg = sharpen(gg, tw, th); b = sharpen(b, tw, th)
        }
        val g = IntArray(n) { grey(r[it], gg[it], b[it]) }

        if (p.brightness != 0f || p.contrast != 0f || p.invert) {
            val contrast = p.contrast.coerceIn(-100f, 100f) * 2.55f
            val factor = (259f * (contrast + 255f)) / (255f * (259f - contrast))
            for (i in g.indices) {
                var f = g[i] + p.brightness.coerceIn(-100f, 100f) * 2.55f
                f = (factor * (f - 128f) + 128f).coerceIn(0f, 255f)
                if (p.invert) f = 255f - f
                g[i] = f.roundToInt()
            }
        }
        val out = when (p.mode) {
            ImgMode.Gray -> IntArray(n) { 255 - g[it] }
            ImgMode.Threshold -> IntArray(n) { if (g[it] > p.threshold) 0 else 255 }
            ImgMode.Sketch -> thinLine(g, tw, th)
            ImgMode.Dither -> enhanceAndDither(g, tw, th).let { d -> IntArray(n) { 255 - d[it] } }
        }
        for (y in 0 until th) for (x in 0 until tw) ink[(y + oy) * w + x + ox] = out[y * tw + x]
        return ink
    }

    /** A built-in sample picture (a lit ball on a soft gradient). */
    fun samplePicture(): Bitmap {
        val n = 240
        val px = IntArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val fx = x.toFloat() / n
            val fy = y.toFloat() / n
            val bg = 235f - fy * 90f
            val dx = fx - 0.5f
            val dy = fy - 0.47f
            val d = sqrt(dx * dx + dy * dy)
            val v = if (d < 0.33f) {
                val lx = fx - 0.38f
                val ly = fy - 0.35f
                (250f - sqrt(lx * lx + ly * ly) * 420f).coerceIn(25f, 250f)
            } else {
                val sx = (fx - 0.55f) / 0.36f
                val sy = (fy - 0.86f) / 0.07f
                val s = sx * sx + sy * sy
                if (s < 1f) bg * (0.45f + 0.55f * s) else bg
            }
            val c = v.toInt()
            px[y * n + x] = Color.rgb(c, c, c)
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }
}
