// Basit görüntü işlemleri: Int32Array ARGB.
export function downscale(px, w, h, maxSide) {
  const m = Math.max(w, h);
  if (m <= maxSide) return { px, w, h };
  const s = maxSide / m;
  const nw = Math.max(1, Math.round(w * s));
  const nh = Math.max(1, Math.round(h * s));
  const res = new Int32Array(nw * nh);
  for (let y = 0; y < nh; y++) {
    const y0 = Math.floor(y / s);
    const y1 = Math.min(h, Math.max(y0 + 1, Math.floor((y + 1) / s)));
    for (let x = 0; x < nw; x++) {
      const x0 = Math.floor(x / s);
      const x1 = Math.min(w, Math.max(x0 + 1, Math.floor((x + 1) / s)));
      let r = 0, g = 0, b = 0, n = 0;
      for (let yy = y0; yy < y1; yy++) {
        for (let xx = x0; xx < x1; xx++) {
          const p = px[yy * w + xx];
          r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
        }
      }
      res[y * nw + x] = 0xFF000000 | (Math.trunc(r / n) << 16) | (Math.trunc(g / n) << 8) | Math.trunc(b / n);
    }
  }
  return { px: res, w: nw, h: nh };
}

export function rotate(px, w, h, angle) {
  const res = new Int32Array(w * h);
  const cx = (w - 1) / 2, cy = (h - 1) / 2;
  const cos = Math.cos(angle), sin = Math.sin(angle);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const dx = x - cx, dy = y - cy;
      res[y * w + x] = sample(px, w, h, cos * dx + sin * dy + cx, -sin * dx + cos * dy + cy);
    }
  }
  return res;
}

export function sample(px, w, h, x, y) {
  if (x < 0) x = 0;
  if (y < 0) y = 0;
  if (x > w - 1) x = w - 1;
  if (y > h - 1) y = h - 1;
  const x0 = Math.trunc(x), y0 = Math.trunc(y);
  const x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
  const fx = x - x0, fy = y - y0;
  const p00 = px[y0 * w + x0], p10 = px[y0 * w + x1], p01 = px[y1 * w + x0], p11 = px[y1 * w + x1];
  let out = 0xFF000000 | 0;
  for (let sh = 16; sh >= 0; sh -= 8) {
    const a = ((p00 >> sh) & 255) * (1 - fx) + ((p10 >> sh) & 255) * fx;
    const b = ((p01 >> sh) & 255) * (1 - fx) + ((p11 >> sh) & 255) * fx;
    const v = Math.round(a * (1 - fy) + b * fy);
    out |= (v & 255) << sh;
  }
  return out;
}
