package com.perustasi.ui

import com.perustasi.core.HandSolver
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

const val PRO_MONTHLY = "com.gursoft.perustasi.pro.monthly"
const val PRO_YEARLY = "com.gursoft.perustasi.pro.yearly"
const val PRIVACY_URL = "https://github.com/gursoft/PerUsta/blob/main/PRIVACY.md"
const val TERMS_URL = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"

/** iOS tarafı (Swift) bu arayüzü uygular; reklam ve abonelik işlemleri burada yapılır. */
interface BridgeResult {
    fun onResult(ok: Boolean, text: String)
}

interface NativeBridge {
    /** Ödüllü reklam. ok=true: kullanıcı ödülü kazandı ya da reklam yüklenemedi (analiz engellenmez). */
    fun showRewardedAd(result: BridgeResult)

    /** text: "id|fiyat;id|fiyat" */
    fun loadProducts(result: BridgeResult)

    fun purchase(productId: String, result: BridgeResult)

    /** ok=true: Pro aktif. */
    fun restore(result: BridgeResult)

    /** ok=true: Pro aktif. */
    fun checkPro(result: BridgeResult)
}

object Bridge {
    var impl: NativeBridge? = null
}

class ProProduct(val id: String, val price: String)

private suspend fun call(block: (BridgeResult) -> Unit): Pair<Boolean, String> = suspendCancellableCoroutine { c ->
    block(object : BridgeResult {
        override fun onResult(ok: Boolean, text: String) {
            if (c.isActive) c.resume(ok to text)
        }
    })
}

object ProManager {
    /** Mağaza köprüsü yoksa (Android APK) tüm özellikler açık, reklam yok. */
    val storeAvailable: Boolean get() = Bridge.impl != null

    fun cachedPro(): Boolean = !storeAvailable || Prefs.get("pro") == "1"

    suspend fun refresh(): Boolean {
        val b = Bridge.impl ?: return true
        val (ok, _) = call { b.checkPro(it) }
        Prefs.put("pro", if (ok) "1" else "0")
        return ok
    }

    suspend fun products(): List<ProProduct> {
        val b = Bridge.impl ?: return emptyList()
        val (_, text) = call { b.loadProducts(it) }
        return text.split(';').mapNotNull {
            val p = it.split('|')
            if (p.size >= 2 && p[0].isNotBlank()) ProProduct(p[0], p[1]) else null
        }
    }

    suspend fun buy(id: String): Pair<Boolean, String> {
        val b = Bridge.impl ?: return false to "Satın alma bu cihazda kullanılamıyor."
        val r = call { b.purchase(id, it) }
        if (r.first) Prefs.put("pro", "1")
        return r
    }

    suspend fun restore(): Boolean {
        val b = Bridge.impl ?: return true
        val (ok, _) = call { b.restore(it) }
        Prefs.put("pro", if (ok) "1" else "0")
        return ok
    }

    /** Analiz öncesi ödüllü reklam; true ise analiz yapılabilir. */
    suspend fun rewarded(): Boolean {
        val b = Bridge.impl ?: return true
        return call { b.showRewardedAd(it) }.first
    }
}

// ---------------------------------------------------------------- Öneriler (Pro)

class DiscardAdvice(val tile: Tile, val before: Int, val after: Int, val canFinish: Boolean)

private fun best(a: com.perustasi.core.Analysis): Int = minOf(a.per.penalty, a.pairs.penaltyFinal)

/** Elden hangi taşı atınca (en az) ceza kalır; en iyi 3 öneri. */
fun discardAdvice(hand: List<Tile>, indicator: Tile?, rules: Rules): List<DiscardAdvice> {
    val valid = hand.filter { it.isValid }
    if (valid.size < 2) return emptyList()
    val before = best(HandSolver.analyze(valid, indicator, rules))
    val seen = HashSet<String>()
    val out = ArrayList<DiscardAdvice>()
    for (i in valid.indices) {
        val t = valid[i]
        if (!seen.add(t.key())) continue
        val rest = valid.toMutableList().also { it.removeAt(i) }
        val a = HandSolver.analyze(rest, indicator, rules)
        out.add(DiscardAdvice(t, before, best(a), a.per.canFinish || a.pairs.canFinish))
    }
    return out.sortedWith(compareBy<DiscardAdvice> { !it.canFinish }.thenBy { it.after }).take(3)
}

class OutsResult(val remaining: IntArray, val fakeRemaining: Int, val unseen: Int, val outs: List<Pair<Tile, Int>>, val probability: Double)

/** Görünen taşlara (el + masa + gösterge) göre kalan taş sayısı ve işe yarayan taşların çekilme olasılığı. */
fun outsAnalysis(hand: List<Tile>, indicator: Tile?, table: List<Tile>, rules: Rules): OutsResult {
    val rem = IntArray(52) { 2 }
    var fakes = 2
    var seenTotal = 0
    fun see(t: Tile) {
        if (!t.isValid) return
        seenTotal++
        if (t.fake) fakes = maxOf(0, fakes - 1) else rem[t.type] = maxOf(0, rem[t.type] - 1)
    }
    hand.forEach { see(it) }
    table.forEach { see(it) }
    if (indicator != null) see(indicator)
    val unseen = maxOf(1, 106 - seenTotal)
    val valid = hand.filter { it.isValid }
    val outs = ArrayList<Pair<Tile, Int>>()
    var outCount = 0
    if (valid.isNotEmpty()) {
        val base = best(HandSolver.analyze(valid, indicator, rules))
        for (type in 0 until 52) {
            if (rem[type] <= 0) continue
            val t = Tile(type / 13, type % 13 + 1)
            val after = best(HandSolver.analyze(valid + t, indicator, rules))
            if (after < base + t.number) {
                outs.add(t to rem[type])
                outCount += rem[type]
            }
        }
    }
    return OutsResult(rem, fakes, unseen, outs.sortedByDescending { it.second }, outCount.toDouble() / unseen)
}

// ---------------------------------------------------------------- Geçmiş

class HistoryEntry(val ts: Long, val indicator: Tile?, val tiles: List<Tile>, val perPenalty: Int, val pairPenalty: Int)

private fun encTile(t: Tile) = if (t.fake) "F" else "${t.color}.${t.number}"

private fun decTile(s: String): Tile? {
    if (s == "F") return Tile.fakeOkey()
    val p = s.split('.')
    if (p.size != 2) return null
    val c = p[0].toIntOrNull() ?: return null
    val n = p[1].toIntOrNull() ?: return null
    return Tile(c, n).takeIf { it.isValid }
}

object HistoryStore {
    private const val KEY = "history"
    private const val MAX = 30

    fun load(): List<HistoryEntry> {
        val raw = Prefs.get(KEY) ?: return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 5) return@mapNotNull null
            val ts = p[0].toLongOrNull() ?: return@mapNotNull null
            val ind = if (p[1].isEmpty()) null else decTile(p[1])
            val tiles = p[4].split(',').mapNotNull { decTile(it) }
            HistoryEntry(ts, ind, tiles, p[2].toIntOrNull() ?: 0, p[3].toIntOrNull() ?: 0)
        }
    }

    fun add(e: HistoryEntry) {
        val all = (listOf(e) + load()).take(MAX)
        save(all)
    }

    fun remove(ts: Long) = save(load().filter { it.ts != ts })

    fun clear() = Prefs.put(KEY, "")

    private fun save(all: List<HistoryEntry>) {
        Prefs.put(KEY, all.joinToString("\n") {
            "${it.ts}|${it.indicator?.let { t -> encTile(t) } ?: ""}|${it.perPenalty}|${it.pairPenalty}|${it.tiles.joinToString(",") { t -> encTile(t) }}"
        })
    }
}

// ---------------------------------------------------------------- Puan defteri

/** mode 0: tekli (4 oyuncu), 1: eşli (2 takım). rounds: her el için sütun başına ceza. */
class Ledger(val mode: Int, val names: List<String>, val rounds: List<List<Int>>) {
    val columns: Int get() = if (mode == 1) 2 else 4

    fun total(col: Int): Int = rounds.sumOf { it.getOrElse(col) { 0 } }

    fun label(col: Int): String = names.getOrNull(col)?.takeIf { it.isNotBlank() }
        ?: if (mode == 1) "Takım ${"AB"[col]}" else "Oyuncu ${col + 1}"
}

object LedgerStore {
    private const val KEY = "ledger"

    fun load(): Ledger {
        val raw = Prefs.get(KEY) ?: return Ledger(0, listOf("", "", "", ""), emptyList())
        val p = raw.split('|')
        if (p.size < 3) return Ledger(0, listOf("", "", "", ""), emptyList())
        val names = p[1].split(',').let { n -> List(4) { n.getOrElse(it) { "" } } }
        val rounds = p[2].split(';').filter { it.isNotEmpty() }.map { r -> r.split(',').map { it.toIntOrNull() ?: 0 } }
        return Ledger(p[0].toIntOrNull() ?: 0, names, rounds)
    }

    fun save(l: Ledger) {
        val names = l.names.joinToString(",") { it.replace(Regex("[|,;\n]"), " ").trim().take(14) }
        Prefs.put(KEY, "${l.mode}|$names|${l.rounds.joinToString(";") { it.joinToString(",") }}")
    }
}
