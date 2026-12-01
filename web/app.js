import { TileDetector, isComplete } from "./core/detector.js";
import { TEMPLATES } from "./core/templates.js";
import { analyze } from "./core/solver.js";
import { tileOf, fakeOkey, isValid, tileToString, defaultRules } from "./core/tile.js";

const $ = (id) => document.getElementById(id);
const INK = ["#C62828", "#E08E0B", "#1E4FA8", "#222222"];
const BOX = ["#E53935", "#FFB300", "#1E6FE0", "#111111"];
const COLOR_NAMES = ["Kırmızı", "Sarı", "Mavi", "Siyah"];
const MAX_PHOTO_SIDE = 3000;

const detector = new TileDetector(TEMPLATES);
let hand = []; // {tile, uncertain}
let indicator = loadJson("indicator", null);
let rules = Object.assign(defaultRules(), loadJson("rules", {}));
let sourceCanvas = null; // yüklenen (yönü düzeltilmiş) fotoğraf
let rotation = 0; // 90° adımları

function loadJson(key, dflt) {
  try { const v = localStorage.getItem("perustasi." + key); return v ? JSON.parse(v) : dflt; } catch { return dflt; }
}
function saveJson(key, v) {
  try { localStorage.setItem("perustasi." + key, JSON.stringify(v)); } catch { /* özel mod */ }
}
function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text !== undefined) e.textContent = text;
  return e;
}

// ---------------------------------------------------------------- taş görünümü

function tileEl(tile, opts = {}) {
  const d = el("div", "tile" + (opts.small ? " sm" : ""));
  if (tile.fake) {
    d.classList.add("fake");
    d.textContent = "★";
  } else if (isValid(tile)) {
    d.classList.add("c" + tile.color);
    d.textContent = String(tile.number);
    d.appendChild(el("span", "dot"));
  } else {
    d.classList.add("invalid");
    d.textContent = tile.number >= 1 ? String(tile.number) : "?";
  }
  if (opts.joker) d.classList.add("joker");
  if (opts.uncertain) d.classList.add("uncertain");
  return d;
}

function okeyOf(ind) {
  return tileOf(ind.color, ind.number === 13 ? 1 : ind.number + 1);
}

// ---------------------------------------------------------------- fotoğraf yükleme / tarama

async function loadFile(file) {
  if (!file) return;
  setStatus("Fotoğraf yükleniyor…");
  try {
    const bmp = await createImageBitmap(file); // EXIF yönü tarayıcı tarafından uygulanır
    const s = Math.min(1, MAX_PHOTO_SIDE / Math.max(bmp.width, bmp.height));
    const c = document.createElement("canvas");
    c.width = Math.max(1, Math.round(bmp.width * s));
    c.height = Math.max(1, Math.round(bmp.height * s));
    c.getContext("2d").drawImage(bmp, 0, 0, c.width, c.height);
    if (bmp.close) bmp.close();
    sourceCanvas = c;
    rotation = 0;
    await scan();
  } catch (e) {
    setStatus("Fotoğraf açılamadı: " + e.message);
  }
}

function rotatedCanvas() {
  if (rotation === 0) return sourceCanvas;
  const c = document.createElement("canvas");
  const swap = rotation % 2 === 1;
  c.width = swap ? sourceCanvas.height : sourceCanvas.width;
  c.height = swap ? sourceCanvas.width : sourceCanvas.height;
  const g = c.getContext("2d");
  g.translate(c.width / 2, c.height / 2);
  g.rotate((rotation * Math.PI) / 2);
  g.drawImage(sourceCanvas, -sourceCanvas.width / 2, -sourceCanvas.height / 2);
  return c;
}

function toArgb(canvas) {
  const { width: w, height: h } = canvas;
  const data = canvas.getContext("2d").getImageData(0, 0, w, h).data;
  const px = new Int32Array(w * h);
  for (let i = 0, j = 0; i < px.length; i++, j += 4) {
    px[i] = 0xff000000 | (data[j] << 16) | (data[j + 1] << 8) | data[j + 2];
  }
  return { px, w, h };
}

async function scan() {
  setBusy(true, "Taşlar taranıyor…");
  await new Promise((r) => setTimeout(r, 30)); // arayüz güncellensin
  try {
    const c = rotatedCanvas();
    const { px, w, h } = toArgb(c);
    const res = detector.detect(px, w, h);
    drawResult(res);
    hand = res.tiles.map((t) => ({
      tile: t.fake ? fakeOkey() : { color: t.color, number: t.number, fake: false },
      uncertain: !(isComplete(t) && t.confidence >= 0.5)
    }));
    const unsure = hand.filter((h2) => h2.uncertain).length;
    setBusy(false,
      res.tiles.length === 0
        ? "Taş bulunamadı. Fotoğrafı döndürmeyi veya ıstakaya daha yakından çekmeyi deneyin."
        : `${hand.length} taş bulundu` + (unsure ? `, ${unsure} tanesi için emin değilim (kesikli çerçeve).` : ".") + " Gösterge taşını seçmeyi unutmayın.");
  } catch (e) {
    setBusy(false, "Tarama başarısız: " + e.message);
  }
  refreshAll();
}

function drawResult(res) {
  const cv = $("photo");
  cv.width = res.width;
  cv.height = res.height;
  const g = cv.getContext("2d");
  const img = g.createImageData(res.width, res.height);
  const p = res.pixels;
  for (let i = 0, j = 0; i < p.length; i++, j += 4) {
    img.data[j] = (p[i] >> 16) & 255; img.data[j + 1] = (p[i] >> 8) & 255; img.data[j + 2] = p[i] & 255; img.data[j + 3] = 255;
  }
  g.putImageData(img, 0, 0);
  const stroke = Math.max(3, res.width / 260);
  g.font = `bold ${Math.round(res.width / 46)}px system-ui, sans-serif`;
  g.textAlign = "center";
  g.textBaseline = "alphabetic";
  let lastRow = 0;
  for (const t of res.tiles) lastRow = Math.max(lastRow, t.row);
  const fs = res.width / 46;
  for (const t of res.tiles) {
    const c = t.fake ? "#8E24AA" : BOX[Math.min(3, Math.max(0, t.color))];
    const ok = isComplete(t) && t.confidence >= 0.5;
    g.lineWidth = stroke;
    g.strokeStyle = c;
    g.setLineDash(ok ? [] : [stroke * 3, stroke * 2]);
    g.strokeRect(t.x, t.y, t.w, t.h);
    g.setLineDash([]);
    const txt = t.fake ? "S" : t.number >= 1 && t.number <= 13 ? String(t.number) : "?";
    const pw = g.measureText(txt).width + stroke * 4;
    const ph = fs + stroke * 2;
    const cx = t.x + t.w / 2;
    const below = t.row >= lastRow && lastRow > 0;
    let top = below ? t.y + t.h + stroke : t.y - ph - stroke;
    if (top < 0) top = t.y + stroke;
    if (top + ph > res.height) top = t.y + t.h - ph - stroke;
    g.beginPath();
    g.roundRect(cx - pw / 2, top, pw, ph, ph / 3);
    g.fillStyle = "rgba(255,255,255,.92)";
    g.fill();
    g.strokeStyle = c;
    g.stroke();
    g.fillStyle = c;
    g.fillText(txt, cx, top + ph - stroke * 1.3);
  }
  $("photoBox").hidden = false;
  $("btnRotate").hidden = false;
}

function setStatus(m) { $("status").textContent = m; }
function setBusy(busy, m) {
  setStatus(m);
  for (const id of ["btnCamera", "btnGallery", "btnRotate"]) $(id).disabled = busy;
}

// ---------------------------------------------------------------- taş seçici

let pickerState = null;
function openPicker(title, initial, allowFake, onOk, onDelete) {
  pickerState = { color: initial && isValid(initial) && !initial.fake ? initial.color : -1, number: initial && initial.number >= 1 ? initial.number : 0, fake: false };
  $("pickerTitle").textContent = title;
  $("pickFake").hidden = !allowFake;
  $("pickDelete").hidden = !onDelete;
  const colors = $("pickColors");
  colors.replaceChildren();
  COLOR_NAMES.forEach((name, i) => {
    const b = el("button", "c" + i, name);
    b.type = "button";
    b.onclick = () => { pickerState.color = i; pickerState.fake = false; paintPicker(); };
    colors.appendChild(b);
  });
  const nums = $("pickNumbers");
  nums.replaceChildren();
  for (let n = 1; n <= 13; n++) {
    const b = el("button", "", String(n));
    b.type = "button";
    b.onclick = () => { pickerState.number = n; pickerState.fake = false; paintPicker(); };
    nums.appendChild(b);
  }
  $("pickFake").onclick = () => { if (allowFake) { onOk(fakeOkey()); $("picker").close(); } };
  $("pickDelete").onclick = () => { onDelete(); $("picker").close(); };
  $("pickOk").onclick = () => {
    if (pickerState.color < 0 || pickerState.number < 1) return;
    onOk(tileOf(pickerState.color, pickerState.number));
    $("picker").close();
  };
  paintPicker();
  $("picker").showModal();
}
function paintPicker() {
  [...$("pickColors").children].forEach((b, i) => b.classList.toggle("sel", pickerState.color === i));
  [...$("pickNumbers").children].forEach((b, i) => b.classList.toggle("sel", pickerState.number === i + 1));
}

// ---------------------------------------------------------------- listeler ve sonuçlar

function refreshAll() {
  const ind = indicator;
  const holder = $("indicator");
  holder.replaceChildren();
  if (ind) {
    holder.appendChild(tileEl(ind, { small: true }));
    $("okeyText").textContent = "Okey (joker): " + tileToString(okeyOf(ind));
  } else {
    $("okeyText").textContent = "Okey: seçilmedi. Masadaki gösterge taşını seçin.";
  }
  const okey = ind ? okeyOf(ind) : null;
  $("handTitle").textContent = `Istakadaki taşlar (${hand.length})`;
  const flow = $("hand");
  flow.replaceChildren();
  for (const ht of hand) {
    const isJoker = !!okey && !ht.tile.fake && ht.tile.color === okey.color && ht.tile.number === okey.number;
    const t = tileEl(ht.tile, { joker: isJoker, uncertain: ht.uncertain });
    t.onclick = () => editTile(ht);
    flow.appendChild(t);
  }
  renderResults();
}

function editTile(ht) {
  openPicker("Taşı düzelt", ht.tile, true,
    (tile) => { ht.tile = tile; ht.uncertain = false; refreshAll(); },
    () => { hand = hand.filter((x) => x !== ht); refreshAll(); });
}

function cellEl(c) {
  const t = c.unresolvedFake ? fakeOkey() : tileOf(c.color, c.number);
  return tileEl(t, { small: true, joker: c.joker });
}
function rowOfCells(cells) {
  const d = el("div", "meld");
  for (const c of cells) d.appendChild(cellEl(c));
  return d;
}
function kv(k, v, cls) {
  const d = el("div", "kv" + (cls ? " " + cls : ""));
  d.appendChild(el("span", "", k));
  d.appendChild(el("b", "", v));
  return d;
}
function banner(msg, warn) { return el("div", "banner" + (warn ? " warn" : ""), msg); }
function card(title) { const c = el("div", "card"); c.appendChild(el("h3", "", title)); return c; }

function renderResults() {
  const box = $("results");
  box.replaceChildren();
  if (hand.length === 0) return;
  let a;
  try { a = analyze(hand.map((h) => h.tile), indicator, rules); }
  catch (e) { box.appendChild(banner("Hesaplanamadı: " + e.message, true)); return; }

  const unread = hand.filter((h) => !isValid(h.tile)).length;
  if (unread) box.appendChild(banner(`${unread} taşın rengi/sayısı okunamadı; hesaba katılmadı. Dokunup düzeltin.`, true));
  for (const w of a.warnings) box.appendChild(banner(w, true));

  const perPen = a.per.penalty, pairPen = a.pairs.penaltyFinal;
  box.appendChild(banner(`En düşük ceza: ${perPen <= pairPen ? "PER" : "ÇİFT"}  (Per: ${perPen}  •  Çift: ${pairPen})`, false));

  const per = a.per;
  const pc = card("PER ile (seri / grup)");
  if (per.melds.length === 0) pc.appendChild(el("p", "muted", "Per bulunamadı."));
  for (const m of per.melds) pc.appendChild(rowOfCells(m));
  pc.appendChild(el("hr"));
  pc.appendChild(kv("Perlerdeki toplam puan", String(per.points)));
  pc.appendChild(kv(`El açma (${rules.openPoints} puan)`, per.canOpen ? "Açılabilir ✓" : `Açılamaz (${rules.openPoints - per.points} puan eksik)`, per.canOpen ? "ok" : "warn"));
  pc.appendChild(el("div", "label", "Elde kalan taşlar"));
  pc.appendChild(per.leftover.length ? rowOfCells(per.leftover) : el("p", "ok", "Yok"));
  pc.appendChild(kv("Kalan ceza", String(per.penalty), "red"));
  pc.appendChild(kv("Bitirme", per.canFinish ? (per.leftover.length ? "Bitebilir ✓ (kalan taşı atarak)" : "Bitebilir ✓ (atacak taş yok)") : `Bitmez (${per.leftover.length} taş per dışında)`, per.canFinish ? "ok" : ""));
  if (a.perMaxOpen) {
    pc.appendChild(el("hr"));
    pc.appendChild(el("div", "label", `Alternatif: en yüksek açılış puanı = ${a.perMaxOpen.points} (kalan ceza ${a.perMaxOpen.penalty})`));
    for (const m of a.perMaxOpen.melds) pc.appendChild(rowOfCells(m));
  }
  box.appendChild(pc);

  const pr = a.pairs;
  const cc = card("ÇİFT ile");
  if (pr.pairs.length === 0) cc.appendChild(el("p", "muted", "Çift bulunamadı."));
  for (const p of pr.pairs) cc.appendChild(rowOfCells(p));
  cc.appendChild(el("hr"));
  cc.appendChild(kv("Çift sayısı", String(pr.pairCount)));
  cc.appendChild(kv(`Çiftle açma (${rules.openPairs} çift)`, pr.canOpen ? "Açılabilir ✓" : `Açılamaz (${rules.openPairs - pr.pairCount} çift eksik)`, pr.canOpen ? "ok" : "warn"));
  cc.appendChild(el("div", "label", "Elde kalan taşlar"));
  cc.appendChild(pr.leftover.length ? rowOfCells(pr.leftover) : el("p", "ok", "Yok"));
  cc.appendChild(kv("Kalan taş toplamı", String(pr.penaltyRaw)));
  cc.appendChild(kv(`Çifte gidildiği için ceza (×${rules.pairMultiplier})`, String(pr.penaltyFinal), "red"));
  cc.appendChild(kv("Bitirme", pr.canFinish ? (pr.leftover.length ? "Bitebilir ✓ (kalan taşı atarak)" : "Bitebilir ✓ (atacak taş yok)") : `Bitmez (${pr.leftover.length} taş çift dışında)`, pr.canFinish ? "ok" : ""));
  box.appendChild(cc);

  box.appendChild(el("p", "note", `Not: Joker (okey) elde kalırsa ${rules.jokerPenalty} ceza yazılır. Kuralları Ayarlar'dan değiştirebilirsiniz.`));
}

// ---------------------------------------------------------------- olaylar

$("btnCamera").onclick = () => $("inCamera").click();
$("btnGallery").onclick = () => $("inGallery").click();
for (const id of ["inCamera", "inGallery"]) {
  $(id).onchange = (e) => { const f = e.target.files[0]; e.target.value = ""; loadFile(f); };
}
$("btnRotate").onclick = async () => { if (sourceCanvas) { rotation = (rotation + 1) % 4; await scan(); } };
$("btnAdd").onclick = () => openPicker("Taş ekle", null, true, (tile) => { hand.push({ tile, uncertain: false }); refreshAll(); });
$("btnClear").onclick = () => { hand = []; refreshAll(); };
$("btnIndicator").onclick = () =>
  openPicker("Gösterge taşı", indicator, false,
    (tile) => { indicator = tile; saveJson("indicator", tile); refreshAll(); },
    indicator ? () => { indicator = null; saveJson("indicator", null); refreshAll(); } : null);

function fillRules() {
  $("rJoker").value = rules.jokerPenalty; $("rOpen").value = rules.openPoints;
  $("rPairs").value = rules.openPairs; $("rMult").value = rules.pairMultiplier;
}
$("btnSettings").onclick = () => { fillRules(); $("settings").showModal(); };
$("rReset").onclick = () => { rules = defaultRules(); fillRules(); };
$("rSave").onclick = () => {
  const num = (id, d) => { const v = parseInt($(id).value, 10); return Number.isFinite(v) && v >= 0 ? v : d; };
  rules = { jokerPenalty: num("rJoker", 101), openPoints: num("rOpen", 101), openPairs: num("rPairs", 5), pairMultiplier: Math.max(1, num("rMult", 2)) };
  saveJson("rules", rules);
  $("settings").close();
  refreshAll();
};

refreshAll();
if ("serviceWorker" in navigator && location.protocol.startsWith("http")) {
  navigator.serviceWorker.register("sw.js").catch(() => {});
}
