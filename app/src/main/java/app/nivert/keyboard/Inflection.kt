package app.nivert.keyboard

// Czysty Kotlin, bez Androida: przypadek, liczba i rodzaj polskich słów oraz poprawki, które z nich wynikają.

/**
 * Odmiana z Morfeusza (`odmiana.bin`, buduje `tools/odmiana.py`), słowo w słowo za `slowa.txt`.
 * Odczytanie to bity: 0-6 przypadki, 7-11 rodzaje, 12 liczba mnoga, 13 przymiotnik, 14 czasownik, 15 inne, 16 stały zwrot.
 */
class Inflection(private val data: ByteArray, private val dict: Dictionary) {
    private val classes: Array<IntArray>
    private val kinds: Int
    private val lemmas: Int

    init {
        require(data.size > 12 && String(data, 0, 4) == "VODM")
        val words = number(4, 4)
        require(words == dict.size) { "odmiana.bin nie pasuje do slowa.txt: $words i ${dict.size}" }
        var at = 12
        classes = Array(number(8, 4)) {
            val n = data[at++].toInt()
            IntArray(n) { number(at, 4).also { at += 4 } }
        }
        kinds = at
        lemmas = at + 2 * words
        require(data.size == lemmas + 3 * words)
    }

    private fun number(at: Int, bytes: Int) = (0 until bytes).fold(0) { a, i -> a or ((data[at + i].toInt() and 0xFF) shl (8 * i)) }

    /** Wszystkie odczytania słowa albo null, gdy go nie znamy. */
    fun readings(word: String): IntArray? = dict.rankOf(word).takeIf { it >= 0 }?.let(::readingsAt)

    private fun readingsAt(rank: Int) = classes[number(kinds + 2 * rank, 2)]

    /** Odmiana tego samego słowa: „aktualizacje” -> „aktualizacja”, „aktualizacji”, „aktualizacją”… */
    fun forms(word: String): List<String> {
        val lemma = dict.rankOf(word).takeIf { it >= 0 }?.let { number(lemmas + 3 * it, 3) } ?: return emptyList()
        if (lemma == 0) return emptyList()
        val out = ArrayList<String>()
        dict.forEachStarting(word.take(maxOf(2, word.length - LONGEST_END))) { w, rank ->
            if (rank < COMMON && number(lemmas + 3 * rank, 3) == lemma) out += w
        }
        return out
    }

    companion object {
        const val NOM = 1
        const val GEN = 2
        const val DAT = 4
        const val ACC = 8
        const val INST = 16
        const val LOC = 32
        const val VOC = 64
        const val CASES = 127
        const val GENDERS = 31 shl 7
        const val PLURAL = 1 shl 12
        const val ADJECTIVE = 1 shl 13
        const val VERB = 1 shl 14
        /** Czasownik, przysłówek, spójnik, stały zwrot: takie słowo nie musi być w żadnym przypadku. */
        const val UNINFLECTED = 7 shl 14
        private const val LONGEST_END = 4
        private const val COMMON = 150_000
    }
}
