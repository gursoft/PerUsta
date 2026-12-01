import com.perustasi.core.*;
import java.util.*;

public class SolverTest {
    static int fails = 0;
    static void check(String name, boolean ok, String info) {
        System.out.println((ok ? "OK   " : "FAIL ") + name + (ok ? "" : "  -> " + info));
        if (!ok) fails++;
    }
    static List<Tile> hand(String s) { // "R1 R2 Y5 F" ; R,Y,B,K + sayı ; F = sahte okey
        List<Tile> l = new ArrayList<>();
        for (String p : s.trim().split("\\s+")) {
            if (p.equals("F")) { l.add(Tile.fakeOkey()); continue; }
            int c = "RYBK".indexOf(p.charAt(0));
            l.add(Tile.of(c, Integer.parseInt(p.substring(1))));
        }
        return l;
    }
    static void dump(HandSolver.Analysis a) {
        System.out.println("  per: pts=" + a.per.points + " pen=" + a.per.penalty + " melds=" + a.per.melds.size()
            + " left=" + a.per.leftover.size() + " open=" + a.per.canOpen + " fin=" + a.per.canFinish);
        for (List<HandSolver.Cell> m : a.per.melds) {
            StringBuilder sb = new StringBuilder("   [");
            for (HandSolver.Cell c : m) sb.append("RYBK".charAt(c.color)).append(c.number).append(c.joker ? "*" : "").append(' ');
            System.out.println(sb.append("]"));
        }
        System.out.println("  pairs=" + a.pairs.pairCount + " penRaw=" + a.pairs.penaltyRaw + " penFinal=" + a.pairs.penaltyFinal);
    }
    public static void main(String[] x) {
        Rules r = new Rules();
        Tile noInd = null;
        // 1) basit seri + grup, joker yok (gösterge Siyah 13 -> okey Siyah 1; elde Siyah1 yok)
        HandSolver.Analysis a = HandSolver.analyze(hand("R1 R2 R3 Y5 B5 K5 B9 Y12"), Tile.of(3,13), r);
        dump(a);
        check("seri+grup puan", a.per.points == 6 + 15, "pts=" + a.per.points);
        check("kalan ceza", a.per.penalty == 9 + 12, "pen=" + a.per.penalty);

        // 2) 12-13-1 serisi
        a = HandSolver.analyze(hand("B12 B13 B1 R7"), Tile.of(0,1), r);
        check("12-13-1", a.per.points == 26 && a.per.melds.size()==1, "pts=" + a.per.points);

        // 3) 13-1-2 geçersiz
        a = HandSolver.analyze(hand("B13 B1 B2"), Tile.of(0,1), r);
        check("13-1-2 gecersiz", a.per.points == 0, "pts=" + a.per.points);

        // 4) joker kullanımı: gösterge Kırmızı 4 -> okey Kırmızı 5. Elde R5 = joker. R1 R2 + joker = seri 1-2-3 (6 puan)
        a = HandSolver.analyze(hand("R1 R2 R5 B9"), Tile.of(0,4), r);
        dump(a);
        check("joker seri", a.per.points == 6 && a.per.leftover.size()==1 && a.per.penalty == 9, "pts=" + a.per.points + " pen=" + a.per.penalty);
        check("joker sayisi", a.jokerCount == 1, "j=" + a.jokerCount);

        // 5) elde kalan joker 101
        a = HandSolver.analyze(hand("R5 B9 Y2"), Tile.of(0,4), r);
        check("joker ceza 101", a.per.penalty == 101 + 9 + 2, "pen=" + a.per.penalty);

        // 6) sahte okey = okey değerli normal taş. Gösterge Mavi 7 -> okey Mavi 8. F = Mavi 8. B9 B10 + F => 8-9-10 = 27
        a = HandSolver.analyze(hand("B9 B10 F"), Tile.of(2,7), r);
        check("sahte okey", a.per.points == 27 && a.per.penalty == 0, "pts=" + a.per.points);

        // 7) Çiftler
        a = HandSolver.analyze(hand("R3 R3 B4 B4 Y7 Y7 K9 K9 R11 R11 B2 K13"), Tile.of(2,5), r); // okey B6
        dump(a);
        check("5 cift", a.pairs.pairCount == 5 && a.pairs.canOpen, "pairs=" + a.pairs.pairCount);
        check("cift ceza x2", a.pairs.penaltyRaw == 15 && a.pairs.penaltyFinal == 30, "raw=" + a.pairs.penaltyRaw);

        // 8) Joker + tek => çift
        a = HandSolver.analyze(hand("R3 R3 B6 R12 K1"), Tile.of(2,5), r);
        check("joker cift", a.pairs.pairCount == 2 && a.pairs.penaltyRaw == 1, "pairs=" + a.pairs.pairCount + " raw=" + a.pairs.penaltyRaw);

        // 9) Gösterge yok
        a = HandSolver.analyze(hand("R1 R2 R3 F"), noInd, r);
        check("gosterge yok uyari", !a.warnings.isEmpty() && a.per.penalty == 101, "pen=" + a.per.penalty);

        // 10) tam 21 taşlı el, performans
        long t0 = System.nanoTime();
        a = HandSolver.analyze(hand("R1 R2 R3 R4 R5 Y1 B1 K1 Y2 B2 Y3 B3 K7 K8 K9 R10 R11 R12 B13 Y13 K6 B5"), Tile.of(1,9), r);
        long ms = (System.nanoTime() - t0) / 1000000;
        dump(a);
        System.out.println("  süre ms=" + ms);
        check("performans < 3000ms", ms < 3000, "ms=" + ms);

        // 11) Rasgele eller: doğrulama için basit tutarlılık (taş sayısı korunumu) + süre
        Random rnd = new Random(7);
        long worst = 0;
        for (int it = 0; it < 300; it++) {
            List<Tile> deck = new ArrayList<>();
            for (int c = 0; c < 4; c++) for (int n = 1; n <= 13; n++) { deck.add(Tile.of(c, n)); deck.add(Tile.of(c, n)); }
            deck.add(Tile.fakeOkey()); deck.add(Tile.fakeOkey());
            Collections.shuffle(deck, rnd);
            List<Tile> h = new ArrayList<>(deck.subList(0, 22));
            Tile ind = deck.get(30).fake ? Tile.of(0, 3) : deck.get(30);
            long s0 = System.nanoTime();
            a = HandSolver.analyze(h, ind, r);
            worst = Math.max(worst, (System.nanoTime() - s0) / 1000000);
            int total = a.per.meldedTiles + a.per.leftover.size();
            if (total != 22) { check("korunum " + it, false, "total=" + total); break; }
            int ptotal = a.pairs.pairCount * 2 + a.pairs.leftover.size();
            if (ptotal != 22) { check("cift korunum " + it, false, "total=" + ptotal); break; }
        }
        System.out.println("  en kötü süre ms=" + worst);
        check("rasgele 300 el", worst < 3000, "worst=" + worst);
        System.out.println(fails == 0 ? "TÜM TESTLER GEÇTİ" : fails + " TEST BAŞARISIZ");
    }
}
