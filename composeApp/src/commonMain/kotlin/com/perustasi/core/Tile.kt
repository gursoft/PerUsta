package com.perustasi.core

/** Okey taşı: renk 0..3 (kırmızı, sarı, mavi, siyah), sayı 1..13; sahte okey için fake=true. */
data class Tile(val color: Int, val number: Int, val fake: Boolean = false) {
    val isValid: Boolean get() = fake || faceDown || (color in 0..3 && number in 1..13)

    /** Ters çevrilmiş (yüzü görünmeyen) taş: okey (joker) kabul edilir. */
    val faceDown: Boolean get() = color == FACE_DOWN

    /** Ters taşı gerçek taşa çevirir: gösterge seçiliyse okeyin kendisi (joker), değilse çözülmemiş joker. */
    fun resolve(okey: Tile?): Tile = if (!faceDown) this else okey ?: fakeOkey()

    /** 0..51 (renk*13 + sayı-1); sahte okey için -1. */
    val type: Int get() = if (fake || faceDown) -1 else color * 13 + (number - 1)

    override fun toString(): String = if (fake) "Sahte Okey" else if (faceDown) "Ters taş (okey)" else COLOR_NAMES[color] + " " + number

    fun key(): String = if (fake) "F" else if (faceDown) "D" else "" + COLOR_LETTERS.getOrElse(color) { '?' } + number

    companion object {
        const val RED = 0
        const val YELLOW = 1
        const val BLUE = 2
        const val BLACK = 3
        val COLOR_NAMES = arrayOf("Kırmızı", "Sarı", "Mavi", "Siyah")
        const val COLOR_LETTERS = "RYBK"
        const val FACE_DOWN = -2
        fun fakeOkey() = Tile(-1, 0, true)
        fun faceDown() = Tile(FACE_DOWN, 0)
    }
}

data class Rules(
    val jokerPenalty: Int = 101,
    val openPoints: Int = 101,
    val openPairs: Int = 5,
    val pairMultiplier: Int = 2
)
