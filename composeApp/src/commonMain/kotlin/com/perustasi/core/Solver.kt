package com.perustasi.core

/**
 * 101 Okey ıstaka çözücüsü (yapay zeka yok, kesin arama).
 * Perler: aynı renkte ardışık seri (en az 3; 12-13-1 olur, 13-1-2 olmaz) ya da aynı sayıda farklı renkli grup (3-4 taş).
 * Okey (joker) herhangi bir taşın yerine geçer; sahte okey, okey değerini taşıyan sıradan taştır.
 */
class Cell(val color: Int, val number: Int, val joker: Boolean, val unresolvedFake: Boolean) {
    fun penalty(rules: Rules): Int = if (joker || unresolvedFake) rules.jokerPenalty else number
    fun toTile(): Tile = if (unresolvedFake) Tile.fakeOkey() else Tile(color, number)
}

class PerPlan(
    val melds: List<List<Cell>>,
    val leftover: List<Cell>,
    val points: Int,
    val penalty: Int,
    val canOpen: Boolean,
    val canFinish: Boolean,
    val meldedTiles: Int
)

class PairPlan(
    val pairs: List<List<Cell>>,
    val leftover: List<Cell>,
    val pairCount: Int,
    val penaltyRaw: Int,
    val penaltyFinal: Int,
    val canOpen: Boolean,
    val canFinish: Boolean
)

class Analysis(
    val okeyKnown: Boolean,
    val okeyColor: Int,
    val okeyNumber: Int,
    val jokerCount: Int,
    val fakeCount: Int,
    val tileCount: Int,
    val per: PerPlan,
    val perMaxOpen: PerPlan?,
    val pairs: PairPlan,
    val warnings: List<String>
)

private class Variant(
    val k: Int,
    val real: IntArray,
    val dc: IntArray,
    val dn: IntArray,
    val dj: BooleanArray,
    val points: Int,
    val realValue: Int
)

private const val MAX_JOKER_IN_MELD = 2

private val variantsByMin: Array<List<Variant>> by lazy { buildVariants() }

private fun buildVariants(): Array<List<Variant>> {
    val res = Array(52) { ArrayList<Variant>() }
    for (c in 0..3) for (s in 1..13) for (e in s + 2..14) {
        val len = e - s + 1
        addRun(res, c, s, e, -1, -1)
        for (i in 0 until len) {
            addRun(res, c, s, e, i, -1)
            for (j in i + 1 until len) addRun(res, c, s, e, i, j)
        }
    }
    for (n in 1..13) for (mask in 1 until 16) {
        var r = 0
        for (b in 0..3) if (mask and (1 shl b) != 0) r++
        for (t in 3..4) {
            val k = t - r
            if (k < 0 || k > MAX_JOKER_IN_MELD) continue
            val real = ArrayList<Int>()
            val dc = ArrayList<Int>()
            val dn = ArrayList<Int>()
            val dj = ArrayList<Boolean>()
            for (c in 0..3) if (mask and (1 shl c) != 0) {
                real.add(c * 13 + (n - 1)); dc.add(c); dn.add(n); dj.add(false)
            }
            var kk = 0
            var c = 0
            while (c < 4 && kk < k) {
                if (mask and (1 shl c) == 0) { dc.add(c); dn.add(n); dj.add(true); kk++ }
                c++
            }
            real.sort()
            val v = Variant(k, real.toIntArray(), dc.toIntArray(), dn.toIntArray(), dj.toBooleanArray(), n * t, n * r)
            res[v.real[0]].add(v)
        }
    }
    @Suppress("UNCHECKED_CAST")
    return res as Array<List<Variant>>
}

private fun addRun(res: Array<ArrayList<Variant>>, c: Int, s: Int, e: Int, m1: Int, m2: Int) {
    val len = e - s + 1
    val k = (if (m1 >= 0) 1 else 0) + (if (m2 >= 0) 1 else 0)
    if (k >= len) return
    val real = ArrayList<Int>()
    val dc = IntArray(len)
    val dn = IntArray(len)
    val dj = BooleanArray(len)
    var points = 0
    var realValue = 0
    for (i in 0 until len) {
        val p = s + i
        val value = if (p == 14) 1 else p
        dc[i] = c; dn[i] = value
        points += value
        if (i == m1 || i == m2) {
            dj[i] = true
        } else {
            real.add(c * 13 + (value - 1))
            realValue += value
        }
    }
    real.sort()
    res[real[0]].add(Variant(k, real.toIntArray(), dc, dn, dj, points, realValue))
}

private class Search(val cnt: IntArray, var jokers: Int, val pointsMode: Boolean, val jokerPenalty: Int) {
    val memo = HashMap<String, Long>()
    val choice = HashMap<String, Int>()
    val vars = variantsByMin

    fun score(v: Variant): Long =
        if (pointsMode) v.points * 100000L + v.realValue
        else (v.realValue + jokerPenalty * v.k) * 100000L + v.points

    fun key(idx: Int): String {
        val sb = StringBuilder()
        sb.append((65 + idx).toChar()).append(minOf(jokers, 9))
        for (i in idx until 52) sb.append(minOf(cnt[i], 9))
        return sb.toString()
    }

    fun solve(start: Int): Long {
        var idx = start
        while (idx < 52 && cnt[idx] == 0) idx++
        if (idx == 52) return 0
        val k0 = key(idx)
        memo[k0]?.let { return it }
        cnt[idx]--
        var best = solve(idx)
        cnt[idx]++
        var bestChoice = -1
        val list = vars[idx]
        for (vi in list.indices) {
            val v = list[vi]
            if (v.k > jokers) continue
            var done = 0
            var ok = true
            for (t in v.real) {
                if (cnt[t] <= 0) { ok = false; break }
                cnt[t]--; done++
            }
            if (ok) {
                jokers -= v.k
                val s = score(v) + solve(idx)
                jokers += v.k
                if (s > best) { best = s; bestChoice = vi }
            }
            for (j in 0 until done) cnt[v.real[j]]++
        }
        memo[k0] = best
        choice[k0] = bestChoice
        return best
    }
}

private fun solvePer(original: IntArray, jokers: Int, unresolvedFakes: Int, okeyColor: Int, okeyNumber: Int, rules: Rules, pointsMode: Boolean): PerPlan {
    val cnt = original.copyOf()
    val search = Search(cnt, jokers, pointsMode, rules.jokerPenalty)
    search.solve(0)
    val melds = ArrayList<List<Cell>>()
    val leftover = ArrayList<Cell>()
    var points = 0
    var melded = 0
    search.jokers = jokers
    for (i in 0 until 52) cnt[i] = original[i]
    var idx = 0
    while (true) {
        while (idx < 52 && cnt[idx] == 0) idx++
        if (idx == 52) break
        val ch = search.choice[search.key(idx)] ?: -1
        if (ch < 0) {
            cnt[idx]--
            leftover.add(Cell(idx / 13, idx % 13 + 1, false, false))
        } else {
            val v = search.vars[idx][ch]
            for (t in v.real) cnt[t]--
            search.jokers -= v.k
            val meld = ArrayList<Cell>()
            for (i in v.dc.indices) meld.add(Cell(v.dc[i], v.dn[i], v.dj[i], false))
            melds.add(meld)
            points += v.points
            melded += v.dc.size
        }
    }
    for (i in 0 until search.jokers) leftover.add(Cell(okeyColor, okeyNumber, true, false))
    for (i in 0 until unresolvedFakes) leftover.add(Cell(-1, 0, false, true))
    val penalty = leftover.sumOf { it.penalty(rules) }
    return PerPlan(melds, leftover, points, penalty, points >= rules.openPoints, leftover.size <= 1, melded)
}

private fun solvePairs(cnt: IntArray, jokers: Int, unresolvedFakes: Int, okeyColor: Int, okeyNumber: Int, rules: Rules): PairPlan {
    val pairs = ArrayList<List<Cell>>()
    val leftover = ArrayList<Cell>()
    val singles = ArrayList<Int>()
    for (t in 0 until 52) {
        repeat(cnt[t] / 2) {
            pairs.add(listOf(Cell(t / 13, t % 13 + 1, false, false), Cell(t / 13, t % 13 + 1, false, false)))
        }
        if (cnt[t] % 2 == 1) singles.add(t)
    }
    // Kararlı sıralama: büyük sayı önce, eşitlerde tür sırası korunur.
    val sorted = singles.sortedByDescending { it % 13 }
    var j = jokers
    var si = 0
    while (j > 0 && si < sorted.size) {
        val t = sorted[si++]
        pairs.add(listOf(Cell(t / 13, t % 13 + 1, false, false), Cell(t / 13, t % 13 + 1, true, false)))
        j--
    }
    while (j >= 2) {
        pairs.add(listOf(Cell(okeyColor, okeyNumber, true, false), Cell(okeyColor, okeyNumber, true, false)))
        j -= 2
    }
    while (si < sorted.size) {
        val t = sorted[si++]
        leftover.add(Cell(t / 13, t % 13 + 1, false, false))
    }
    for (i in 0 until j) leftover.add(Cell(okeyColor, okeyNumber, true, false))
    for (i in 0 until unresolvedFakes) leftover.add(Cell(-1, 0, false, true))
    val raw = leftover.sumOf { it.penalty(rules) }
    return PairPlan(pairs, leftover, pairs.size, raw, raw * rules.pairMultiplier, pairs.size >= rules.openPairs, leftover.size <= 1)
}

object HandSolver {
    fun analyze(hand: List<Tile>, indicator: Tile?, rules: Rules): Analysis {
        var okeyKnown = false
        var okeyColor = -1
        var okeyNumber = 0
        if (indicator != null && !indicator.fake && indicator.isValid) {
            okeyKnown = true
            okeyColor = indicator.color
            okeyNumber = if (indicator.number == 13) 1 else indicator.number + 1
        }
        val cnt = IntArray(52)
        var jokers = 0
        var unresolvedFakes = 0
        var fakeCount = 0
        for (t in hand) {
            if (!t.isValid) continue
            if (t.faceDown) {
                // ters çevrilmiş taş okey (joker) sayılır
                if (okeyKnown) jokers++ else unresolvedFakes++
            } else if (t.fake) {
                fakeCount++
                if (okeyKnown) cnt[okeyColor * 13 + (okeyNumber - 1)]++ else unresolvedFakes++
            } else if (okeyKnown && t.color == okeyColor && t.number == okeyNumber) {
                jokers++
            } else {
                cnt[t.type]++
            }
        }
        val warnings = ArrayList<String>()
        if (!okeyKnown) warnings.add("Gösterge seçilmedi: okey (joker) taşı hesaba katılmadı.")
        if (jokers > 2) warnings.add("Elde 2'den fazla okey görünüyor; taşları kontrol edin.")
        for (i in 0 until 52) {
            if (cnt[i] > 2) {
                warnings.add("Aynı taştan 3 tane var (" + Tile(i / 13, i % 13 + 1) + "); taşları kontrol edin.")
                break
            }
        }
        val per = solvePer(cnt, jokers, unresolvedFakes, okeyColor, okeyNumber, rules, false)
        val maxOpen = solvePer(cnt, jokers, unresolvedFakes, okeyColor, okeyNumber, rules, true)
        val pairs = solvePairs(cnt, jokers, unresolvedFakes, okeyColor, okeyNumber, rules)
        return Analysis(
            okeyKnown, okeyColor, okeyNumber, jokers, fakeCount, hand.size, per,
            if (maxOpen.points > per.points) maxOpen else null, pairs, warnings
        )
    }
}
