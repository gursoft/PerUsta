package com.perustasi.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.perustasi.core.Tile

/** Bir okey taşını çizen görünüm. Boyutu LayoutParams ile verilir. */
class TileView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var color = -1
    private var number = 0
    private var fake = false
    private var joker = false
    private var uncertain = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val star = Path()

    fun setTile(tile: Tile?, joker: Boolean = false, uncertain: Boolean = false) {
        this.color = tile?.color ?: -1
        this.number = tile?.number ?: 0
        this.fake = tile?.fake ?: false
        this.joker = joker
        this.uncertain = uncertain
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = h * 0.02f
        rect.set(inset, inset, w - inset, h - inset)
        val radius = h * 0.12f

        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#F6EFD9")
        canvas.drawRoundRect(rect, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = h * 0.025f
        paint.color = Color.parseColor("#C9BE9A")
        canvas.drawRoundRect(rect, radius, radius, paint)

        if (joker || uncertain) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = h * 0.07f
            paint.color = if (joker) Color.parseColor("#F2A900") else Color.parseColor("#E65100")
            rect.inset(h * 0.03f, h * 0.03f)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        val ink = if (fake) Color.parseColor("#1B7A3D")
        else if (color in 0..3) INK_COLORS[color]
        else Color.parseColor("#8A8A8A")

        if (fake) {
            val cx = w / 2f
            val cy = h * 0.46f
            val r = w * 0.30f
            star.reset()
            for (i in 0 until 10) {
                val ang = -Math.PI / 2 + i * Math.PI / 5
                val rr = if (i % 2 == 0) r else r * 0.45f
                val px = (cx + rr * Math.cos(ang)).toFloat()
                val py = (cy + rr * Math.sin(ang)).toFloat()
                if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
            }
            star.close()
            paint.style = Paint.Style.FILL
            paint.color = ink
            canvas.drawPath(star, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = h * 0.03f
            canvas.drawCircle(cx, cy, w * 0.34f, paint)
            return
        }

        val text = if (number in 1..13) number.toString() else "?"
        paint.style = Paint.Style.FILL
        paint.color = ink
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        var size = h * 0.44f
        paint.textSize = size
        val maxW = w * 0.82f
        val tw = paint.measureText(text)
        if (tw > maxW) {
            size *= maxW / tw
            paint.textSize = size
        }
        canvas.drawText(text, w / 2f, h * 0.44f + size * 0.36f, paint)

        // altındaki küçük halka
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = h * 0.028f
        canvas.drawCircle(w / 2f, h * 0.78f, h * 0.05f, paint)
    }
}
