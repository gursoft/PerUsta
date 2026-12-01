package com.perustasi.core;

/**
 * Bir okey taşı. Renk 0..3 (kırmızı, sarı, mavi, siyah), sayı 1..13.
 * Sahte okey için fake=true kullanılır (renk/sayı önemsizdir).
 */
public final class Tile {
    public static final int RED = 0;
    public static final int YELLOW = 1;
    public static final int BLUE = 2;
    public static final int BLACK = 3;

    public static final String[] COLOR_NAMES = {"Kırmızı", "Sarı", "Mavi", "Siyah"};

    public final int color;
    public final int number;
    public final boolean fake;

    private Tile(int color, int number, boolean fake) {
        this.color = color;
        this.number = number;
        this.fake = fake;
    }

    public static Tile of(int color, int number) {
        return new Tile(color, number, false);
    }

    public static Tile fakeOkey() {
        return new Tile(-1, 0, true);
    }

    public boolean isValid() {
        return fake || (color >= 0 && color <= 3 && number >= 1 && number <= 13);
    }

    /** 0..51 arası taş türü (sahte okey için -1). */
    public int type() {
        return fake ? -1 : color * 13 + (number - 1);
    }

    @Override
    public String toString() {
        return fake ? "Sahte Okey" : COLOR_NAMES[color] + " " + number;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Tile)) return false;
        Tile t = (Tile) o;
        return t.color == color && t.number == number && t.fake == fake;
    }

    @Override
    public int hashCode() {
        return (color + 1) * 31 + number * 3 + (fake ? 1 : 0);
    }
}
