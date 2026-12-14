package com.perustasi.core

/** Okey taşı: renk 0..3 (kırmızı, sarı, mavi, siyah), sayı 1..13; sahte okey için fake=true. */
data class Tile(val color: Int, val number: Int, val fake: Boolean = false) {
    val isValid: Boolean get() = fake || (color in 0..3 && number in 1..13)

    /** 0..51 (renk*13 + sayı-1); sahte okey için -1. */
    val type: Int get() = if (fake) -1 else color * 13 + (number - 1)

    override fun toString(): String = if (fake) "Sahte Okey" else COLOR_NAMES[color] + " " + number

    fun key(): String = if (fake) "F" else "" + COLOR_LETTERS.getOrElse(color) { '?' } + number

    companion object {
        const val RED = 0
        const val YELLOW = 1
        const val BLUE = 2
        const val BLACK = 3
        val COLOR_NAMES = arrayOf("Kırmızı", "Sarı", "Mavi", "Siyah")
        const val COLOR_LETTERS = "RYBK"
        fun fakeOkey() = Tile(-1, 0, true)
    }
}

data class Rules(
    val jokerPenalty: Int = 101,
    val openPoints: Int = 101,
    val openPairs: Int = 5,
    val pairMultiplier: Int = 2
)
