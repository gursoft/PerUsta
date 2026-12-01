package com.perustasi.core;

/** Basit görüntü işlemleri (ARGB int dizileri üzerinde). */
public final class ImageOps {
    private ImageOps() {
    }

    /** En uzun kenar maxSide'ı geçiyorsa kutu süzgeciyle küçültür. out[0]=w, out[1]=h. */
    public static int[] downscale(int[] px, int w, int h, int maxSide, int[] out) {
        int m = Math.max(w, h);
        if (m <= maxSide) {
            out[0] = w;
            out[1] = h;
            return px;
        }
        double s = (double) maxSide / m;
        int nw = Math.max(1, (int) Math.round(w * s));
        int nh = Math.max(1, (int) Math.round(h * s));
        int[] res = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            int y0 = (int) Math.floor(y / s);
            int y1 = Math.min(h, Math.max(y0 + 1, (int) Math.floor((y + 1) / s)));
            for (int x = 0; x < nw; x++) {
                int x0 = (int) Math.floor(x / s);
                int x1 = Math.min(w, Math.max(x0 + 1, (int) Math.floor((x + 1) / s)));
                long r = 0, g = 0, b = 0;
                int n = 0;
                for (int yy = y0; yy < y1; yy++) {
                    for (int xx = x0; xx < x1; xx++) {
                        int p = px[yy * w + xx];
                        r += (p >> 16) & 255;
                        g += (p >> 8) & 255;
                        b += p & 255;
                        n++;
                    }
                }
                res[y * nw + x] = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
            }
        }
        out[0] = nw;
        out[1] = nh;
        return res;
    }

    /** Görüntüyü merkez etrafında angle (radyan) kadar döndürür (aynı boyut, kenar kopyalama). */
    public static int[] rotate(int[] px, int w, int h, double angle) {
        int[] res = new int[w * h];
        double cx = (w - 1) / 2.0;
        double cy = (h - 1) / 2.0;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = x - cx;
                double dy = y - cy;
                // hedeften kaynağa ters dönüşüm
                double sx = cos * dx + sin * dy + cx;
                double sy = -sin * dx + cos * dy + cy;
                res[y * w + x] = sample(px, w, h, sx, sy);
            }
        }
        return res;
    }

    static int sample(int[] px, int w, int h, double x, double y) {
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        if (x > w - 1) x = w - 1;
        if (y > h - 1) y = h - 1;
        int x0 = (int) x;
        int y0 = (int) y;
        int x1 = Math.min(w - 1, x0 + 1);
        int y1 = Math.min(h - 1, y0 + 1);
        double fx = x - x0;
        double fy = y - y0;
        int p00 = px[y0 * w + x0];
        int p10 = px[y0 * w + x1];
        int p01 = px[y1 * w + x0];
        int p11 = px[y1 * w + x1];
        int out = 0xFF000000;
        for (int sh = 16; sh >= 0; sh -= 8) {
            double a = ((p00 >> sh) & 255) * (1 - fx) + ((p10 >> sh) & 255) * fx;
            double b = ((p01 >> sh) & 255) * (1 - fx) + ((p11 >> sh) & 255) * fx;
            int v = (int) Math.round(a * (1 - fy) + b * fy);
            out |= (v & 255) << sh;
        }
        return out;
    }
}
