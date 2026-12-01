package com.perustasi.app

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/** Alt görünümleri satır satır dizen basit akış düzeni. */
class FlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    var hSpacing: Int = context.dp(6)
    var vSpacing: Int = context.dp(6)

    private var xs = IntArray(0)
    private var ys = IntArray(0)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        xs = IntArray(childCount)
        ys = IntArray(childCount)
        var x = 0
        var y = 0
        var rowH = 0
        var contentW = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            measureChild(c, widthMeasureSpec, heightMeasureSpec)
            val cw = c.measuredWidth
            val ch = c.measuredHeight
            if (x > 0 && x + cw > maxW) {
                x = 0
                y += rowH + vSpacing
                rowH = 0
            }
            xs[i] = x
            ys[i] = y
            x += cw + hSpacing
            if (x - hSpacing > contentW) contentW = x - hSpacing
            if (ch > rowH) rowH = ch
        }
        val totalH = y + rowH + paddingTop + paddingBottom
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY)
            MeasureSpec.getSize(widthMeasureSpec)
        else contentW + paddingLeft + paddingRight
        setMeasuredDimension(w, totalH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            val left = paddingLeft + xs[i]
            val top = paddingTop + ys[i]
            c.layout(left, top, left + c.measuredWidth, top + c.measuredHeight)
        }
    }
}
