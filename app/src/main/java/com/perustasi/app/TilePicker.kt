package com.perustasi.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.perustasi.core.Tile

/** Taş seçme/düzeltme penceresi: renk + sayı (+ sahte okey). */
object TilePicker {

    fun show(
        ctx: Context,
        title: String,
        initial: Tile?,
        allowFake: Boolean,
        onOk: (Tile) -> Unit,
        onDelete: (() -> Unit)? = null
    ) {
        var color = if (initial != null && !initial.fake && initial.color in 0..3) initial.color else 0
        var number = if (initial != null && !initial.fake && initial.number in 1..13) initial.number else 1
        var fake = allowFake && initial?.fake == true

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(20), ctx.dp(8), ctx.dp(20), ctx.dp(8))
        }

        val preview = TileView(ctx)
        root.addView(preview, LinearLayout.LayoutParams(ctx.dp(54), ctx.dp(74)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = ctx.dp(12)
        })

        val colorViews = ArrayList<TextView>()
        val numberViews = ArrayList<TextView>()
        val names = Tile.COLOR_NAMES

        fun refresh() {
            preview.setTile(if (fake) Tile.fakeOkey() else Tile.of(color, number))
            for (i in colorViews.indices) {
                val sel = i == color && !fake
                colorViews[i].background = roundedBg(
                    ctx, INK_COLORS[i], if (sel) Color.parseColor("#0F5A4A") else Color.TRANSPARENT, 10, if (sel) 4 else 0
                )
                colorViews[i].alpha = if (fake) 0.35f else 1f
            }
            for (i in numberViews.indices) {
                val sel = (i + 1) == number && !fake
                numberViews[i].background = roundedBg(
                    ctx,
                    if (sel) Color.parseColor("#0F5A4A") else Color.parseColor("#ECE6D2"),
                    Color.parseColor("#C9BE9A"), 8
                )
                numberViews[i].setTextColor(if (sel) Color.WHITE else Color.parseColor("#1F2A27"))
                numberViews[i].alpha = if (fake) 0.35f else 1f
            }
        }

        val colorRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0..3) {
            val tv = TextView(ctx).apply {
                text = names[i]
                setTextColor(if (i == 1) Color.BLACK else Color.WHITE)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setOnClickListener {
                    color = i
                    fake = false
                    refresh()
                }
            }
            colorViews.add(tv)
            colorRow.addView(tv, LinearLayout.LayoutParams(0, ctx.dp(44), 1f).apply {
                marginEnd = if (i < 3) ctx.dp(6) else 0
            })
        }
        root.addView(colorRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val flow = FlowLayout(ctx)
        for (n in 1..13) {
            val tv = TextView(ctx).apply {
                text = n.toString()
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setOnClickListener {
                    number = n
                    fake = false
                    refresh()
                }
            }
            numberViews.add(tv)
            flow.addView(tv, ViewGroup.LayoutParams(ctx.dp(44), ctx.dp(44)))
        }
        root.addView(flow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = ctx.dp(12) })

        if (allowFake) {
            val cb = CheckBox(ctx).apply {
                text = "Sahte okey (yıldızlı taş)"
                isChecked = fake
                setOnCheckedChangeListener { _, checked ->
                    fake = checked
                    refresh()
                }
            }
            root.addView(cb, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = ctx.dp(8) })
        }
        refresh()

        val scroll = ScrollView(ctx)
        scroll.addView(root)

        val builder = AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Tamam") { _, _ ->
                onOk(if (fake) Tile.fakeOkey() else Tile.of(color, number))
            }
            .setNegativeButton("İptal", null)
        if (onDelete != null) {
            builder.setNeutralButton("Sil") { _, _ -> onDelete() }
        }
        builder.show()
    }
}
