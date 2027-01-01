package app.nivert.keyboard

// Czysty Kotlin, bez Androida: gdzie dokładnie trafiał palec.

/**
 * Miejsca dotknięć ostatnich liter: „f” wciśnięte na krawędzi przy „t” to raczej literówka od „t” niż od „d”.
 * Tylko w pamięci, tylko ostatnie słowa; przy zmianie pola znika.
 */
class Touches {
    /** [near]: dla każdej litery a-z, o ile bitów (log2) palec wskazuje na nią zamiast na wpisaną. [spot]: jak daleko od niej trafił. */
    private class Mark(val letter: Char, val near: FloatArray?, val spot: ((Char) -> Pt?)? = null, val size: String = "")

    private val marks = ArrayList<Mark>()

    /** Litera [key] wpisana dotknięciem w [at]. [keys]: środki klawiszy, [keyW] i [rowH]: szerokość i wysokość klawisza. [aim]: gdzie ten ktoś zwykle chybia. */
    fun add(key: Char, at: Pt, keys: Map<Char, Pt>, keyW: Float, rowH: Float, aim: Aim? = null) {
        val own = keys[key]
        if (own == null || keyW <= 0f || rowH <= 0f) return push(Mark(key, null))
        val size = sizeOf(keyW, rowH)
        val shift = aim?.shift(size)
        fun spot(c: Char) = keys[c]?.let { Pt((at.x - it.x) / keyW, (at.y - it.y) / rowH) }
        fun far(c: Char): Float {
            val p = spot(c)!!
            val dx = p.x - (shift?.get((c - 'a') * 2) ?: 0f)
            val dy = p.y - (shift?.get((c - 'a') * 2 + 1) ?: 0f)
            return dx * dx + dy * dy
        }
        val here = far(key)
        push(Mark(key, FloatArray(26) { i -> if ('a' + i in keys) ((here - far('a' + i)) * SHARP + EDGE).coerceIn(-MOST, MOST) else 0f }, ::spot, size))
    }

    /** Inna litera albo znak: miejsca nie znamy, ale zachowujemy kolejność. */
    fun add(text: String) = text.forEach { push(Mark(Words.fold(it.lowercase()).singleOrNull() ?: ' ', null)) }

    fun back() { marks.removeLastOrNull() }

    fun clear() = marks.clear()

    private fun push(m: Mark) {
        marks += m
        if (marks.size > KEEP) marks.removeAt(0)
    }

    /** Dotknięcia ostatnio wpisanego słowa [typed] albo null, gdy nie zgadza się co do litery. */
    fun of(typed: String): Word? {
        val key = Words.fold(typed.lowercase())
        if (key.length < 2 || key.length != typed.length) return null
        for (from in marks.size - key.length downTo 0) {
            if (key.indices.any { marks[from + it].letter != key[it] }) continue
            if (from > 0 && marks[from - 1].letter.isLetter() || marks.getOrNull(from + key.length)?.letter?.isLetter() == true) continue
            return Word(key, List(key.length) { marks[from + it].near }, List(key.length) { marks[from + it].let { m -> m.spot to m.size } })
        }
        return null
    }

    /** Dotknięcia jednego słowa. */
    class Word internal constructor(private val key: String, private val near: List<FloatArray?>, private val spots: List<Pair<((Char) -> Pt?)?, String>> = emptyList()) {
        /** Skończone słowo to [word]: uczy [aim], gdzie palec trafiał, gdy szukał jego liter. */
        fun teach(aim: Aim, word: String) {
            val f = Words.fold(word.lowercase())
            if (f.length != key.length) return
            for (i in f.indices) {
                val (spot, size) = spots.getOrNull(i) ?: continue
                val p = spot?.invoke(f[i]) ?: continue
                aim.learn(size, f[i], p.x, p.y)
            }
        }

        /** O ile bitów palec wskazuje na literę [c] zamiast na wpisaną w miejscu [i]. */
        fun bits(i: Int, c: Char): Float = if (c !in 'a'..'z' || c == key.getOrNull(i)) 0f else near.getOrNull(i)?.get(c - 'a') ?: 0f

        /** O ile bitów palec wskazuje na słowo [w]. Tylko dla słów tej samej długości, w reszcie nie wiadomo, która litera jest która. */
        fun fits(w: String): Float {
            if (w.length != key.length) return 0f
            val f = Words.fold(w)
            if (f.length != key.length) return 0f
            var s = 0f
            for (i in key.indices) s += bits(i, f[i])
            return s
        }
    }

    companion object {
        /** Nazwa rozmiaru klawiatury dla [Aim]. */
        fun sizeOf(keyW: Float, rowH: Float) = "${keyW.toInt()}x${rowH.toInt()}"

        private const val KEEP = 64
        /** Palec trafia zwykle do 0,4 klawisza od celu. */
        private const val SHARP = 4.5f
        /** Typowe chybienie jest tuż za krawędzią: wtedy wychodzi zero i liczy się tylko słowo. */
        private const val EDGE = 1.35f
        private const val MOST = 3f
    }
}
