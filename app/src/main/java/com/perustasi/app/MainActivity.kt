package com.perustasi.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import com.perustasi.core.DigitTemplates
import com.perustasi.core.HandSolver
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import com.perustasi.core.TileDetector
import java.io.File
import java.util.concurrent.Executors

class HandTile(var tile: Tile, var uncertain: Boolean)

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private var detector: TileDetector? = null
    private var sourceBitmap: Bitmap? = null
    private var photoUri: Uri? = null

    private val hand = ArrayList<HandTile>()
    private var indicator: Tile? = null
    private val rules = Rules()

    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var handFlow: FlowLayout
    private lateinit var handTitle: TextView
    private lateinit var results: LinearLayout
    private lateinit var okeyText: TextView
    private lateinit var indicatorHolder: FrameLayout
    private lateinit var btnRotate: MaterialButton
    private lateinit var btnCamera: MaterialButton
    private lateinit var btnGallery: MaterialButton

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) photoUri?.let { loadImage(it) }
    }
    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        preview = findViewById(R.id.preview)
        status = findViewById(R.id.status)
        handFlow = findViewById(R.id.handFlow)
        handTitle = findViewById(R.id.handTitle)
        results = findViewById(R.id.results)
        okeyText = findViewById(R.id.okeyText)
        indicatorHolder = findViewById(R.id.indicatorHolder)
        btnRotate = findViewById(R.id.btnRotate)
        btnCamera = findViewById(R.id.btnCamera)
        btnGallery = findViewById(R.id.btnGallery)

        loadPrefs()

        btnCamera.setOnClickListener { launchCamera() }
        btnGallery.setOnClickListener { pickImage.launch("image/*") }
        btnRotate.setOnClickListener { rotateAndRescan() }
        findViewById<View>(R.id.btnIndicator).setOnClickListener { pickIndicator() }
        findViewById<View>(R.id.btnAdd).setOnClickListener { addTile() }
        findViewById<View>(R.id.btnClear).setOnClickListener {
            hand.clear()
            refreshAll()
        }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }

        refreshAll()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    // ------------------------------------------------------------------ fotoğraf

    private fun launchCamera() {
        try {
            val dir = File(cacheDir, "images")
            dir.mkdirs()
            val file = File(dir, "foto_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            photoUri = uri
            takePicture.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "Kamera açılamadı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadImage(uri: Uri) {
        setBusy(true, "Fotoğraf yükleniyor…")
        executor.execute {
            val bmp = try {
                decodeSampled(uri)
            } catch (e: Throwable) {
                null
            }
            runOnUiThread {
                if (bmp == null) {
                    setBusy(false, "Fotoğraf okunamadı.")
                } else {
                    sourceBitmap = bmp
                    runDetection(bmp)
                }
            }
        }
    }

    private fun decodeSampled(uri: Uri): Bitmap? {
        val resolver = contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1500) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return bmp
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun rotateAndRescan() {
        val src = sourceBitmap ?: return
        val m = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        sourceBitmap = rotated
        runDetection(rotated)
    }

    private fun runDetection(bmp: Bitmap) {
        setBusy(true, "Taşlar aranıyor…")
        executor.execute {
            try {
                val det = detector ?: TileDetector(DigitTemplates(AndroidGlyphRenderer())).also { detector = it }
                val w = bmp.width
                val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                val res = det.detect(px, w, h)

                val shown = Bitmap.createBitmap(res.width, res.height, Bitmap.Config.ARGB_8888)
                shown.setPixels(res.pixels, 0, res.width, 0, 0, res.width, res.height)
                drawBoxes(shown, res)

                runOnUiThread {
                    preview.setImageBitmap(shown)
                    preview.visibility = View.VISIBLE
                    btnRotate.visibility = View.VISIBLE
                    hand.clear()
                    var unsure = 0
                    for (t in res.tiles) {
                        val tile = if (t.fake) Tile.fakeOkey() else Tile.of(t.color, t.number)
                        val uncertain = !t.isComplete || t.confidence < 0.5
                        if (uncertain) unsure++
                        hand.add(HandTile(tile, uncertain))
                    }
                    val msg = if (res.tiles.isEmpty()) {
                        "Taş bulunamadı. Istakayı yakından, iyi ışıkta ve yatay çekmeyi deneyin ya da taşları elle ekleyin."
                    } else {
                        "${res.tiles.size} taş bulundu" +
                            (if (unsure > 0) ", $unsure tanesi için emin değilim (turuncu çerçeve)." else ".") +
                            " Gösterge taşını seçmeyi unutmayın."
                    }
                    setBusy(false, msg)
                    refreshAll()
                }
            } catch (e: Throwable) {
                runOnUiThread { setBusy(false, "Tarama başarısız: ${e.message}") }
            }
        }
    }

    private fun drawBoxes(bmp: Bitmap, res: TileDetector.Result) {
        val canvas = Canvas(bmp)
        val stroke = maxOf(3f, bmp.width / 260f)
        // kırmızı, sarı, mavi, siyah — fotoğraf üzerinde okunacak canlı tonlar
        val boxColors = intArrayOf(
            Color.parseColor("#E53935"),
            Color.parseColor("#FFB300"),
            Color.parseColor("#1E6FE0"),
            Color.parseColor("#111111")
        )
        val box = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = bmp.width / 46f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(235, 255, 255, 255)
        }
        val pillEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        val lastRow = res.tiles.maxOfOrNull { it.row } ?: 0
        for (t in res.tiles) {
            val c = if (t.fake) Color.parseColor("#8E24AA") else boxColors[t.color.coerceIn(0, 3)]
            val ok = t.isComplete && t.confidence >= 0.5
            box.color = c
            // emin olunmayanlar kesikli çerçeve
            box.pathEffect = if (ok) null else android.graphics.DashPathEffect(floatArrayOf(stroke * 3, stroke * 2), 0f)
            canvas.drawRect(
                t.x.toFloat(), t.y.toFloat(), (t.x + t.w).toFloat(), (t.y + t.h).toFloat(), box
            )
            val txt = if (t.fake) "S" else if (t.number in 1..13) t.number.toString() else "?"
            text.color = c
            pillEdge.color = c
            val pw = text.measureText(txt) + stroke * 4
            val ph = text.textSize + stroke * 2
            val cx = t.x + t.w / 2f
            // rakam etiketi taşın hemen üstünde; görüntü dışına taşarsa taşın içine
            // üst sıra: taşın üstüne, alt sıra: taşın altına
            val below = t.row >= lastRow && lastRow > 0
            var top = if (below) t.y + t.h + stroke else t.y - ph - stroke
            if (top < 0f) top = t.y + stroke
            if (top + ph > bmp.height) top = t.y + t.h - ph - stroke
            val rect = android.graphics.RectF(cx - pw / 2f, top, cx + pw / 2f, top + ph)
            canvas.drawRoundRect(rect, ph / 3f, ph / 3f, pillFill)
            canvas.drawRoundRect(rect, ph / 3f, ph / 3f, pillEdge)
            canvas.drawText(txt, cx, top + ph - stroke * 1.3f, text)
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        status.text = message
        btnCamera.isEnabled = !busy
        btnGallery.isEnabled = !busy
        btnRotate.isEnabled = !busy
    }

    // ------------------------------------------------------------------ taş listesi

    private fun addTile() {
        TilePicker.show(this, "Taş ekle", null, true, { tile ->
            hand.add(HandTile(tile, false))
            refreshAll()
        })
    }

    private fun editTile(ht: HandTile) {
        val initial = if (ht.tile.isValid()) ht.tile else null
        TilePicker.show(this, "Taşı düzelt", initial, true, { tile ->
            ht.tile = tile
            ht.uncertain = false
            refreshAll()
        }, {
            hand.remove(ht)
            refreshAll()
        })
    }

    private fun pickIndicator() {
        TilePicker.show(this, "Gösterge taşı", indicator, false, { tile ->
            indicator = tile
            savePrefs()
            refreshAll()
        }, if (indicator != null) ({
            indicator = null
            savePrefs()
            refreshAll()
        }) else null)
    }

    private fun okeyOf(ind: Tile): Tile =
        Tile.of(ind.color, if (ind.number == 13) 1 else ind.number + 1)

    private fun refreshAll() {
        // gösterge
        indicatorHolder.removeAllViews()
        val ind = indicator
        if (ind != null) {
            val tv = TileView(this)
            tv.setTile(ind)
            indicatorHolder.addView(tv, FrameLayout.LayoutParams(dp(36), dp(50)))
            okeyText.text = "Okey (joker): ${okeyOf(ind)}"
        } else {
            okeyText.text = "Okey: seçilmedi. Masadaki gösterge taşını seçin."
        }

        // el
        val okey = if (ind != null) okeyOf(ind) else null
        handTitle.text = "Istakadaki taşlar (${hand.size})"
        handFlow.removeAllViews()
        for (ht in hand) {
            val tv = TileView(this)
            val isJoker = okey != null && !ht.tile.fake && ht.tile.color == okey.color && ht.tile.number == okey.number
            tv.setTile(ht.tile, isJoker, ht.uncertain)
            tv.setOnClickListener { editTile(ht) }
            handFlow.addView(tv, ViewGroup.LayoutParams(dp(42), dp(58)))
        }

        renderResults()
    }

    // ------------------------------------------------------------------ sonuçlar

    private fun renderResults() {
        results.removeAllViews()
        if (hand.isEmpty()) return
        val analysis = try {
            HandSolver.analyze(hand.map { it.tile }, indicator, rules)
        } catch (e: Throwable) {
            results.addView(text("Hesaplanamadı: ${e.message}", 13f, Color.parseColor("#B3261E"), false))
            return
        }

        val unread = hand.count { !it.tile.isValid() }
        if (unread > 0) {
            results.addView(banner("$unread taşın rengi/sayısı okunamadı; hesaba katılmadı. Dokunup düzeltin.", true))
        }
        for (w in analysis.warnings) results.addView(banner(w, true))

        // karşılaştırma özeti
        val perPen = analysis.per.penalty
        val pairPen = analysis.pairs.penaltyFinal
        val better = if (perPen <= pairPen) "PER" else "ÇİFT"
        results.addView(
            banner(
                "En düşük ceza: $better  (Per: $perPen  •  Çift: $pairPen)",
                false
            )
        )

        // PER kartı
        val perCard = card("PER ile (seri / grup)")
        val per = analysis.per
        if (per.melds.isEmpty()) {
            perCard.addView(text("Per bulunamadı.", 14f, Color.parseColor("#6B7773"), false))
        }
        for (meld in per.melds) perCard.addView(meldRow(meld))
        perCard.addView(divider())
        perCard.addView(kv("Perlerdeki toplam puan", per.points.toString(), true))
        perCard.addView(
            kv(
                "El açma (${rules.openPoints} puan)",
                if (per.canOpen) "Açılabilir ✓" else "Açılamaz (${rules.openPoints - per.points} puan eksik)",
                false,
                if (per.canOpen) "#1B7A3D" else "#C25E00"
            )
        )
        perCard.addView(label("Elde kalan taşlar"))
        perCard.addView(leftoverRow(per.leftover))
        perCard.addView(kv("Kalan ceza", per.penalty.toString(), true, "#B3261E"))
        perCard.addView(
            kv(
                "Bitirme",
                if (per.canFinish) {
                    if (per.leftover.isEmpty()) "Bitebilir ✓ (atacak taş yok)" else "Bitebilir ✓ (kalan taşı atarak)"
                } else "Bitmez (${per.leftover.size} taş per dışında)",
                false,
                if (per.canFinish) "#1B7A3D" else "#6B7773"
            )
        )
        val alt = analysis.perMaxOpen
        if (alt != null) {
            perCard.addView(divider())
            perCard.addView(label("Alternatif: en yüksek açılış puanı = ${alt.points} (kalan ceza ${alt.penalty})"))
            for (meld in alt.melds) perCard.addView(meldRow(meld))
        }
        results.addView(perCard)

        // ÇİFT kartı
        val pr = analysis.pairs
        val pairCard = card("ÇİFT ile")
        if (pr.pairs.isEmpty()) {
            pairCard.addView(text("Çift bulunamadı.", 14f, Color.parseColor("#6B7773"), false))
        }
        for (p in pr.pairs) pairCard.addView(meldRow(p))
        pairCard.addView(divider())
        pairCard.addView(kv("Çift sayısı", pr.pairCount.toString(), true))
        pairCard.addView(
            kv(
                "Çiftle açma (${rules.openPairs} çift)",
                if (pr.canOpen) "Açılabilir ✓" else "Açılamaz (${rules.openPairs - pr.pairCount} çift eksik)",
                false,
                if (pr.canOpen) "#1B7A3D" else "#C25E00"
            )
        )
        pairCard.addView(label("Elde kalan taşlar"))
        pairCard.addView(leftoverRow(pr.leftover))
        pairCard.addView(kv("Kalan taş toplamı", pr.penaltyRaw.toString(), false))
        pairCard.addView(
            kv(
                "Çifte gidildiği için ceza (×${rules.pairMultiplier})",
                pr.penaltyFinal.toString(), true, "#B3261E"
            )
        )
        pairCard.addView(
            kv(
                "Bitirme",
                if (pr.canFinish) {
                    if (pr.leftover.isEmpty()) "Bitebilir ✓ (atacak taş yok)" else "Bitebilir ✓ (kalan taşı atarak)"
                } else "Bitmez (${pr.leftover.size} taş çift dışında)",
                false,
                if (pr.canFinish) "#1B7A3D" else "#6B7773"
            )
        )
        results.addView(pairCard)

        results.addView(
            text(
                "Not: Joker (okey) elde kalırsa ${rules.jokerPenalty} ceza yazılır. Kuralları Ayarlar'dan değiştirebilirsiniz.",
                12f, Color.parseColor("#6B7773"), false
            ).apply { setPadding(0, dp(8), 0, dp(24)) }
        )
    }

    private fun cellTile(c: HandSolver.Cell, size: Int): TileView {
        val tv = TileView(this)
        if (c.unresolvedFake) tv.setTile(Tile.fakeOkey())
        else tv.setTile(Tile.of(c.color, c.number), c.joker, false)
        tv.layoutParams = ViewGroup.LayoutParams(dp(size * 36 / 50), dp(size))
        return tv
    }

    private fun meldRow(cells: List<HandSolver.Cell>): View {
        val flow = FlowLayout(this)
        flow.hSpacing = dp(3)
        flow.vSpacing = dp(3)
        for (c in cells) flow.addView(cellTile(c, 44))
        flow.setPadding(0, dp(4), 0, dp(4))
        return flow
    }

    private fun leftoverRow(cells: List<HandSolver.Cell>): View {
        if (cells.isEmpty()) return text("Yok", 14f, Color.parseColor("#1B7A3D"), false)
        val flow = FlowLayout(this)
        flow.hSpacing = dp(3)
        flow.vSpacing = dp(3)
        for (c in cells) flow.addView(cellTile(c, 44))
        flow.setPadding(0, dp(4), 0, dp(4))
        return flow
    }

    private fun card(title: String): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = roundedBg(this, Color.WHITE, Color.parseColor("#DDD6BF"), 14)
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(12)
        c.layoutParams = lp
        c.addView(text(title, 17f, Color.parseColor("#0F5A4A"), true).apply { setPadding(0, 0, 0, dp(6)) })
        return c
    }

    private fun banner(msg: String, warn: Boolean): View {
        val tv = text(msg, 13f, if (warn) Color.parseColor("#7A4300") else Color.parseColor("#0A3F34"), true)
        tv.background = roundedBg(
            this,
            if (warn) Color.parseColor("#FFF1DC") else Color.parseColor("#DDF1E8"),
            if (warn) Color.parseColor("#F2C48A") else Color.parseColor("#9CD3B8"), 10
        )
        tv.setPadding(dp(12), dp(10), dp(12), dp(10))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        tv.layoutParams = lp
        return tv
    }

    private fun kv(k: String, v: String, bold: Boolean, colorHex: String = "#1F2A27"): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(3), 0, dp(3))
        val kt = text(k, 14f, Color.parseColor("#44514D"), false)
        row.addView(kt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val vt = text(v, 15f, Color.parseColor(colorHex), bold)
        vt.gravity = Gravity.END
        row.addView(vt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
        })
        return row
    }

    private fun label(t: String): View =
        text(t, 13f, Color.parseColor("#6B7773"), false).apply { setPadding(0, dp(8), 0, 0) }

    private fun divider(): View {
        val v = View(this)
        v.setBackgroundColor(Color.parseColor("#E7E1CC"))
        v.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(8)
            bottomMargin = dp(6)
        }
        return v
    }

    private fun text(t: String, sp: Float, color: Int, bold: Boolean): TextView {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = sp
        tv.setTextColor(color)
        if (bold) tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        return tv
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    // ------------------------------------------------------------------ ayarlar

    private fun loadPrefs() {
        val p = getSharedPreferences("prefs", MODE_PRIVATE)
        rules.jokerPenalty = p.getInt("jokerPenalty", 101)
        rules.openPoints = p.getInt("openPoints", 101)
        rules.openPairs = p.getInt("openPairs", 5)
        rules.pairMultiplier = p.getInt("pairMultiplier", 2)
        val ic = p.getInt("indColor", -1)
        val inum = p.getInt("indNumber", 0)
        indicator = if (ic in 0..3 && inum in 1..13) Tile.of(ic, inum) else null
    }

    private fun savePrefs() {
        val e = getSharedPreferences("prefs", MODE_PRIVATE).edit()
        e.putInt("jokerPenalty", rules.jokerPenalty)
        e.putInt("openPoints", rules.openPoints)
        e.putInt("openPairs", rules.openPairs)
        e.putInt("pairMultiplier", rules.pairMultiplier)
        val ind = indicator
        e.putInt("indColor", ind?.color ?: -1)
        e.putInt("indNumber", ind?.number ?: 0)
        e.apply()
    }

    private fun showSettings() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(8), dp(20), dp(8))

        fun field(label: String, value: Int): EditText {
            root.addView(text(label, 13f, Color.parseColor("#44514D"), false).apply { setPadding(0, dp(10), 0, 0) })
            val et = EditText(this)
            et.inputType = InputType.TYPE_CLASS_NUMBER
            et.setText(value.toString())
            root.addView(et)
            return et
        }

        val fJoker = field("Elde kalan okey (joker) cezası", rules.jokerPenalty)
        val fOpen = field("Per ile el açma puanı", rules.openPoints)
        val fPairs = field("Çift ile el açma için çift sayısı", rules.openPairs)
        val fMul = field("Çifte gidince ceza çarpanı", rules.pairMultiplier)

        AlertDialog.Builder(this)
            .setTitle("Ayarlar")
            .setView(root)
            .setPositiveButton("Kaydet") { _, _ ->
                rules.jokerPenalty = fJoker.text.toString().toIntOrNull() ?: 101
                rules.openPoints = fOpen.text.toString().toIntOrNull() ?: 101
                rules.openPairs = fPairs.text.toString().toIntOrNull() ?: 5
                rules.pairMultiplier = fMul.text.toString().toIntOrNull() ?: 2
                savePrefs()
                refreshAll()
            }
            .setNegativeButton("İptal", null)
            .setNeutralButton("Varsayılan") { _, _ ->
                rules.jokerPenalty = 101
                rules.openPoints = 101
                rules.openPairs = 5
                rules.pairMultiplier = 2
                savePrefs()
                refreshAll()
            }
            .show()
    }
}
