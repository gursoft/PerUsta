package com.perustasi.core;

import java.util.ArrayList;
import java.util.List;

/** Rakam tanıma: yazı tipi şablonlarıyla en yakın komşu eşleştirme (yapay zeka yok). */
public final class DigitTemplates {

    public static final class Match {
        public final int digit;
        public final double dist;
        public final double second;

        Match(int digit, double dist, double second) {
            this.digit = digit;
            this.dist = dist;
            this.second = second;
        }
    }

    private final List<List<GlyphFeatures>> byDigit = new ArrayList<List<GlyphFeatures>>();

    public DigitTemplates(GlyphRenderer renderer) {
        for (int d = 0; d < 10; d++) {
            List<GlyphFeatures> list = new ArrayList<GlyphFeatures>();
            for (int f = 0; f < renderer.fontCount(); f++) {
                int[] size = new int[2];
                boolean[] m = renderer.render(f, d, size);
                if (m == null || size[0] < 2 || size[1] < 2) continue;
                list.add(GlyphFeatures.of(m, size[0], size[1]));
            }
            byDigit.add(list);
        }
    }

    /** allowedMask: bit d set => d adaydır. */
    Match classify(GlyphFeatures b, int allowedMask) {
        double best = 1e9;
        double second = 1e9;
        int bestDigit = -1;
        for (int d = 0; d < 10; d++) {
            if ((allowedMask & (1 << d)) == 0) continue;
            double dd = 1e9;
            for (GlyphFeatures t : byDigit.get(d)) {
                dd = Math.min(dd, distance(b, t));
            }
            if (dd < best) {
                second = best;
                best = dd;
                bestDigit = d;
            } else if (dd < second) {
                second = dd;
            }
        }
        return new Match(bestDigit, best, second);
    }

    private static double distance(GlyphFeatures a, GlyphFeatures t) {
        double s = 0;
        for (int i = 0; i < a.grid.length; i++) {
            double x = a.grid[i] - t.grid[i];
            s += x * x;
        }
        s /= a.grid.length;
        s += 0.05 * Math.abs(Math.log(a.aspect / t.aspect));
        s += 0.04 * Math.abs(a.holes - t.holes);
        return s;
    }
}
