package com.perustasi.core;

/** İkili bir rakam maskesinin sabit boyutlu özellikleri (ızgara, delik sayısı, en/boy). */
final class GlyphFeatures {
    static final int GW = 12;
    static final int GH = 18;

    final float[] grid = new float[GW * GH];
    final int holes;
    final float aspect;
    /** En dolu sütunun doluluk oranı (1 rakamının gövdesi ~1.0). */
    float stemFill;

    private GlyphFeatures(int holes, float aspect) {
        this.holes = holes;
        this.aspect = aspect;
    }

    boolean looksLikeOne() {
        return aspect < 0.50f;
    }

    static GlyphFeatures of(boolean[] m, int w, int h) {
        float[] raw = new float[GW * GH];
        for (int gy = 0; gy < GH; gy++) {
            int y0 = gy * h / GH;
            int y1 = Math.max(y0 + 1, (gy + 1) * h / GH);
            for (int gx = 0; gx < GW; gx++) {
                int x0 = gx * w / GW;
                int x1 = Math.max(x0 + 1, (gx + 1) * w / GW);
                int sum = 0;
                int n = 0;
                for (int y = y0; y < y1 && y < h; y++) {
                    for (int x = x0; x < x1 && x < w; x++) {
                        if (m[y * w + x]) sum++;
                        n++;
                    }
                }
                raw[gy * GW + gx] = n == 0 ? 0f : (float) sum / n;
            }
        }
        GlyphFeatures f = new GlyphFeatures(countHoles(m, w, h), (float) w / Math.max(1, h));
        int bestCol = 0;
        for (int x = 0; x < w; x++) {
            int c = 0;
            for (int y = 0; y < h; y++) if (m[y * w + x]) c++;
            if (c > bestCol) bestCol = c;
        }
        f.stemFill = (float) bestCol / Math.max(1, h);
        // [1 2 1] bulanıklaştırma (ayrılabilir)
        float[] tmp = new float[GW * GH];
        for (int y = 0; y < GH; y++) {
            for (int x = 0; x < GW; x++) {
                float a = raw[y * GW + Math.max(0, x - 1)];
                float b = raw[y * GW + x];
                float c = raw[y * GW + Math.min(GW - 1, x + 1)];
                tmp[y * GW + x] = (a + 2 * b + c) / 4f;
            }
        }
        for (int y = 0; y < GH; y++) {
            for (int x = 0; x < GW; x++) {
                float a = tmp[Math.max(0, y - 1) * GW + x];
                float b = tmp[y * GW + x];
                float c = tmp[Math.min(GH - 1, y + 1) * GW + x];
                f.grid[y * GW + x] = (a + 2 * b + c) / 4f;
            }
        }
        return f;
    }

    /** Dışarıdan erişilemeyen arka plan bileşenlerinin sayısı. */
    static int countHoles(boolean[] m, int w, int h) {
        int pw = w + 2;
        int ph = h + 2;
        byte[] lab = new byte[pw * ph]; // 0: arka plan işlenmemiş, 1: mürekkep, 2: dış arka plan
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (m[y * w + x]) lab[(y + 1) * pw + x + 1] = 1;
            }
        }
        int[] stack = new int[pw * ph];
        int minArea = Math.max(3, (int) (0.02 * w * h));
        int holes = 0;
        for (int start = 0; start < pw * ph; start++) {
            if (lab[start] != 0) continue;
            boolean outer = start == 0;
            int sp = 0;
            stack[sp++] = start;
            lab[start] = 2;
            int area = 0;
            while (sp > 0) {
                int p = stack[--sp];
                area++;
                int px = p % pw;
                int py = p / pw;
                if (px > 0 && lab[p - 1] == 0) { lab[p - 1] = 2; stack[sp++] = p - 1; }
                if (px < pw - 1 && lab[p + 1] == 0) { lab[p + 1] = 2; stack[sp++] = p + 1; }
                if (py > 0 && lab[p - pw] == 0) { lab[p - pw] = 2; stack[sp++] = p - pw; }
                if (py < ph - 1 && lab[p + pw] == 0) { lab[p + pw] = 2; stack[sp++] = p + pw; }
            }
            if (!outer && area >= minArea) holes++;
        }
        return holes;
    }
}
