package com.perustasi.app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

/** Taş rakam rengi: 0 kırmızı, 1 sarı(turuncu), 2 mavi, 3 siyah. */
val INK_COLORS = intArrayOf(
    Color.parseColor("#C62828"),
    Color.parseColor("#E08E0B"),
    Color.parseColor("#1E4FA8"),
    Color.parseColor("#222222")
)

fun roundedBg(context: Context, fill: Int, stroke: Int, radiusDp: Int, strokeDp: Int = 1): GradientDrawable {
    return GradientDrawable().apply {
        setColor(fill)
        cornerRadius = context.dp(radiusDp).toFloat()
        setStroke(context.dp(strokeDp), stroke)
    }
}
