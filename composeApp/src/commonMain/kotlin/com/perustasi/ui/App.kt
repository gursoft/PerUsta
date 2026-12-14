package com.perustasi.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perustasi.core.Analysis
import com.perustasi.core.Cell
import com.perustasi.core.HandSolver
import com.perustasi.core.ImageOps
import com.perustasi.core.PairPlan
import com.perustasi.core.PerPlan
import com.perustasi.core.Rules
import com.perustasi.core.Tile
import com.perustasi.core.TileDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal val PRIMARY = Color(0xFF0F5A4A)
internal val PRIMARY_DARK = Color(0xFF0B4A3D)
internal val PRIMARY_LIGHT = Color(0xFF14705D)
internal val GOLD = Color(0xFFE8B04A)
internal val BG = Color(0xFFF1EEE5)
internal val TEXT = Color(0xFF1F2A27)
internal val MUTED = Color(0xFF6B7773)
internal val OK = Color(0xFF1B7A3D)
internal val WARN = Color(0xFFC25E00)
internal val BAD = Color(0xFFB3261E)
internal val INK = listOf(Color(0xFFC62828), Color(0xFFE08E0B), Color(0xFF1E4FA8), Color(0xFF222222))
internal val BOX = listOf(Color(0xFFE53935), Color(0xFFFFB300), Color(0xFF1E6FE0), Color(0xFF111111))
internal val FAKE_COLOR = Color(0xFF8E24AA)
private const val MAX_PHOTO_SIDE = 1600
private const val AI_SIDE = 1400

/** Fotoğraf (overlay) koordinatlarında taş kutusu. */
private class TileBox(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun contains(p: Offset) = p.x >= x && p.x <= x + w && p.y >= y && p.y <= y + h
}

private class HandTile(val tile: Tile, val uncertain: Boolean, val box: TileBox? = null)

/** Ekranda gösterilen (algılamanın kullandığı) fotoğraf; kutular bu görüntünün koordinatlarındadır. */
private class Overlay(val px: IntArray, val image: ImageBitmap, val w: Int, val h: Int)

private fun okeyOf(ind: Tile) = Tile(ind.color, if (ind.number == 13) 1 else ind.number + 1)

private fun tileName(t: Tile) = if (t.isValid) t.toString() else "?"

/** Orijinal fotoğrafı derece cinsinden (saat yönü +) döndürür. */
private fun rotated(img: DecodedImage, deg: Int): DecodedImage {
    var d = ((deg % 360) + 360) % 360
    var px = img.px
    var w = img.w
    var h = img.h
    while (d >= 90) {
        val r = ImageOps.rot90cw(px, w, h)
        px = r.px; w = r.w; h = r.h
        d -= 90
    }
    if (d != 0) {
        val r = ImageOps.rotateExpand(px, w, h, d * PI / 180)
        val s = ImageOps.downscale(r.px, r.w, r.h, MAX_PHOTO_SIDE)
        px = s.px; w = s.w; h = s.h
    }
    return DecodedImage(px, w, h)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App() {
    MaterialTheme(colorScheme = lightColorScheme(primary = PRIMARY, onPrimary = Color.White, background = BG, surface = Color.White)) {
        val scope = rememberCoroutineScope()
        val measurer = rememberTextMeasurer()
        val hand = remember { mutableStateListOf<HandTile>() }
        val table = remember { mutableStateListOf<Tile>() }
        var indicator by remember { mutableStateOf<Tile?>(null) }
        var rules by remember { mutableStateOf(SettingsStore.loadRules()) }
        var ai by remember { mutableStateOf(SettingsStore.loadAi()) }
        var original by remember { mutableStateOf<DecodedImage?>(null) }
        var rotDeg by remember { mutableStateOf(0) }
        var source by remember { mutableStateOf<DecodedImage?>(null) }
        var overlay by remember { mutableStateOf<Overlay?>(null) }
        var status by remember { mutableStateOf("Istaka fotoğrafı çekin veya galeriden seçin.") }
        var busy by remember { mutableStateOf(false) }
        var pickerFor by remember { mutableStateOf<PickerTarget?>(null) }
        var showSettings by remember { mutableStateOf(false) }
        var editorOpen by remember { mutableStateOf(false) }
        var drawMode by remember { mutableStateOf(false) }
        var pro by remember { mutableStateOf(ProManager.cachedPro()) }
        var tab by remember { mutableStateOf(0) }
        var sheet by remember { mutableStateOf(0) } // 0 yok, 1 öneri, 2 geçmiş, 3 defter, 4 pro sayfası
        var pendingScan by remember { mutableStateOf<DecodedImage?>(null) }
        var gateBusy by remember { mutableStateOf(false) }
        var historyPending by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) { pro = ProManager.refresh() }

        fun phoneScan(img: DecodedImage, note: String) {
            scope.launch {
                try {
                    val (res, ov) = withContext(Dispatchers.Default) {
                        val r = TileDetector().detect(img.px, img.w, img.h)
                        r to Overlay(r.pixels, argbToImageBitmap(r.pixels, r.width, r.height), r.width, r.height)
                    }
                    overlay = ov
                    hand.clear()
                    for (t in res.tiles) {
                        val ok = t.isComplete && t.confidence >= 0.5f
                        hand.add(
                            HandTile(
                                if (t.faceDown) Tile.faceDown() else if (t.fake) Tile.fakeOkey() else Tile(t.color, t.number), !ok,
                                TileBox(t.x.toFloat(), t.y.toFloat(), t.w.toFloat(), t.h.toFloat())
                            )
                        )
                    }
                    val unsure = hand.count { it.uncertain }
                    val down = hand.count { it.tile.faceDown }
                    status = note + (if (down > 0) "$down ters taş okey sayıldı. " else "") + if (hand.isEmpty()) "Taş bulunamadı. Döndürmeyi deneyin veya fotoğrafa dokunup taşları elle kutulayın."
                    else "${hand.size} taş bulundu" + (if (unsure > 0) ", $unsure tanesi için emin değilim (kesikli çerçeve)." else ".") +
                        " Eksik taşı fotoğrafa dokunup kutu çizerek ekleyin."
                } catch (e: Throwable) {
                    status = note + "Tarama başarısız: ${e.message}"
                }
                busy = false
            }
        }

        fun scan(img: DecodedImage) {
            busy = true
            val settings = ai
            val useAi = settings.aiReady
            status = if (useAi) "${settings.engine.label} ile taşlar tanınıyor…" else "Taşlar taranıyor…"
            scope.launch {
                delay(30)
                if (!useAi) { phoneScan(img, ""); return@launch }
                try {
                    val ds = withContext(Dispatchers.Default) { ImageOps.downscale(img.px, img.w, img.h, AI_SIDE) }
                    val jpeg = withContext(Dispatchers.Default) { encodeJpeg(ds.px, ds.w, ds.h, 85) }
                    val tiles = AiVision.detect(settings, jpeg)
                    val bmp = withContext(Dispatchers.Default) { argbToImageBitmap(ds.px, ds.w, ds.h) }
                    overlay = Overlay(ds.px, bmp, ds.w, ds.h)
                    hand.clear()
                    for (t in tiles) {
                        val b = t.box?.let { TileBox((it[0] * ds.w).toFloat(), (it[1] * ds.h).toFloat(), ((it[2] - it[0]) * ds.w).toFloat(), ((it[3] - it[1]) * ds.h).toFloat()) }
                        hand.add(HandTile(t.tile, !t.tile.isValid, b))
                    }
                    status = if (hand.isEmpty()) "${settings.engine.label} taş bulamadı. Fotoğrafa dokunup taşları elle kutulayın."
                    else "${settings.engine.label}: ${hand.size} taş bulundu. Yanlış olanı fotoğrafta kutusuna dokunarak düzeltin."
                    busy = false
                } catch (e: Throwable) {
                    phoneScan(img, "${settings.engine.label} hatası: ${e.message}\nTelefonla tarandı: ")
                }
            }
        }

        fun applyRotation(deg: Int) {
            val o = original ?: return
            busy = true
            status = "Döndürülüyor…"
            rotDeg = ((deg % 360) + 360) % 360
            scope.launch {
                val r = withContext(Dispatchers.Default) { rotated(o, rotDeg) }
                source = r
                scan(r)
            }
        }

        fun addBox(b: TileBox) {
            val ov = overlay ?: return
            status = "Kutudaki taş okunuyor…"
            scope.launch {
                val t = withContext(Dispatchers.Default) {
                    TileDetector().readRegion(ov.px, ov.w, ov.h, b.x.toInt(), b.y.toInt(), b.w.toInt(), b.h.toInt())
                }
                val tile = if (t.faceDown) Tile.faceDown() else if (t.fake) Tile.fakeOkey() else Tile(t.color, t.number)
                val sure = t.isComplete && t.confidence >= 0.5f
                val ht = HandTile(tile, !sure, b)
                hand.add(ht)
                if (sure) {
                    status = "Kutudan okundu: ${tileName(tile)}. Yanlışsa kutuya dokunup düzeltin."
                } else {
                    status = "Kutudaki taştan emin olamadım; lütfen seçin."
                    pickerFor = PickerTarget.Edit(ht)
                }
            }
        }

        fun tapAt(p: Offset) {
            val hit = hand.filter { it.box?.contains(p) == true }.minByOrNull { it.box!!.w * it.box.h }
            if (hit != null) pickerFor = PickerTarget.Edit(hit)
        }

        fun startScan(img: DecodedImage) {
            historyPending = true
            if (pro) scan(img) else {
                busy = false
                status = "Analiz için kısa bir reklam izlenecek."
                pendingScan = img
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
                    original = img
                    rotDeg = 0
                    source = img
                    startScan(img)
                }
            }
        }

        val okey = indicator?.let { okeyOf(it) }
        val tiles = hand.map { it.tile.resolve(okey) }
        val tilesKey = hand.joinToString(",") { "${it.tile.color}.${it.tile.number}.${it.tile.fake}" } + "|" + (indicator?.let { "${it.color}.${it.number}" } ?: "") + "|$rules"
        val analysis: Analysis? = remember(tilesKey) {
            if (tiles.isEmpty()) null else try { HandSolver.analyze(tiles, indicator, rules) } catch (e: Throwable) { null }
        }

        LaunchedEffect(busy) {
            if (!busy && historyPending && hand.isNotEmpty()) {
                historyPending = false
                if (pro && ProManager.storeAvailable) {
                    val an = analysis
                    HistoryStore.add(HistoryEntry(nowMillis(), indicator, tiles, an?.per?.penalty ?: 0, an?.pairs?.penaltyFinal ?: 0))
                }
            }
        }

        fun requirePro(block: () -> Unit) { if (pro) block() else sheet = 4 }

        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().background(BG).safeDrawingPadding().padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Üst çubuk
                Row(
                    Modifier.fillMaxWidth().shadow(4.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(PRIMARY_LIGHT, PRIMARY_DARK))).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Logo(34.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Per Ustası", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    if (pro && ProManager.storeAvailable) {
                        Spacer(Modifier.width(6.dp))
                        Text("PRO", color = PRIMARY_DARK, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(GOLD).padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (ProManager.storeAvailable && !pro) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFFF6CF6B), Color(0xFFE0A02C)))).clickable { sheet = 4 },
                            contentAlignment = Alignment.Center
                        ) { Text("👑", fontSize = 18.sp) }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Color(0x26FFFFFF)).clickable { showSettings = true },
                        contentAlignment = Alignment.Center
                    ) { Text("⚙", color = Color.White, fontSize = 18.sp) }
                }

                // Fotoğraf düğmeleri + küçük resim
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { picker.camera() }, enabled = !busy, modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)
                    ) { Text("📷 Fotoğraf çek", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    OutlinedButton(
                        onClick = { picker.gallery() }, enabled = !busy, modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)
                    ) { Text("🖼 Galeriden seç", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ov = overlay
                    if (ov != null) {
                        PhotoView(
                            ov, hand.toList(), interactive = false, drawMode = false, labels = false,
                            modifier = Modifier.size(84.dp, 60.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black),
                            onTap = { drawMode = false; editorOpen = true },
                            onBox = {}
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (busy) { Box(Modifier.size(8.dp).clip(CircleShape).background(GOLD)); Spacer(Modifier.width(6.dp)) }
                            Text(
                                if (overlay == null && hand.isEmpty() && !busy) "Gösterge taşını seçin, sonra ıstaka fotoğrafı çekin." else status,
                                color = MUTED, fontSize = 11.sp, maxLines = 2, lineHeight = 13.sp
                            )
                        }
                        if (source != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("✏️ Kutu çiz", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    modifier = Modifier.clickable(enabled = !busy && overlay != null) { drawMode = true; editorOpen = true })
                                Text("↻ Döndür", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    modifier = Modifier.clickable(enabled = !busy) { applyRotation(rotDeg + 90) })
                                Text("⟳ Yeniden tara", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    modifier = Modifier.clickable(enabled = !busy) { historyPending = false; source?.let { scan(it) } })
                            }
                        }
                    }
                }

                // Gösterge taşı
                Row(
                    Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Gösterge taşı", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (indicator != null) TileChip(indicator!!, mini = true)
                    Text(
                        indicator?.let { "Okey: " + okeyOf(it) } ?: "Seçilmedi", color = TEXT, fontSize = 12.sp,
                        modifier = Modifier.weight(1f), maxLines = 1
                    )
                    Button(
                        onClick = { pickerFor = PickerTarget.Indicator }, modifier = Modifier.height(34.dp), shape = RoundedCornerShape(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PRIMARY)
                    ) { Text(if (indicator == null) "Seç" else "Değiştir", fontSize = 13.sp) }
                }

                // Seri | Çift sekmeleri
                val perPen = analysis?.per?.penalty
                val pairPen = analysis?.pairs?.penaltyFinal
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14000000)).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    for ((i, label) in listOf("Seri" to perPen, "Çift" to pairPen).withIndex()) {
                        val sel = tab == i
                        val best = perPen != null && pairPen != null && (if (i == 0) perPen <= pairPen else pairPen < perPen)
                        Row(
                            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(11.dp)).background(if (sel) PRIMARY else Color.Transparent).clickable { tab = i },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label.first, color = if (sel) Color.White else PRIMARY, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                            if (label.second != null) Text(
                                "  ${label.second}" + if (best) " ★" else "", color = if (sel) GOLD else MUTED, fontWeight = FontWeight.Bold, fontSize = 13.sp
                            )
                        }
                    }
                }

                // Pro araçları
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable
                    fun ToolChip(text: String, onClick: () -> Unit) {
                        Text(
                            (if (pro) "" else "🔒 ") + text, color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White).border(1.dp, Color(0xFFD9D2BA), RoundedCornerShape(10.dp))
                                .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    ToolChip("💡 Öneri") { requirePro { sheet = 1 } }
                    ToolChip("🎲 Sayaç") { requirePro { sheet = 1 } }
                    ToolChip("🕘 Geçmiş") { requirePro { sheet = 2 } }
                    ToolChip("📒 Defter") { requirePro { sheet = 3 } }
                    ToolChip("📤 Paylaş") {
                        requirePro {
                            val an = analysis
                            if (an == null) status = "Paylaşmak için önce bir ıstaka tarayın."
                            else try { shareJpeg(renderResultImage(an, rules, measurer, pairMode = tab == 1)) } catch (e: Throwable) { status = "Paylaşım hazırlanamadı: ${e.message}" }
                        }
                    }
                }

                // Sonuç paneli (kalan alanı doldurur; sığmazsa kendi içinde kayar)
                Column(
                    Modifier.fillMaxWidth().weight(1f).shadow(3.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .pointerInput(Unit) {
                            var dx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dx = 0f },
                                onDragEnd = { if (dx < -60f) tab = 1 else if (dx > 60f) tab = 0 },
                                onHorizontalDrag = { _, d -> dx += d }
                            )
                        }
                        .verticalScroll(rememberScrollState()).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (analysis == null) {
                        Text(
                            if (hand.isEmpty()) "Sonuçlar burada görünecek. Fotoğraf tarayın ya da aşağıdan taş ekleyin." else "Hesaplanamadı.",
                            color = MUTED, fontSize = 13.sp
                        )
                    } else {
                        val unread = tiles.count { !it.isValid }
                        if (unread > 0) Text("$unread taşın rengi/sayısı okunamadı; hesaba katılmadı. Dokunup düzeltin.", color = WARN, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        for (w in analysis.warnings) Text(w, color = WARN, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        if (tab == 0) SeriPanel(analysis.per, analysis.perMaxOpen, rules) else CiftPanel(analysis.pairs, rules)
                    }
                }

                // Istaka (en altta)
                Column(
                    Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Istakadaki taşlar (${hand.size})", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("＋ Taş ekle", color = PRIMARY, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { pickerFor = PickerTarget.Add }.padding(4.dp))
                        Text("Temizle", color = BAD, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { hand.clear() }.padding(4.dp))
                    }
                    if (hand.isEmpty()) Text("Henüz taş yok.", color = MUTED, fontSize = 12.sp)
                    FlowRow(
                        Modifier.heightIn(max = 104.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (ht in hand.toList()) {
                            val joker = ht.tile.faceDown || (okey != null && !ht.tile.fake && ht.tile.color == okey.color && ht.tile.number == okey.number)
                            TileChip(ht.tile, small = true, joker = joker, uncertain = ht.uncertain, onClick = { pickerFor = PickerTarget.Edit(ht) })
                        }
                    }
                }
            }

            val ov = overlay
            if (editorOpen && ov != null) {
                PhotoEditor(
                    ov, hand.toList(), drawMode, busy, status,
                    onDrawMode = { drawMode = it },
                    onClose = { editorOpen = false },
                    onRotate = { applyRotation(rotDeg + it) },
                    onTap = { tapAt(it) },
                    onBox = { addBox(it) }
                )
            }

            when (sheet) {
                1 -> InsightsSheet(
                    tiles, indicator, rules, table.toList(),
                    onAddTable = { pickerFor = PickerTarget.Table },
                    onRemoveTable = { if (it in table.indices) table.removeAt(it) },
                    onClose = { sheet = 0 }
                )
                2 -> HistorySheet(
                    onLoad = { e ->
                        hand.clear()
                        for (t in e.tiles) hand.add(HandTile(t, false))
                        indicator = e.indicator
                        overlay = null; source = null; original = null
                        status = "Geçmişten yüklendi."
                        sheet = 0
                    },
                    onClose = { sheet = 0 }
                )
                3 -> LedgerSheet { sheet = 0 }
                4 -> PaywallScreen(onClose = { sheet = 0 }, onUnlocked = { pro = true; sheet = 0 })
            }

            if (pendingScan != null) {
                AdGate(
                    busy = gateBusy,
                    onWatch = {
                        gateBusy = true
                        scope.launch {
                            val ok = ProManager.rewarded()
                            gateBusy = false
                            if (ok) {
                                val img = pendingScan
                                pendingScan = null
                                if (img != null) scan(img)
                            } else {
                                status = "Analiz için reklamın sonuna kadar izlenmesi gerekir."
                            }
                        }
                    },
                    onPro = { sheet = 4 },
                    onCancel = { pendingScan = null; status = "Analiz iptal edildi. Tekrar taramak için ⟳ düğmesini kullanın." }
                )
            }
        }

        pickerFor?.let { target ->
            val initial: Tile? = when (target) {
                is PickerTarget.Edit -> target.ht.tile
                PickerTarget.Indicator -> indicator
                PickerTarget.Add, PickerTarget.Table -> null
            }
            TilePickerDialog(
                title = when (target) { is PickerTarget.Edit -> "Taşı düzelt"; PickerTarget.Indicator -> "Gösterge taşı"; PickerTarget.Add -> "Taş ekle"; PickerTarget.Table -> "Masadaki taş" },
                initial = initial,
                allowFake = target !is PickerTarget.Indicator,
                onDelete = when (target) {
                    is PickerTarget.Edit -> ({ hand.remove(target.ht); pickerFor = null })
                    PickerTarget.Indicator -> if (indicator != null) ({ indicator = null; pickerFor = null }) else null
                    PickerTarget.Add, PickerTarget.Table -> null
                },
                onDismiss = { pickerFor = null },
                onOk = { tile ->
                    when (target) {
                        is PickerTarget.Edit -> { val i = hand.indexOf(target.ht); if (i >= 0) hand[i] = HandTile(tile, false, target.ht.box) }
                        PickerTarget.Indicator -> indicator = tile
                        PickerTarget.Add -> hand.add(HandTile(tile, false))
                        PickerTarget.Table -> table.add(tile)
                    }
                    pickerFor = null
                }
            )
        }
        if (showSettings) SettingsDialog(rules, ai, { showSettings = false }) { r, a ->
            rules = r
            ai = a
            SettingsStore.saveRules(r)
            SettingsStore.saveAi(a)
            showSettings = false
        }
    }
}


private sealed class PickerTarget {
    object Indicator : PickerTarget()
    object Add : PickerTarget()
    object Table : PickerTarget()
    class Edit(val ht: HandTile) : PickerTarget()
}

/**
 * Fotoğraf + taş kutuları. interactive=true iken: iki parmakla yakınlaştır/kaydır, yakınken tek parmakla kaydır,
 * drawMode'da tek parmakla kutu çiz. Dokunuşlar fotoğraf koordinatında bildirilir.
 */
@Composable
private fun PhotoView(
    ov: Overlay,
    tiles: List<HandTile>,
    interactive: Boolean,
    drawMode: Boolean,
    modifier: Modifier,
    onTap: (Offset) -> Unit,
    onBox: (TileBox) -> Unit,
    labels: Boolean = true
) {
    val measurer = rememberTextMeasurer()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(ov) { mutableFloatStateOf(1f) }
    var pan by remember(ov) { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    val tapCb = rememberUpdatedState(onTap)
    val boxCb = rememberUpdatedState(onBox)

    fun fit(): Float = if (viewSize.width == 0 || viewSize.height == 0) 1f else min(viewSize.width.toFloat() / ov.w, viewSize.height.toFloat() / ov.h)
    fun origin(z: Float, p: Offset): Offset {
        val s = fit() * z
        return Offset((viewSize.width - ov.w * s) / 2f, (viewSize.height - ov.h * s) / 2f) + p
    }
    fun clampPan(z: Float, p: Offset): Offset {
        val s = fit() * z
        val mx = max(0f, (ov.w * s - viewSize.width) / 2f)
        val my = max(0f, (ov.h * s - viewSize.height) / 2f)
        return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
    }
    fun toImage(p: Offset): Offset {
        val s = fit() * zoom
        val o = origin(zoom, pan)
        return Offset((p.x - o.x) / s, (p.y - o.y) / s)
    }

    Canvas(
        modifier.clipToBounds().onSizeChanged { viewSize = it }.pointerInput(ov, interactive, drawMode) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = down.position
                var multi = false
                var moved = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val pressed = ev.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2 && interactive) {
                        multi = true
                        moved = true
                        drag = null
                        val zc = ev.calculateZoom()
                        val pc = ev.calculatePan()
                        val cen = ev.calculateCentroid(useCurrent = true)
                        val oldZ = zoom
                        val newZ = (oldZ * zc).coerceIn(1f, 10f)
                        val oldO = origin(oldZ, pan)
                        val newO = cen - (cen - oldO) * (newZ / oldZ) + pc
                        val base = origin(newZ, Offset.Zero)
                        zoom = newZ
                        pan = clampPan(newZ, newO - base)
                        ev.changes.forEach { it.consume() }
                    } else if (!multi) {
                        val c = pressed[0]
                        if ((c.position - start).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (interactive && drawMode) {
                            if (moved) drag = start to c.position
                            c.consume()
                        } else if (interactive && moved) {
                            pan = clampPan(zoom, pan + (c.position - c.previousPosition))
                            c.consume()
                        }
                    }
                }
                val d = drag
                drag = null
                if (!multi) {
                    if (interactive && drawMode && d != null) {
                        val a = toImage(d.first)
                        val b = toImage(d.second)
                        val x0 = min(a.x, b.x).coerceIn(0f, ov.w.toFloat())
                        val y0 = min(a.y, b.y).coerceIn(0f, ov.h.toFloat())
                        val x1 = max(a.x, b.x).coerceIn(0f, ov.w.toFloat())
                        val y1 = max(a.y, b.y).coerceIn(0f, ov.h.toFloat())
                        if (x1 - x0 >= 8f && y1 - y0 >= 8f) boxCb.value(TileBox(x0, y0, x1 - x0, y1 - y0))
                    } else if (!moved) {
                        tapCb.value(toImage(start))
                    }
                }
            }
        }
    ) {
        val s = fit() * zoom
        val o = origin(zoom, pan)
        drawImage(
            ov.image,
            dstOffset = IntOffset(o.x.toInt(), o.y.toInt()),
            dstSize = IntSize((ov.w * s).toInt(), (ov.h * s).toInt())
        )
        val stroke = 2.dp.toPx()
        val boxes = tiles.mapNotNull { t -> t.box?.let { t to it } }
        val midY = if (boxes.isEmpty()) 0f else boxes.map { it.second.y + it.second.h / 2 }.sorted()[boxes.size / 2]
        val fs = 11.sp
        for ((t, b) in boxes) {
            val c = when {
                t.tile.fake -> FAKE_COLOR
                t.tile.faceDown -> GOLD
                t.tile.color in 0..3 -> BOX[t.tile.color]
                else -> BOX[3]
            }
            val tl = Offset(o.x + b.x * s, o.y + b.y * s)
            val sz = Size(b.w * s, b.h * s)
            drawRoundRect(
                c, tl, sz, CornerRadius(stroke * 1.5f),
                style = Stroke(stroke, pathEffect = if (t.uncertain) PathEffect.dashPathEffect(floatArrayOf(stroke * 3, stroke * 2)) else null)
            )
            if (labels) {
            val txt = if (t.tile.fake) "S" else if (t.tile.faceDown) "O" else if (t.tile.number in 1..13) t.tile.number.toString() else "?"
            val m = measurer.measure(txt, TextStyle(color = c, fontSize = fs, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
            val pw = m.size.width + stroke * 4
            val ph = m.size.height + stroke
            val cx = tl.x + sz.width / 2
            val below = b.y + b.h / 2 > midY + b.h * 0.3f
            var top = if (below) tl.y + sz.height + stroke else tl.y - ph - stroke
            if (top < 0) top = tl.y + stroke
            if (top + ph > size.height) top = tl.y + sz.height - ph - stroke
            drawRoundRect(Color(0xEBFFFFFF), Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(ph / 3))
            drawRoundRect(c, Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(ph / 3), style = Stroke(stroke / 1.5f))
            drawText(m, topLeft = Offset(cx - m.size.width / 2f, top + (ph - m.size.height) / 2f))
            }
        }
        drag?.let { (a, b) ->
            val tl = Offset(min(a.x, b.x), min(a.y, b.y))
            val sz = Size(abs(a.x - b.x), abs(a.y - b.y))
            drawRect(Color(0x33E8B04A), tl, sz)
            drawRect(GOLD, tl, sz, style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 3, stroke * 2))))
        }
    }
}

@Composable
private fun PhotoEditor(
    ov: Overlay,
    tiles: List<HandTile>,
    drawMode: Boolean,
    busy: Boolean,
    status: String,
    onDrawMode: (Boolean) -> Unit,
    onClose: () -> Unit,
    onRotate: (Int) -> Unit,
    onTap: (Offset) -> Unit,
    onBox: (TileBox) -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0E1412)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .safeDrawingPadding().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onClose, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A3431))) { Text("✕ Kapat") }
            Spacer(Modifier.weight(1f))
            ModeChip("✋ Gezin", !drawMode) { onDrawMode(false) }
            ModeChip("✏️ Kutu çiz", drawMode) { onDrawMode(true) }
        }
        Text(
            if (drawMode) "Bulunamayan taşın üzerine tek parmakla kutu çizin; taş otomatik okunur. İki parmakla yakınlaştırıp kaydırın."
            else "İki parmakla yakınlaştırın, parmakla kaydırın. Yanlış okunan taşın kutusuna dokunup düzeltin.",
            color = Color(0xCCFFFFFF), fontSize = 13.sp
        )
        PhotoView(
            ov, tiles, interactive = true, drawMode = drawMode,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.Black),
            onTap = onTap, onBox = onBox
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((label, deg) in listOf("↺ 90°" to -90, "↺ 15°" to -15, "↻ 15°" to 15, "↻ 90°" to 90)) {
                OutlinedButton(
                    onClick = { onRotate(deg) }, enabled = !busy, shape = RoundedCornerShape(10.dp),
                    contentPadding = ButtonDefaults.TextButtonContentPadding, modifier = Modifier.weight(1f)
                ) { Text(label, color = if (busy) Color(0x66FFFFFF) else Color.White, fontSize = 13.sp) }
            }
        }
        Text((if (busy) "⏳ " else "") + status + "  (${tiles.size} taş)", color = Color(0xB3FFFFFF), fontSize = 12.sp)
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (selected) PRIMARY_DARK else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) GOLD else Color(0xFF2A3431))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 9.dp)
    )
}

@Composable
internal fun TileChip(tile: Tile, small: Boolean = false, joker: Boolean = false, uncertain: Boolean = false, mini: Boolean = false, onClick: (() -> Unit)? = null) {
    val w = if (mini) 25.dp else if (small) 32.dp else 44.dp
    val h = if (mini) 35.dp else if (small) 44.dp else 60.dp
    val valid = tile.fake || tile.faceDown || (tile.color in 0..3 && tile.number in 1..13)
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
        val label = if (tile.fake) "★" else if (tile.faceDown) "O" else if (tile.number >= 1) tile.number.toString() else "?"
        val col = if (tile.fake) FAKE_COLOR else if (tile.faceDown) GOLD else if (valid) INK[tile.color] else MUTED
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = col, fontWeight = FontWeight.ExtraBold, fontSize = if (mini) 12.sp else if (small) 15.sp else 20.sp)
            if (valid && !tile.fake && !tile.faceDown) Box(Modifier.size(if (mini) 4.dp else if (small) 5.dp else 7.dp).border(1.5.dp, col, CircleShape))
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
internal fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) { content() }
}

@Composable
internal fun SectionTitle(text: String, color: Color = PRIMARY) {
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
private fun MiniStat(label: String, value: String, color: Color = TEXT, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFF3F6F4)).padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
        Text(label, color = MUTED, fontSize = 10.sp, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeldGroups(groups: List<List<Cell>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (g in groups) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFEFF4F1)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) { for (c in g) TileChip(c.toTile(), mini = true, joker = c.joker) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeftoverLine(cells: List<Cell>) {
    Text("Elde kalan", color = MUTED, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    if (cells.isEmpty()) Text("Yok ✓", color = OK, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (c in cells) TileChip(c.toTile(), mini = true, joker = c.joker)
    }
}

private fun finishText(can: Boolean, leftover: Int) = if (can) "Bitebilir ✓" else "Bitmez ($leftover)"

@Composable
private fun SeriPanel(per: PerPlan, alt: PerPlan?, rules: Rules) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        MiniStat("kalan ceza", per.penalty.toString(), BAD, Modifier.weight(1f))
        MiniStat("per puanı", per.points.toString(), TEXT, Modifier.weight(1f))
        MiniStat("el açma", if (per.canOpen) "Açılır ✓" else "-${rules.openPoints - per.points}", if (per.canOpen) OK else WARN, Modifier.weight(1f))
        MiniStat("bitirme", finishText(per.canFinish, per.leftover.size), if (per.canFinish) OK else TEXT, Modifier.weight(1f))
    }
    if (per.melds.isEmpty()) Text("Per bulunamadı.", color = MUTED, fontSize = 13.sp) else MeldGroups(per.melds)
    LeftoverLine(per.leftover)
    if (alt != null && alt.points != per.points) {
        Text("Alternatif (en yüksek açılış ${alt.points} puan, ceza ${alt.penalty})", color = MUTED, fontSize = 11.sp)
        MeldGroups(alt.melds)
    }
    Text("Joker elde kalırsa ${rules.jokerPenalty} ceza. Kurallar Ayarlar'da.", color = MUTED, fontSize = 10.sp)
}

@Composable
private fun CiftPanel(pr: PairPlan, rules: Rules) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        MiniStat("ceza (×${rules.pairMultiplier})", pr.penaltyFinal.toString(), BAD, Modifier.weight(1f))
        MiniStat("çift sayısı", pr.pairCount.toString(), TEXT, Modifier.weight(1f))
        MiniStat("çiftle açma", if (pr.canOpen) "Açılır ✓" else "-${rules.openPairs - pr.pairCount}", if (pr.canOpen) OK else WARN, Modifier.weight(1f))
        MiniStat("bitirme", finishText(pr.canFinish, pr.leftover.size), if (pr.canFinish) OK else TEXT, Modifier.weight(1f))
    }
    if (pr.pairs.isEmpty()) Text("Çift bulunamadı.", color = MUTED, fontSize = 13.sp) else MeldGroups(pr.pairs)
    LeftoverLine(pr.leftover)
    Text("Kalan taş toplamı ${pr.penaltyRaw} → çifte gidildiği için ×${rules.pairMultiplier} = ${pr.penaltyFinal}", color = MUTED, fontSize = 11.sp)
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
                if (allowFake) OutlinedButton(onClick = { onOk(Tile.faceDown()) }) { Text("O Ters taş (okey sayılır)") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Taşı sil", color = BAD) }
            }
        },
        confirmButton = { TextButton(onClick = { if (color >= 0 && number >= 1) onOk(Tile(color, number)) }) { Text("Tamam") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(rules: Rules, ai: AiSettings, onDismiss: () -> Unit, onSave: (Rules, AiSettings) -> Unit) {
    var joker by remember { mutableStateOf(rules.jokerPenalty.toString()) }
    var open by remember { mutableStateOf(rules.openPoints.toString()) }
    var pairs by remember { mutableStateOf(rules.openPairs.toString()) }
    var mult by remember { mutableStateOf(rules.pairMultiplier.toString()) }
    var engine by remember { mutableStateOf(ai.engine) }
    var gKey by remember { mutableStateOf(ai.geminiKey) }
    var gModel by remember { mutableStateOf(ai.geminiModel) }
    var cKey by remember { mutableStateOf(ai.claudeKey) }
    var cModel by remember { mutableStateOf(ai.claudeModel) }
    var oKey by remember { mutableStateOf(ai.openaiKey) }
    var oModel by remember { mutableStateOf(ai.openaiModel) }
    var showKeys by remember { mutableStateOf(false) }
    val vt = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ayarlar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Taş tanıma", fontWeight = FontWeight.Bold, color = PRIMARY)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (e in Engine.entries) {
                        Text(
                            e.label, color = if (engine == e) Color.White else TEXT, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (engine == e) PRIMARY else Color(0xFFE6E2D3))
                                .clickable { engine = e }.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                Text(
                    when (engine) {
                        Engine.PHONE -> "Fotoğraf telefonda işlenir, internet gerekmez."
                        else -> "Fotoğraf ${engine.label} servisine gönderilir (internet ve API anahtarı gerekir, ücretlendirilebilir). Hata olursa telefonla taranır."
                    },
                    color = MUTED, fontSize = 12.sp
                )
                when (engine) {
                    Engine.PHONE -> {}
                    Engine.GEMINI -> {
                        OutlinedTextField(gKey, { gKey = it }, label = { Text("Gemini API anahtarı") }, singleLine = true, visualTransformation = vt)
                        OutlinedTextField(gModel, { gModel = it }, label = { Text("Gemini modeli") }, singleLine = true)
                    }
                    Engine.CLAUDE -> {
                        OutlinedTextField(cKey, { cKey = it }, label = { Text("Claude API anahtarı") }, singleLine = true, visualTransformation = vt)
                        OutlinedTextField(cModel, { cModel = it }, label = { Text("Claude modeli") }, singleLine = true)
                    }
                    Engine.OPENAI -> {
                        OutlinedTextField(oKey, { oKey = it }, label = { Text("OpenAI (ChatGPT) API anahtarı") }, singleLine = true, visualTransformation = vt)
                        OutlinedTextField(oModel, { oModel = it }, label = { Text("OpenAI modeli") }, singleLine = true)
                    }
                }
                if (engine != Engine.PHONE) {
                    TextButton(onClick = { showKeys = !showKeys }) { Text(if (showKeys) "Anahtarı gizle" else "Anahtarı göster") }
                }
                Spacer(Modifier.height(4.dp))
                Text("Kurallar", fontWeight = FontWeight.Bold, color = PRIMARY)
                OutlinedTextField(joker, { joker = it }, label = { Text("Elde kalan joker cezası") }, singleLine = true)
                OutlinedTextField(open, { open = it }, label = { Text("El açma puanı") }, singleLine = true)
                OutlinedTextField(pairs, { pairs = it }, label = { Text("Çiftle açma (çift sayısı)") }, singleLine = true)
                OutlinedTextField(mult, { mult = it }, label = { Text("Çift ceza çarpanı") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = Rules()
                val r = Rules(
                    joker.toIntOrNull()?.takeIf { it >= 0 } ?: d.jokerPenalty,
                    open.toIntOrNull()?.takeIf { it >= 0 } ?: d.openPoints,
                    pairs.toIntOrNull()?.takeIf { it >= 0 } ?: d.openPairs,
                    max(1, mult.toIntOrNull() ?: d.pairMultiplier)
                )
                val da = AiSettings()
                val a = AiSettings(
                    engine,
                    gKey.trim(), gModel.trim().ifEmpty { da.geminiModel },
                    cKey.trim(), cModel.trim().ifEmpty { da.claudeModel },
                    oKey.trim(), oModel.trim().ifEmpty { da.openaiModel }
                )
                onSave(r, a)
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
