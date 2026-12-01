// İkili rakam maskesinin sabit boyutlu özellikleri (ızgara, delik sayısı, en/boy).
export const GW = 12, GH = 18;

export function looksLikeOne(f) {
  return f.aspect < 0.5;
}

export function glyphFeatures(m, w, h) {
  const raw = new Float32Array(GW * GH);
  for (let gy = 0; gy < GH; gy++) {
    const y0 = Math.trunc((gy * h) / GH);
    const y1 = Math.max(y0 + 1, Math.trunc(((gy + 1) * h) / GH));
    for (let gx = 0; gx < GW; gx++) {
      const x0 = Math.trunc((gx * w) / GW);
      const x1 = Math.max(x0 + 1, Math.trunc(((gx + 1) * w) / GW));
      let sum = 0, n = 0;
      for (let y = y0; y < y1 && y < h; y++) {
        for (let x = x0; x < x1 && x < w; x++) {
          if (m[y * w + x]) sum++;
          n++;
        }
      }
      raw[gy * GW + gx] = n === 0 ? 0 : sum / n;
    }
  }
  const f = { grid: new Float32Array(GW * GH), holes: countHoles(m, w, h), aspect: w / Math.max(1, h), stemFill: 0 };
  let bestCol = 0;
  for (let x = 0; x < w; x++) {
    let c = 0;
    for (let y = 0; y < h; y++) if (m[y * w + x]) c++;
    if (c > bestCol) bestCol = c;
  }
  f.stemFill = bestCol / Math.max(1, h);
  const tmp = new Float32Array(GW * GH);
  for (let y = 0; y < GH; y++) {
    for (let x = 0; x < GW; x++) {
      const a = raw[y * GW + Math.max(0, x - 1)];
      const b = raw[y * GW + x];
      const c = raw[y * GW + Math.min(GW - 1, x + 1)];
      tmp[y * GW + x] = (a + 2 * b + c) / 4;
    }
  }
  for (let y = 0; y < GH; y++) {
    for (let x = 0; x < GW; x++) {
      const a = tmp[Math.max(0, y - 1) * GW + x];
      const b = tmp[y * GW + x];
      const c = tmp[Math.min(GH - 1, y + 1) * GW + x];
      f.grid[y * GW + x] = (a + 2 * b + c) / 4;
    }
  }
  return f;
}

// Dışarıdan erişilemeyen arka plan bileşenlerinin sayısı.
export function countHoles(m, w, h) {
  const pw = w + 2, ph = h + 2;
  const lab = new Uint8Array(pw * ph); // 0 işlenmemiş arka plan, 1 mürekkep, 2 dış arka plan
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if (m[y * w + x]) lab[(y + 1) * pw + x + 1] = 1;
    }
  }
  const stack = new Int32Array(pw * ph);
  const minArea = Math.max(3, Math.trunc(0.02 * w * h));
  let holes = 0;
  for (let start = 0; start < pw * ph; start++) {
    if (lab[start] !== 0) continue;
    const outer = start === 0;
    let sp = 0;
    stack[sp++] = start;
    lab[start] = 2;
    let area = 0;
    while (sp > 0) {
      const p = stack[--sp];
      area++;
      const px = p % pw, py = Math.trunc(p / pw);
      if (px > 0 && lab[p - 1] === 0) { lab[p - 1] = 2; stack[sp++] = p - 1; }
      if (px < pw - 1 && lab[p + 1] === 0) { lab[p + 1] = 2; stack[sp++] = p + 1; }
      if (py > 0 && lab[p - pw] === 0) { lab[p - pw] = 2; stack[sp++] = p - pw; }
      if (py < ph - 1 && lab[p + pw] === 0) { lab[p + pw] = 2; stack[sp++] = p + pw; }
    }
    if (!outer && area >= minArea) holes++;
  }
  return holes;
}

// Rakam tanıma: şablonlarla en yakın komşu eşleştirme (yapay zeka yok).
// templates: [digit][font] = {grid:number[], holes, aspect}
export function classify(b, allowedMask, templates) {
  let best = 1e9, second = 1e9, bestDigit = -1;
  for (let d = 0; d < 10; d++) {
    if ((allowedMask & (1 << d)) === 0) continue;
    let dd = 1e9;
    for (const t of templates[d]) dd = Math.min(dd, distance(b, t));
    if (dd < best) { second = best; best = dd; bestDigit = d; }
    else if (dd < second) second = dd;
  }
  return { digit: bestDigit, dist: best, second };
}

function distance(a, t) {
  let s = 0;
  for (let i = 0; i < a.grid.length; i++) {
    const x = a.grid[i] - t.grid[i];
    s += x * x;
  }
  s /= a.grid.length;
  s += 0.05 * Math.abs(Math.log(a.aspect / t.aspect));
  s += 0.04 * Math.abs(a.holes - t.holes);
  return s;
}
