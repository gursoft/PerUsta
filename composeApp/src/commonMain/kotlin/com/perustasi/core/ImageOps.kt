package com.perustasi.core

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Basit görüntü işlemleri: IntArray ARGB. */
class Raster(val px: IntArray, val w: Int, val h: Int)

object ImageOps {
    fun downscale(px: IntArray, w: Int, h: Int, maxSide: Int): Raster {
        val m = max(w, h)
        if (m <= maxSide) return Raster(px, w, h)
        val s = maxSide.toDouble() / m
        val nw = max(1, (w * s).roundToInt())
        val nh = max(1, (h * s).roundToInt())
        val res = IntArray(nw * nh)
        for (y in 0 until nh) {
            val y0 = (y / s).toInt()
            val y1 = min(h, max(y0 + 1, ((y + 1) / s).toInt()))
            for (x in 0 until nw) {
                val x0 = (x / s).toInt()
                val x1 = min(w, max(x0 + 1, ((x + 1) / s).toInt()))
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (yy in y0 until y1) for (xx in x0 until x1) {
                    val p = px[yy * w + xx]
                    r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; n++
                }
                res[y * nw + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return Raster(res, nw, nh)
    }

    fun rotate(px: IntArray, w: Int, h: Int, angle: Double): IntArray {
        val res = IntArray(w * h)
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val c = cos(angle)
        val s = sin(angle)
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - cx
            val dy = y - cy
            res[y * w + x] = sample(px, w, h, c * dx + s * dy + cx, -s * dx + c * dy + cy)
        }
        return res
    }

    /** Tuvali büyüterek döndürür (köşeler kesilmez); boş alan siyah. */
    fun rotateExpand(px: IntArray, w: Int, h: Int, angle: Double): Raster {
        val c = cos(angle)
        val s = sin(angle)
        val nw = max(1, (kotlin.math.abs(w * c) + kotlin.math.abs(h * s)).roundToInt())
        val nh = max(1, (kotlin.math.abs(w * s) + kotlin.math.abs(h * c)).roundToInt())
        val res = IntArray(nw * nh)
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val ncx = (nw - 1) / 2.0
        val ncy = (nh - 1) / 2.0
        for (y in 0 until nh) for (x in 0 until nw) {
            val dx = x - ncx
            val dy = y - ncy
            val sx = c * dx + s * dy + cx
            val sy = -s * dx + c * dy + cy
            res[y * nw + x] = if (sx < -0.5 || sy < -0.5 || sx > w - 0.5 || sy > h - 0.5) (0xFF shl 24) else sample(px, w, h, sx, sy)
        }
        return Raster(res, nw, nh)
    }

    /** Saat yönünde 90°: yeni boyut h x w. (x, y) -> (h-1-y, x) */
    fun rot90cw(px: IntArray, w: Int, h: Int): Raster {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = px[y * w + x]
        return Raster(out, h, w)
    }

    /** Saat yönünün tersine 90°: yeni boyut h x w. (x, y) -> (y, w-1-x) */
    fun rot90ccw(px: IntArray, w: Int, h: Int): Raster {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[(w - 1 - x) * h + y] = px[y * w + x]
        return Raster(out, h, w)
    }

    /** Bölgeyi kırpıp yüksekliği targetH olacak şekilde ölçekler. */
    fun cropScale(px: IntArray, w: Int, h: Int, x0: Int, y0: Int, cw: Int, ch: Int, targetH: Int): Raster {
        val s = targetH.toDouble() / ch
        val nw = max(1, (cw * s).roundToInt())
        val nh = max(1, (ch * s).roundToInt())
        val out = IntArray(nw * nh)
        for (y in 0 until nh) for (x in 0 until nw) {
            out[y * nw + x] = sample(px, w, h, x0 + (x + 0.5) / s - 0.5, y0 + (y + 0.5) / s - 0.5)
        }
        return Raster(out, nw, nh)
    }

    fun sample(px: IntArray, w: Int, h: Int, xIn: Double, yIn: Double): Int {
        val x = xIn.coerceIn(0.0, (w - 1).toDouble())
        val y = yIn.coerceIn(0.0, (h - 1).toDouble())
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val fx = x - x0
        val fy = y - y0
        val p00 = px[y0 * w + x0]
        val p10 = px[y0 * w + x1]
        val p01 = px[y1 * w + x0]
        val p11 = px[y1 * w + x1]
        var out = 0xFF shl 24
        var sh = 16
        while (sh >= 0) {
            val a = ((p00 shr sh) and 255) * (1 - fx) + ((p10 shr sh) and 255) * fx
            val b = ((p01 shr sh) and 255) * (1 - fx) + ((p11 shr sh) and 255) * fx
            val v = (a * (1 - fy) + b * fy).roundToInt()
            out = out or ((v and 255) shl sh)
            sh -= 8
        }
        return out
    }
}
