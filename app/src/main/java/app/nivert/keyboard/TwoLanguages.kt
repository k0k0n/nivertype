package app.nivert.keyboard

// Czysty Kotlin, bez Androida: w którym języku jest właśnie pisane słowo.

/**
 * Pisanie w dwóch językach naraz. Dla każdego słowa mierzy, w którym słowniku jest częstsze, a gdy to nie rozstrzyga
 * („to”, „do”, literówka), patrzy na kilka słów przed nim. Niczego nie zapamiętuje, liczy tylko z podanego tekstu.
 */
class TwoLanguages(private val main: Dictionary, private val other: Dictionary) {

    /** Bity za językiem głównym (dodatnie) albo drugim (ujemne). */
    fun evidence(word: String): Float {
        val a = cost(main, word)
        val b = cost(other, word)
        return (b - a).coerceIn(-MAX, MAX)
    }

    private fun cost(d: Dictionary, word: String): Float {
        val r = d.rankOf(word)
        if (r >= 0) return bits(r)
        // „zolty”, „dont”: słowo bez ogonka albo apostrofu też mówi, co to za język.
        // Wpisany ogonek to decyzja: „żonę” nie jest angielskim „zone”.
        val f = if (word.any { !Words.isApostrophe(it) && Words.isMark(it) }) -1 else d.foldRank(word)
        return if (f >= 0) minOf(bits(f) + BARE, UNKNOWN) else UNKNOWN
    }

    private fun bits(rank: Int) = Math.log((rank + 20).toDouble()).toFloat() / LN2

    /** Za którym językiem jest tekst przed słowem; bliższe słowa ważą więcej. */
    fun context(before: List<String>): Float {
        var s = START
        var w = 1f
        for (x in before.asReversed()) {
            if (x.any { it.isDigit() }) continue
            s += w * evidence(x).coerceIn(-WORD, WORD)
            w *= FADE
        }
        return s.coerceIn(-SENTENCE, SENTENCE)
    }

    /** True: [word] (może być puste albo niedokończone) jest w języku głównym. */
    fun isMain(before: List<String>, word: String): Boolean =
        context(before) + (if (word.isEmpty()) 0f else evidence(word)) >= 0f

    /** Słowo wyraźnie z tamtego języka: reguły tego języka go nie dotyczą. */
    fun foreign(word: String, inMain: Boolean): Boolean = word.isNotEmpty() && (if (inMain) -evidence(word) else evidence(word)) > CLEAR

    companion object {
        private const val LN2 = 0.6931472f
        /** Słowo, którego nie ma w słowniku: rzadsze niż każde znane. */
        private const val UNKNOWN = 18f
        private const val BARE = 1f
        private const val MAX = 12f
        private const val WORD = 5f
        private const val FADE = 0.6f
        private const val SENTENCE = 6f
        /** Na początku, gdy nic nie wiadomo, wygrywa język główny. */
        private const val START = 1f
        private const val CLEAR = 3f
        /** Tyle słów wstecz wystarczy. */
        const val WORDS = 5

        private val GAP = Regex("[^\\p{L}\\p{N}'’]+")

        /** Ostatnie słowa z [text], bez niedokończonego na końcu. */
        fun lastWords(text: CharSequence): List<String> = text.split(GAP).filter { it.isNotEmpty() }.takeLast(WORDS)
    }
}
