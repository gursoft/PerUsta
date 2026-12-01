package com.perustasi.core;

/** Rakam şablonu üretmek için yazı tipi çizici (Android'de Canvas, testte AWT). */
public interface GlyphRenderer {
    int fontCount();

    /**
     * 0..9 arası rakamı verilen yazı tipiyle çizer, sıkı sınırlara kırpılmış ikili maske döndürür.
     * size[0]=genişlik, size[1]=yükseklik. Çizilemezse null.
     */
    boolean[] render(int font, int digit, int[] size);
}
