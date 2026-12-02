package com.perustasi.core

import kotlin.math.abs
import kotlin.math.ln

const val GW = 12
const val GH = 18

/** İkili rakam maskesinin sabit boyutlu özellikleri (ızgara, delik sayısı, en/boy). */
class GlyphFeatures(val grid: FloatArray, val holes: Int, val aspect: Float, val stemFill: Float) {
    fun looksLikeOne(): Boolean = aspect < 0.5f

    companion object {
        fun of(m: BooleanArray, w: Int, h: Int): GlyphFeatures {
            val raw = FloatArray(GW * GH)
            for (gy in 0 until GH) {
                val y0 = gy * h / GH
                val y1 = maxOf(y0 + 1, (gy + 1) * h / GH)
                for (gx in 0 until GW) {
                    val x0 = gx * w / GW
                    val x1 = maxOf(x0 + 1, (gx + 1) * w / GW)
                    var sum = 0
                    var n = 0
                    var y = y0
                    while (y < y1 && y < h) {
                        var x = x0
                        while (x < x1 && x < w) {
                            if (m[y * w + x]) sum++
                            n++
                            x++
                        }
                        y++
                    }
                    raw[gy * GW + gx] = if (n == 0) 0f else sum.toFloat() / n
                }
            }
            var bestCol = 0
            for (x in 0 until w) {
                var c = 0
                for (y in 0 until h) if (m[y * w + x]) c++
                if (c > bestCol) bestCol = c
            }
            val tmp = FloatArray(GW * GH)
            for (y in 0 until GH) for (x in 0 until GW) {
                val a = raw[y * GW + maxOf(0, x - 1)]
                val b = raw[y * GW + x]
                val c = raw[y * GW + minOf(GW - 1, x + 1)]
                tmp[y * GW + x] = (a + 2 * b + c) / 4
            }
            val grid = FloatArray(GW * GH)
            for (y in 0 until GH) for (x in 0 until GW) {
                val a = tmp[maxOf(0, y - 1) * GW + x]
                val b = tmp[y * GW + x]
                val c = tmp[minOf(GH - 1, y + 1) * GW + x]
                grid[y * GW + x] = (a + 2 * b + c) / 4
            }
            return GlyphFeatures(grid, countHoles(m, w, h), w.toFloat() / maxOf(1, h), bestCol.toFloat() / maxOf(1, h))
        }

        /** Dışarıdan erişilemeyen arka plan bileşenlerinin sayısı. */
        fun countHoles(m: BooleanArray, w: Int, h: Int): Int {
            val pw = w + 2
            val ph = h + 2
            val lab = ByteArray(pw * ph) // 0 işlenmemiş arka plan, 1 mürekkep, 2 dış arka plan
            for (y in 0 until h) for (x in 0 until w) if (m[y * w + x]) lab[(y + 1) * pw + x + 1] = 1
            val stack = IntArray(pw * ph)
            val minArea = maxOf(3, (0.02 * w * h).toInt())
            var holes = 0
            for (start in 0 until pw * ph) {
                if (lab[start].toInt() != 0) continue
                val outer = start == 0
                var sp = 0
                stack[sp++] = start
                lab[start] = 2
                var area = 0
                while (sp > 0) {
                    val p = stack[--sp]
                    area++
                    val px = p % pw
                    val py = p / pw
                    if (px > 0 && lab[p - 1].toInt() == 0) { lab[p - 1] = 2; stack[sp++] = p - 1 }
                    if (px < pw - 1 && lab[p + 1].toInt() == 0) { lab[p + 1] = 2; stack[sp++] = p + 1 }
                    if (py > 0 && lab[p - pw].toInt() == 0) { lab[p - pw] = 2; stack[sp++] = p - pw }
                    if (py < ph - 1 && lab[p + pw].toInt() == 0) { lab[p + pw] = 2; stack[sp++] = p + pw }
                }
                if (!outer && area >= minArea) holes++
            }
            return holes
        }
    }
}

class Match(val digit: Int, val dist: Float, val second: Float)

/** Rakam tanıma: şablonlarla en yakın komşu eşleştirme (yapay zeka yok). */
object DigitTemplates {
    val templates: Array<List<GlyphFeatures>> by lazy { TemplateData.load() }

    fun classify(b: GlyphFeatures, allowedMask: Int): Match {
        var best = 1e9f
        var second = 1e9f
        var bestDigit = -1
        for (d in 0..9) {
            if (allowedMask and (1 shl d) == 0) continue
            var dd = 1e9f
            for (t in templates[d]) dd = minOf(dd, distance(b, t))
            if (dd < best) { second = best; best = dd; bestDigit = d } else if (dd < second) second = dd
        }
        return Match(bestDigit, best, second)
    }

    private fun distance(a: GlyphFeatures, t: GlyphFeatures): Float {
        var s = 0f
        for (i in a.grid.indices) {
            val x = a.grid[i] - t.grid[i]
            s += x * x
        }
        s /= a.grid.size
        s += 0.05f * abs(ln(a.aspect / t.aspect))
        s += 0.04f * abs(a.holes - t.holes)
        return s
    }
}
