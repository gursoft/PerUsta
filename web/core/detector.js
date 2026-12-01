// Fotoğraftaki okey taşlarını klasik görüntü işleme ile bulur ve okur (yapay zeka yok).
// Yöntem: taş yüzü (fildişi: düşük doygunluk, parlak) maskelenir; yüzün İÇİNDE kalan kapalı
// koyu/renkli lekeler rakamlardır. Rakam yüksekliğinin baskın boyutu bulunur, bitişik lekeler
// (10, 11, 12, 13) gruplanır, her grup rakam şablonlarıyla okunur, renk HSV ile bulunur.
import { glyphFeatures, countHoles, looksLikeOne, classify } from "./glyph.js";
import { downscale, rotate } from "./imageops.js";
import { RED, YELLOW, BLUE, BLACK } from "./tile.js";

const MAX_SIDE = 1400;
const f32 = Math.fround;

function blobCx(b) { return Math.trunc((b.x0 + b.x1) / 2); }
function blobCy(b) { return Math.trunc((b.y0 + b.y1) / 2); }
function blobW(b) { return b.x1 - b.x0 + 1; }
function blobH(b) { return b.y1 - b.y0 + 1; }

function newGroup() {
  return { blobs: [], x0: Infinity, y0: Infinity, x1: -1, y1: -1 };
}
function groupAdd(g, b) {
  g.blobs.push(b);
  g.x0 = Math.min(g.x0, b.x0); g.y0 = Math.min(g.y0, b.y0);
  g.x1 = Math.max(g.x1, b.x1); g.y1 = Math.max(g.y1, b.y1);
}
const gCx = (g) => Math.trunc((g.x0 + g.x1) / 2);
const gCy = (g) => Math.trunc((g.y0 + g.y1) / 2);
const gW = (g) => g.x1 - g.x0 + 1;
const gH = (g) => g.y1 - g.y0 + 1;

function newTile() {
  return { color: -1, number: 0, fake: false, confidence: 0, x: 0, y: 0, w: 0, h: 0, row: 0, cSat: 0, cMx: 0, blueHue: false };
}
export function isComplete(t) {
  return t.fake || (t.color >= 0 && t.number >= 1);
}

export class TileDetector {
  /** templates: [rakam 0..9][yazı tipi] = {grid, holes, aspect} */
  constructor(templates) {
    this.templates = templates;
  }

  /** argb: Int32Array (0xAARRGGBB), w*h. */
  detect(argb, w, h) {
    let { px: img, w: iw, h: ih } = downscale(argb, w, h, MAX_SIDE);
    let applied = 0;
    let sc = this.analyzeScene(img, iw, ih);
    if (Math.abs(sc.angle) > (1.0 * Math.PI) / 180 && sc.groups.length >= 4) {
      const a = sc.angle;
      let cand = rotate(img, iw, ih, -a);
      let s2 = this.analyzeScene(cand, iw, ih);
      if (s2.groups.length >= 0.75 * sc.groups.length && Math.abs(s2.angle) < Math.abs(a)) {
        sc = s2; img = cand; applied = a;
      } else {
        cand = rotate(img, iw, ih, a);
        s2 = this.analyzeScene(cand, iw, ih);
        if (s2.groups.length >= 0.75 * sc.groups.length && Math.abs(s2.angle) < Math.abs(a)) {
          sc = s2; img = cand; applied = -a;
        }
      }
    }
    const res = { pixels: sc.img, width: iw, height: ih, levelAngleDeg: (applied * 180) / Math.PI, tiles: [] };
    if (sc.groups.length === 0) return res;
    filterGroups(sc);
    if (sc.groups.length === 0) return res;

    const tileW = estimatePitch(sc);
    const tileH = tileW / 0.72;
    for (const g of sc.groups) {
      const t = this.readGroup(sc, g);
      t.w = Math.round(tileW);
      t.h = Math.round(tileH);
      t.x = Math.round(gCx(g) - tileW / 2);
      t.y = Math.round(g.y0 - 0.2 * tileH);
      res.tiles.push(t);
    }
    assignRows(res.tiles);
    fixBlackBlue(res.tiles);
    return res;
  }

  analyzeScene(px, w, h) {
    const sc = { img: px, w, h, hd: 0, groups: [], angle: 0 };
    const n = w * h;
    const sat = new Float32Array(n);
    const val = new Float32Array(n);
    const vhist = new Int32Array(256);
    for (let i = 0; i < n; i++) {
      const p = px[i];
      const r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
      const mx = Math.max(r, g, b), mn = Math.min(r, g, b);
      val[i] = mx / 255;
      sat[i] = mx === 0 ? 0 : (mx - mn) / mx;
      vhist[mx]++;
    }
    let acc = 0, p95 = 255;
    for (let i = 0; i < 256; i++) {
      acc += vhist[i];
      if (acc >= 0.95 * n) { p95 = i; break; }
    }
    const vTop = f32(Math.max(0.3, p95 / 255));
    const shist = new Int32Array(101);
    let cnt = 0;
    for (let i = 0; i < n; i++) {
      if (val[i] >= f32(0.75 * vTop) && sat[i] < f32(0.45)) {
        shist[Math.trunc(sat[i] * 100)]++;
        cnt++;
      }
    }
    let sIvory = f32(0.1);
    if (cnt > 0) {
      let a2 = 0;
      for (let i = 0; i <= 100; i++) {
        a2 += shist[i];
        if (a2 >= Math.trunc(cnt / 2)) { sIvory = f32(i / 100); break; }
      }
    }
    const sThr = f32(Math.max(0.28, Math.min(0.42, sIvory + 0.2)));
    const vThr = f32(0.5 * vTop);

    const mask = new Uint8Array(n);
    for (let i = 0; i < n; i++) mask[i] = sat[i] < sThr && val[i] > vThr ? 1 : 0;

    // dışarıdan erişilebilen maske-dışı pikseller
    const outside = new Uint8Array(n);
    const queue = new Int32Array(n);
    let qh = 0, qt = 0;
    for (let x = 0; x < w; x++) {
      if (mask[x] === 0 && outside[x] === 0) { outside[x] = 1; queue[qt++] = x; }
      const b = (h - 1) * w + x;
      if (mask[b] === 0 && outside[b] === 0) { outside[b] = 1; queue[qt++] = b; }
    }
    for (let y = 0; y < h; y++) {
      const l = y * w, r = y * w + w - 1;
      if (mask[l] === 0 && outside[l] === 0) { outside[l] = 1; queue[qt++] = l; }
      if (mask[r] === 0 && outside[r] === 0) { outside[r] = 1; queue[qt++] = r; }
    }
    while (qh < qt) {
      const p = queue[qh++];
      const x = p % w, y = Math.trunc(p / w);
      if (x > 0 && mask[p - 1] === 0 && outside[p - 1] === 0) { outside[p - 1] = 1; queue[qt++] = p - 1; }
      if (x < w - 1 && mask[p + 1] === 0 && outside[p + 1] === 0) { outside[p + 1] = 1; queue[qt++] = p + 1; }
      if (y > 0 && mask[p - w] === 0 && outside[p - w] === 0) { outside[p - w] = 1; queue[qt++] = p - w; }
      if (y < h - 1 && mask[p + w] === 0 && outside[p + w] === 0) { outside[p + w] = 1; queue[qt++] = p + w; }
    }

    // kapalı + güçlü mürekkep
    const ink = new Uint8Array(n);
    const maxAreaPale = Math.trunc(0.01 * n);
    const fvh = new Int32Array(256);
    const fsh = new Int32Array(101);
    let fc = 0;
    for (let y = 2; y < h - 2; y += 2) {
      for (let x = 2; x < w - 2; x += 2) {
        const i = y * w + x;
        if (mask[i] === 1 && ((mask[i - 2] === 0 && outside[i - 2] === 0) || (mask[i + 2] === 0 && outside[i + 2] === 0) ||
            (mask[i - 2 * w] === 0 && outside[i - 2 * w] === 0) || (mask[i + 2 * w] === 0 && outside[i + 2 * w] === 0))) {
          fvh[Math.trunc(val[i] * 255)]++;
          fsh[Math.trunc(sat[i] * 100)]++;
          fc++;
        }
      }
    }
    let vFace = vTop, sFace = sIvory;
    if (fc >= 50) {
      let a3 = 0;
      for (let i = 0; i < 256; i++) { a3 += fvh[i]; if (a3 >= Math.trunc(fc / 2)) { vFace = f32(i / 255); break; } }
      a3 = 0;
      for (let i = 0; i <= 100; i++) { a3 += fsh[i]; if (a3 >= Math.trunc(fc / 2)) { sFace = f32(i / 100); break; } }
    }
    const vInk2 = f32(f32(0.72) * vFace);
    const sInk2 = f32(sFace + f32(0.22));
    for (let i = 0; i < n; i++) {
      if (mask[i] === 0 && outside[i] === 0) {
        if (val[i] < vInk2 || sat[i] > sInk2) ink[i] = 1;
      }
    }

    // soluk rakamlar: içinde hiç güçlü piksel olmayan kapalı boşlukları bütünüyle mürekkep say
    {
      const comp = new Uint8Array(n);
      for (let s0 = 0; s0 < n; s0++) {
        if (mask[s0] !== 0 || outside[s0] !== 0 || comp[s0] !== 0) continue;
        let qh2 = 0, qt2 = 0;
        queue[qt2++] = s0;
        comp[s0] = 1;
        let hasInk = false;
        while (qh2 < qt2) {
          const p = queue[qh2++];
          if (ink[p] !== 0) hasInk = true;
          const x = p % w, y = Math.trunc(p / w);
          for (let dy = -1; dy <= 1; dy++) {
            const yy = y + dy;
            if (yy < 0 || yy >= h) continue;
            for (let dx = -1; dx <= 1; dx++) {
              const xx = x + dx;
              if (xx < 0 || xx >= w) continue;
              const q = yy * w + xx;
              if (mask[q] === 0 && outside[q] === 0 && comp[q] === 0) { comp[q] = 1; queue[qt2++] = q; }
            }
          }
        }
        if (!hasInk && qt2 >= 20 && qt2 <= maxAreaPale) {
          for (let k = 0; k < qt2; k++) ink[queue[k]] = 1;
        }
      }
    }

    // mürekkep bileşenleri (8-komşu)
    const lab = new Uint8Array(n);
    const blobs = [];
    const maxArea = Math.trunc(0.02 * n);
    for (let s0 = 0; s0 < n; s0++) {
      if (ink[s0] === 0 || lab[s0] !== 0) continue;
      qh = 0; qt = 0;
      queue[qt++] = s0;
      lab[s0] = 1;
      let minx = w, miny = h, maxx = 0, maxy = 0;
      while (qh < qt) {
        const p = queue[qh++];
        const x = p % w, y = Math.trunc(p / w);
        if (x < minx) minx = x;
        if (x > maxx) maxx = x;
        if (y < miny) miny = y;
        if (y > maxy) maxy = y;
        for (let dy = -1; dy <= 1; dy++) {
          const yy = y + dy;
          if (yy < 0 || yy >= h) continue;
          for (let dx = -1; dx <= 1; dx++) {
            const xx = x + dx;
            if (xx < 0 || xx >= w || (dx === 0 && dy === 0)) continue;
            const q = yy * w + xx;
            if (ink[q] !== 0 && lab[q] === 0) { lab[q] = 1; queue[qt++] = q; }
          }
        }
      }
      if (qt >= 20 && qt <= maxArea) {
        blobs.push({ x0: minx, y0: miny, x1: maxx, y1: maxy, area: qt, pix: queue.slice(0, qt) });
      }
    }

    // baskın rakam yüksekliği
    const cand = [];
    for (const b of blobs) {
      const asp = blobW(b) / blobH(b);
      if (blobH(b) >= 9 && blobH(b) <= 0.25 * h && asp >= 0.08 && asp <= 1.3) cand.push(b);
    }
    if (cand.length < 3) return sc;
    const best = new Array(cand.length);
    let maxCount = 0;
    for (let i = 0; i < cand.length; i++) {
      const hi = blobH(cand[i]);
      let c = 0;
      for (const o of cand) if (Math.abs(blobH(o) - hi) <= 0.18 * hi) c++;
      best[i] = c;
      maxCount = Math.max(maxCount, c);
    }
    const minCount = Math.max(5, Math.trunc(0.5 * maxCount));
    let hd = 0;
    for (let i = 0; i < cand.length; i++) {
      if (best[i] >= minCount && blobH(cand[i]) > hd) {
        const hi = blobH(cand[i]);
        const hs = [];
        for (const o of cand) if (Math.abs(blobH(o) - hi) <= 0.18 * hi) hs.push(blobH(o));
        hs.sort((a, b) => a - b);
        hd = hs[Math.trunc(hs.length / 2)];
      }
    }
    if (hd <= 0) return sc;
    sc.hd = hd;

    const digits = [];
    for (const b of blobs) {
      const bh = blobH(b);
      const asp = blobW(b) / blobH(b);
      if (bh >= 0.8 * hd && bh <= 1.25 * hd && asp <= 1.3) digits.push(b);
      else if (bh > 1.25 * hd && bh <= 1.9 * hd && asp > 0.8 && asp < 1.3) digits.push(b);
      else if (bh >= 0.4 * hd && bh < 0.8 * hd) digits.push(b);
    }
    const kept = [];
    for (const b of digits) if (blobH(b) >= 0.8 * hd) kept.push(b);
    const small = digits.filter((b) => blobH(b) < 0.8 * hd);
    for (const s of small) {
      for (const k of kept) {
        if (blobH(k) > 1.25 * hd && blobCx(s) >= k.x0 && blobCx(s) <= k.x1 && blobCy(s) >= k.y0 && blobCy(s) <= k.y1) {
          kept.push(s);
          break;
        }
      }
    }

    // gruplama: yatay çakışma ya da küçük aralık, aynı satır
    const m = kept.length;
    const parent = new Array(m);
    for (let i = 0; i < m; i++) parent[i] = i;
    for (let i = 0; i < m; i++) {
      for (let j = i + 1; j < m; j++) {
        const a = kept[i], b = kept[j];
        const gap = Math.max(a.x0, b.x0) - Math.min(a.x1, b.x1) - 1;
        const overlapX = gap < 0;
        const close = gap < 0.4 * hd;
        const sameRow = Math.abs(blobCy(a) - blobCy(b)) < 0.5 * hd;
        if ((overlapX && Math.abs(blobCy(a) - blobCy(b)) < 1.2 * hd) || (close && sameRow)) union(parent, i, j);
      }
    }
    const groups = [];
    const gi = new Array(m).fill(-1);
    for (let i = 0; i < m; i++) {
      const r = find(parent, i);
      if (gi[r] < 0) { gi[r] = groups.length; groups.push(newGroup()); }
      groupAdd(groups[gi[r]], kept[i]);
    }
    for (const g of groups) {
      if (gH(g) >= 0.8 * hd && gH(g) <= 2.0 * hd && gW(g) <= 2.8 * hd) sc.groups.push(g);
    }
    sc.angle = estimateAngle(sc);
    return sc;
  }

  readGroup(sc, g) {
    const t = newTile();
    const w = sc.w;
    const blobs = g.blobs.slice();
    let bigs = blobs.filter((b) => blobH(b) >= 0.8 * sc.hd);
    if (bigs.length === 0) { t.confidence = 0; return t; }

    // büyük (sahte okey) simge: tek bileşik grup, sığ ve geniş
    const gAsp = gW(g) / gH(g);
    if ((gH(g) > 1.25 * sc.hd && gAsp > 0.8) || (bigs.length === 1 && g.blobs.length > 1 && gAsp > 0.8)) {
      const all = pieceOf(blobs, w);
      if (countHoles(all.mask, all.w, all.h) >= 1) {
        t.fake = true;
        t.confidence = 0.6;
        applyColor(t, colorOf(sc.img, all.pix));
        return t;
      }
    }

    bigs.sort((a, b) => a.x0 - b.x0);
    if (bigs.length > 2) {
      bigs.sort((a, b) => b.area - a.area);
      bigs = bigs.slice(0, 2);
      bigs.sort((a, b) => a.x0 - b.x0);
    }
    let pieces = bigs.map((b) => pieceOf([b], w));

    if (pieces.length === 1) {
      const p = pieces[0];
      const asp = p.w / p.h;
      if (asp > 0.92) {
        const cut = ringLike(p) ? -1 : findValley(p);
        if (cut < 0) {
          t.fake = true;
          t.confidence = 0.6;
          applyColor(t, colorOf(sc.img, p.pix));
          return t;
        }
        const two = splitPiece(p, cut, w);
        if (two === null) {
          t.fake = true;
          t.confidence = 0.4;
          return t;
        }
        pieces = two;
      }
    }

    const allPix = [];
    for (const p of pieces) for (const idx of p.pix) allPix.push(idx);
    applyColor(t, colorOf(sc.img, allPix));

    if (pieces.length === 1) {
      const f = glyphFeatures(pieces[0].mask, pieces[0].w, pieces[0].h);
      if (looksLikeOne(f)) { t.number = 1; t.confidence = 0.9; return t; }
      const m = classify(f, 0x3fe, this.templates);
      t.number = m.digit;
      t.confidence = conf(m);
      return t;
    }
    const f1 = glyphFeatures(pieces[0].mask, pieces[0].w, pieces[0].h);
    const f2 = glyphFeatures(pieces[1].mask, pieces[1].w, pieces[1].h);
    const c1 = f1.aspect < 0.6 ? 1.0 : 0.35;
    let d2, c2;
    if (looksLikeOne(f2)) { d2 = 1; c2 = 0.9; }
    else {
      const m = classify(f2, 0xf, this.templates);
      d2 = m.digit;
      c2 = conf(m);
    }
    t.number = 10 + d2;
    t.confidence = Math.min(c1, c2);
    return t;
  }
}

function applyColor(t, c) {
  t.color = c.color; t.cSat = c.sat; t.cMx = c.mx; t.blueHue = c.blue;
}

function conf(m) {
  if (m.digit < 0) return 0;
  let c = 1.0 - m.dist / 0.12;
  const margin = (m.second - m.dist) / 0.05;
  c = Math.min(c, 0.5 + 0.5 * Math.min(1.0, margin));
  return Math.max(0, Math.min(1, c));
}

function areaOf(g) {
  let a = 0;
  for (const b of g.blobs) a += b.area;
  return a;
}

// Vida deliği, ahşap gölgesi gibi sahte grupları eler: çakışanlardan büyüğü kalır, yalnız satırlar atılır.
function filterGroups(sc) {
  const w = estimatePitch(sc);
  const sorted = sc.groups.slice().sort((a, b) => areaOf(b) - areaOf(a));
  const kept = [];
  for (const g of sorted) {
    let clash = false;
    for (const k of kept) {
      if (Math.abs(gCx(g) - gCx(k)) < 0.6 * w && Math.abs(gCy(g) - gCy(k)) < 0.9 * sc.hd) { clash = true; break; }
    }
    if (!clash) kept.push(g);
  }
  const rows = [];
  kept.sort((a, b) => gCy(a) - gCy(b));
  let cur = null, curSum = 0;
  for (const g of kept) {
    if (cur !== null && gCy(g) - curSum / cur.length <= 0.5 * sc.hd) {
      cur.push(g);
      curSum += gCy(g);
    } else {
      cur = [g];
      curSum = gCy(g);
      rows.push(cur);
    }
  }
  let maxRow = 0;
  for (const r of rows) maxRow = Math.max(maxRow, r.length);
  const out = [];
  for (const r of rows) {
    if (r.length === 1 && kept.length >= 6 && maxRow >= 4) continue;
    for (const g of r) out.push(g);
  }
  sc.groups = out;
}

function find(p, i) {
  while (p[i] !== i) { p[i] = p[p[i]]; i = p[i]; }
  return i;
}
function union(p, a, b) {
  const ra = find(p, a), rb = find(p, b);
  if (ra !== rb) p[ra] = rb;
}

function estimateAngle(sc) {
  const angles = [];
  for (const a of sc.groups) {
    let bestD = 1e18, bestAng = 0, found = false;
    for (const b of sc.groups) {
      if (a === b) continue;
      const dx = gCx(b) - gCx(a), dy = gCy(b) - gCy(a);
      if (dx < 1.2 * sc.hd || dx > 4.0 * sc.hd) continue;
      if (Math.abs(dy) > 0.9 * sc.hd) continue;
      const d = dx * dx + dy * dy;
      if (d < bestD) { bestD = d; bestAng = Math.atan2(dy, dx); found = true; }
    }
    if (found) angles.push(bestAng);
  }
  if (angles.length < 3) return 0;
  angles.sort((a, b) => a - b);
  return angles[Math.trunc(angles.length / 2)];
}

// Aynı satırdaki komşu rakam grupları arası mesafeden taş genişliği.
function estimatePitch(sc) {
  const ds = [];
  for (const a of sc.groups) {
    let best = 1e18;
    for (const b of sc.groups) {
      if (a === b) continue;
      const dx = gCx(b) - gCx(a), dy = Math.abs(gCy(b) - gCy(a));
      if (dx > 1.2 * sc.hd && dy < 0.5 * sc.hd && dx < best) best = dx;
    }
    if (best < 1e17) ds.push(best);
  }
  let w = 2.25 * sc.hd;
  if (ds.length >= 2) {
    ds.sort((a, b) => a - b);
    const d0 = ds[Math.trunc(ds.length / 4)];
    const near = ds.filter((d) => d >= 0.85 * d0 && d <= 1.15 * d0).sort((a, b) => a - b);
    w = near[Math.trunc(near.length / 2)];
  }
  return Math.max(1.7 * sc.hd, Math.min(3.0 * sc.hd, w));
}

// Loş/mavimsi ışıkta siyah rakam mavi görünür: aynı fotoğraftaki mavi tonlu taşları parlaklığa göre ikiye ayırır.
function fixBlackBlue(tiles) {
  const c = tiles.filter((t) => !t.fake && t.blueHue && t.color === BLUE);
  if (c.length === 0) return;
  let knownBlack = 0, nb = 0;
  for (const t of tiles) if (!t.fake && !t.blueHue && t.color === BLACK && t.cMx > 0) { knownBlack = Math.max(knownBlack, t.cMx); nb++; }
  if (nb >= 2) {
    for (const t of c) t.color = t.cMx > 1.3 * knownBlack ? BLUE : BLACK;
    return;
  }
  c.sort((a, b) => a.cMx - b.cMx);
  let bestRatio = 1, cut = -1;
  for (let i = 0; i + 1 < c.length; i++) {
    const r = c[i + 1].cMx / Math.max(1, c[i].cMx);
    if (r > bestRatio) { bestRatio = r; cut = i; }
  }
  if (cut >= 0 && bestRatio >= 1.3) {
    for (let i = 0; i <= cut; i++) c[i].color = BLACK;
  } else {
    for (const t of c) if (t.cSat < 0.4) t.color = BLACK;
  }
}

function assignRows(tiles) {
  if (tiles.length === 0) return;
  tiles.sort((a, b) => a.y + a.h / 2 - (b.y + b.h / 2));
  let avgH = 0;
  for (const t of tiles) avgH += t.h;
  avgH /= tiles.length;
  let row = 0;
  let rowSum = tiles[0].y + tiles[0].h / 2;
  let rowN = 1;
  tiles[0].row = 0;
  for (let i = 1; i < tiles.length; i++) {
    const t = tiles[i];
    const cy = t.y + t.h / 2;
    if (cy - rowSum / rowN > 0.5 * avgH) { row++; rowSum = 0; rowN = 0; }
    t.row = row;
    rowSum += cy;
    rowN++;
  }
  tiles.sort((a, b) => (a.row !== b.row ? a.row - b.row : a.x - b.x));
}

function pieceOf(blobs, imgW) {
  let x0 = Infinity, y0 = Infinity, x1 = -1, y1 = -1, total = 0;
  for (const b of blobs) {
    x0 = Math.min(x0, b.x0); y0 = Math.min(y0, b.y0);
    x1 = Math.max(x1, b.x1); y1 = Math.max(y1, b.y1);
    total += b.pix.length;
  }
  const p = { x0, y0, w: x1 - x0 + 1, h: y1 - y0 + 1, mask: null, pix: new Int32Array(total) };
  p.mask = new Uint8Array(p.w * p.h);
  let k = 0;
  for (const b of blobs) {
    for (const idx of b.pix) {
      const x = idx % imgW, y = Math.trunc(idx / imgW);
      p.mask[(y - y0) * p.w + (x - x0)] = 1;
      p.pix[k++] = idx;
    }
  }
  return p;
}

function findValley(p) {
  const cols = new Int32Array(p.w);
  for (let y = 0; y < p.h; y++) for (let x = 0; x < p.w; x++) if (p.mask[y * p.w + x]) cols[x]++;
  let max = 0;
  for (const c of cols) max = Math.max(max, c);
  const lo = Math.trunc(0.25 * p.w), hi = Math.trunc(0.75 * p.w);
  let bestX = -1, bestV = Infinity;
  for (let x = lo; x <= hi; x++) {
    if (cols[x] < bestV) { bestV = cols[x]; bestX = x; }
  }
  if (bestX > 0 && bestV <= 0.6 * max) return bestX;
  if (bestX > 0 && countHoles(p.mask, p.w, p.h) === 0) return bestX;
  return -1;
}

function splitPiece(p, cut, imgW) {
  const lb = [Infinity, Infinity, -1, -1], rb = [Infinity, Infinity, -1, -1];
  const lp = [], rp = [];
  for (const idx of p.pix) {
    const x = idx % imgW, y = Math.trunc(idx / imgW);
    if (x - p.x0 < cut) {
      lp.push(idx);
      lb[0] = Math.min(lb[0], x); lb[1] = Math.min(lb[1], y); lb[2] = Math.max(lb[2], x); lb[3] = Math.max(lb[3], y);
    } else {
      rp.push(idx);
      rb[0] = Math.min(rb[0], x); rb[1] = Math.min(rb[1], y); rb[2] = Math.max(rb[2], x); rb[3] = Math.max(rb[3], y);
    }
  }
  if (lp.length < 20 || rp.length < 20) return null;
  return [fromList(lp, lb, imgW), fromList(rp, rb, imgW)];
}

function fromList(list, b, imgW) {
  const p = { x0: b[0], y0: b[1], w: b[2] - b[0] + 1, h: b[3] - b[1] + 1, mask: null, pix: Int32Array.from(list) };
  p.mask = new Uint8Array(p.w * p.h);
  for (const idx of list) p.mask[(Math.trunc(idx / imgW) - p.y0) * p.w + ((idx % imgW) - p.x0)] = 1;
  return p;
}

// Sahte okey halkası: kutunun üst, alt, sol, sağ kenar ortalarında mürekkep var, merkez boş.
function ringLike(p) {
  const w = p.w, h = p.h;
  if (w < 8 || h < 8) return false;
  let sides = 0;
  const x0 = Math.trunc(0.35 * w), x1 = Math.trunc(0.65 * w), y0 = Math.trunc(0.35 * h), y1 = Math.trunc(0.65 * h);
  const tb = Math.max(2, Math.trunc(0.2 * h)), lr = Math.max(2, Math.trunc(0.2 * w));
  let top = 0, bot = 0, lef = 0, rig = 0, cen = 0;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if (!p.mask[y * w + x]) continue;
      if (y < tb && x >= x0 && x <= x1) top++;
      if (y >= h - tb && x >= x0 && x <= x1) bot++;
      if (x < lr && y >= y0 && y <= y1) lef++;
      if (x >= w - lr && y >= y0 && y <= y1) rig++;
      if (x >= x0 && x <= x1 && y >= y0 && y <= y1) cen++;
    }
  }
  if (top > 0) sides++;
  if (bot > 0) sides++;
  if (lef > 0) sides++;
  if (rig > 0) sides++;
  const centerArea = Math.max(1, (x1 - x0 + 1) * (y1 - y0 + 1));
  return sides >= 3 && cen < 0.25 * centerArea;
}

// Rakam piksellerinin (en koyu yarısı) ortalama rengine göre sınıflandırma.
function colorOf(img, pix) {
  if (pix.length === 0) return { color: -1, sat: 0, mx: 0, blue: false };
  const idx = new Array(pix.length);
  const lum = new Float32Array(pix.length);
  for (let i = 0; i < pix.length; i++) {
    const p = img[pix[i]];
    const r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
    lum[i] = f32(f32(f32(0.299 * r) + f32(0.587 * g)) + f32(0.114 * b));
    idx[i] = i;
  }
  idx.sort((a, b) => lum[a] - lum[b]);
  const take = Math.max(1, Math.trunc(pix.length * 0.5));
  let r = 0, gg = 0, bl = 0;
  for (let i = 0; i < take; i++) {
    const p = img[pix[idx[i]]];
    r += (p >> 16) & 255; gg += (p >> 8) & 255; bl += p & 255;
  }
  r /= take; gg /= take; bl /= take;
  const mx = Math.max(r, gg, bl), mn = Math.min(r, gg, bl);
  const sat = mx <= 0 ? 0 : (mx - mn) / mx;
  const blueDom = bl > r + 15 && bl >= gg;
  if ((sat < 0.3 && !blueDom) || mx < 40 || (mx < 55 && !blueDom)) return { color: BLACK, sat, mx, blue: false };
  const d = mx - mn;
  let hue;
  if (mx === r) hue = 60 * (((gg - bl) / d) % 6);
  else if (mx === gg) hue = 60 * ((bl - r) / d + 2);
  else hue = 60 * ((r - gg) / d + 4);
  if (hue < 0) hue += 360;
  if (hue < 22 || hue >= 330) return { color: RED, sat, mx, blue: false };
  if (hue < 90) return { color: YELLOW, sat, mx, blue: false };
  if (hue < 300) return { color: BLUE, sat, mx, blue: true };
  return { color: RED, sat, mx, blue: false };
}
