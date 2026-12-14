package com.perustasi

import com.perustasi.core.AiParse
import com.perustasi.core.HandSolver
import com.perustasi.core.ImageOps
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import com.perustasi.core.TileDetector
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PortTest {
    private fun t(c: Int, n: Int) = Tile(c, n)

    @Test
    fun solverFindsSimpleMelds() {
        val hand = listOf(t(0, 1), t(0, 2), t(0, 3), t(1, 5), t(2, 5), t(3, 5), t(0, 9))
        val a = HandSolver.analyze(hand, null, Rules())
        assertEquals(2, a.per.melds.size)
        assertEquals(9, a.per.penalty)
    }

    @Test
    fun faceDownTileCountsAsOkey() {
        // gösterge kırmızı 4 -> okey kırmızı 5; ters taş okey sayılır ve K3-K4 ile per kurar
        val hand = listOf(t(0, 3), t(0, 4), Tile.faceDown())
        val a = HandSolver.analyze(hand, t(0, 4), Rules())
        assertEquals(1, a.jokerCount)
        assertEquals(1, a.per.melds.size)
        assertEquals(0, a.per.penalty)
        // gösterge yokken çökmemeli
        HandSolver.analyze(hand, null, Rules())
    }

    @Test
    fun solverUsesJoker() {
        // gösterge kırmızı 4 -> okey kırmızı 5
        val hand = listOf(t(0, 3), t(0, 4), t(0, 5))
        val a = HandSolver.analyze(hand, t(0, 4), Rules())
        assertEquals(1, a.per.melds.size)
        assertEquals(0, a.per.penalty)
    }

    @Test
    fun detectorOnFixtures() {
        val dir = File("../web/test/fixtures")
        val files = dir.listFiles { f -> f.name.endsWith(".png") }?.sortedBy { it.name } ?: emptyList()
        assertTrue(files.isNotEmpty(), "fixtures yok: ${dir.absolutePath}")
        var ok = 0
        var total = 0
        for (f in files) {
            val img = Png.decode(f.readBytes())
            val res = TileDetector().detect(img.px, img.w, img.h)
            assertEquals(0, res.tiles.count { it.faceDown }, "ters taş yanlış bulundu: ${f.name}")
            val got = res.tiles.filter { !it.faceDown }.map { if (it.fake) "F" else "" + "RYBK".getOrElse(it.color) { '?' } + it.number }.toMutableList()
            val truth = File(f.path.removeSuffix(".png") + ".txt").readLines().filter { it.isNotBlank() }
                .map { it.trim().split(Regex("\\s+")).last() }
            total += truth.size
            for (x in truth) if (got.remove(x)) ok++
            println("${f.name}: ${truth.size} truth, ${res.tiles.size} found")
        }
        val acc = ok.toDouble() / total
        println("accuracy $ok/$total = $acc")
        assertTrue(acc >= 0.85, "accuracy $acc")
    }

    @Test
    fun detectorOnTiltedRack() {
        // ıstaka 35° yatık çekilmiş gibi: kaba açı araması düzeltmeli
        val dir = File("../web/test/fixtures")
        val files = dir.listFiles { f -> f.name.endsWith(".png") }?.sortedBy { it.name } ?: emptyList()
        var ok = 0
        var total = 0
        for (f in files) {
            val img = Png.decode(f.readBytes())
            for (deg in intArrayOf(-35, 30)) {
                val r = ImageOps.rotateExpand(img.px, img.w, img.h, deg * Math.PI / 180)
                val res = TileDetector().detect(r.px, r.w, r.h)
                val got = res.tiles.map { if (it.fake) "F" else "" + "RYBK".getOrElse(it.color) { '?' } + it.number }.toMutableList()
                val truth = File(f.path.removeSuffix(".png") + ".txt").readLines().filter { it.isNotBlank() }
                    .map { it.trim().split(Regex("\\s+")).last() }
                total += truth.size
                for (x in truth) if (got.remove(x)) ok++
            }
        }
        val acc = ok.toDouble() / total
        println("tilted accuracy $ok/$total = $acc")
        assertTrue(acc >= 0.85, "tilted accuracy $acc")
    }

    @Test
    fun regionReaderReadsDetectedTiles() {
        val f = File("../web/test/fixtures/p07.png")
        val img = Png.decode(f.readBytes())
        val det = TileDetector()
        val r = det.detect(img.px, img.w, img.h)
        var same = 0
        for (t in r.tiles) {
            val m = (t.w * 0.12).toInt()
            val rr = det.readRegion(r.pixels, r.width, r.height, t.x - m, t.y - m, t.w + 2 * m, t.h + 2 * m)
            if (rr.color == t.color && rr.number == t.number && rr.fake == t.fake) same++
        }
        assertTrue(same >= r.tiles.size - 1, "region $same/${r.tiles.size}")
    }

    @Test
    fun aiResponseParsing() {
        val tiles = AiParse.parseTiles("```json\n{\"tiles\":[{\"n\":7,\"c\":\"red\",\"box\":[100,200,300,260]},{\"fake\":true}]}\n```")
        assertEquals(2, tiles.size)
        assertEquals(Tile(0, 7), tiles[0].tile)
        assertTrue(tiles[1].tile.fake)
        assertEquals(0.2, tiles[0].box!![0], 1e-9)
    }
}

/** Testler için minimal PNG çözücü (8 bit RGB/RGBA/gri, interlace yok). */
object Png {
    class Img(val px: IntArray, val w: Int, val h: Int)

    fun decode(b: ByteArray): Img {
        var p = 8
        var w = 0
        var h = 0
        var ct = 0
        val idat = ByteArrayOutputStream()
        while (p < b.size) {
            val len = ((b[p].toInt() and 255) shl 24) or ((b[p + 1].toInt() and 255) shl 16) or ((b[p + 2].toInt() and 255) shl 8) or (b[p + 3].toInt() and 255)
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            val d = p + 8
            when (type) {
                "IHDR" -> {
                    w = i32(b, d); h = i32(b, d + 4); ct = b[d + 9].toInt()
                    require(b[d + 8].toInt() == 8 && b[d + 12].toInt() == 0) { "yalnız 8 bit, interlace yok" }
                }
                "IDAT" -> idat.write(b, d, len)
            }
            p = d + len + 4
        }
        val bpp = when (ct) { 0 -> 1; 2 -> 3; 4 -> 2; 6 -> 4; else -> error("ct $ct") }
        val stride = w * bpp
        val inf = Inflater()
        inf.setInput(idat.toByteArray())
        val raw = ByteArray((stride + 1) * h)
        var off = 0
        while (off < raw.size && !inf.finished()) {
            val n = inf.inflate(raw, off, raw.size - off)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            off += n
        }
        val cur = ByteArray(stride)
        var prev = ByteArray(stride)
        val px = IntArray(w * h)
        for (y in 0 until h) {
            val ft = raw[y * (stride + 1)].toInt()
            for (x in 0 until stride) {
                val v = raw[y * (stride + 1) + 1 + x].toInt() and 255
                val a = if (x >= bpp) cur[x - bpp].toInt() and 255 else 0
                val up = prev[x].toInt() and 255
                val c = if (x >= bpp) prev[x - bpp].toInt() and 255 else 0
                val r = when (ft) {
                    0 -> v
                    1 -> v + a
                    2 -> v + up
                    3 -> v + (a + up) / 2
                    else -> {
                        val pp = a + up - c
                        val pa = Math.abs(pp - a); val pb = Math.abs(pp - up); val pc = Math.abs(pp - c)
                        v + if (pa <= pb && pa <= pc) a else if (pb <= pc) up else c
                    }
                }
                cur[x] = r.toByte()
            }
            for (x in 0 until w) {
                val o = x * bpp
                val r: Int; val g: Int; val bl: Int
                if (bpp >= 3) { r = cur[o].toInt() and 255; g = cur[o + 1].toInt() and 255; bl = cur[o + 2].toInt() and 255 }
                else { r = cur[o].toInt() and 255; g = r; bl = r }
                px[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
            prev = cur.copyOf()
        }
        return Img(px, w, h)
    }

    private fun i32(b: ByteArray, o: Int) = ((b[o].toInt() and 255) shl 24) or ((b[o + 1].toInt() and 255) shl 16) or ((b[o + 2].toInt() and 255) shl 8) or (b[o + 3].toInt() and 255)
}
