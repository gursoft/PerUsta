package com.perustasi.core

/** Bağımlılıksız küçük JSON okuyucu/yazıcı: Map, List, String, Double, Boolean, null. */
object MiniJson {
    fun parse(s: String): Any? {
        val p = P(s)
        p.ws()
        val v = p.value()
        p.ws()
        return v
    }

    fun quote(s: String): String {
        val b = StringBuilder(s.length + 2)
        b.append('"')
        for (c in s) {
            when (c) {
                '"' -> b.append("\\\"")
                '\\' -> b.append("\\\\")
                '\n' -> b.append("\\n")
                '\r' -> b.append("\\r")
                '\t' -> b.append("\\t")
                else -> if (c < ' ') {
                    b.append("\\u")
                    val hex = c.code.toString(16)
                    repeat(4 - hex.length) { b.append('0') }
                    b.append(hex)
                } else b.append(c)
            }
        }
        b.append('"')
        return b.toString()
    }

    private class P(val s: String) {
        var i = 0

        fun ws() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            ws()
            if (i >= s.length) throw IllegalArgumentException("JSON bitti")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("JSON hatası: '$c'")
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("JSON hatası")
            i += word.length
            return v
        }

        fun num(): Double {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            return s.substring(st, i).toDouble()
        }

        fun str(): String {
            i++
            val b = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return b.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> b.append('\n')
                            't' -> b.append('\t')
                            'r' -> b.append('\r')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000C')
                            'u' -> { b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> b.append(e)
                        }
                    }
                    else -> b.append(c)
                }
            }
            throw IllegalArgumentException("JSON metni kapanmadı")
        }

        fun arr(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            ws()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                ws()
                val c = s[i++]
                if (c == ']') return out
                if (c != ',') throw IllegalArgumentException("JSON dizi hatası")
            }
        }

        fun obj(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            ws()
            if (s[i] == '}') { i++; return out }
            while (true) {
                ws()
                val k = str()
                ws()
                if (s[i++] != ':') throw IllegalArgumentException("JSON nesne hatası")
                out[k] = value()
                ws()
                val c = s[i++]
                if (c == '}') return out
                if (c != ',') throw IllegalArgumentException("JSON nesne hatası")
            }
        }
    }
}

/** Yapay zekanın bulduğu taş; kutu 0..1 normalize (x0, y0, x1, y1) veya null. */
class AiTile(val tile: Tile, val box: DoubleArray?)

object AiParse {
    const val PROMPT = "This photo shows a 101 Okey tile rack (istaka). List EVERY tile that stands on the rack " +
        "(both rows), including tiles lying sideways on the rack. Ignore tiles lying on the table, discard piles and the indicator tile. " +
        "For each tile give its number (1-13) and its ink color: red, yellow (yellow/orange), blue or black. " +
        "A 'false joker' (sahte okey) tile has no number, only a symbol: set fake=true. " +
        "Return ONLY JSON, no prose, in this exact form: " +
        "{\"tiles\":[{\"n\":7,\"c\":\"red\",\"fake\":false,\"box\":[ymin,xmin,ymax,xmax]}]} " +
        "where box is the tile's bounding box normalized to 0-1000 relative to the image height/width. " +
        "Order: top row left to right, then bottom row left to right."

    private fun colorOf(s: String): Int {
        val c = s.lowercase()
        return when {
            c.startsWith("red") || c.startsWith("kır") || c.startsWith("kir") -> Tile.RED
            c.startsWith("yel") || c.startsWith("ora") || c.startsWith("sar") -> Tile.YELLOW
            c.startsWith("blu") || c.startsWith("mav") -> Tile.BLUE
            c.startsWith("bla") || c.startsWith("siy") -> Tile.BLACK
            else -> -1
        }
    }

    private fun num(v: Any?): Double? = when (v) {
        is Double -> v
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    /** Model cevabındaki ilk JSON nesnesinden taşları çıkarır. */
    fun parseTiles(text: String): List<AiTile> {
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        if (a < 0 || b <= a) throw IllegalArgumentException("Cevapta JSON yok")
        val root = MiniJson.parse(text.substring(a, b + 1))
        val list = (root as? Map<*, *>)?.get("tiles") as? List<*> ?: throw IllegalArgumentException("Cevapta 'tiles' yok")
        val out = ArrayList<AiTile>()
        for (it in list) {
            val m = it as? Map<*, *> ?: continue
            val fake = m["fake"] == true
            val n = num(m["n"] ?: m["number"])?.toInt() ?: 0
            val c = (m["c"] ?: m["color"])?.toString()?.let { colorOf(it) } ?: -1
            val boxL = m["box"] as? List<*>
            var box: DoubleArray? = null
            if (boxL != null && boxL.size == 4) {
                val v = boxL.map { num(it) ?: Double.NaN }
                if (v.none { it.isNaN() }) {
                    val sc = if (v.any { it > 1.5 }) 1000.0 else 1.0
                    box = doubleArrayOf(v[1] / sc, v[0] / sc, v[3] / sc, v[2] / sc)
                }
            }
            val tile = if (fake) Tile.fakeOkey() else Tile(if (c in 0..3) c else -1, if (n in 1..13) n else 0)
            out.add(AiTile(tile, box))
        }
        return out
    }
}
