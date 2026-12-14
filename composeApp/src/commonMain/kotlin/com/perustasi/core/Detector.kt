package com.perustasi.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Fotoğraftaki okey taşlarını klasik görüntü işleme ile bulur ve okur (yapay zeka yok).
 * Taş yüzü (fildişi: düşük doygunluk, parlak) maskelenir; yüzün İÇİNDE kalan kapalı koyu/renkli
 * lekeler rakamlardır. Rakam yüksekliğinin baskın boyutu bulunur, bitişik lekeler (10..13) gruplanır,
 * her grup rakam şablonlarıyla okunur, renk HSV ile bulunur.
 */
class DetectedTile {
    var color = -1
    var number = 0
    var fake = false
    var faceDown = false
    var confidence = 0f
    var x = 0
    var y = 0
    var w = 0
    var h = 0
    var row = 0
    var cSat = 0.0
    var cMx = 0.0
    var blueHue = false
    val isComplete: Boolean get() = fake || faceDown || (color >= 0 && number >= 1)
}

class DetectionResult(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
    val levelAngleDeg: Double,
    val tiles: List<DetectedTile>
)

private class Blob(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val area: Int, val pix: IntArray) {
    val w get() = x1 - x0 + 1
    val h get() = y1 - y0 + 1
    val cx get() = (x0 + x1) / 2
    val cy get() = (y0 + y1) / 2
}

private class Group {
    val blobs = ArrayList<Blob>()
    var x0 = Int.MAX_VALUE
    var y0 = Int.MAX_VALUE
    var x1 = -1
    var y1 = -1
    fun add(b: Blob) {
        blobs.add(b)
        x0 = min(x0, b.x0); y0 = min(y0, b.y0)
        x1 = max(x1, b.x1); y1 = max(y1, b.y1)
    }
    val cx get() = (x0 + x1) / 2
    val cy get() = (y0 + y1) / 2
    val w get() = x1 - x0 + 1
    val h get() = y1 - y0 + 1
}

private class Scene(val img: IntArray, val w: Int, val h: Int) {
    var hd = 0
    var groups: List<Group> = emptyList()
    var angle = 0.0
}

private class Piece(val x0: Int, val y0: Int, val w: Int, val h: Int, val mask: BooleanArray, val pix: IntArray)

private class ColorInfo(val color: Int, val sat: Double, val mx: Double, val blue: Boolean)

class TileDetector {
    fun detect(argb: IntArray, w: Int, h: Int): DetectionResult {
        val ds0 = ImageOps.downscale(argb, w, h, MAX_SIDE)
        // Istaka çok yatıksa (ör. 30-45°) ince düzeltme yetmez: önce kaba açı araması.
        val coarse = coarseAngle(ds0)
        val ds = if (coarse == 0.0) ds0 else {
            val r = ImageOps.rotateExpand(ds0.px, ds0.w, ds0.h, coarse)
            ImageOps.downscale(r.px, r.w, r.h, MAX_SIDE)
        }
        var img = ds.px
        val iw = ds.w
        val ih = ds.h
        var applied = -coarse
        var sc = analyzeScene(img, iw, ih)
        if (abs(sc.angle) > 1.0 * PI / 180 && sc.groups.size >= 4) {
            val a = sc.angle
            var cand = ImageOps.rotate(img, iw, ih, -a)
            var s2 = analyzeScene(cand, iw, ih)
            if (s2.groups.size >= 0.75 * sc.groups.size && abs(s2.angle) < abs(a)) {
                sc = s2; img = cand; applied += a
            } else {
                cand = ImageOps.rotate(img, iw, ih, a)
                s2 = analyzeScene(cand, iw, ih)
                if (s2.groups.size >= 0.75 * sc.groups.size && abs(s2.angle) < abs(a)) {
                    sc = s2; img = cand; applied -= a
                }
            }
        }
        val tiles = ArrayList<DetectedTile>()
        val res = DetectionResult(sc.img, iw, ih, applied * 180 / PI, tiles)
        if (sc.groups.isEmpty()) return res
        filterGroups(sc)
        if (sc.groups.isEmpty()) return res

        val tileW = estimatePitch(sc)
        val tileH = tileW / 0.72
        for (g in sc.groups) {
            val t = readGroup(sc, g)
            t.w = tileW.roundToInt()
            t.h = tileH.roundToInt()
            t.x = (g.cx - tileW / 2).roundToInt()
            t.y = (g.y0 - 0.2 * tileH).roundToInt()
            tiles.add(t)
        }
        // emin olunmayan bir kutu, emin olunan bir taşın üstüne biniyorsa (masadaki taşlar, gölge) at
        val sure = tiles.filter { it.isComplete && it.confidence >= 0.5f }
        tiles.removeAll { t ->
            (!t.isComplete || t.confidence < 0.5f) && sure.any { abs(it.x - t.x) < 0.6 * tileW && abs(it.y - t.y) < 0.75 * tileH }
        }
        addSideways(sc, tiles, tileW, tileH)
        assignRows(tiles)
        fixBlackBlue(tiles)
        addFaceDown(sc, tiles, tileW, tileH)
        return res
    }

    /**
     * Ters çevrilmiş taş: yüzünde rakam yok, düz fildişi bir arka yüz görünür. Aynı satırda iki taş arasında
     * 1 taş genişliğinden fazla boşluk varsa ve o boşluk komşu taşlar gibi fildişi + mürekkepsizse (ahşap/boş
     * ıstaka değilse) oraya "ters taş" eklenir; ters taş okey (joker) sayılır.
     */
    private fun addFaceDown(sc: Scene, tiles: MutableList<DetectedTile>, tileW: Double, tileH: Double) {
        if (tiles.size < 2) return
        val found = ArrayList<DetectedTile>()
        val rows = tiles.filter { !it.faceDown }.groupBy { it.row }
        for ((row, list) in rows) {
            val rt = list.sortedBy { it.x }
            for (i in 0 until rt.size - 1) {
                val a = rt[i]
                val b = rt[i + 1]
                val dx = (b.x - a.x).toDouble()
                val k = (dx / tileW).roundToInt()
                if (k < 2 || k > 4 || abs(dx - k * tileW) > 0.3 * tileW) continue
                for (j in 1 until k) {
                    val x = a.x + dx * j / k
                    val y = a.y + (b.y - a.y) * j.toDouble() / k
                    if (!blankIvory(sc, x, y, tileW, tileH, a, b)) continue
                    val t = DetectedTile()
                    t.faceDown = true
                    t.confidence = 0.9f
                    t.row = row
                    t.x = x.roundToInt()
                    t.y = y.roundToInt()
                    t.w = tileW.roundToInt()
                    t.h = tileH.roundToInt()
                    found.add(t)
                }
            }
        }
        if (found.isEmpty()) return
        tiles.addAll(found)
        tiles.sortWith(compareBy<DetectedTile> { it.row }.thenBy { it.x })
    }

    /** Kutunun içi komşu taşların yüzü kadar parlak/düşük doygunlukta ve mürekkepsiz (düz) mü? */
    private fun blankIvory(sc: Scene, x: Double, y: Double, tileW: Double, tileH: Double, a: DetectedTile, b: DetectedTile): Boolean {
        fun stats(cx: Double, cy: Double): DoubleArray? {
            val x0 = (cx + 0.2 * tileW).toInt().coerceIn(0, sc.w - 1)
            val x1 = (cx + 0.8 * tileW).toInt().coerceIn(0, sc.w - 1)
            val y0 = (cy + 0.25 * tileH).toInt().coerceIn(0, sc.h - 1)
            val y1 = (cy + 0.75 * tileH).toInt().coerceIn(0, sc.h - 1)
            if (x1 - x0 < 4 || y1 - y0 < 4) return null
            var n = 0
            var sv = 0.0
            var ss = 0.0
            var sv2 = 0.0
            val vs = ArrayList<Double>()
            for (yy in y0..y1 step 2) for (xx in x0..x1 step 2) {
                val p = sc.img[yy * sc.w + xx]
                val r = (p shr 16) and 255
                val g = (p shr 8) and 255
                val bl = p and 255
                val mx = max(r, max(g, bl))
                val mn = min(r, min(g, bl))
                val v = mx / 255.0
                val s = if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
                sv += v; ss += s; sv2 += v * v; n++
                vs.add(v)
            }
            if (n < 16) return null
            val mean = sv / n
            val sd = kotlin.math.sqrt(max(0.0, sv2 / n - mean * mean))
            vs.sort()
            val dark = vs.count { it < 0.6 * vs[vs.size / 2] }.toDouble() / n
            return doubleArrayOf(mean, ss / n, sd, dark)
        }
        val s = stats(x, y) ?: return false
        val na = stats(a.x.toDouble(), a.y.toDouble()) ?: return false
        val nb = stats(b.x.toDouble(), b.y.toDouble()) ?: return false
        val refV = (na[0] + nb[0]) / 2
        val refS = (na[1] + nb[1]) / 2
        // fildişi: komşular kadar parlak, doygunluk komşulara yakın, düz (rakam yok)
        return s[0] >= 0.8 * refV && s[1] <= refS + 0.12 && s[2] <= 0.10 && s[3] <= 0.03
    }

    /** Yatay hizalı rakam grubu sayısı: ıstaka satırları düzse yüksek. */
    private fun rowScore(sc: Scene): Int {
        if (sc.hd <= 0) return 0
        var n = 0
        for (a in sc.groups) {
            for (b in sc.groups) {
                if (a === b) continue
                val dx = abs(b.cx - a.cx)
                val dy = abs(b.cy - a.cy)
                if (dx >= 1.4 * sc.hd && dx <= 3.6 * sc.hd && dy < 0.35 * sc.hd) { n++; break }
            }
        }
        return n
    }

    private fun coarseAngle(r: Raster): Double {
        val sm = ImageOps.downscale(r.px, r.w, r.h, COARSE_SIDE)
        val base = analyzeScene(sm.px, sm.w, sm.h)
        var best = rowScore(base)
        if (best >= 8 && best >= 0.7 * base.groups.size) return 0.0
        var bestA = 0.0
        for (deg in COARSE_ANGLES) {
            val a = deg * PI / 180
            val rr = ImageOps.rotateExpand(sm.px, sm.w, sm.h, a)
            val s = rowScore(analyzeScene(rr.px, rr.w, rr.h))
            if (s > best * 1.2 + 1) { best = s; bestA = a }
        }
        return bestA
    }

    /** Istakada yan yatmış (90° dönmüş) taşları bulur: görüntü ±90° döndürülüp aynı rakam boyuyla taranır. */
    private fun addSideways(sc: Scene, tiles: ArrayList<DetectedTile>, tileW: Double, tileH: Double) {
        if (sc.hd <= 0 || tiles.isEmpty()) return
        val w = sc.w
        val h = sc.h
        val rowCys = tiles.map { it.y + it.h / 2.0 }
        val cands = ArrayList<DetectedTile>()
        for (cw in booleanArrayOf(true, false)) {
            val r = if (cw) ImageOps.rot90cw(sc.img, w, h) else ImageOps.rot90ccw(sc.img, w, h)
            val rs = analyzeScene(r.px, r.w, r.h, sc.hd)
            for (g in rs.groups) {
                if (g.w > 2.4 * sc.hd) continue
                val t = readGroup(rs, g)
                if (!t.isComplete || t.fake || t.confidence < 0.55f) continue
                // döndürülmüş çerçeveden asıl çerçeveye
                val ox0: Int; val ox1: Int; val oy0: Int; val oy1: Int
                if (cw) { ox0 = g.y0; ox1 = g.y1; oy0 = h - 1 - g.x1; oy1 = h - 1 - g.x0 }
                else { ox0 = w - 1 - g.y1; ox1 = w - 1 - g.y0; oy0 = g.x0; oy1 = g.x1 }
                val cx = (ox0 + ox1) / 2.0
                val cy = (oy0 + oy1) / 2.0
                if (rowCys.none { abs(it - cy) < 0.5 * tileH }) continue
                t.w = tileH.roundToInt()
                t.h = tileW.roundToInt()
                t.x = (cx - tileH / 2).roundToInt()
                t.y = (cy - tileW / 2).roundToInt()
                cands.add(t)
            }
        }
        cands.sortByDescending { it.confidence }
        val added = ArrayList<DetectedTile>()
        for (c in cands) {
            val ccx = c.x + c.w / 2.0
            val ccy = c.y + c.h / 2.0
            if (added.any { abs(it.x + it.w / 2.0 - ccx) < 0.6 * tileW && abs(it.y + it.h / 2.0 - ccy) < 0.6 * tileH }) continue
            val clash = tiles.filter { abs(it.x + it.w / 2.0 - ccx) < 0.85 * tileW && abs(it.y + it.h / 2.0 - ccy) < 0.6 * tileH }
            if (clash.any { it.isComplete && it.confidence >= 0.5f }) continue
            tiles.removeAll(clash)
            c.confidence = min(c.confidence, 0.6f)
            added.add(c)
        }
        tiles.addAll(added)
    }

    /**
     * Kullanıcının çizdiği kutudaki tek taşı okur. Koordinatlar [px] görüntüsüne göredir.
     * Okunamazsa renk -1 / sayı 0 döner.
     */
    fun readRegion(px: IntArray, w: Int, h: Int, rx: Int, ry: Int, rw: Int, rh: Int): DetectedTile {
        val x0 = rx.coerceIn(0, w - 1)
        val y0 = ry.coerceIn(0, h - 1)
        val cw = min(rw, w - x0)
        val ch = min(rh, h - y0)
        val empty = DetectedTile().also { it.x = rx; it.y = ry; it.w = rw; it.h = rh }
        if (cw < 6 || ch < 6) return empty
        // yatık taş: kutu enine uzunsa iki yönü de dene
        val crop = ImageOps.cropScale(px, w, h, x0, y0, cw, ch, if (cw > ch * 1.15) (240.0 * ch / cw).roundToInt().coerceAtLeast(80) else 240)
        val tries = ArrayList<Raster>()
        tries.add(crop)
        if (cw > ch * 1.15) {
            tries.add(ImageOps.rot90cw(crop.px, crop.w, crop.h))
            tries.add(ImageOps.rot90ccw(crop.px, crop.w, crop.h))
        }
        var best: DetectedTile? = null
        for (r in tries) {
            val t = readSingle(r) ?: continue
            if (best == null || score(t) > score(best)) best = t
        }
        val out = best ?: return empty
        out.x = rx; out.y = ry; out.w = rw; out.h = rh
        return out
    }

    private fun score(t: DetectedTile) = t.confidence + (if (t.isComplete) 1f else 0f)

    private fun readSingle(r: Raster): DetectedTile? {
        val w = r.w
        val h = r.h
        val n = w * h
        val value = FloatArray(n)
        val sat = FloatArray(n)
        for (i in 0 until n) {
            val p = r.px[i]
            val rr = (p shr 16) and 255
            val g = (p shr 8) and 255
            val b = p and 255
            val mx = max(rr, max(g, b))
            val mn = min(rr, min(g, b))
            value[i] = mx / 255f
            sat[i] = if (mx == 0) 0f else (mx - mn).toFloat() / mx
        }
        val sortedV = value.copyOf().also { it.sort() }
        val vFace = sortedV[(0.8 * (n - 1)).toInt()]
        if (vFace < 0.2f) return null
        val faceSats = ArrayList<Float>()
        for (i in 0 until n) if (value[i] >= 0.8f * vFace) faceSats.add(sat[i])
        faceSats.sort()
        val sFace = if (faceSats.isEmpty()) 0.15f else faceSats[faceSats.size / 2]
        val ink = BooleanArray(n)
        for (i in 0 until n) ink[i] = value[i] < 0.72f * vFace || sat[i] > sFace + 0.22f
        val lab = BooleanArray(n)
        val queue = IntArray(n)
        val blobs = ArrayList<Blob>()
        val minArea = max(20, (0.002 * n).toInt())
        for (s0 in 0 until n) {
            if (!ink[s0] || lab[s0]) continue
            var qh = 0
            var qt = 0
            queue[qt++] = s0
            lab[s0] = true
            var minx = w; var miny = h; var maxx = 0; var maxy = 0
            while (qh < qt) {
                val p = queue[qh++]
                val px0 = p % w
                val py0 = p / w
                if (px0 < minx) minx = px0
                if (px0 > maxx) maxx = px0
                if (py0 < miny) miny = py0
                if (py0 > maxy) maxy = py0
                for (dy in -1..1) {
                    val yy = py0 + dy
                    if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = px0 + dx
                        if (xx < 0 || xx >= w) continue
                        val q = yy * w + xx
                        if (ink[q] && !lab[q]) { lab[q] = true; queue[qt++] = q }
                    }
                }
            }
            val touches = minx <= 1 || miny <= 1 || maxx >= w - 2 || maxy >= h - 2
            if (!touches && qt >= minArea) blobs.add(Blob(minx, miny, maxx, maxy, qt, queue.copyOf(qt)))
        }
        // kenara yakın ince gölge/aralık çizgilerini at
        val cand = blobs.filter {
            it.h >= 0.15 * h && it.h <= 0.8 * h && it.w.toDouble() / it.h <= 1.4 && it.cx >= 0.12 * w && it.cx <= 0.88 * w
        }
        if (cand.isEmpty()) return null
        // en büyük alanlı leke rakamdır; aynı satırdaki benzer boydakiler (10..13) onunla gruplanır
        val ref = cand.maxByOrNull { it.area }!!
        val hd = ref.h
        val row = cand.filter { it.h >= 0.8 * hd && it.h <= 1.25 * hd && abs(it.cy - ref.cy) < 0.5 * hd }
        val sc = Scene(r.px, w, h)
        sc.hd = hd
        val g = Group()
        for (b in row) g.add(b)
        val t = readGroup(sc, g)
        // tek taşta karşılaştıracak komşu yok: soluk mavi tonlu "mavi" çoğunlukla loş ışıkta siyahtır
        if (!t.fake && t.color == Tile.BLUE && t.blueHue && t.cSat < 0.4) t.color = Tile.BLACK
        return t
    }

    private fun analyzeScene(px: IntArray, w: Int, h: Int, forcedHd: Int = 0): Scene {
        val sc = Scene(px, w, h)
        val n = w * h
        val sat = FloatArray(n)
        val value = FloatArray(n)
        val vhist = IntArray(256)
        for (i in 0 until n) {
            val p = px[i]
            val r = (p shr 16) and 255
            val g = (p shr 8) and 255
            val b = p and 255
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            value[i] = mx / 255f
            sat[i] = if (mx == 0) 0f else (mx - mn).toFloat() / mx
            vhist[mx]++
        }
        var acc = 0
        var p95 = 255
        for (i in 0 until 256) {
            acc += vhist[i]
            if (acc >= 0.95 * n) { p95 = i; break }
        }
        val vTop = max(0.3f, p95 / 255f)
        val shist = IntArray(101)
        var cnt = 0
        for (i in 0 until n) {
            if (value[i] >= 0.75f * vTop && sat[i] < 0.45f) {
                shist[(sat[i] * 100).toInt()]++
                cnt++
            }
        }
        var sIvory = 0.1f
        if (cnt > 0) {
            var a2 = 0
            for (i in 0..100) {
                a2 += shist[i]
                if (a2 >= cnt / 2) { sIvory = i / 100f; break }
            }
        }
        val sThr = max(0.28f, min(0.42f, sIvory + 0.2f))
        val vThr = 0.5f * vTop

        val mask = ByteArray(n)
        for (i in 0 until n) mask[i] = if (sat[i] < sThr && value[i] > vThr) 1 else 0

        // dışarıdan erişilebilen maske-dışı pikseller
        val outside = ByteArray(n)
        val queue = IntArray(n)
        var qh = 0
        var qt = 0
        for (x in 0 until w) {
            if (mask[x].toInt() == 0 && outside[x].toInt() == 0) { outside[x] = 1; queue[qt++] = x }
            val b = (h - 1) * w + x
            if (mask[b].toInt() == 0 && outside[b].toInt() == 0) { outside[b] = 1; queue[qt++] = b }
        }
        for (y in 0 until h) {
            val l = y * w
            val r = y * w + w - 1
            if (mask[l].toInt() == 0 && outside[l].toInt() == 0) { outside[l] = 1; queue[qt++] = l }
            if (mask[r].toInt() == 0 && outside[r].toInt() == 0) { outside[r] = 1; queue[qt++] = r }
        }
        while (qh < qt) {
            val p = queue[qh++]
            val x = p % w
            val y = p / w
            if (x > 0 && mask[p - 1].toInt() == 0 && outside[p - 1].toInt() == 0) { outside[p - 1] = 1; queue[qt++] = p - 1 }
            if (x < w - 1 && mask[p + 1].toInt() == 0 && outside[p + 1].toInt() == 0) { outside[p + 1] = 1; queue[qt++] = p + 1 }
            if (y > 0 && mask[p - w].toInt() == 0 && outside[p - w].toInt() == 0) { outside[p - w] = 1; queue[qt++] = p - w }
            if (y < h - 1 && mask[p + w].toInt() == 0 && outside[p + w].toInt() == 0) { outside[p + w] = 1; queue[qt++] = p + w }
        }

        // kapalı + güçlü mürekkep
        val ink = ByteArray(n)
        val maxAreaPale = (0.01 * n).toInt()
        val fvh = IntArray(256)
        val fsh = IntArray(101)
        var fc = 0
        var y = 2
        while (y < h - 2) {
            var x = 2
            while (x < w - 2) {
                val i = y * w + x
                if (mask[i].toInt() == 1 && (
                        (mask[i - 2].toInt() == 0 && outside[i - 2].toInt() == 0) || (mask[i + 2].toInt() == 0 && outside[i + 2].toInt() == 0) ||
                            (mask[i - 2 * w].toInt() == 0 && outside[i - 2 * w].toInt() == 0) || (mask[i + 2 * w].toInt() == 0 && outside[i + 2 * w].toInt() == 0))
                ) {
                    fvh[(value[i] * 255).toInt()]++
                    fsh[(sat[i] * 100).toInt()]++
                    fc++
                }
                x += 2
            }
            y += 2
        }
        var vFace = vTop
        var sFace = sIvory
        if (fc >= 50) {
            var a3 = 0
            for (i in 0 until 256) { a3 += fvh[i]; if (a3 >= fc / 2) { vFace = i / 255f; break } }
            a3 = 0
            for (i in 0..100) { a3 += fsh[i]; if (a3 >= fc / 2) { sFace = i / 100f; break } }
        }
        val vInk2 = 0.72f * vFace
        val sInk2 = sFace + 0.22f
        for (i in 0 until n) {
            if (mask[i].toInt() == 0 && outside[i].toInt() == 0) {
                if (value[i] < vInk2 || sat[i] > sInk2) ink[i] = 1
            }
        }

        // soluk rakamlar: içinde hiç güçlü piksel olmayan kapalı boşlukları bütünüyle mürekkep say
        run {
            val comp = ByteArray(n)
            for (s0 in 0 until n) {
                if (mask[s0].toInt() != 0 || outside[s0].toInt() != 0 || comp[s0].toInt() != 0) continue
                var qh2 = 0
                var qt2 = 0
                queue[qt2++] = s0
                comp[s0] = 1
                var hasInk = false
                while (qh2 < qt2) {
                    val p = queue[qh2++]
                    if (ink[p].toInt() != 0) hasInk = true
                    val px0 = p % w
                    val py0 = p / w
                    for (dy in -1..1) {
                        val yy = py0 + dy
                        if (yy < 0 || yy >= h) continue
                        for (dx in -1..1) {
                            val xx = px0 + dx
                            if (xx < 0 || xx >= w) continue
                            val q = yy * w + xx
                            if (mask[q].toInt() == 0 && outside[q].toInt() == 0 && comp[q].toInt() == 0) { comp[q] = 1; queue[qt2++] = q }
                        }
                    }
                }
                if (!hasInk && qt2 >= 20 && qt2 <= maxAreaPale) {
                    for (k in 0 until qt2) ink[queue[k]] = 1
                }
            }
        }

        // mürekkep bileşenleri (8-komşu)
        val lab = ByteArray(n)
        val blobs = ArrayList<Blob>()
        val maxArea = (0.02 * n).toInt()
        for (s0 in 0 until n) {
            if (ink[s0].toInt() == 0 || lab[s0].toInt() != 0) continue
            qh = 0
            qt = 0
            queue[qt++] = s0
            lab[s0] = 1
            var minx = w
            var miny = h
            var maxx = 0
            var maxy = 0
            while (qh < qt) {
                val p = queue[qh++]
                val px0 = p % w
                val py0 = p / w
                if (px0 < minx) minx = px0
                if (px0 > maxx) maxx = px0
                if (py0 < miny) miny = py0
                if (py0 > maxy) maxy = py0
                for (dy in -1..1) {
                    val yy = py0 + dy
                    if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = px0 + dx
                        if (xx < 0 || xx >= w || (dx == 0 && dy == 0)) continue
                        val q = yy * w + xx
                        if (ink[q].toInt() != 0 && lab[q].toInt() == 0) { lab[q] = 1; queue[qt++] = q }
                    }
                }
            }
            if (qt in 20..maxArea) blobs.add(Blob(minx, miny, maxx, maxy, qt, queue.copyOf(qt)))
        }

        // baskın rakam yüksekliği
        val cand = ArrayList<Blob>()
        for (b in blobs) {
            val asp = b.w.toDouble() / b.h
            if (b.h >= 9 && b.h <= 0.25 * h && asp >= 0.08 && asp <= 1.3) cand.add(b)
        }
        var hd = forcedHd
        if (hd <= 0) {
            if (cand.size < 3) return sc
            val best = IntArray(cand.size)
            var maxCount = 0
            for (i in cand.indices) {
                val hi = cand[i].h
                var c = 0
                for (o in cand) if (abs(o.h - hi) <= 0.18 * hi) c++
                best[i] = c
                maxCount = max(maxCount, c)
            }
            val minCount = max(5, (0.5 * maxCount).toInt())
            for (i in cand.indices) {
                if (best[i] >= minCount && cand[i].h > hd) {
                    val hi = cand[i].h
                    val hs = ArrayList<Int>()
                    for (o in cand) if (abs(o.h - hi) <= 0.18 * hi) hs.add(o.h)
                    hs.sort()
                    hd = hs[hs.size / 2]
                }
            }
        }
        if (hd <= 0) return sc
        sc.hd = hd

        val digits = ArrayList<Blob>()
        for (b in blobs) {
            val bh = b.h
            val asp = b.w.toDouble() / b.h
            if (bh >= 0.8 * hd && bh <= 1.25 * hd && asp <= 1.3) digits.add(b)
            else if (bh > 1.25 * hd && bh <= 1.9 * hd && asp > 0.8 && asp < 1.3) digits.add(b)
            else if (bh >= 0.4 * hd && bh < 0.8 * hd) digits.add(b)
        }
        val kept = ArrayList<Blob>()
        for (b in digits) if (b.h >= 0.8 * hd) kept.add(b)
        val small = digits.filter { it.h < 0.8 * hd }
        for (s in small) {
            for (k in kept.toList()) {
                if (k.h > 1.25 * hd && s.cx >= k.x0 && s.cx <= k.x1 && s.cy >= k.y0 && s.cy <= k.y1) {
                    kept.add(s)
                    break
                }
            }
        }

        // gruplama: yatay çakışma ya da küçük aralık, aynı satır
        val m = kept.size
        val parent = IntArray(m) { it }
        for (i in 0 until m) for (j in i + 1 until m) {
            val a = kept[i]
            val b = kept[j]
            val gap = max(a.x0, b.x0) - min(a.x1, b.x1) - 1
            val overlapX = gap < 0
            val close = gap < 0.4 * hd
            val sameRow = abs(a.cy - b.cy) < 0.5 * hd
            if ((overlapX && abs(a.cy - b.cy) < 1.2 * hd) || (close && sameRow)) union(parent, i, j)
        }
        val groups = ArrayList<Group>()
        val gi = IntArray(m) { -1 }
        for (i in 0 until m) {
            val r = find(parent, i)
            if (gi[r] < 0) { gi[r] = groups.size; groups.add(Group()) }
            groups[gi[r]].add(kept[i])
        }
        val out = ArrayList<Group>()
        for (g in groups) {
            if (g.h >= 0.8 * hd && g.h <= 2.0 * hd && g.w <= 2.8 * hd) out.add(g)
        }
        sc.groups = out
        sc.angle = estimateAngle(sc)
        return sc
    }

    private fun readGroup(sc: Scene, g: Group): DetectedTile {
        val t = DetectedTile()
        val w = sc.w
        val blobs = g.blobs
        var bigs = blobs.filter { it.h >= 0.8 * sc.hd }
        if (bigs.isEmpty()) { t.confidence = 0f; return t }

        // büyük (sahte okey) simge: tek bileşik grup, sığ ve geniş
        val gAsp = g.w.toDouble() / g.h
        if ((g.h > 1.25 * sc.hd && gAsp > 0.8) || (bigs.size == 1 && g.blobs.size > 1 && gAsp > 0.8)) {
            val all = pieceOf(blobs, w)
            if (GlyphFeatures.countHoles(all.mask, all.w, all.h) >= 1) {
                t.fake = true
                t.confidence = 0.6f
                applyColor(t, colorOf(sc.img, all.pix))
                return t
            }
        }

        bigs = bigs.sortedBy { it.x0 }
        if (bigs.size > 2) {
            bigs = bigs.sortedByDescending { it.area }.take(2).sortedBy { it.x0 }
        }
        var pieces = bigs.map { pieceOf(listOf(it), w) }

        if (pieces.size == 1) {
            val p = pieces[0]
            val asp = p.w.toDouble() / p.h
            if (asp > 0.92) {
                val cut = if (ringLike(p)) -1 else findValley(p)
                if (cut < 0) {
                    t.fake = true
                    t.confidence = 0.6f
                    applyColor(t, colorOf(sc.img, p.pix))
                    return t
                }
                val two = splitPiece(p, cut, w)
                if (two == null) {
                    t.fake = true
                    t.confidence = 0.4f
                    return t
                }
                pieces = two
            }
        }

        val allPix = ArrayList<Int>()
        for (p in pieces) for (idx in p.pix) allPix.add(idx)
        applyColor(t, colorOf(sc.img, allPix.toIntArray()))

        if (pieces.size == 1) {
            val f = GlyphFeatures.of(pieces[0].mask, pieces[0].w, pieces[0].h)
            if (f.looksLikeOne()) { t.number = 1; t.confidence = 0.9f; return t }
            val mt = DigitTemplates.classify(f, 0x3fe)
            t.number = mt.digit
            t.confidence = conf(mt)
            return t
        }
        val f1 = GlyphFeatures.of(pieces[0].mask, pieces[0].w, pieces[0].h)
        val f2 = GlyphFeatures.of(pieces[1].mask, pieces[1].w, pieces[1].h)
        val c1 = if (f1.aspect < 0.6f) 1.0f else 0.35f
        val d2: Int
        val c2: Float
        if (f2.looksLikeOne()) { d2 = 1; c2 = 0.9f } else {
            val mt = DigitTemplates.classify(f2, 0xf)
            d2 = mt.digit
            c2 = conf(mt)
        }
        t.number = 10 + d2
        t.confidence = min(c1, c2)
        return t
    }

    private fun applyColor(t: DetectedTile, c: ColorInfo) {
        t.color = c.color; t.cSat = c.sat; t.cMx = c.mx; t.blueHue = c.blue
    }

    private fun conf(m: Match): Float {
        if (m.digit < 0) return 0f
        var c = 1.0f - m.dist / 0.12f
        val margin = (m.second - m.dist) / 0.05f
        c = min(c, 0.5f + 0.5f * min(1.0f, margin))
        return max(0f, min(1f, c))
    }

    private fun areaOf(g: Group): Int = g.blobs.sumOf { it.area }

    // Vida deliği, ahşap gölgesi gibi sahte grupları eler: çakışanlardan büyüğü kalır, yalnız satırlar atılır.
    private fun filterGroups(sc: Scene) {
        val w = estimatePitch(sc)
        val sorted = sc.groups.sortedByDescending { areaOf(it) }
        val kept = ArrayList<Group>()
        for (g in sorted) {
            var clash = false
            for (k in kept) {
                if (abs(g.cx - k.cx) < 0.6 * w && abs(g.cy - k.cy) < 0.9 * sc.hd) { clash = true; break }
            }
            if (!clash) kept.add(g)
        }
        val rows = ArrayList<ArrayList<Group>>()
        kept.sortBy { it.cy }
        var cur: ArrayList<Group>? = null
        var curSum = 0
        for (g in kept) {
            if (cur != null && g.cy - curSum.toDouble() / cur.size <= 0.5 * sc.hd) {
                cur.add(g)
                curSum += g.cy
            } else {
                cur = arrayListOf(g)
                curSum = g.cy
                rows.add(cur)
            }
        }
        var maxRow = 0
        for (r in rows) maxRow = max(maxRow, r.size)
        val out = ArrayList<Group>()
        for (r in rows) {
            if (r.size == 1 && kept.size >= 6 && maxRow >= 4) continue
            out.addAll(r)
        }
        sc.groups = out
    }

    private fun find(p: IntArray, start: Int): Int {
        var i = start
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i] }
        return i
    }

    private fun union(p: IntArray, a: Int, b: Int) {
        val ra = find(p, a)
        val rb = find(p, b)
        if (ra != rb) p[ra] = rb
    }

    private fun estimateAngle(sc: Scene): Double {
        val angles = ArrayList<Double>()
        for (a in sc.groups) {
            var bestD = 1e18
            var bestAng = 0.0
            var found = false
            for (b in sc.groups) {
                if (a === b) continue
                val dx = (b.cx - a.cx).toDouble()
                val dy = (b.cy - a.cy).toDouble()
                if (dx < 1.2 * sc.hd || dx > 4.0 * sc.hd) continue
                if (abs(dy) > 0.9 * sc.hd) continue
                val d = dx * dx + dy * dy
                if (d < bestD) { bestD = d; bestAng = atan2(dy, dx); found = true }
            }
            if (found) angles.add(bestAng)
        }
        if (angles.size < 3) return 0.0
        angles.sort()
        return angles[angles.size / 2]
    }

    // Aynı satırdaki komşu rakam grupları arası mesafeden taş genişliği.
    private fun estimatePitch(sc: Scene): Double {
        val ds = ArrayList<Double>()
        for (a in sc.groups) {
            var best = 1e18
            for (b in sc.groups) {
                if (a === b) continue
                val dx = (b.cx - a.cx).toDouble()
                val dy = abs(b.cy - a.cy).toDouble()
                if (dx > 1.2 * sc.hd && dy < 0.5 * sc.hd && dx < best) best = dx
            }
            if (best < 1e17) ds.add(best)
        }
        var w = 2.25 * sc.hd
        if (ds.size >= 2) {
            ds.sort()
            val d0 = ds[ds.size / 4]
            val near = ds.filter { it >= 0.85 * d0 && it <= 1.15 * d0 }.sorted()
            w = near[near.size / 2]
        }
        return max(1.7 * sc.hd, min(3.0 * sc.hd, w))
    }

    // Loş/mavimsi ışıkta siyah rakam mavi görünür: aynı fotoğraftaki mavi tonlu taşları parlaklığa göre ikiye ayırır.
    private fun fixBlackBlue(tiles: List<DetectedTile>) {
        val c = tiles.filter { !it.fake && it.blueHue && it.color == Tile.BLUE }.sortedBy { it.cMx }
        if (c.isEmpty()) return
        var knownBlack = 0.0
        var nb = 0
        for (t in tiles) if (!t.fake && !t.blueHue && t.color == Tile.BLACK && t.cMx > 0) { knownBlack = max(knownBlack, t.cMx); nb++ }
        if (nb >= 2) {
            for (t in c) t.color = if (t.cMx > 1.3 * knownBlack) Tile.BLUE else Tile.BLACK
            return
        }
        var bestRatio = 1.0
        var cut = -1
        for (i in 0 until c.size - 1) {
            val r = c[i + 1].cMx / max(1.0, c[i].cMx)
            if (r > bestRatio) { bestRatio = r; cut = i }
        }
        if (cut >= 0 && bestRatio >= 1.3) {
            for (i in 0..cut) c[i].color = Tile.BLACK
        } else {
            for (t in c) if (t.cSat < 0.4) t.color = Tile.BLACK
        }
    }

    private fun assignRows(tiles: MutableList<DetectedTile>) {
        if (tiles.isEmpty()) return
        tiles.sortBy { it.y + it.h / 2.0 }
        var avgH = 0.0
        for (t in tiles) avgH += t.h
        avgH /= tiles.size
        var row = 0
        var rowSum = tiles[0].y + tiles[0].h / 2.0
        var rowN = 1
        tiles[0].row = 0
        for (i in 1 until tiles.size) {
            val t = tiles[i]
            val cy = t.y + t.h / 2.0
            if (cy - rowSum / rowN > 0.5 * avgH) { row++; rowSum = 0.0; rowN = 0 }
            t.row = row
            rowSum += cy
            rowN++
        }
        tiles.sortWith(compareBy<DetectedTile> { it.row }.thenBy { it.x })
    }

    private fun pieceOf(blobs: List<Blob>, imgW: Int): Piece {
        var x0 = Int.MAX_VALUE
        var y0 = Int.MAX_VALUE
        var x1 = -1
        var y1 = -1
        var total = 0
        for (b in blobs) {
            x0 = min(x0, b.x0); y0 = min(y0, b.y0)
            x1 = max(x1, b.x1); y1 = max(y1, b.y1)
            total += b.pix.size
        }
        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        val mask = BooleanArray(w * h)
        val pix = IntArray(total)
        var k = 0
        for (b in blobs) for (idx in b.pix) {
            val x = idx % imgW
            val y = idx / imgW
            mask[(y - y0) * w + (x - x0)] = true
            pix[k++] = idx
        }
        return Piece(x0, y0, w, h, mask, pix)
    }

    private fun findValley(p: Piece): Int {
        val cols = IntArray(p.w)
        for (y in 0 until p.h) for (x in 0 until p.w) if (p.mask[y * p.w + x]) cols[x]++
        var mx = 0
        for (c in cols) mx = max(mx, c)
        val lo = (0.25 * p.w).toInt()
        val hi = (0.75 * p.w).toInt()
        var bestX = -1
        var bestV = Int.MAX_VALUE
        for (x in lo..hi) {
            if (cols[x] < bestV) { bestV = cols[x]; bestX = x }
        }
        if (bestX > 0 && bestV <= 0.6 * mx) return bestX
        if (bestX > 0 && GlyphFeatures.countHoles(p.mask, p.w, p.h) == 0) return bestX
        return -1
    }

    private fun splitPiece(p: Piece, cut: Int, imgW: Int): List<Piece>? {
        val lb = intArrayOf(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1)
        val rb = intArrayOf(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1)
        val lp = ArrayList<Int>()
        val rp = ArrayList<Int>()
        for (idx in p.pix) {
            val x = idx % imgW
            val y = idx / imgW
            if (x - p.x0 < cut) {
                lp.add(idx)
                lb[0] = min(lb[0], x); lb[1] = min(lb[1], y); lb[2] = max(lb[2], x); lb[3] = max(lb[3], y)
            } else {
                rp.add(idx)
                rb[0] = min(rb[0], x); rb[1] = min(rb[1], y); rb[2] = max(rb[2], x); rb[3] = max(rb[3], y)
            }
        }
        if (lp.size < 20 || rp.size < 20) return null
        return listOf(fromList(lp, lb, imgW), fromList(rp, rb, imgW))
    }

    private fun fromList(list: List<Int>, b: IntArray, imgW: Int): Piece {
        val w = b[2] - b[0] + 1
        val h = b[3] - b[1] + 1
        val mask = BooleanArray(w * h)
        for (idx in list) mask[(idx / imgW - b[1]) * w + (idx % imgW - b[0])] = true
        return Piece(b[0], b[1], w, h, mask, list.toIntArray())
    }

    // Sahte okey halkası: kutunun üst, alt, sol, sağ kenar ortalarında mürekkep var, merkez boş.
    private fun ringLike(p: Piece): Boolean {
        val w = p.w
        val h = p.h
        if (w < 8 || h < 8) return false
        var sides = 0
        val x0 = (0.35 * w).toInt()
        val x1 = (0.65 * w).toInt()
        val y0 = (0.35 * h).toInt()
        val y1 = (0.65 * h).toInt()
        val tb = max(2, (0.2 * h).toInt())
        val lr = max(2, (0.2 * w).toInt())
        var top = 0
        var bot = 0
        var lef = 0
        var rig = 0
        var cen = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (!p.mask[y * w + x]) continue
            if (y < tb && x in x0..x1) top++
            if (y >= h - tb && x in x0..x1) bot++
            if (x < lr && y in y0..y1) lef++
            if (x >= w - lr && y in y0..y1) rig++
            if (x in x0..x1 && y in y0..y1) cen++
        }
        if (top > 0) sides++
        if (bot > 0) sides++
        if (lef > 0) sides++
        if (rig > 0) sides++
        val centerArea = max(1, (x1 - x0 + 1) * (y1 - y0 + 1))
        return sides >= 3 && cen < 0.25 * centerArea
    }

    // Rakam piksellerinin (en koyu yarısı) ortalama rengine göre sınıflandırma.
    private fun colorOf(img: IntArray, pix: IntArray): ColorInfo {
        if (pix.isEmpty()) return ColorInfo(-1, 0.0, 0.0, false)
        val lum = FloatArray(pix.size)
        for (i in pix.indices) {
            val p = img[pix[i]]
            lum[i] = 0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)
        }
        val idx = (pix.indices).sortedBy { lum[it] }
        val take = max(1, (pix.size * 0.5).toInt())
        var r = 0.0
        var gg = 0.0
        var bl = 0.0
        for (i in 0 until take) {
            val p = img[pix[idx[i]]]
            r += (p shr 16) and 255; gg += (p shr 8) and 255; bl += p and 255
        }
        r /= take; gg /= take; bl /= take
        val mx = max(r, max(gg, bl))
        val mn = min(r, min(gg, bl))
        val sat = if (mx <= 0) 0.0 else (mx - mn) / mx
        val blueDom = bl > r + 15 && bl >= gg
        if ((sat < 0.3 && !blueDom) || mx < 40 || (mx < 55 && !blueDom)) return ColorInfo(Tile.BLACK, sat, mx, false)
        val d = mx - mn
        var hue = when {
            mx == r -> 60 * (((gg - bl) / d) % 6)
            mx == gg -> 60 * ((bl - r) / d + 2)
            else -> 60 * ((r - gg) / d + 4)
        }
        if (hue < 0) hue += 360
        return when {
            hue < 22 || hue >= 330 -> ColorInfo(Tile.RED, sat, mx, false)
            hue < 90 -> ColorInfo(Tile.YELLOW, sat, mx, false)
            hue < 300 -> ColorInfo(Tile.BLUE, sat, mx, true)
            else -> ColorInfo(Tile.RED, sat, mx, false)
        }
    }

    companion object {
        const val MAX_SIDE = 1400
        private const val COARSE_SIDE = 900
        private val COARSE_ANGLES = intArrayOf(-15, 15, -30, 30, -45, 45)
    }
}
