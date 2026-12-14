package com.perustasi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perustasi.core.Analysis
import com.perustasi.core.Cell
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(BG).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .safeDrawingPadding().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = PRIMARY, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Color(0x1A000000)).clickable { onClose() },
                contentAlignment = Alignment.Center
            ) { Text("✕", color = TEXT, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

// ---------------------------------------------------------------- Pro sayfası

private val CREAM = Color(0xFFFFF7E0)
private val CREAM2 = Color(0xFFFCE9B0)
private val GOLD_DARK = Color(0xFFB07A12)

@Composable
internal fun PaywallScreen(onClose: () -> Unit, onUnlocked: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var products by remember { mutableStateOf<List<ProProduct>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(PRO_YEARLY) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        products = ProManager.products()
        loaded = true
    }
    fun priceOf(id: String) = products.firstOrNull { it.id == id }?.price ?: if (loaded) "—" else "…"

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(CREAM, CREAM2)))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }.safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Color(0x14000000)).clickable { onClose() },
                contentAlignment = Alignment.Center
            ) { Text("✕", color = TEXT, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.weight(1f))
            Text(
                "Geri yükle", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) {
                    busy = true
                    message = "Satın alımlar geri yükleniyor…"
                    scope.launch {
                        val ok = ProManager.restore()
                        busy = false
                        if (ok) onUnlocked() else message = "Bu hesapta etkin bir Pro abonelik bulunamadı."
                    }
                }.padding(8.dp)
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.size(84.dp).shadow(8.dp, CircleShape).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFF6CF6B), Color(0xFFE0A02C)))),
                    contentAlignment = Alignment.Center
                ) { Text("👑", fontSize = 44.sp) }
                Text("Per Ustası Pro", color = TEXT, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Daha akıllı oyna, daha az ceza yaz.", color = MUTED, fontSize = 15.sp)
            }
            Column(
                Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for ((icon, text) in listOf(
                    "🚫" to "Reklamsız, sınırsız analiz",
                    "💡" to "Atılacak taş önerisi",
                    "🎲" to "Kalan taş sayacı ve çekme olasılığı",
                    "🕘" to "Tarama geçmişi",
                    "📒" to "4 kişilik puan defteri (eşli / tekli)",
                    "📤" to "Sonucu görsel olarak WhatsApp'ta paylaş",
                    "👑" to "Pro rozeti"
                )) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFFFFF0C9)), contentAlignment = Alignment.Center) { Text(icon, fontSize = 17.sp) }
                        Spacer(Modifier.width(12.dp))
                        Text(text, color = TEXT, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text("✓", color = OK, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    }
                }
            }
            PlanCard("Yıllık", priceOf(PRO_YEARLY) + " / yıl", "%50 tasarruf", selected == PRO_YEARLY) { selected = PRO_YEARLY }
            PlanCard("Aylık", priceOf(PRO_MONTHLY) + " / ay", "İstediğin zaman iptal", selected == PRO_MONTHLY) { selected = PRO_MONTHLY }
            if (message.isNotEmpty()) Text(message, color = if (busy) MUTED else WARN, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(
                "Abonelik, dönem bitiminden en az 24 saat önce iptal edilmedikçe otomatik olarak yenilenir. Ödeme, satın alma onaylandığında Apple Kimliği hesabından tahsil edilir. " +
                    "Aboneliği Ayarlar > Apple Kimliği > Abonelikler bölümünden yönetebilir ve iptal edebilirsiniz.",
                color = MUTED, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("Gizlilik Politikası", color = PRIMARY, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { uri.openUri(PRIVACY_URL) }.padding(6.dp))
                Text("·", color = MUTED, modifier = Modifier.padding(vertical = 6.dp))
                Text("Kullanım Koşulları", color = PRIMARY, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { uri.openUri(TERMS_URL) }.padding(6.dp))
            }
        }
        val can = !busy && products.any { it.id == selected }
        Box(
            Modifier.fillMaxWidth().height(58.dp).shadow(if (can) 6.dp else 0.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(if (can) listOf(Color(0xFFF7D06B), Color(0xFFEBA93A)) else listOf(Color(0xFFE5DCC2), Color(0xFFE5DCC2))))
                .clickable(enabled = can) {
                    busy = true
                    message = "İşleniyor…"
                    scope.launch {
                        val (ok, text) = ProManager.buy(selected)
                        busy = false
                        if (ok) onUnlocked() else message = text
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(if (busy) "Bekleyin…" else "👑  Pro'ya Geç", color = PRIMARY_DARK, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
    }
}

@Composable
private fun PlanCard(title: String, price: String, note: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color.White).border(if (selected) 2.5.dp else 1.dp, if (selected) Color(0xFFEBA93A) else Color(0xFFE2D8BC), shape)
            .clickable { onClick() }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).border(2.dp, if (selected) Color(0xFFEBA93A) else Color(0xFFC9BE9A), CircleShape),
            contentAlignment = Alignment.Center
        ) { if (selected) Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFEBA93A))) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TEXT, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            Text(note, color = if (title == "Yıllık") OK else MUTED, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Text(price, color = GOLD_DARK, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
    }
}

// ---------------------------------------------------------------- Reklam kapısı

@Composable
internal fun AdGate(busy: Boolean, onWatch: () -> Unit, onPro: () -> Unit, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(24.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("🎬", fontSize = 40.sp)
            Text("Analiz için kısa bir reklam", color = TEXT, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, textAlign = TextAlign.Center)
            Text("Ücretsiz sürümde her yeni fotoğraf analizinden önce kısa bir reklam izlenir. Pro üyelikte reklam yoktur.", color = MUTED, fontSize = 14.sp, textAlign = TextAlign.Center)
            Button(
                onClick = onWatch, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)
            ) { Text(if (busy) "Hazırlanıyor…" else "▶  Reklamı izle ve analiz et", fontWeight = FontWeight.Bold) }
            Button(
                onClick = onPro, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GOLD, contentColor = PRIMARY_DARK)
            ) { Text("👑  Pro'ya geç, reklamsız kullan", fontWeight = FontWeight.Bold) }
            TextButton(onClick = onCancel, enabled = !busy) { Text("Vazgeç", color = MUTED) }
        }
    }
}

// ---------------------------------------------------------------- Öneri + sayaç

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InsightsSheet(
    hand: List<Tile>, indicator: Tile?, rules: Rules, table: List<Tile>,
    onAddTable: () -> Unit, onRemoveTable: (Int) -> Unit, onClose: () -> Unit
) {
    var advice by remember { mutableStateOf<List<DiscardAdvice>?>(null) }
    var outs by remember { mutableStateOf<OutsResult?>(null) }
    val key = hand.joinToString { it.key() } + "|" + table.joinToString { it.key() } + "|" + (indicator?.key() ?: "")
    LaunchedEffect(key) {
        advice = null
        outs = null
        val (a, o) = withContext(Dispatchers.Default) {
            val a = try { discardAdvice(hand, indicator, rules) } catch (e: Throwable) { emptyList() }
            val o = try { outsAnalysis(hand, indicator, table, rules) } catch (e: Throwable) { null }
            a to o
        }
        advice = a
        outs = o
    }
    Sheet("Öneriler", onClose) {
        Panel {
            SectionTitle("💡 Atılacak taş")
            val a = advice
            if (hand.size < 2) Text("Önce ıstakayı tarayın.", color = MUTED, fontSize = 14.sp)
            else if (a == null) Text("Hesaplanıyor…", color = MUTED, fontSize = 14.sp)
            else if (a.isEmpty()) Text("Öneri bulunamadı.", color = MUTED, fontSize = 14.sp)
            else for ((i, d) in a.withIndex()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TileChip(d.tile, small = true)
                    Column(Modifier.weight(1f)) {
                        Text((if (i == 0) "En iyi: " else "") + d.tile.toString() + " at", color = TEXT, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "Ceza ${d.before} → ${d.after}" + if (d.canFinish) "  •  Bitebilirsin ✓" else "",
                            color = if (d.after < d.before) OK else MUTED, fontSize = 13.sp
                        )
                    }
                }
            }
            if (indicator == null) Text("Gösterge taşını seçerseniz okey de hesaba katılır.", color = WARN, fontSize = 12.sp)
        }
        Panel {
            SectionTitle("🎲 İşe yarayan taşlar")
            val o = outs
            if (o == null) Text("Hesaplanıyor…", color = MUTED, fontSize = 14.sp)
            else {
                Text(
                    "Sıradaki çekişte işe yarayan taş gelme olasılığı: %" + (o.probability * 100).toInt() + "  (${o.unseen} bilinmeyen taştan)",
                    color = TEXT, fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
                if (o.outs.isEmpty()) Text("Şu an eline güçlü bir taş yok.", color = MUTED, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((t, n) in o.outs) {
                        Row(
                            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFEFF4F1)).padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TileChip(t, small = true)
                            Text("×$n", color = MUTED, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Panel {
            SectionTitle("Masada görünen taşlar (${table.size})")
            Text("Rakiplerin attığı / masada açık taşları ekleyin; sayaç ve olasılık buna göre güncellenir.", color = MUTED, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((i, t) in table.withIndex()) TileChip(t, small = true, onClick = { onRemoveTable(i) })
            }
            OutlinedButton(onClick = onAddTable, shape = RoundedCornerShape(12.dp)) { Text("＋ Masadaki taş ekle") }
            if (table.isNotEmpty()) Text("Silmek için taşa dokunun.", color = MUTED, fontSize = 12.sp)
        }
        Panel {
            SectionTitle("Kalan taş sayacı")
            val o = outs
            if (o == null) Text("Hesaplanıyor…", color = MUTED, fontSize = 14.sp)
            else {
                for (c in 0..3) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (n in 1..13) {
                            val left = o.remaining[c * 13 + n - 1]
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (left == 0) Color(0xFFE9E5D6) else Color(0xFFFFFBEF)).padding(vertical = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(n.toString(), color = INK[c], fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                                Text(left.toString(), color = if (left == 0) MUTED else TEXT, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Text("Sahte okey: ${o.fakeRemaining} kaldı  •  Toplam bilinmeyen: ${o.unseen} / 106", color = MUTED, fontSize = 12.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- Geçmiş

@Composable
internal fun HistorySheet(onLoad: (HistoryEntry) -> Unit, onClose: () -> Unit) {
    var items by remember { mutableStateOf(HistoryStore.load()) }
    Sheet("Tarama geçmişi", onClose) {
        if (items.isEmpty()) Panel { Text("Henüz kayıt yok. Her analiz otomatik kaydedilir.", color = MUTED, fontSize = 14.sp) }
        for (e in items) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(formatTime(e.ts), color = TEXT, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "${e.tiles.size} taş  •  Per cezası ${e.perPenalty}  •  Çift ${e.pairPenalty}" + (e.indicator?.let { "  •  Gösterge: $it" } ?: ""),
                            color = MUTED, fontSize = 13.sp
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onLoad(e) }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)) { Text("Aç") }
                    OutlinedButton(onClick = { HistoryStore.remove(e.ts); items = HistoryStore.load() }, shape = RoundedCornerShape(12.dp)) { Text("Sil", color = BAD) }
                }
            }
        }
        if (items.isNotEmpty()) TextButton(onClick = { HistoryStore.clear(); items = emptyList() }) { Text("Tüm geçmişi temizle", color = BAD) }
    }
}

// ---------------------------------------------------------------- Puan defteri

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LedgerSheet(onClose: () -> Unit) {
    var ledger by remember { mutableStateOf(LedgerStore.load()) }
    var entry by remember { mutableStateOf(List(4) { "" }) }
    fun update(l: Ledger) {
        ledger = l
        LedgerStore.save(l)
    }
    val cols = ledger.columns
    Sheet("Puan defteri", onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((m, label) in listOf(0 to "Tekli (4 kişi)", 1 to "Eşli (2 takım)")) {
                val sel = ledger.mode == m
                Text(
                    label, color = if (sel) Color.White else PRIMARY, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) PRIMARY else Color.White)
                        .clickable { if (!sel) update(Ledger(m, ledger.names, emptyList())) }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
        Panel {
            SectionTitle("İsimler")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until cols) {
                    OutlinedTextField(
                        ledger.names[c], { v -> update(Ledger(ledger.mode, ledger.names.toMutableList().also { it[c] = v.take(14) }, ledger.rounds)) },
                        label = { Text(if (ledger.mode == 1) "Takım ${"AB"[c]}" else "Oyuncu ${c + 1}", fontSize = 11.sp) },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Panel {
            SectionTitle("Yeni el cezası")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until cols) {
                    OutlinedTextField(
                        entry[c], { v -> entry = entry.toMutableList().also { it[c] = v.filter { ch -> ch.isDigit() || ch == '-' }.take(5) } },
                        label = { Text(ledger.label(c), fontSize = 11.sp) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                    )
                }
            }
            Button(
                onClick = {
                    val r = List(cols) { entry[it].toIntOrNull() ?: 0 }
                    update(Ledger(ledger.mode, ledger.names, ledger.rounds + listOf(r)))
                    entry = List(4) { "" }
                },
                shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)
            ) { Text("＋ Eli ekle") }
        }
        Panel {
            SectionTitle("Skor tablosu")
            Row(Modifier.fillMaxWidth()) {
                Text("El", color = MUTED, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(30.dp))
                for (c in 0 until cols) Text(ledger.label(c), color = MUTED, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
            for ((i, r) in ledger.rounds.withIndex()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = MUTED, fontSize = 13.sp, modifier = Modifier.width(30.dp))
                    for (c in 0 until cols) Text(r.getOrElse(c) { 0 }.toString(), color = TEXT, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            val totals = List(cols) { ledger.total(it) }
            val lead = if (ledger.rounds.isEmpty()) -1 else totals.indexOf(totals.min())
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFEFF4F1)).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Σ", color = PRIMARY, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.width(30.dp).padding(start = 6.dp))
                for (c in 0 until cols) {
                    Text(
                        totals[c].toString() + if (c == lead) " 👑" else "", color = if (c == lead) OK else TEXT,
                        fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                }
            }
            Text("En az ceza toplamı olan önde sayılır.", color = MUTED, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ledger.rounds.isNotEmpty()) OutlinedButton(onClick = { update(Ledger(ledger.mode, ledger.names, ledger.rounds.dropLast(1))) }, shape = RoundedCornerShape(12.dp)) { Text("Son eli sil") }
                OutlinedButton(onClick = { update(Ledger(ledger.mode, ledger.names, emptyList())) }, shape = RoundedCornerShape(12.dp)) { Text("Yeni oyun", color = BAD) }
            }
        }
    }
}

// ---------------------------------------------------------------- Paylaşım görseli

private fun DrawScope.drawTileBox(m: TextMeasurer, x: Float, y: Float, w: Float, h: Float, c: Cell) {
    val joker = c.joker
    val ink = if (c.unresolvedFake) FAKE_COLOR else INK.getOrElse(c.color) { MUTED }
    drawRoundRect(Color(0xFFFFFBEF), Offset(x, y), Size(w, h), CornerRadius(10f))
    drawRoundRect(if (joker) GOLD else Color(0xFFD3CAA8), Offset(x, y), Size(w, h), CornerRadius(10f), style = Stroke(if (joker) 5f else 2f))
    val label = if (c.unresolvedFake) "★" else c.number.toString()
    val tm = m.measure(label, TextStyle(color = ink, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold), density = Density(1f, 1f))
    drawText(tm, topLeft = Offset(x + (w - tm.size.width) / 2f, y + (h - tm.size.height) / 2f - 6f))
    if (!c.unresolvedFake) drawCircle(ink, 6f, Offset(x + w / 2f, y + h - 14f), style = Stroke(3f))
}

private fun DrawScope.text(m: TextMeasurer, s: String, x: Float, y: Float, size: Int, color: Color, bold: Boolean = true, center: Float? = null) {
    val tm = m.measure(s, TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), density = Density(1f, 1f))
    drawText(tm, topLeft = Offset(if (center != null) center - tm.size.width / 2f else x, y))
}

/** Sonucu 1080 genişliğinde JPEG görsele çizer. */
fun renderResultImage(a: Analysis, rules: Rules, measurer: TextMeasurer, pairMode: Boolean = false): ByteArray {
    val width = 1080
    val tw = 66f
    val th = 90f
    val gap = 8f
    val perRow = 13
    val per = a.per
    val meldH = th + 26f
    val leftList = if (pairMode) a.pairs.leftover else per.leftover
    val groups = if (pairMode) a.pairs.pairs else per.melds
    val pairsPerRow = 5
    val groupRows = if (pairMode) (groups.size + pairsPerRow - 1) / pairsPerRow else groups.size
    val groupRowH = if (pairMode) th + 12f else meldH + 12f
    val leftRows = if (leftList.isEmpty()) 0 else (leftList.size + perRow - 1) / perRow
    val height = (200 + 100 + 220 + 70 + groupRows * groupRowH + 80 + leftRows * (th + 12f) + 40 + 200 + 110).toInt()
    val bmp = ImageBitmap(width, height)
    val canvas = Canvas(bmp)
    CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, canvas, Size(width.toFloat(), height.toFloat())) {
        drawRect(Color(0xFFF1EEE5), Offset.Zero, size)
        drawRect(Brush.verticalGradient(listOf(PRIMARY_LIGHT, PRIMARY_DARK), 0f, 200f), Offset.Zero, Size(width.toFloat(), 200f))
        text(measurer, "Per Ustası", 48f, 40f, 66, Color.White)
        text(measurer, "101 Okey ıstaka sonucu", 52f, 122f, 34, Color(0xCCFFFFFF), bold = false)
        var y = 230f
        val okey = if (a.okeyKnown) "Okey: ${Tile.COLOR_NAMES[a.okeyColor]} ${a.okeyNumber}" else "Gösterge seçilmedi"
        text(measurer, "$okey   •   ${a.tileCount} taş", 48f, y, 36, TEXT)
        y += 80f
        // ceza kartları
        val perPen = per.penalty
        val pairPen = a.pairs.penaltyFinal
        val cw = (width - 48f * 2 - 24f) / 2f
        for (i in 0..1) {
            val x = 48f + i * (cw + 24f)
            val best = if (i == 0) perPen <= pairPen else pairPen < perPen
            drawRoundRect(if (best) PRIMARY else Color.White, Offset(x, y), Size(cw, 200f), CornerRadius(28f))
            text(measurer, if (i == 0) "PER" else "ÇİFT (×${rules.pairMultiplier})", 0f, y + 18f, 30, if (best) Color(0xCCFFFFFF) else MUTED, center = x + cw / 2)
            text(measurer, (if (i == 0) perPen else pairPen).toString(), 0f, y + 56f, 84, if (best) Color.White else TEXT, center = x + cw / 2)
            text(measurer, if (best) "EN DÜŞÜK CEZA" else "ceza", 0f, y + 156f, 26, if (best) GOLD else MUTED, center = x + cw / 2)
        }
        y += 240f
        text(measurer, if (pairMode) "ÇİFT ile (${a.pairs.pairCount} çift)" else "PER ile (seri / grup)", 48f, y, 40, PRIMARY)
        y += 66f
        if (pairMode) {
            val pw = 2 * tw + gap + 24f
            for ((gi, m) in groups.withIndex()) {
                val r = gi / pairsPerRow
                val col = gi % pairsPerRow
                val px0 = 52f + col * (pw + 8f)
                val py0 = y + r * groupRowH
                drawRoundRect(Color(0xFFEFF4F1), Offset(px0 - 6f, py0 - 4f), Size(pw - 6f, th + 8f), CornerRadius(14f))
                for ((i, c) in m.withIndex()) drawTileBox(measurer, px0 + i * (tw + gap), py0, tw, th, c)
            }
            y += groupRows * groupRowH
            text(measurer, if (a.pairs.canOpen) "Çiftle açılabilir ✓" else "Çiftle açılamaz (${rules.openPairs - a.pairs.pairCount} çift eksik)", 48f, y + 6f, 32, if (a.pairs.canOpen) OK else WARN)
        } else {
            for (m in groups) {
                drawRoundRect(Color(0xFFEFF4F1), Offset(40f, y), Size(width - 80f, meldH), CornerRadius(18f))
                for ((i, c) in m.withIndex()) drawTileBox(measurer, 52f + i * (tw + gap), y + 13f, tw, th, c)
                y += meldH + 12f
            }
            text(measurer, "Perlerdeki puan: ${per.points}   •   " + if (per.canOpen) "El açılabilir ✓" else "El açılamaz (${rules.openPoints - per.points} eksik)", 48f, y + 6f, 32, if (per.canOpen) OK else WARN)
        }
        y += 70f
        if (leftRows > 0) {
            text(measurer, "Elde kalan taşlar", 48f, y, 32, MUTED)
            y += 50f
            for ((i, c) in leftList.withIndex()) {
                val r = i / perRow
                val col = i % perRow
                drawTileBox(measurer, 52f + col * (tw + gap), y + r * (th + 12f), tw, th, c)
            }
            y += leftRows * (th + 12f)
        }
        y += 24f
        text(measurer, if (pairMode) "Kalan taş ${a.pairs.penaltyRaw}  →  ×${rules.pairMultiplier}  =  ceza ${a.pairs.penaltyFinal}" else "ÇİFT ile: ${a.pairs.pairCount} çift   •   kalan taş ${a.pairs.penaltyRaw}   •   ceza ${a.pairs.penaltyFinal}", 48f, y, 32, TEXT)
        y += 70f
        text(measurer, "Bitirme: " + if (pairMode) (if (a.pairs.canFinish) "Çift ile bitebilir ✓" else "Bu elle bitmez") else if (per.canFinish) "Per ile bitebilir ✓" else if (a.pairs.canFinish) "Çift ile bitebilir ✓" else "Bu elle bitmez", 48f, y, 32, if ((if (pairMode) a.pairs.canFinish else (per.canFinish || a.pairs.canFinish))) OK else MUTED)
        text(measurer, "Per Ustası ile hesaplandı", 0f, height - 70f, 30, MUTED, center = width / 2f)
    }
    val px = IntArray(width * height)
    bmp.readPixels(px)
    return encodeJpeg(px, width, height, 90)
}
