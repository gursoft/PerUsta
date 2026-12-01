package com.perustasi.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Fotoğraftaki okey taşlarını klasik görüntü işleme ile bulur ve okur (yapay zeka yok).
 *
 * Yöntem: taş yüzü (fildişi: düşük doygunluk, parlak) maskelenir; yüzün İÇİNDE kalan kapalı
 * koyu/renkli lekeler rakamlardır. Rakam yüksekliğinin baskın boyutu bulunur, bitişik lekeler
 * (10, 11, 12, 13) gruplanır, her grup rakam şablonlarıyla okunur, renk HSV ile bulunur.
 * Istaka rengine, yan kapaklara ve taşların bitişik olmasına bağlı değildir.
 */
public final class TileDetector {

    public static final class DetectedTile {
        public int color = -1;      // 0..3, bilinmiyorsa -1
        public int number = 0;      // 1..13, bilinmiyorsa 0
        public boolean fake;        // sahte okey olabilir
        public double confidence;   // 0..1
        public int x, y, w, h;      // işlenmiş görüntüdeki kutu (yaklaşık)
        public int row;             // 0 = üst sıra
        double cSat, cMx;           // renk kararı için ham ölçüler
        boolean blueHue;            // mürekkep mavi tonunda mı

        public boolean isComplete() {
            return fake || (color >= 0 && number >= 1);
        }
    }

    public static final class Result {
        public int[] pixels;        // işlenmiş (küçültülmüş + düzeltilmiş) görüntü
        public int width;
        public int height;
        public double levelAngleDeg;
        public final List<DetectedTile> tiles = new ArrayList<DetectedTile>();
    }

    private static final ThreadLocal<double[]> LAST_COLOR = new ThreadLocal<double[]>();

    public static boolean DEBUG = false;
    private static final int MAX_SIDE = 1400;

    private final DigitTemplates templates;

    public TileDetector(DigitTemplates templates) {
        this.templates = templates;
    }

    // ------------------------------------------------------------------ dahili tipler

    private static final class Blob {
        int x0, y0, x1, y1, area;
        int[] pix;
        int cx() { return (x0 + x1) / 2; }
        int cy() { return (y0 + y1) / 2; }
        int bw() { return x1 - x0 + 1; }
        int bh() { return y1 - y0 + 1; }
    }

    private static final class Group {
        final List<Blob> blobs = new ArrayList<Blob>();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        void add(Blob b) {
            blobs.add(b);
            x0 = Math.min(x0, b.x0);
            y0 = Math.min(y0, b.y0);
            x1 = Math.max(x1, b.x1);
            y1 = Math.max(y1, b.y1);
        }
        int cx() { return (x0 + x1) / 2; }
        int cy() { return (y0 + y1) / 2; }
        int bw() { return x1 - x0 + 1; }
        int bh() { return y1 - y0 + 1; }
    }

    /** Bir rakam (ya da yapışık rakam çifti) parçası: ikili maske + piksel listesi. */
    private static final class Piece {
        int x0, y0, w, h;
        boolean[] mask;
        int[] pix;
    }

    private static final class Scene {
        int[] img;
        int w, h;
        double hd;                       // baskın rakam yüksekliği
        List<Group> groups = new ArrayList<Group>();
        double angle;                    // radyan
    }

    // ------------------------------------------------------------------ ana akış

    public Result detect(int[] argb, int w, int h) {
        int[] wh = new int[2];
        int[] img = ImageOps.downscale(argb, w, h, MAX_SIDE, wh);
        int iw = wh[0];
        int ih = wh[1];
        double applied = 0;

        Scene sc = analyzeScene(img, iw, ih);
        if (DEBUG) System.err.println("pass1 groups=" + sc.groups.size() + " angle=" + Math.toDegrees(sc.angle) + " hd=" + sc.hd);
        if (Math.abs(sc.angle) > Math.toRadians(1.0) && sc.groups.size() >= 4) {
            double a = sc.angle;
            int[] cand = ImageOps.rotate(img, iw, ih, -a);
            Scene s2 = analyzeScene(cand, iw, ih);
            if (DEBUG) System.err.println("pass2 groups=" + s2.groups.size() + " angle=" + Math.toDegrees(s2.angle));
            if (s2.groups.size() >= 0.75 * sc.groups.size() && Math.abs(s2.angle) < Math.abs(a)) {
                sc = s2;
                img = cand;
                applied = a;
            } else {
                cand = ImageOps.rotate(img, iw, ih, a);
                s2 = analyzeScene(cand, iw, ih);
                if (s2.groups.size() >= 0.75 * sc.groups.size() && Math.abs(s2.angle) < Math.abs(a)) {
                    sc = s2;
                    img = cand;
                    applied = -a;
                }
            }
        }

        Result res = new Result();
        res.pixels = sc.img;
        res.width = iw;
        res.height = ih;
        res.levelAngleDeg = Math.toDegrees(applied);
        if (sc.groups.isEmpty()) return res;

        filterGroups(sc);
        if (sc.groups.isEmpty()) return res;

        // taş genişliği: komşu grup merkezleri arası
        double tileW = estimatePitch(sc);
        double tileH = tileW / 0.72;
        for (Group g : sc.groups) {
            DetectedTile t = readGroup(sc, g);
            t.w = (int) Math.round(tileW);
            t.h = (int) Math.round(tileH);
            t.x = (int) Math.round(g.cx() - tileW / 2.0);
            t.y = (int) Math.round(g.y0 - 0.20 * tileH);
            res.tiles.add(t);
        }
        assignRows(res.tiles);
        fixBlackBlue(res.tiles);
        return res;
    }

    // ------------------------------------------------------------------ sahne analizi

    private Scene analyzeScene(int[] px, int w, int h) {
        Scene sc = new Scene();
        sc.img = px;
        sc.w = w;
        sc.h = h;
        int n = w * h;

        float[] sat = new float[n];
        float[] val = new float[n];
        int[] vhist = new int[256];
        for (int i = 0; i < n; i++) {
            int p = px[i];
            int r = (p >> 16) & 255;
            int g = (p >> 8) & 255;
            int b = p & 255;
            int mx = Math.max(r, Math.max(g, b));
            int mn = Math.min(r, Math.min(g, b));
            val[i] = mx / 255f;
            sat[i] = mx == 0 ? 0f : (mx - mn) / (float) mx;
            vhist[mx]++;
        }
        // P95 parlaklık
        int acc = 0;
        int p95 = 255;
        for (int i = 0; i < 256; i++) {
            acc += vhist[i];
            if (acc >= 0.95 * n) {
                p95 = i;
                break;
            }
        }
        float vTop = Math.max(0.3f, p95 / 255f);
        // fildişi doygunluğu: parlak ve az doygun piksellerin ortancası
        int[] shist = new int[101];
        int cnt = 0;
        for (int i = 0; i < n; i++) {
            if (val[i] >= 0.75f * vTop && sat[i] < 0.45f) {
                shist[(int) (sat[i] * 100)]++;
                cnt++;
            }
        }
        float sIvory = 0.10f;
        if (cnt > 0) {
            int a2 = 0;
            for (int i = 0; i <= 100; i++) {
                a2 += shist[i];
                if (a2 >= cnt / 2) {
                    sIvory = i / 100f;
                    break;
                }
            }
        }
        float sThr = Math.max(0.28f, Math.min(0.42f, sIvory + 0.20f));
        float vThr = 0.5f * vTop;
        float vInk = 0.5f * vTop;

        byte[] mask = new byte[n];
        for (int i = 0; i < n; i++) {
            mask[i] = (byte) ((sat[i] < sThr && val[i] > vThr) ? 1 : 0);
        }

        // dışarıdan erişilebilen maske-dışı pikseller
        byte[] outside = new byte[n];
        int[] queue = new int[n];
        int qh = 0, qt = 0;
        for (int x = 0; x < w; x++) {
            if (mask[x] == 0 && outside[x] == 0) { outside[x] = 1; queue[qt++] = x; }
            int b = (h - 1) * w + x;
            if (mask[b] == 0 && outside[b] == 0) { outside[b] = 1; queue[qt++] = b; }
        }
        for (int y = 0; y < h; y++) {
            int l = y * w;
            int r = y * w + w - 1;
            if (mask[l] == 0 && outside[l] == 0) { outside[l] = 1; queue[qt++] = l; }
            if (mask[r] == 0 && outside[r] == 0) { outside[r] = 1; queue[qt++] = r; }
        }
        while (qh < qt) {
            int p = queue[qh++];
            int x = p % w;
            int y = p / w;
            if (x > 0 && mask[p - 1] == 0 && outside[p - 1] == 0) { outside[p - 1] = 1; queue[qt++] = p - 1; }
            if (x < w - 1 && mask[p + 1] == 0 && outside[p + 1] == 0) { outside[p + 1] = 1; queue[qt++] = p + 1; }
            if (y > 0 && mask[p - w] == 0 && outside[p - w] == 0) { outside[p - w] = 1; queue[qt++] = p - w; }
            if (y < h - 1 && mask[p + w] == 0 && outside[p + w] == 0) { outside[p + w] = 1; queue[qt++] = p + w; }
        }

        // kapalı + güçlü mürekkep
        byte[] ink = new byte[n];
        int maxAreaPale = (int) (0.01 * n);
        // yüz parlaklığı/doygunluğu: kapalı boşlukların hemen yanındaki maske piksellerinden
        int[] fvh = new int[256];
        int[] fsh = new int[101];
        int fc = 0;
        for (int y = 2; y < h - 2; y += 2) {
            for (int x = 2; x < w - 2; x += 2) {
                int i = y * w + x;
                if (mask[i] == 1 && ((mask[i - 2] == 0 && outside[i - 2] == 0) || (mask[i + 2] == 0 && outside[i + 2] == 0)
                        || (mask[i - 2 * w] == 0 && outside[i - 2 * w] == 0) || (mask[i + 2 * w] == 0 && outside[i + 2 * w] == 0))) {
                    fvh[(int) (val[i] * 255)]++;
                    fsh[(int) (sat[i] * 100)]++;
                    fc++;
                }
            }
        }
        float vFace = vTop, sFace = sIvory;
        if (fc >= 50) {
            int a3 = 0;
            for (int i = 0; i < 256; i++) { a3 += fvh[i]; if (a3 >= fc / 2) { vFace = i / 255f; break; } }
            a3 = 0;
            for (int i = 0; i <= 100; i++) { a3 += fsh[i]; if (a3 >= fc / 2) { sFace = i / 100f; break; } }
        }
        float vInk2 = Float.parseFloat(System.getProperty("vk", "0.72")) * vFace;
        float sInk2 = sFace + Float.parseFloat(System.getProperty("sk", "0.22"));
        for (int i = 0; i < n; i++) {
            if (mask[i] == 0 && outside[i] == 0) {
                if (val[i] < vInk2 || sat[i] > sInk2) ink[i] = 1;
            }
        }

        // soluk rakamlar: içinde hiç güçlü piksel olmayan kapalı boşlukları bütünüyle mürekkep say
        {
            int[] comp = new int[n];
            for (int s0 = 0; s0 < n; s0++) {
                if (mask[s0] != 0 || outside[s0] != 0 || comp[s0] != 0) continue;
                int qh2 = 0, qt2 = 0;
                queue[qt2++] = s0;
                comp[s0] = 1;
                boolean hasInk = false;
                while (qh2 < qt2) {
                    int p = queue[qh2++];
                    if (ink[p] != 0) hasInk = true;
                    int x = p % w, y = p / w;
                    for (int dy = -1; dy <= 1; dy++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= h) continue;
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = x + dx;
                            if (xx < 0 || xx >= w) continue;
                            int q = yy * w + xx;
                            if (mask[q] == 0 && outside[q] == 0 && comp[q] == 0) { comp[q] = 1; queue[qt2++] = q; }
                        }
                    }
                }
                if (!hasInk && qt2 >= 20 && qt2 <= maxAreaPale) {
                    for (int k = 0; k < qt2; k++) ink[queue[k]] = 1;
                }
            }
        }
        // mürekkep bileşenleri (8-komşu)
        int[] lab = new int[n];
        List<Blob> blobs = new ArrayList<Blob>();
        int maxArea = (int) (0.02 * n);
        for (int s0 = 0; s0 < n; s0++) {
            if (ink[s0] == 0 || lab[s0] != 0) continue;
            qh = 0;
            qt = 0;
            queue[qt++] = s0;
            lab[s0] = 1;
            int minx = w, miny = h, maxx = 0, maxy = 0;
            while (qh < qt) {
                int p = queue[qh++];
                int x = p % w;
                int y = p / w;
                if (x < minx) minx = x;
                if (x > maxx) maxx = x;
                if (y < miny) miny = y;
                if (y > maxy) maxy = y;
                for (int dy = -1; dy <= 1; dy++) {
                    int yy = y + dy;
                    if (yy < 0 || yy >= h) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        if (xx < 0 || xx >= w || (dx == 0 && dy == 0)) continue;
                        int q = yy * w + xx;
                        if (ink[q] != 0 && lab[q] == 0) {
                            lab[q] = 1;
                            queue[qt++] = q;
                        }
                    }
                }
            }
            if (qt >= 20 && qt <= maxArea) {
                Blob b = new Blob();
                b.x0 = minx; b.y0 = miny; b.x1 = maxx; b.y1 = maxy; b.area = qt;
                b.pix = Arrays.copyOf(queue, qt);
                blobs.add(b);
            }
        }

        // baskın rakam yüksekliği
        List<Blob> cand = new ArrayList<Blob>();
        for (Blob b : blobs) {
            double asp = (double) b.bw() / b.bh();
            if (b.bh() >= 9 && b.bh() <= 0.25 * h && asp >= 0.08 && asp <= 1.3) cand.add(b);
        }
        if (cand.size() < 3) return sc;
        int[] best = new int[cand.size()];
        int maxCount = 0;
        for (int i = 0; i < cand.size(); i++) {
            double hi = cand.get(i).bh();
            int c = 0;
            for (Blob o : cand) if (Math.abs(o.bh() - hi) <= 0.18 * hi) c++;
            best[i] = c;
            maxCount = Math.max(maxCount, c);
        }
        int minCount = Math.max(5, (int) (0.5 * maxCount));
        double hd = 0;
        for (int i = 0; i < cand.size(); i++) {
            if (best[i] >= minCount && cand.get(i).bh() > hd) {
                // küme medyanı
                double hi = cand.get(i).bh();
                List<Integer> hs = new ArrayList<Integer>();
                for (Blob o : cand) if (Math.abs(o.bh() - hi) <= 0.18 * hi) hs.add(o.bh());
                Collections.sort(hs);
                hd = hs.get(hs.size() / 2);
            }
        }
        if (hd <= 0) return sc;
        sc.hd = hd;

        // rakam boyutundaki (ve sahte okey simgesi boyutundaki) lekeler
        List<Blob> digits = new ArrayList<Blob>();
        for (Blob b : blobs) {
            double bh = b.bh();
            double asp = (double) b.bw() / b.bh();
            if (bh >= 0.8 * hd && bh <= 1.25 * hd && asp <= 1.3) digits.add(b);
            else if (bh > 1.25 * hd && bh <= 1.9 * hd && asp > 0.8 && asp < 1.3) digits.add(b);
            else if (bh >= 0.4 * hd && bh < 0.8 * hd) {
                // sahte okey simgesinin içindeki yıldız gibi parçalar: yalnız büyük bir lekeyle çakışırsa alınır
                digits.add(b);
            }
        }
        // küçük parçaları, yalnızca büyük bir lekenin içine/yanına düşüyorsa tut
        List<Blob> kept = new ArrayList<Blob>();
        for (Blob b : digits) {
            if (b.bh() >= 0.8 * hd) {
                kept.add(b);
            }
        }
        List<Blob> small = new ArrayList<Blob>();
        for (Blob b : digits) if (b.bh() < 0.8 * hd) small.add(b);
        for (Blob s : small) {
            for (Blob k : kept) {
                if (k.bh() > 1.25 * hd && s.cx() >= k.x0 && s.cx() <= k.x1 && s.cy() >= k.y0 && s.cy() <= k.y1) {
                    kept.add(s);
                    break;
                }
            }
        }

        // gruplama: yatay çakışma ya da küçük aralık, aynı satır
        int m = kept.size();
        int[] parent = new int[m];
        for (int i = 0; i < m; i++) parent[i] = i;
        for (int i = 0; i < m; i++) {
            for (int j = i + 1; j < m; j++) {
                Blob a = kept.get(i);
                Blob b = kept.get(j);
                int gap = Math.max(a.x0, b.x0) - Math.min(a.x1, b.x1) - 1;
                boolean overlapX = gap < 0;
                boolean close = gap < Double.parseDouble(System.getProperty("cg", "0.40")) * hd;
                boolean sameRow = Math.abs(a.cy() - b.cy()) < 0.5 * hd;
                if ((overlapX && Math.abs(a.cy() - b.cy()) < 1.2 * hd) || (close && sameRow)) {
                    union(parent, i, j);
                }
            }
        }
        List<Group> groups = new ArrayList<Group>();
        int[] gi = new int[m];
        Arrays.fill(gi, -1);
        for (int i = 0; i < m; i++) {
            int r = find(parent, i);
            if (gi[r] < 0) {
                gi[r] = groups.size();
                groups.add(new Group());
            }
            groups.get(gi[r]).add(kept.get(i));
        }
        if (DEBUG) { System.out.println("hd=" + hd + " cand=" + cand.size() + " kept=" + kept.size() + " groups=" + groups.size()); for (Blob b : kept) System.out.println("  blob cx=" + b.cx() + " cy=" + b.cy() + " w=" + b.bw() + " h=" + b.bh()); }
        for (Group g : groups) {
            if (g.bh() >= 0.8 * hd && g.bh() <= 2.0 * hd && g.bw() <= 2.8 * hd) sc.groups.add(g);
        }
        // sağdaki komşuya göre eğim
        sc.angle = estimateAngle(sc);
        return sc;
    }

    private static int areaOf(Group g) {
        int a = 0;
        for (Blob b : g.blobs) a += b.area;
        return a;
    }

    /** Vida deliği, ahşap gölgesi gibi sahte grupları eler: çakışanlardan büyüğü kalır, yalnız satırlar atılır. */
    private static void filterGroups(Scene sc) {
        double w = estimatePitch(sc);
        List<Group> sorted = new ArrayList<Group>(sc.groups);
        Collections.sort(sorted, new Comparator<Group>() {
            @Override
            public int compare(Group a, Group b) {
                return areaOf(b) - areaOf(a);
            }
        });
        List<Group> kept = new ArrayList<Group>();
        for (Group g : sorted) {
            boolean clash = false;
            for (Group k : kept) {
                if (Math.abs(g.cx() - k.cx()) < 0.6 * w && Math.abs(g.cy() - k.cy()) < 0.9 * sc.hd) {
                    clash = true;
                    break;
                }
            }
            if (DEBUG) System.out.println("grp cx=" + g.cx() + " cy=" + g.cy() + " w=" + g.bw() + " h=" + g.bh() + " clash=" + clash);
            if (!clash) kept.add(g);
        }
        // satır kümeleri: tek taşlık satırlar, büyük satırlar varken atılır
        List<List<Group>> rows = new ArrayList<List<Group>>();
        Collections.sort(kept, new Comparator<Group>() {
            @Override
            public int compare(Group a, Group b) {
                return a.cy() - b.cy();
            }
        });
        List<Group> cur = null;
        double curSum = 0;
        for (Group g : kept) {
            if (cur != null && g.cy() - curSum / cur.size() <= 0.5 * sc.hd) {
                cur.add(g);
                curSum += g.cy();
            } else {
                cur = new ArrayList<Group>();
                cur.add(g);
                curSum = g.cy();
                rows.add(cur);
            }
        }
        int maxRow = 0;
        for (List<Group> r : rows) maxRow = Math.max(maxRow, r.size());
        List<Group> out = new ArrayList<Group>();
        for (List<Group> r : rows) {
            if (r.size() == 1 && kept.size() >= 6 && maxRow >= 4) continue;
            out.addAll(r);
        }
        sc.groups = out;
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) {
            p[i] = p[p[i]];
            i = p[i];
        }
        return i;
    }

    private static void union(int[] p, int a, int b) {
        int ra = find(p, a);
        int rb = find(p, b);
        if (ra != rb) p[ra] = rb;
    }

    private static double estimateAngle(Scene sc) {
        List<Double> angles = new ArrayList<Double>();
        for (Group a : sc.groups) {
            double bestD = 1e18;
            double bestAng = 0;
            boolean found = false;
            for (Group b : sc.groups) {
                if (a == b) continue;
                double dx = b.cx() - a.cx();
                double dy = b.cy() - a.cy();
                if (dx < 1.2 * sc.hd || dx > 4.0 * sc.hd) continue;
                if (Math.abs(dy) > 0.9 * sc.hd) continue;
                double d = dx * dx + dy * dy;
                if (d < bestD) {
                    bestD = d;
                    bestAng = Math.atan2(dy, dx);
                    found = true;
                }
            }
            if (found) angles.add(bestAng);
        }
        if (angles.size() < 3) return 0;
        Collections.sort(angles);
        return angles.get(angles.size() / 2);
    }

    /** Aynı satırdaki komşu rakam grupları arası mesafeden taş genişliği. */
    private static double estimatePitch(Scene sc) {
        List<Double> ds = new ArrayList<Double>();
        for (Group a : sc.groups) {
            double best = 1e18;
            for (Group b : sc.groups) {
                if (a == b) continue;
                double dx = b.cx() - a.cx();
                double dy = Math.abs(b.cy() - a.cy());
                if (dx > 1.2 * sc.hd && dy < 0.5 * sc.hd && dx < best) best = dx;
            }
            if (best < 1e17) ds.add(best);
        }
        double w = 2.25 * sc.hd;
        if (ds.size() >= 2) {
            Collections.sort(ds);
            double d0 = ds.get(ds.size() / 4);
            List<Double> near = new ArrayList<Double>();
            for (double d : ds) if (d >= 0.85 * d0 && d <= 1.15 * d0) near.add(d);
            Collections.sort(near);
            w = near.get(near.size() / 2);
        }
        return Math.max(1.7 * sc.hd, Math.min(3.0 * sc.hd, w));
    }

    /** Loş/mavimsi ışıkta siyah rakam mavi görünür: aynı fotoğraftaki mavi tonlu taşları parlaklığa göre ikiye ayırır. */
    private static void fixBlackBlue(List<DetectedTile> tiles) {
        List<DetectedTile> c = new ArrayList<DetectedTile>();
        for (DetectedTile t : tiles) if (!t.fake && t.blueHue && t.color == Tile.BLUE) c.add(t);
        if (c.isEmpty()) return;
        double knownBlack = 0;
        int nb = 0;
        for (DetectedTile t : tiles) if (!t.fake && !t.blueHue && t.color == Tile.BLACK && t.cMx > 0) { knownBlack = Math.max(knownBlack, t.cMx); nb++; }
        if (nb >= 2) {
            for (DetectedTile t : c) t.color = t.cMx > 1.3 * knownBlack ? Tile.BLUE : Tile.BLACK;
            return;
        }
        Collections.sort(c, new Comparator<DetectedTile>() {
            @Override
            public int compare(DetectedTile a, DetectedTile b) {
                return Double.compare(a.cMx, b.cMx);
            }
        });
        double bestRatio = 1;
        int cut = -1;
        for (int i = 0; i + 1 < c.size(); i++) {
            double r = c.get(i + 1).cMx / Math.max(1, c.get(i).cMx);
            if (r > bestRatio) { bestRatio = r; cut = i; }
        }
        if (cut >= 0 && bestRatio >= 1.3) {
            for (int i = 0; i <= cut; i++) c.get(i).color = Tile.BLACK;
        } else {
            for (DetectedTile t : c) if (t.cSat < 0.40) t.color = Tile.BLACK;
        }
    }

    private static void assignRows(List<DetectedTile> tiles) {
        if (tiles.isEmpty()) return;
        Collections.sort(tiles, new Comparator<DetectedTile>() {
            @Override
            public int compare(DetectedTile a, DetectedTile b) {
                return Double.compare(a.y + a.h / 2.0, b.y + b.h / 2.0);
            }
        });
        double avgH = 0;
        for (DetectedTile t : tiles) avgH += t.h;
        avgH /= tiles.size();
        int row = 0;
        double rowSum = tiles.get(0).y + tiles.get(0).h / 2.0;
        int rowN = 1;
        tiles.get(0).row = 0;
        for (int i = 1; i < tiles.size(); i++) {
            DetectedTile t = tiles.get(i);
            double cy = t.y + t.h / 2.0;
            if (cy - rowSum / rowN > 0.5 * avgH) {
                row++;
                rowSum = 0;
                rowN = 0;
            }
            t.row = row;
            rowSum += cy;
            rowN++;
        }
        Collections.sort(tiles, new Comparator<DetectedTile>() {
            @Override
            public int compare(DetectedTile a, DetectedTile b) {
                if (a.row != b.row) return a.row - b.row;
                return a.x - b.x;
            }
        });
    }

    // ------------------------------------------------------------------ okuma

    private static Piece pieceOf(List<Blob> blobs, int imgW) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1, total = 0;
        for (Blob b : blobs) {
            x0 = Math.min(x0, b.x0);
            y0 = Math.min(y0, b.y0);
            x1 = Math.max(x1, b.x1);
            y1 = Math.max(y1, b.y1);
            total += b.pix.length;
        }
        Piece p = new Piece();
        p.x0 = x0;
        p.y0 = y0;
        p.w = x1 - x0 + 1;
        p.h = y1 - y0 + 1;
        p.mask = new boolean[p.w * p.h];
        p.pix = new int[total];
        int k = 0;
        for (Blob b : blobs) {
            for (int idx : b.pix) {
                int x = idx % imgW;
                int y = idx / imgW;
                p.mask[(y - y0) * p.w + (x - x0)] = true;
                p.pix[k++] = idx;
            }
        }
        return p;
    }

    private static int findValley(Piece p) {
        int[] cols = new int[p.w];
        for (int y = 0; y < p.h; y++) {
            for (int x = 0; x < p.w; x++) if (p.mask[y * p.w + x]) cols[x]++;
        }
        int max = 0;
        for (int c : cols) max = Math.max(max, c);
        int lo = (int) (0.25 * p.w), hi = (int) (0.75 * p.w);
        int bestX = -1;
        int bestV = Integer.MAX_VALUE;
        for (int x = lo; x <= hi; x++) {
            if (cols[x] < bestV) {
                bestV = cols[x];
                bestX = x;
            }
        }
        if (bestX > 0 && bestV <= 0.60 * max) return bestX;
        // belirgin vadi yok: delik içermiyorsa yine en zayıf sütundan bölünür (yapışık 11 gibi)
        if (bestX > 0 && GlyphFeatures.countHoles(p.mask, p.w, p.h) == 0) return bestX;
        return -1;
    }

    private static Piece[] splitPiece(Piece p, int cut, int imgW) {
        int[] leftBounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, -1, -1};
        int[] rightBounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, -1, -1};
        List<Integer> lp = new ArrayList<Integer>();
        List<Integer> rp = new ArrayList<Integer>();
        for (int idx : p.pix) {
            int x = idx % imgW;
            int y = idx / imgW;
            if (x - p.x0 < cut) {
                lp.add(idx);
                leftBounds[0] = Math.min(leftBounds[0], x);
                leftBounds[1] = Math.min(leftBounds[1], y);
                leftBounds[2] = Math.max(leftBounds[2], x);
                leftBounds[3] = Math.max(leftBounds[3], y);
            } else {
                rp.add(idx);
                rightBounds[0] = Math.min(rightBounds[0], x);
                rightBounds[1] = Math.min(rightBounds[1], y);
                rightBounds[2] = Math.max(rightBounds[2], x);
                rightBounds[3] = Math.max(rightBounds[3], y);
            }
        }
        if (lp.size() < 20 || rp.size() < 20) return null;
        return new Piece[]{fromList(lp, leftBounds, imgW), fromList(rp, rightBounds, imgW)};
    }

    private static Piece fromList(List<Integer> list, int[] b, int imgW) {
        Piece p = new Piece();
        p.x0 = b[0];
        p.y0 = b[1];
        p.w = b[2] - b[0] + 1;
        p.h = b[3] - b[1] + 1;
        p.mask = new boolean[p.w * p.h];
        p.pix = new int[list.size()];
        int k = 0;
        for (int idx : list) {
            p.mask[(idx / imgW - p.y0) * p.w + (idx % imgW - p.x0)] = true;
            p.pix[k++] = idx;
        }
        return p;
    }

    /** Sahte okey halkası: kutunun üst, alt, sol, sağ kenar ortalarında mürekkep var, merkez boş. */
    private static boolean ringLike(Piece p) {
        int w = p.w, h = p.h;
        if (w < 8 || h < 8) return false;
        int sides = 0;
        int x0 = (int) (0.35 * w), x1 = (int) (0.65 * w), y0 = (int) (0.35 * h), y1 = (int) (0.65 * h);
        int tb = Math.max(2, (int) (0.2 * h)), lr = Math.max(2, (int) (0.2 * w));
        int top = 0, bot = 0, lef = 0, rig = 0, cen = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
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
        int centerArea = Math.max(1, (x1 - x0 + 1) * (y1 - y0 + 1));
        return sides >= 3 && cen < 0.25 * centerArea;
    }

    private DetectedTile readGroup(Scene sc, Group g) {
        DetectedTile t = new DetectedTile();
        int w = sc.w;
        List<Blob> blobs = new ArrayList<Blob>(g.blobs);
        // yalnızca rakam boyutundaki lekeler rakam sayılır; küçük parçalar yalnızca renk/şekil birleştirmesi için
        List<Blob> bigs = new ArrayList<Blob>();
        for (Blob b : blobs) if (b.bh() >= 0.8 * sc.hd) bigs.add(b);
        if (bigs.isEmpty()) {
            t.confidence = 0;
            return t;
        }

        // büyük (sahte okey) simge: tek bileşik grup, sığ ve geniş
        double gAsp = (double) g.bw() / g.bh();
        if ((g.bh() > 1.25 * sc.hd && gAsp > 0.8) || (bigs.size() == 1 && g.blobs.size() > 1 && gAsp > 0.8)) {
            Piece all = pieceOf(blobs, w);
            // sahte okey simgesi (halka/yıldız) delik içerir; yapışık rakamlar (11) içermez
            if (GlyphFeatures.countHoles(all.mask, all.w, all.h) >= 1) {
                t.fake = true;
                t.confidence = 0.6;
                t.color = colorOf(sc.img, all.pix);
                { double[] lc = LAST_COLOR.get(); if (lc != null) { t.cSat = lc[0]; t.cMx = lc[1]; t.blueHue = lc[2] > 0; } }
                return t;
            }
        }

        // rakam parçaları: soldan sağa
        Collections.sort(bigs, new Comparator<Blob>() {
            @Override
            public int compare(Blob a, Blob b) {
                return a.x0 - b.x0;
            }
        });
        if (bigs.size() > 2) {
            Collections.sort(bigs, new Comparator<Blob>() {
                @Override
                public int compare(Blob a, Blob b) {
                    return b.area - a.area;
                }
            });
            bigs = new ArrayList<Blob>(bigs.subList(0, 2));
            Collections.sort(bigs, new Comparator<Blob>() {
                @Override
                public int compare(Blob a, Blob b) {
                    return a.x0 - b.x0;
                }
            });
        }

        List<Piece> pieces = new ArrayList<Piece>();
        for (Blob b : bigs) {
            List<Blob> one = new ArrayList<Blob>();
            one.add(b);
            pieces.add(pieceOf(one, w));
        }
        List<Integer> allPix = new ArrayList<Integer>();

        if (pieces.size() == 1) {
            Piece p = pieces.get(0);
            double asp = (double) p.w / p.h;
            if (asp > 0.92) {
                int cut = ringLike(p) ? -1 : findValley(p);
                if (cut < 0) {
                    t.fake = true;
                    t.confidence = 0.6;
                    t.color = colorOf(sc.img, p.pix);
                    { double[] lc = LAST_COLOR.get(); if (lc != null) { t.cSat = lc[0]; t.cMx = lc[1]; t.blueHue = lc[2] > 0; } }
                    return t;
                }
                Piece[] two = splitPiece(p, cut, w);
                if (two == null) {
                    t.fake = true;
                    t.confidence = 0.4;
                    return t;
                }
                pieces = new ArrayList<Piece>(Arrays.asList(two));
            }
        }

        for (Piece p : pieces) for (int idx : p.pix) allPix.add(idx);
        int[] pixArr = new int[allPix.size()];
        for (int i = 0; i < pixArr.length; i++) pixArr[i] = allPix.get(i);
        t.color = colorOf(sc.img, pixArr);
        { double[] lc = LAST_COLOR.get(); if (lc != null) { t.cSat = lc[0]; t.cMx = lc[1]; t.blueHue = lc[2] > 0; } }

        if (pieces.size() == 1) {
            GlyphFeatures f = GlyphFeatures.of(pieces.get(0).mask, pieces.get(0).w, pieces.get(0).h);
            if (f.looksLikeOne()) {
                t.number = 1;
                t.confidence = 0.9;
                return t;
            }
            DigitTemplates.Match m = templates.classify(f, 0x3FE); // 1..9
            if (DEBUG) System.err.println("single asp=" + f.aspect + " holes=" + f.holes + " -> " + m.digit + " d=" + m.dist + " 2nd=" + m.second);
            t.number = m.digit;
            t.confidence = conf(m);
            return t;
        }
        // iki hane: ilk hane 1, ikinci hane 0..3
        GlyphFeatures f1 = GlyphFeatures.of(pieces.get(0).mask, pieces.get(0).w, pieces.get(0).h);
        GlyphFeatures f2 = GlyphFeatures.of(pieces.get(1).mask, pieces.get(1).w, pieces.get(1).h);
        double c1 = f1.aspect < 0.60f ? 1.0 : 0.35;
        int d2;
        double c2;
        if (f2.looksLikeOne()) {
            d2 = 1;
            c2 = 0.9;
        } else {
            DigitTemplates.Match m = templates.classify(f2, 0xF); // 0..3
            if (DEBUG) System.err.println("second asp=" + f2.aspect + " holes=" + f2.holes + " -> " + m.digit + " d=" + m.dist);
            d2 = m.digit;
            c2 = conf(m);
        }
        t.number = 10 + d2;
        t.confidence = Math.min(c1, c2);
        return t;
    }

    private static double conf(DigitTemplates.Match m) {
        if (m.digit < 0) return 0;
        double c = 1.0 - m.dist / 0.12;
        double margin = (m.second - m.dist) / 0.05;
        c = Math.min(c, 0.5 + 0.5 * Math.min(1.0, margin));
        return Math.max(0, Math.min(1, c));
    }

    /** Rakam piksellerinin (en koyu yarısı) ortalama rengine göre sınıflandırma. */
    private static int colorOf(int[] img, int[] pix) {
        if (pix.length == 0) return -1;
        float[][] px = new float[pix.length][];
        for (int i = 0; i < pix.length; i++) {
            int p = img[pix[i]];
            float r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            px[i] = new float[]{r, g, b, 0.299f * r + 0.587f * g + 0.114f * b};
        }
        Arrays.sort(px, new Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return Float.compare(a[3], b[3]);
            }
        });
        int take = Math.max(1, (int) (px.length * 0.5));
        double r = 0, gg = 0, bl = 0;
        for (int i = 0; i < take; i++) {
            r += px[i][0];
            gg += px[i][1];
            bl += px[i][2];
        }
        r /= take;
        gg /= take;
        bl /= take;
        double mx = Math.max(r, Math.max(gg, bl));
        double mn = Math.min(r, Math.min(gg, bl));
        double sat = mx <= 0 ? 0 : (mx - mn) / mx;
        if (DEBUG) System.out.printf("color rgb=%.0f,%.0f,%.0f sat=%.2f mx=%.0f n=%d%n", r, gg, bl, sat, mx, pix.length);
        LAST_COLOR.set(new double[]{sat, mx, 0});
        boolean blueDom = bl > r + 15 && bl >= gg;
        if ((sat < 0.30 && !blueDom) || mx < 40 || (mx < 55 && !blueDom)) return Tile.BLACK;
        double hue;
        double d = mx - mn;
        if (mx == r) hue = 60 * (((gg - bl) / d) % 6);
        else if (mx == gg) hue = 60 * (((bl - r) / d) + 2);
        else hue = 60 * (((r - gg) / d) + 4);
        if (hue < 0) hue += 360;
        if (hue < 22 || hue >= 330) return Tile.RED;
        if (hue < 90) return Tile.YELLOW;
        if (hue < 300) {
            LAST_COLOR.set(new double[]{sat, mx, 1});
            return Tile.BLUE;
        }
        return Tile.RED;
    }
}
