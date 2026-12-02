package de.etiketten.studio

/**
 * Own QR code encoder (ISO/IEC 18004, byte mode, versions 1-40, all four error
 * correction levels, automatic mask choice).
 */
class QrCode private constructor(val size: Int, private val modules: Array<BooleanArray>) {
    fun get(x: Int, y: Int): Boolean = modules[y][x]

    companion object {
        private val ECC_CODEWORDS_PER_BLOCK = arrayOf(
            intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
            intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        )
        private val NUM_ERROR_CORRECTION_BLOCKS = arrayOf(
            intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
            intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
            intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
            intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
        )

        private fun eccIndex(e: Ecc) = when (e) { Ecc.L -> 0; Ecc.M -> 1; Ecc.Q -> 2; Ecc.H -> 3 }
        private fun formatBitsOf(e: Ecc) = when (e) { Ecc.L -> 1; Ecc.M -> 0; Ecc.Q -> 3; Ecc.H -> 2 }

        private fun rawDataModules(ver: Int): Int {
            var r = (16 * ver + 128) * ver + 64
            if (ver >= 2) {
                val n = ver / 7 + 2
                r -= (25 * n - 10) * n - 55
                if (ver >= 7) r -= 36
            }
            return r
        }

        private fun dataCodewords(ver: Int, e: Ecc): Int =
            rawDataModules(ver) / 8 - ECC_CODEWORDS_PER_BLOCK[eccIndex(e)][ver] * NUM_ERROR_CORRECTION_BLOCKS[eccIndex(e)][ver]

        private fun gfMul(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z and 0xFF
        }

        private fun rsDivisor(degree: Int): IntArray {
            val r = IntArray(degree)
            r[degree - 1] = 1
            var root = 1
            for (i in 0 until degree) {
                for (j in r.indices) {
                    r[j] = gfMul(r[j], root)
                    if (j + 1 < r.size) r[j] = r[j] xor r[j + 1]
                }
                root = gfMul(root, 0x02)
            }
            return r
        }

        private fun rsRemainder(data: IntArray, div: IntArray): IntArray {
            val r = IntArray(div.size)
            for (b in data) {
                val factor = b xor r[0]
                System.arraycopy(r, 1, r, 0, r.size - 1)
                r[r.size - 1] = 0
                for (i in r.indices) r[i] = r[i] xor gfMul(div[i], factor)
            }
            return r
        }

        fun encodeText(text: String, ecc: Ecc): QrCode {
            val bytes = text.toByteArray(Charsets.UTF_8)
            var ver = 1
            while (true) {
                val ccBits = if (ver <= 9) 8 else 16
                val used = 4 + ccBits + bytes.size * 8
                if (used <= dataCodewords(ver, ecc) * 8) break
                ver++
                if (ver > 40) throw IllegalArgumentException("Zu viel Text für einen QR-Code")
            }
            val ccBits = if (ver <= 9) 8 else 16
            val bits = ArrayList<Boolean>()
            fun put(v: Int, n: Int) { for (i in n - 1 downTo 0) bits.add(((v ushr i) and 1) != 0) }
            put(4, 4)
            put(bytes.size, ccBits)
            for (b in bytes) put(b.toInt() and 0xFF, 8)
            val capacity = dataCodewords(ver, ecc) * 8
            put(0, minOf(4, capacity - bits.size))
            put(0, (8 - bits.size % 8) % 8)
            var pad = 0xEC
            while (bits.size < capacity) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
            val data = IntArray(bits.size / 8) { i -> var v = 0; for (k in 0 until 8) v = (v shl 1) or (if (bits[i * 8 + k]) 1 else 0); v }

            // Error correction and interleaving.
            val numBlocks = NUM_ERROR_CORRECTION_BLOCKS[eccIndex(ecc)][ver]
            val blockEcc = ECC_CODEWORDS_PER_BLOCK[eccIndex(ecc)][ver]
            val raw = rawDataModules(ver) / 8
            val numShort = numBlocks - raw % numBlocks
            val shortLen = raw / numBlocks
            val div = rsDivisor(blockEcc)
            val blocks = ArrayList<IntArray>()
            var k = 0
            for (i in 0 until numBlocks) {
                val len = shortLen - blockEcc + (if (i < numShort) 0 else 1)
                val dat = data.copyOfRange(k, k + len)
                k += len
                val e = rsRemainder(dat, div)
                val block = if (i < numShort) dat + intArrayOf(0) + e else dat + e
                blocks.add(block)
            }
            val all = ArrayList<Int>()
            for (i in blocks[0].indices) for (j in blocks.indices) {
                if (i != shortLen - blockEcc || j >= numShort) all.add(blocks[j][i])
            }

            val q = Builder(ver)
            q.drawFunctionPatterns(ecc)
            q.drawCodewords(all.toIntArray())
            var best = 0
            var bestPenalty = Int.MAX_VALUE
            for (mask in 0 until 8) {
                q.applyMask(mask)
                q.drawFormatBits(ecc, mask)
                val p = q.penalty()
                if (p < bestPenalty) { bestPenalty = p; best = mask }
                q.applyMask(mask)
            }
            q.applyMask(best)
            q.drawFormatBits(ecc, best)
            return QrCode(q.size, q.modules)
        }

        private class Builder(val ver: Int) {
            val size = ver * 4 + 17
            val modules = Array(size) { BooleanArray(size) }
            val isFn = Array(size) { BooleanArray(size) }

            fun setFn(x: Int, y: Int, dark: Boolean) { modules[y][x] = dark; isFn[y][x] = true }

            fun alignmentPositions(): IntArray {
                if (ver == 1) return IntArray(0)
                val n = ver / 7 + 2
                val step = if (ver == 32) 26 else (ver * 4 + n * 2 + 1) / (n * 2 - 2) * 2
                val r = IntArray(n)
                r[0] = 6
                var pos = size - 7
                for (i in n - 1 downTo 1) { r[i] = pos; pos -= step }
                return r
            }

            fun drawFunctionPatterns(ecc: Ecc) {
                for (i in 0 until size) { setFn(6, i, i % 2 == 0); setFn(i, 6, i % 2 == 0) }
                for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
                    for (dy in -4..4) for (dx in -4..4) {
                        val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        val xx = cx + dx
                        val yy = cy + dy
                        if (xx in 0 until size && yy in 0 until size) setFn(xx, yy, d != 2 && d != 4)
                    }
                }
                val ap = alignmentPositions()
                val n = ap.size
                for (i in 0 until n) for (j in 0 until n) {
                    if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue
                    for (dy in -2..2) for (dx in -2..2) setFn(ap[i] + dx, ap[j] + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
                }
                drawFormatBits(ecc, 0)
                if (ver >= 7) {
                    var rem = ver
                    repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
                    val bits = (ver shl 12) or rem
                    for (i in 0 until 18) {
                        val bit = ((bits ushr i) and 1) != 0
                        val a = size - 11 + i % 3
                        val b = i / 3
                        setFn(a, b, bit); setFn(b, a, bit)
                    }
                }
            }

            fun drawFormatBits(ecc: Ecc, mask: Int) {
                val data = (formatBitsOf(ecc) shl 3) or mask
                var rem = data
                repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
                val bits = ((data shl 10) or rem) xor 0x5412
                fun bit(i: Int) = ((bits ushr i) and 1) != 0
                for (i in 0..5) setFn(8, i, bit(i))
                setFn(8, 7, bit(6)); setFn(8, 8, bit(7)); setFn(7, 8, bit(8))
                for (i in 9 until 15) setFn(14 - i, 8, bit(i))
                for (i in 0 until 8) setFn(size - 1 - i, 8, bit(i))
                for (i in 8 until 15) setFn(8, size - 15 + i, bit(i))
                setFn(8, size - 8, true)
            }

            fun drawCodewords(data: IntArray) {
                var i = 0
                var right = size - 1
                while (right >= 1) {
                    if (right == 6) right = 5
                    for (vert in 0 until size) for (j in 0..1) {
                        val x = right - j
                        val upward = ((right + 1) and 2) == 0
                        val y = if (upward) size - 1 - vert else vert
                        if (!isFn[y][x] && i < data.size * 8) {
                            modules[y][x] = ((data[i ushr 3] ushr (7 - (i and 7))) and 1) != 0
                            i++
                        }
                    }
                    right -= 2
                }
            }

            fun applyMask(mask: Int) {
                for (y in 0 until size) for (x in 0 until size) {
                    val inv = when (mask) {
                        0 -> (x + y) % 2 == 0
                        1 -> y % 2 == 0
                        2 -> x % 3 == 0
                        3 -> (x + y) % 3 == 0
                        4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> x * y % 2 + x * y % 3 == 0
                        6 -> (x * y % 2 + x * y % 3) % 2 == 0
                        else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                    }
                    if (inv && !isFn[y][x]) modules[y][x] = !modules[y][x]
                }
            }

            fun penalty(): Int {
                var p = 0
                fun line(get: (Int) -> Boolean) {
                    var run = 1
                    for (i in 1 until size) {
                        if (get(i) == get(i - 1)) run++ else { if (run >= 5) p += run - 2; run = 1 }
                    }
                    if (run >= 5) p += run - 2
                    val pat = booleanArrayOf(true, false, true, true, true, false, true)
                    for (i in 0..size - 7) {
                        var ok = true
                        for (k in 0 until 7) if (get(i + k) != pat[k]) { ok = false; break }
                        if (!ok) continue
                        val before = (1..4).all { i - it < 0 || !get(i - it) }
                        val after = (0 until 4).all { i + 7 + it >= size || !get(i + 7 + it) }
                        if (before || after) p += 40
                    }
                }
                for (y in 0 until size) line { modules[y][it] }
                for (x in 0 until size) line { modules[it][x] }
                for (y in 0 until size - 1) for (x in 0 until size - 1) {
                    val c = modules[y][x]
                    if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) p += 3
                }
                var dark = 0
                for (row in modules) for (m in row) if (m) dark++
                val total = size * size
                val kk = (kotlin.math.abs(dark * 20 - total * 10) + total - 1) / total - 1
                p += kk * 10
                return p
            }
        }
    }
}
