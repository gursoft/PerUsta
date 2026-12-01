package com.perustasi.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * 101 Okey ıstaka çözücüsü (yapay zeka yok, kesin arama).
 *
 * - Perler: aynı renkte ardışık seri (en az 3, 1 taşı 13'ten sonra gelebilir: 12-13-1)
 *   ya da aynı sayıda farklı renkli grup (3 veya 4 taş).
 * - Okey (joker) herhangi bir taşın yerine geçer; per içinde yerine geçtiği taşın puanını taşır.
 * - Sahte okey, okey taşının değerini taşıyan sıradan bir taştır.
 * - Çift: birebir aynı iki taş (joker herhangi bir taşla çift olur).
 */
public final class HandSolver {

    private HandSolver() {
    }

    // ------------------------------------------------------------------ sonuç tipleri

    /** Ekranda gösterilecek tek bir taş hücresi. */
    public static final class Cell {
        public final int color;   // 0..3, bilinmiyorsa -1
        public final int number;  // 1..13, bilinmiyorsa 0
        public final boolean joker;
        public final boolean unresolvedFake;

        public Cell(int color, int number, boolean joker, boolean unresolvedFake) {
            this.color = color;
            this.number = number;
            this.joker = joker;
            this.unresolvedFake = unresolvedFake;
        }
    }

    public static final class PerPlan {
        public final List<List<Cell>> melds = new ArrayList<List<Cell>>();
        public final List<Cell> leftover = new ArrayList<Cell>();
        public int points;        // perlerdeki toplam puan (açılış puanı)
        public int penalty;       // elde kalan taşların cezası
        public boolean canOpen;   // puan >= açılış eşiği
        public boolean canFinish; // elde en çok 1 taş kaldı (atılacak taş)
        public int meldedTiles;
    }

    public static final class PairPlan {
        public final List<List<Cell>> pairs = new ArrayList<List<Cell>>();
        public final List<Cell> leftover = new ArrayList<Cell>();
        public int pairCount;
        public int penaltyRaw;    // çarpansız ceza
        public int penaltyFinal;  // çarpanla (x2) ceza
        public boolean canOpen;   // çift sayısı >= eşik
        public boolean canFinish;
    }

    public static final class Analysis {
        public boolean okeyKnown;
        public int okeyColor = -1;
        public int okeyNumber = 0;
        public int jokerCount;
        public int fakeCount;
        public int tileCount;
        public PerPlan per;
        /** En yüksek açılış puanını veren dizilim; ceza-en-az dizilimle aynıysa null. */
        public PerPlan perMaxOpen;
        public PairPlan pairs;
        public final List<String> warnings = new ArrayList<String>();
    }

    // ------------------------------------------------------------------ giriş noktası

    public static Analysis analyze(List<Tile> hand, Tile indicator, Rules rules) {
        Analysis a = new Analysis();
        a.tileCount = hand.size();

        if (indicator != null && !indicator.fake && indicator.isValid()) {
            a.okeyKnown = true;
            a.okeyColor = indicator.color;
            a.okeyNumber = indicator.number == 13 ? 1 : indicator.number + 1;
        }

        int[] cnt = new int[52];
        int jokers = 0;
        int unresolvedFakes = 0;
        for (Tile t : hand) {
            if (t == null || !t.isValid()) continue;
            if (t.fake) {
                a.fakeCount++;
                if (a.okeyKnown) {
                    cnt[a.okeyColor * 13 + (a.okeyNumber - 1)]++;
                } else {
                    unresolvedFakes++;
                }
            } else if (a.okeyKnown && t.color == a.okeyColor && t.number == a.okeyNumber) {
                jokers++;
            } else {
                cnt[t.type()]++;
            }
        }
        a.jokerCount = jokers;

        if (!a.okeyKnown) {
            a.warnings.add("Gösterge seçilmedi: okey (joker) taşı hesaba katılmadı.");
        }
        if (jokers > 2) {
            a.warnings.add("Elde 2'den fazla okey görünüyor; taşları kontrol edin.");
        }
        for (int i = 0; i < 52; i++) {
            if (cnt[i] > 2) {
                a.warnings.add("Aynı taştan 3 tane var (" + Tile.of(i / 13, i % 13 + 1).toString() + "); taşları kontrol edin.");
                break;
            }
        }

        a.per = solvePer(cnt, jokers, unresolvedFakes, a, rules, false);
        PerPlan maxOpen = solvePer(cnt, jokers, unresolvedFakes, a, rules, true);
        a.perMaxOpen = maxOpen.points > a.per.points ? maxOpen : null;
        a.pairs = solvePairs(cnt, jokers, unresolvedFakes, a, rules);
        return a;
    }

    // ------------------------------------------------------------------ per çözücü

    private static final class Variant {
        int[] real;
        int k;
        int points;
        int realValue;
        int[] dc;
        int[] dn;
        boolean[] dj;
    }

    private static final int MAX_JOKER_IN_MELD = 2;
    private static List<Variant>[] byMin;

    @SuppressWarnings("unchecked")
    private static synchronized List<Variant>[] variants() {
        if (byMin != null) return byMin;
        List<Variant>[] res = new List[52];
        for (int i = 0; i < 52; i++) res[i] = new ArrayList<Variant>();

        // Seriler
        for (int c = 0; c < 4; c++) {
            for (int s = 1; s <= 13; s++) {
                for (int e = s + 2; e <= 14; e++) {
                    int len = e - s + 1;
                    // eksik (joker olacak) pozisyon kümeleri: 0, 1 veya 2 adet
                    addRun(res, c, s, e, -1, -1);
                    for (int i = 0; i < len; i++) {
                        addRun(res, c, s, e, i, -1);
                        for (int j = i + 1; j < len; j++) {
                            if (MAX_JOKER_IN_MELD >= 2) addRun(res, c, s, e, i, j);
                        }
                    }
                }
            }
        }
        // Gruplar
        for (int n = 1; n <= 13; n++) {
            for (int mask = 1; mask < 16; mask++) {
                int r = Integer.bitCount(mask);
                for (int t = 3; t <= 4; t++) {
                    int k = t - r;
                    if (k < 0 || k > MAX_JOKER_IN_MELD) continue;
                    Variant v = new Variant();
                    v.k = k;
                    v.real = new int[r];
                    v.dc = new int[t];
                    v.dn = new int[t];
                    v.dj = new boolean[t];
                    int ri = 0;
                    int di = 0;
                    for (int c = 0; c < 4; c++) {
                        if ((mask & (1 << c)) != 0) {
                            v.real[ri++] = c * 13 + (n - 1);
                            v.dc[di] = c;
                            v.dn[di] = n;
                            di++;
                        }
                    }
                    int kk = 0;
                    for (int c = 0; c < 4 && kk < k; c++) {
                        if ((mask & (1 << c)) == 0) {
                            v.dc[di] = c;
                            v.dn[di] = n;
                            v.dj[di] = true;
                            di++;
                            kk++;
                        }
                    }
                    Arrays.sort(v.real);
                    v.points = n * t;
                    v.realValue = n * r;
                    res[v.real[0]].add(v);
                }
            }
        }
        byMin = res;
        return res;
    }

    private static void addRun(List<Variant>[] res, int c, int s, int e, int m1, int m2) {
        int len = e - s + 1;
        int k = (m1 >= 0 ? 1 : 0) + (m2 >= 0 ? 1 : 0);
        if (k >= len) return;
        Variant v = new Variant();
        v.k = k;
        v.real = new int[len - k];
        v.dc = new int[len];
        v.dn = new int[len];
        v.dj = new boolean[len];
        int ri = 0;
        for (int i = 0; i < len; i++) {
            int p = s + i;
            int val = p == 14 ? 1 : p;
            v.dc[i] = c;
            v.dn[i] = val;
            v.points += val;
            if (i == m1 || i == m2) {
                v.dj[i] = true;
            } else {
                v.real[ri++] = c * 13 + (val - 1);
                v.realValue += val;
            }
        }
        Arrays.sort(v.real);
        res[v.real[0]].add(v);
    }

    private static final class Search {
        final int[] cnt;
        int jokers;
        final boolean pointsMode;
        final int jokerPenalty;
        final HashMap<String, Long> memo = new HashMap<String, Long>();
        final HashMap<String, Integer> choice = new HashMap<String, Integer>();
        final List<Variant>[] vars = variants();

        Search(int[] cnt, int jokers, boolean pointsMode, int jokerPenalty) {
            this.cnt = cnt;
            this.jokers = jokers;
            this.pointsMode = pointsMode;
            this.jokerPenalty = jokerPenalty;
        }

        long score(Variant v) {
            if (pointsMode) {
                return (long) v.points * 100000L + v.realValue;
            }
            long primary = v.realValue + (long) jokerPenalty * v.k;
            return primary * 100000L + v.points;
        }

        String key(int idx) {
            char[] ch = new char[52 - idx + 2];
            int p = 0;
            ch[p++] = (char) ('A' + idx);
            ch[p++] = (char) ('0' + Math.min(jokers, 9));
            for (int i = idx; i < 52; i++) ch[p++] = (char) ('0' + Math.min(cnt[i], 9));
            return new String(ch);
        }

        long solve(int idx) {
            while (idx < 52 && cnt[idx] == 0) idx++;
            if (idx == 52) return 0L;
            String key = key(idx);
            Long m = memo.get(key);
            if (m != null) return m;

            cnt[idx]--;
            long best = solve(idx);
            cnt[idx]++;
            int bestChoice = -1;

            List<Variant> list = vars[idx];
            for (int vi = 0; vi < list.size(); vi++) {
                Variant v = list.get(vi);
                if (v.k > jokers) continue;
                int done = 0;
                boolean ok = true;
                for (int t : v.real) {
                    if (cnt[t] <= 0) {
                        ok = false;
                        break;
                    }
                    cnt[t]--;
                    done++;
                }
                if (ok) {
                    jokers -= v.k;
                    long s = score(v) + solve(idx);
                    jokers += v.k;
                    if (s > best) {
                        best = s;
                        bestChoice = vi;
                    }
                }
                for (int j = 0; j < done; j++) cnt[v.real[j]]++;
            }
            memo.put(key, best);
            choice.put(key, bestChoice);
            return best;
        }
    }

    private static PerPlan solvePer(int[] original, int jokers, int unresolvedFakes, Analysis a,
                                    Rules rules, boolean pointsMode) {
        int[] cnt = original.clone();
        Search search = new Search(cnt, jokers, pointsMode, rules.jokerPenalty);
        search.solve(0);

        // Yeniden kur
        PerPlan plan = new PerPlan();
        int[] c2 = original.clone();
        search.jokers = jokers;
        // Search içindeki cnt dizisi orijinal değerlere dönmüş durumda; yine de c2 ile ilerliyoruz.
        System.arraycopy(c2, 0, cnt, 0, 52);
        int idx = 0;
        while (true) {
            while (idx < 52 && cnt[idx] == 0) idx++;
            if (idx == 52) break;
            Integer ch = search.choice.get(search.key(idx));
            if (ch == null || ch < 0) {
                cnt[idx]--;
                plan.leftover.add(new Cell(idx / 13, idx % 13 + 1, false, false));
            } else {
                Variant v = search.vars[idx].get(ch);
                for (int t : v.real) cnt[t]--;
                search.jokers -= v.k;
                List<Cell> meld = new ArrayList<Cell>();
                for (int i = 0; i < v.dc.length; i++) {
                    meld.add(new Cell(v.dc[i], v.dn[i], v.dj[i], false));
                }
                plan.melds.add(meld);
                plan.points += v.points;
                plan.meldedTiles += v.dc.length;
            }
        }
        int leftJokers = search.jokers;
        for (int i = 0; i < leftJokers; i++) {
            plan.leftover.add(new Cell(a.okeyColor, a.okeyNumber, true, false));
        }
        for (int i = 0; i < unresolvedFakes; i++) {
            plan.leftover.add(new Cell(-1, 0, false, true));
        }
        int penalty = 0;
        for (Cell c : plan.leftover) penalty += cellPenalty(c, rules);
        plan.penalty = penalty;
        plan.canOpen = plan.points >= rules.openPoints;
        plan.canFinish = plan.leftover.size() <= 1;
        return plan;
    }

    private static int cellPenalty(Cell c, Rules rules) {
        if (c.joker || c.unresolvedFake) return rules.jokerPenalty;
        return c.number;
    }

    // ------------------------------------------------------------------ çift çözücü

    private static PairPlan solvePairs(int[] cnt, int jokers, int unresolvedFakes, Analysis a, Rules rules) {
        PairPlan plan = new PairPlan();
        List<Integer> singles = new ArrayList<Integer>();
        for (int t = 0; t < 52; t++) {
            int pairs = cnt[t] / 2;
            for (int i = 0; i < pairs; i++) {
                List<Cell> p = new ArrayList<Cell>();
                p.add(new Cell(t / 13, t % 13 + 1, false, false));
                p.add(new Cell(t / 13, t % 13 + 1, false, false));
                plan.pairs.add(p);
            }
            if (cnt[t] % 2 == 1) singles.add(t);
        }
        // En büyük değerli tekleri jokerle eşleştir (kalan ceza en az olsun)
        Collections.sort(singles, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                return Integer.compare(y % 13, x % 13); // büyük sayı önce
            }
        });
        int j = jokers;
        int si = 0;
        while (j > 0 && si < singles.size()) {
            int t = singles.get(si++);
            List<Cell> p = new ArrayList<Cell>();
            p.add(new Cell(t / 13, t % 13 + 1, false, false));
            p.add(new Cell(t / 13, t % 13 + 1, true, false));
            plan.pairs.add(p);
            j--;
        }
        while (j >= 2) {
            List<Cell> p = new ArrayList<Cell>();
            p.add(new Cell(a.okeyColor, a.okeyNumber, true, false));
            p.add(new Cell(a.okeyColor, a.okeyNumber, true, false));
            plan.pairs.add(p);
            j -= 2;
        }
        for (; si < singles.size(); si++) {
            int t = singles.get(si);
            plan.leftover.add(new Cell(t / 13, t % 13 + 1, false, false));
        }
        for (int i = 0; i < j; i++) {
            plan.leftover.add(new Cell(a.okeyColor, a.okeyNumber, true, false));
        }
        for (int i = 0; i < unresolvedFakes; i++) {
            plan.leftover.add(new Cell(-1, 0, false, true));
        }
        plan.pairCount = plan.pairs.size();
        int raw = 0;
        for (Cell c : plan.leftover) raw += cellPenalty(c, rules);
        plan.penaltyRaw = raw;
        plan.penaltyFinal = raw * rules.pairMultiplier;
        plan.canOpen = plan.pairCount >= rules.openPairs;
        plan.canFinish = plan.leftover.size() <= 1;
        return plan;
    }
}
