package app.nivert.keyboard

// Czysty Kotlin, bez Androida: gdzie dokładnie trafiał palec.

/**
 * Miejsca dotknięć ostatnich liter: „f” wciśnięte na krawędzi przy „t” to raczej literówka od „t” niż od „d”.
 * Tylko w pamięci, tylko ostatnie słowa; przy zmianie pola znika.
 */
class Touches {
    /** [near]: dla każdej litery a-z, o ile bitów (log2) palec wskazuje na nią zamiast na wpisaną. */
    private class Mark(val letter: Char, val near: FloatArray?)

    private val marks = ArrayList<Mark>()

    /** Litera [key] wpisana dotknięciem w [at]. [keys]: środki klawiszy, [keyW] i [rowH]: szerokość i wysokość klawisza. */
    fun add(key: Char, at: Pt, keys: Map<Char, Pt>, keyW: Float, rowH: Float) {
        val own = keys[key]
        if (own == null || keyW <= 0f || rowH <= 0f) return push(Mark(key, null))
        fun far(p: Pt): Float {
            val dx = (at.x - p.x) / keyW
            val dy = (at.y - p.y) / rowH
            return dx * dx + dy * dy
        }
        val here = far(own)
        push(Mark(key, FloatArray(26) { i -> keys['a' + i]?.let { ((here - far(it)) * SHARP + EDGE).coerceIn(-MOST, MOST) } ?: 0f }))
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
            return Word(key, List(key.length) { marks[from + it].near })
        }
        return null
    }

    /** Dotknięcia jednego słowa. */
    class Word internal constructor(private val key: String, private val near: List<FloatArray?>) {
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
        private const val KEEP = 64
        /** Palec trafia zwykle do 0,4 klawisza od celu. */
        private const val SHARP = 4.5f
        /** Typowe chybienie jest tuż za krawędzią: wtedy wychodzi zero i liczy się tylko słowo. */
        private const val EDGE = 1.35f
        private const val MOST = 3f
    }
}
