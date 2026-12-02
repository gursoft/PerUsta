package com.perustasi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perustasi.core.Analysis
import com.perustasi.core.Cell
import com.perustasi.core.DetectedTile
import com.perustasi.core.HandSolver
import com.perustasi.core.PairPlan
import com.perustasi.core.PerPlan
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import com.perustasi.core.TileDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private val PRIMARY = Color(0xFF0F5A4A)
private val PRIMARY_DARK = Color(0xFF0B4A3D)
private val PRIMARY_LIGHT = Color(0xFF14705D)
private val GOLD = Color(0xFFE8B04A)
private val BG = Color(0xFFF1EEE5)
private val TEXT = Color(0xFF1F2A27)
private val MUTED = Color(0xFF6B7773)
private val OK = Color(0xFF1B7A3D)
private val WARN = Color(0xFFC25E00)
private val BAD = Color(0xFFB3261E)
private val INK = listOf(Color(0xFFC62828), Color(0xFFE08E0B), Color(0xFF1E4FA8), Color(0xFF222222))
private val BOX = listOf(Color(0xFFE53935), Color(0xFFFFB300), Color(0xFF1E6FE0), Color(0xFF111111))
private val FAKE_COLOR = Color(0xFF8E24AA)
private const val MAX_PHOTO_SIDE = 1600

private class HandTile(val tile: Tile, val uncertain: Boolean)

private class OverlayTile(val x: Int, val y: Int, val w: Int, val h: Int, val row: Int, val color: Int, val number: Int, val fake: Boolean, val ok: Boolean)

private class Overlay(val image: ImageBitmap, val w: Int, val h: Int, val tiles: List<OverlayTile>)

private fun okeyOf(ind: Tile) = Tile(ind.color, if (ind.number == 13) 1 else ind.number + 1)

private fun rotate90(img: DecodedImage): DecodedImage {
    val w = img.w
    val h = img.h
    val out = IntArray(w * h)
    // saat yönünde 90°: yeni boyut h x w
    for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = img.px[y * w + x]
    return DecodedImage(out, h, w)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App() {
    MaterialTheme(colorScheme = lightColorScheme(primary = PRIMARY, onPrimary = Color.White, background = BG, surface = Color.White)) {
        val scope = rememberCoroutineScope()
        val hand = remember { mutableStateListOf<HandTile>() }
        var indicator by remember { mutableStateOf<Tile?>(null) }
        var rules by remember { mutableStateOf(Rules()) }
        var source by remember { mutableStateOf<DecodedImage?>(null) }
        var overlay by remember { mutableStateOf<Overlay?>(null) }
        var status by remember { mutableStateOf("Istaka fotoğrafı çekin veya galeriden seçin.") }
        var busy by remember { mutableStateOf(false) }
        var pickerFor by remember { mutableStateOf<PickerTarget?>(null) }
        var showSettings by remember { mutableStateOf(false) }

        fun scan(img: DecodedImage) {
            busy = true
            status = "Taşlar taranıyor…"
            scope.launch {
                delay(30)
                try {
                    val (res, ov) = withContext(Dispatchers.Default) {
                        val r = TileDetector().detect(img.px, img.w, img.h)
                        val lastRow = r.tiles.maxOfOrNull { it.row } ?: 0
                        r to Overlay(
                            argbToImageBitmap(r.pixels, r.width, r.height), r.width, r.height,
                            r.tiles.map { OverlayTile(it.x, it.y, it.w, it.h, if (lastRow > 0 && it.row >= lastRow) 1 else 0, it.color, it.number, it.fake, isOk(it)) }
                        )
                    }
                    overlay = ov
                    hand.clear()
                    for (t in res.tiles) {
                        hand.add(HandTile(if (t.fake) Tile.fakeOkey() else Tile(t.color, t.number), !isOk(t)))
                    }
                    val unsure = hand.count { it.uncertain }
                    status = if (hand.isEmpty()) "Taş bulunamadı. Fotoğrafı döndürmeyi veya ıstakaya daha yakından çekmeyi deneyin."
                    else "${hand.size} taş bulundu" + (if (unsure > 0) ", $unsure tanesi için emin değilim (turuncu çerçeve)." else ".") + " Gösterge taşını seçmeyi unutmayın."
                } catch (e: Throwable) {
                    status = "Tarama başarısız: ${e.message}"
                }
                busy = false
            }
        }

        val picker = rememberImagePicker { bytes ->
            scope.launch {
                busy = true
                status = "Fotoğraf yükleniyor…"
                val img = withContext(Dispatchers.Default) { decodeImage(bytes, MAX_PHOTO_SIDE) }
                if (img == null) {
                    status = "Fotoğraf açılamadı."
                    busy = false
                } else {
                    source = img
                    scan(img)
                }
            }
        }

        Column(
            Modifier.fillMaxSize().background(BG).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
                    .background(Brush.verticalGradient(listOf(PRIMARY_LIGHT, PRIMARY_DARK))).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Logo(56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Per Ustası", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Text("101 Okey ıstaka çözümleyici", color = Color(0xB3FFFFFF), fontSize = 13.sp)
                }
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(Color(0x26FFFFFF)).clickable { showSettings = true },
                    contentAlignment = Alignment.Center
                ) { Text("⚙", color = Color.White, fontSize = 20.sp) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("📷", "Fotoğraf çek", primary = true, enabled = !busy, modifier = Modifier.weight(1f)) { picker.camera() }
                ActionButton("🖼", "Galeriden seç", primary = false, enabled = !busy, modifier = Modifier.weight(1f)) { picker.gallery() }
            }

            if (overlay == null && hand.isEmpty() && !busy) {
                Panel {
                    Text("Nasıl kullanılır?", fontWeight = FontWeight.Bold, color = TEXT, fontSize = 16.sp)
                    Step(1, "Masadaki gösterge taşını seçin")
                    Step(2, "Istakanızın fotoğrafını çekin veya galeriden seçin")
                    Step(3, "Perler, çiftler ve cezalar otomatik hesaplanır")
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (busy) Box(Modifier.size(10.dp).clip(CircleShape).background(GOLD))
                    if (busy) Spacer(Modifier.width(8.dp))
                    Text(status, color = MUTED, fontSize = 14.sp, modifier = Modifier.weight(1f))
                }
            }
            if (source != null) {
                OutlinedButton(onClick = { source?.let { val r = rotate90(it); source = r; scan(r) } }, enabled = !busy, shape = RoundedCornerShape(12.dp)) { Text("↻  Döndür ve yeniden tara") }
            }

            overlay?.let { PhotoOverlay(it) }

            Panel {
                SectionTitle("Gösterge taşı")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (indicator != null) TileChip(indicator!!)
                    Text(
                        indicator?.let { "Okey (joker): " + okeyOf(it) } ?: "Seçilmedi. Masadaki gösterge taşını seçin.",
                        color = TEXT, fontSize = 14.sp, modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { pickerFor = PickerTarget.Indicator }, shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)
                    ) { Text(if (indicator == null) "Seç" else "Değiştir") }
                }
            }

            val okey = indicator?.let { okeyOf(it) }
            Panel {
                SectionTitle("Istakadaki taşlar (${hand.size})")
                if (hand.isEmpty()) Text("Henüz taş yok. Fotoğraf tarayın ya da elle ekleyin.", color = MUTED, fontSize = 14.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (ht in hand.toList()) {
                        val joker = okey != null && !ht.tile.fake && ht.tile.color == okey.color && ht.tile.number == okey.number
                        TileChip(ht.tile, joker = joker, uncertain = ht.uncertain, onClick = { pickerFor = PickerTarget.Edit(ht) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickerFor = PickerTarget.Add }, shape = RoundedCornerShape(12.dp)) { Text("＋ Taş ekle") }
                    OutlinedButton(onClick = { hand.clear() }, shape = RoundedCornerShape(12.dp)) { Text("Temizle") }
                }
            }

            if (hand.isNotEmpty()) Results(hand.map { it.tile }, indicator, rules)
            Spacer(Modifier.height(24.dp))
        }

        pickerFor?.let { target ->
            val initial: Tile? = when (target) {
                is PickerTarget.Edit -> target.ht.tile
                PickerTarget.Indicator -> indicator
                PickerTarget.Add -> null
            }
            TilePickerDialog(
                title = when (target) { is PickerTarget.Edit -> "Taşı düzelt"; PickerTarget.Indicator -> "Gösterge taşı"; PickerTarget.Add -> "Taş ekle" },
                initial = initial,
                allowFake = target !is PickerTarget.Indicator,
                onDelete = when (target) {
                    is PickerTarget.Edit -> ({ hand.remove(target.ht); pickerFor = null })
                    PickerTarget.Indicator -> if (indicator != null) ({ indicator = null; pickerFor = null }) else null
                    PickerTarget.Add -> null
                },
                onDismiss = { pickerFor = null },
                onOk = { tile ->
                    when (target) {
                        is PickerTarget.Edit -> { val i = hand.indexOf(target.ht); if (i >= 0) hand[i] = HandTile(tile, false) }
                        PickerTarget.Indicator -> indicator = tile
                        PickerTarget.Add -> hand.add(HandTile(tile, false))
                    }
                    pickerFor = null
                }
            )
        }
        if (showSettings) SettingsDialog(rules, { showSettings = false }) { rules = it; showSettings = false }
    }
}

private fun isOk(t: DetectedTile) = t.isComplete && t.confidence >= 0.5f

private sealed class PickerTarget {
    object Indicator : PickerTarget()
    object Add : PickerTarget()
    class Edit(val ht: HandTile) : PickerTarget()
}

@Composable
private fun PhotoOverlay(ov: Overlay) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().aspectRatio(ov.w.toFloat() / ov.h).shadow(4.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
        val sc = size.width / ov.w
        drawImage(ov.image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        val stroke = max(3f, ov.w / 260f) * sc
        val fsPx = ov.w / 46f * sc
        for (t in ov.tiles) {
            val c = if (t.fake) FAKE_COLOR else BOX[t.color.coerceIn(0, 3)]
            val eff = if (t.color < 0 && !t.fake) BOX[3] else c
            drawRoundRect(
                eff, Offset(t.x * sc, t.y * sc), Size(t.w * sc, t.h * sc), CornerRadius(stroke),
                style = Stroke(stroke, pathEffect = if (t.ok) null else PathEffect.dashPathEffect(floatArrayOf(stroke * 3, stroke * 2)))
            )
            val txt = if (t.fake) "S" else if (t.number in 1..13) t.number.toString() else "?"
            val style = TextStyle(color = eff, fontSize = (fsPx / density).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            val m = measurer.measure(txt, style)
            val pw = m.size.width + stroke * 4
            val ph = m.size.height + stroke
            val cx = (t.x + t.w / 2f) * sc
            var top = if (t.row == 1) (t.y + t.h) * sc + stroke else t.y * sc - ph - stroke
            if (top < 0) top = t.y * sc + stroke
            if (top + ph > size.height) top = (t.y + t.h) * sc - ph - stroke
            drawRoundRect(Color(0xEBFFFFFF), Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(ph / 3))
            drawRoundRect(eff, Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(ph / 3), style = Stroke(stroke / 1.5f))
            drawText(m, topLeft = Offset(cx - m.size.width / 2f, top + (ph - m.size.height) / 2f))
        }
    }
}

@Composable
private fun TileChip(tile: Tile, small: Boolean = false, joker: Boolean = false, uncertain: Boolean = false, onClick: (() -> Unit)? = null) {
    val w = if (small) 32.dp else 44.dp
    val h = if (small) 44.dp else 60.dp
    val valid = tile.fake || (tile.color in 0..3 && tile.number in 1..13)
    val shape = RoundedCornerShape(if (small) 6.dp else 8.dp)
    val ringColor = when {
        uncertain -> WARN
        joker -> GOLD
        else -> Color(0xFFD3CAA8)
    }
    var m = Modifier.size(w, h).shadow(if (small) 1.dp else 3.dp, shape)
        .background(Brush.verticalGradient(listOf(Color(0xFFFFFBEF), Color(0xFFF3EAD0))), shape)
        .border(if (uncertain || joker) 2.5.dp else 1.dp, ringColor, shape)
    if (onClick != null) m = m.clickable { onClick() }
    Box(m, contentAlignment = Alignment.Center) {
        val label = if (tile.fake) "★" else if (tile.number >= 1) tile.number.toString() else "?"
        val col = if (tile.fake) FAKE_COLOR else if (valid) INK[tile.color] else MUTED
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = col, fontWeight = FontWeight.ExtraBold, fontSize = if (small) 15.sp else 20.sp)
            if (valid && !tile.fake) Box(Modifier.size(if (small) 5.dp else 7.dp).border(1.5.dp, col, CircleShape))
        }
    }
}

@Composable
private fun Logo(size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 108f
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF14705D), Color(0xFF0B4A3D))), size = this.size, cornerRadius = CornerRadius(24 * s))
        val inks = listOf(Color(0xFFC62828), Color(0xFF1E4FA8), Color(0xFF222222))
        val xs = listOf(24f, 45.5f, 67f)
        for (i in 0..2) {
            val x = xs[i]
            drawRoundRect(Color(0xFFF6EFD9), Offset(x * s, 36 * s), Size(19 * s, 30 * s), CornerRadius(3 * s))
            drawRoundRect(Color(0xFFC9BE9A), Offset(x * s, 36 * s), Size(19 * s, 30 * s), CornerRadius(3 * s), style = Stroke(0.6f * s))
            val sw = 2.6f * s
            drawLine(inks[i], Offset((x + 5.5f) * s, 43.5f * s), Offset((x + 13.5f) * s, 43.5f * s), sw, StrokeCap.Round)
            drawLine(inks[i], Offset((x + 13.5f) * s, 43.5f * s), Offset((x + 8.5f) * s, 53.5f * s), sw, StrokeCap.Round)
            drawCircle(inks[i], 1.5f * s, Offset((x + 9.5f) * s, 58 * s), style = Stroke(0.9f * s))
        }
        drawRoundRect(Color(0xFF8A5A33), Offset(16 * s, 62 * s), Size(76 * s, 11 * s), CornerRadius(3.5f * s))
        drawRoundRect(Color(0xFFB07A45), Offset(16 * s, 62 * s), Size(76 * s, 4 * s), CornerRadius(2 * s))
    }
}

@Composable
private fun ActionButton(icon: String, label: String, primary: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val bg = if (primary) Brush.verticalGradient(listOf(Color(0xFFF2C063), GOLD)) else Brush.verticalGradient(listOf(Color.White, Color.White))
    Row(
        modifier.height(64.dp).shadow(if (enabled) 4.dp else 0.dp, shape).clip(shape).background(bg)
            .then(if (primary) Modifier else Modifier.border(1.5.dp, PRIMARY.copy(alpha = 0.25f), shape))
            .clickable(enabled = enabled) { onClick() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (enabled) PRIMARY_DARK else MUTED, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) { content() }
}

@Composable
private fun SectionTitle(text: String, color: Color = PRIMARY) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(GOLD))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.Bold, color = color, fontSize = 17.sp)
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(PRIMARY), contentAlignment = Alignment.Center) {
            Text(n.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, color = TEXT, fontSize = 14.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CellRow(cells: List<Cell>) {
    FlowRow(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFEFF4F1)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        for (c in cells) TileChip(c.toTile(), small = true, joker = c.joker)
    }
}

@Composable
private fun Kv(k: String, v: String, color: Color = TEXT) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(k, color = MUTED, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(v, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Panel {
        SectionTitle(title)
        content()
    }
}

@Composable
private fun Banner(msg: String, warn: Boolean) {
    Text(
        msg, color = if (warn) WARN else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (warn) Color(0xFFFFF1E0) else PRIMARY).padding(14.dp)
    )
}

@Composable
private fun StatCard(label: String, value: Int, best: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.shadow(4.dp, shape).clip(shape)
            .background(if (best) Brush.verticalGradient(listOf(PRIMARY_LIGHT, PRIMARY_DARK)) else Brush.verticalGradient(listOf(Color.White, Color.White)))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = if (best) Color(0xCCFFFFFF) else MUTED, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(value.toString(), color = if (best) Color.White else TEXT, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp)
        Text(if (best) "EN DÜŞÜK CEZA" else "ceza", color = if (best) GOLD else MUTED, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
private fun Results(tiles: List<Tile>, indicator: Tile?, rules: Rules) {
    val a: Analysis? = try { HandSolver.analyze(tiles, indicator, rules) } catch (e: Throwable) { null }
    if (a == null) { Banner("Hesaplanamadı.", true); return }
    val unread = tiles.count { !it.isValid }
    if (unread > 0) Banner("$unread taşın rengi/sayısı okunamadı; hesaba katılmadı. Dokunup düzeltin.", true)
    for (w in a.warnings) Banner(w, true)
    val perPen = a.per.penalty
    val pairPen = a.pairs.penaltyFinal
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("PER", perPen, perPen <= pairPen, Modifier.weight(1f))
        StatCard("ÇİFT (×${rules.pairMultiplier})", pairPen, pairPen < perPen, Modifier.weight(1f))
    }
    PerCard(a.per, a.perMaxOpen, rules)
    PairCard(a.pairs, rules)
    Text("Not: Joker (okey) elde kalırsa ${rules.jokerPenalty} ceza yazılır. Kuralları Ayarlar'dan değiştirebilirsiniz.", color = MUTED, fontSize = 12.sp)
}

@Composable
private fun PerCard(per: PerPlan, alt: PerPlan?, rules: Rules) {
    Card("PER ile (seri / grup)") {
        if (per.melds.isEmpty()) Text("Per bulunamadı.", color = MUTED)
        for (m in per.melds) CellRow(m)
        Kv("Perlerdeki toplam puan", per.points.toString())
        Kv("El açma (${rules.openPoints} puan)", if (per.canOpen) "Açılabilir ✓" else "Açılamaz (${rules.openPoints - per.points} puan eksik)", if (per.canOpen) OK else WARN)
        Text("Elde kalan taşlar", color = MUTED, fontSize = 13.sp)
        if (per.leftover.isEmpty()) Text("Yok", color = OK) else CellRow(per.leftover)
        Kv("Kalan ceza", per.penalty.toString(), BAD)
        Kv("Bitirme", if (per.canFinish) (if (per.leftover.isNotEmpty()) "Bitebilir ✓ (kalan taşı atarak)" else "Bitebilir ✓ (atacak taş yok)") else "Bitmez (${per.leftover.size} taş per dışında)", if (per.canFinish) OK else TEXT)
        if (alt != null) {
            Text("Alternatif: en yüksek açılış puanı = ${alt.points} (kalan ceza ${alt.penalty})", color = MUTED, fontSize = 13.sp)
            for (m in alt.melds) CellRow(m)
        }
    }
}

@Composable
private fun PairCard(pr: PairPlan, rules: Rules) {
    Card("ÇİFT ile") {
        if (pr.pairs.isEmpty()) Text("Çift bulunamadı.", color = MUTED)
        for (p in pr.pairs) CellRow(p)
        Kv("Çift sayısı", pr.pairCount.toString())
        Kv("Çiftle açma (${rules.openPairs} çift)", if (pr.canOpen) "Açılabilir ✓" else "Açılamaz (${rules.openPairs - pr.pairCount} çift eksik)", if (pr.canOpen) OK else WARN)
        Text("Elde kalan taşlar", color = MUTED, fontSize = 13.sp)
        if (pr.leftover.isEmpty()) Text("Yok", color = OK) else CellRow(pr.leftover)
        Kv("Kalan taş toplamı", pr.penaltyRaw.toString())
        Kv("Çifte gidildiği için ceza (×${rules.pairMultiplier})", pr.penaltyFinal.toString(), BAD)
        Kv("Bitirme", if (pr.canFinish) (if (pr.leftover.isNotEmpty()) "Bitebilir ✓ (kalan taşı atarak)" else "Bitebilir ✓ (atacak taş yok)") else "Bitmez (${pr.leftover.size} taş çift dışında)", if (pr.canFinish) OK else TEXT)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TilePickerDialog(title: String, initial: Tile?, allowFake: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onOk: (Tile) -> Unit) {
    var color by remember { mutableStateOf(if (initial != null && !initial.fake && initial.color in 0..3) initial.color else -1) }
    var number by remember { mutableStateOf(if (initial != null && initial.number >= 1) initial.number else 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0..3) {
                        Button(
                            onClick = { color = i },
                            colors = ButtonDefaults.buttonColors(containerColor = if (color == i) INK[i] else INK[i].copy(alpha = 0.35f), contentColor = Color.White)
                        ) { Text(Tile.COLOR_NAMES[i]) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in 1..13) {
                        Box(
                            Modifier.size(44.dp).background(if (number == n) PRIMARY else Color(0xFFE6E2D3), RoundedCornerShape(8.dp)).clickable { number = n },
                            contentAlignment = Alignment.Center
                        ) { Text(n.toString(), color = if (number == n) Color.White else TEXT, fontWeight = FontWeight.Bold) }
                    }
                }
                if (allowFake) OutlinedButton(onClick = { onOk(Tile.fakeOkey()) }) { Text("★ Sahte okey") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Taşı sil", color = BAD) }
            }
        },
        confirmButton = { TextButton(onClick = { if (color >= 0 && number >= 1) onOk(Tile(color, number)) }) { Text("Tamam") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun SettingsDialog(rules: Rules, onDismiss: () -> Unit, onSave: (Rules) -> Unit) {
    var joker by remember { mutableStateOf(rules.jokerPenalty.toString()) }
    var open by remember { mutableStateOf(rules.openPoints.toString()) }
    var pairs by remember { mutableStateOf(rules.openPairs.toString()) }
    var mult by remember { mutableStateOf(rules.pairMultiplier.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ayarlar") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(joker, { joker = it }, label = { Text("Elde kalan joker cezası") }, singleLine = true)
                OutlinedTextField(open, { open = it }, label = { Text("El açma puanı") }, singleLine = true)
                OutlinedTextField(pairs, { pairs = it }, label = { Text("Çiftle açma (çift sayısı)") }, singleLine = true)
                OutlinedTextField(mult, { mult = it }, label = { Text("Çift ceza çarpanı") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = Rules()
                onSave(Rules(
                    joker.toIntOrNull()?.takeIf { it >= 0 } ?: d.jokerPenalty,
                    open.toIntOrNull()?.takeIf { it >= 0 } ?: d.openPoints,
                    pairs.toIntOrNull()?.takeIf { it >= 0 } ?: d.openPairs,
                    max(1, mult.toIntOrNull() ?: d.pairMultiplier)
                ))
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
