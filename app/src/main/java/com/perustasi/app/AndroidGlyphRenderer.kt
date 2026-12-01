package com.perustasi.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.perustasi.core.GlyphRenderer

/** Rakam şablonlarını cihazdaki yazı tipleriyle çizer (yapay zeka/model dosyası gerekmez). */
class AndroidGlyphRenderer : GlyphRenderer {

    private val faces: List<Typeface> = listOf(
        Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
        Typeface.create("sans-serif-black", Typeface.NORMAL),
        Typeface.create("sans-serif-condensed", Typeface.BOLD),
        Typeface.create(Typeface.SERIF, Typeface.BOLD),
        Typeface.create(Typeface.MONOSPACE, Typeface.BOLD),
        Typeface.create("sans-serif-medium", Typeface.BOLD)
    )

    override fun fontCount(): Int = faces.size

    override fun render(font: Int, digit: Int, size: IntArray): BooleanArray? {
        val w = 160
        val h = 220
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = faces[font]
            textSize = 150f
        }
        canvas.drawText(digit.toString(), 20f, 170f, paint)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((px[y * w + x] ushr 24) > 128) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val gw = maxX - minX + 1
        val gh = maxY - minY + 1
        val mask = BooleanArray(gw * gh)
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                mask[y * gw + x] = (px[(minY + y) * w + minX + x] ushr 24) > 128
            }
        }
        size[0] = gw
        size[1] = gh
        return mask
    }
}
