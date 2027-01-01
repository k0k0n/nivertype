package app.nivert.keyboard

// Czysty Kotlin, bez Androida: gdzie ten ktoś zwykle trafia zamiast w środek klawisza.

/**
 * Średnie chybienie dla każdej litery, w szerokościach i wysokościach klawisza. Osobno dla każdego rozmiaru klawiatury,
 * bo jedną ręką, w poziomie i na węższej klawiaturze palec trafia inaczej. Bez tekstu: 26 liter, licznik i dwie liczby.
 */
class Aim {
    private class Spot(var n: Float = 0f, var x: Float = 0f, var y: Float = 0f)

    private val sizes = LinkedHashMap<String, Array<Spot>>()
    private val shifts = HashMap<String, FloatArray>()
    var dirty = false
        private set

    /** Palec szukał litery [letter], a trafił o ([x], [y]) klawisza od jej środka. */
    fun learn(size: String, letter: Char, x: Float, y: Float) {
        // Daleko od klawisza to nie chybienie, tylko inna pomyłka.
        if (letter !in 'a'..'z' || Math.abs(x) > FAR || Math.abs(y) > FAR) return
        val all = sizes.remove(size) ?: Array(26) { Spot() }
        sizes[size] = all
        while (sizes.size > SIZES) sizes.remove(sizes.keys.first())
        val s = all[letter - 'a']
        s.n = minOf(s.n + 1, WINDOW)
        s.x += (x - s.x) / s.n
        s.y += (y - s.y) / s.n
        shifts.clear()
        dirty = true
    }

    /** Przesunięcia dla a-z (x, y na przemian) albo null, gdy nic jeszcze nie wiemy. Mało stuknięć znaczy mało przesunięcia. */
    fun shift(size: String): FloatArray? {
        val all = sizes[size] ?: return null
        return shifts.getOrPut(size) {
            var n = 0f
            var x = 0f
            var y = 0f
            for (s in all) { n += s.n; x += s.n * s.x; y += s.n * s.y }
            x /= n + ANY
            y /= n + ANY
            FloatArray(52) { i ->
                val s = all[i / 2]
                val v = if (i % 2 == 0) (s.n * s.x + ONE * x) / (s.n + ONE) else (s.n * s.y + ONE * y) / (s.n + ONE)
                v.coerceIn(-MOST, MOST)
            }
        }
    }

    /**
     * Litera, w którą ktoś celował, gdy palec trafił w [hit]. Zmienia tylko przy samej krawędzi, gdy po poprawieniu
     * o zwykłe chybienie palec leży już na sąsiedzie.
     */
    fun pick(size: String, hit: Char, at: Pt, keys: Map<Char, Pt>, keyW: Float, rowH: Float): Char {
        val shift = shift(size) ?: return hit
        val own = keys[hit] ?: return hit
        fun off(c: Char, p: Pt, part: Float) = maxOf(
            Math.abs((at.x - p.x) / keyW - part * shift[(c - 'a') * 2]), Math.abs((at.y - p.y) / rowH - part * shift[(c - 'a') * 2 + 1]),
        )
        if (off(hit, own, 0f) < SURE || off(hit, own, 1f) <= 0.5f) return hit
        return keys.entries.filter { (c, p) -> c in 'a'..'z' && off(c, p, 1f) < 0.5f }.minByOrNull { (c, p) -> off(c, p, 1f) }?.key ?: hit
    }

    fun merge(from: Aim) {
        for ((k, theirs) in from.sizes) {
            val mine = sizes[k]
            if (mine == null || mine.sumOf { it.n.toDouble() } < theirs.sumOf { it.n.toDouble() }) sizes[k] = theirs
        }
        shifts.clear()
    }

    fun notSaved() { dirty = true }

    fun serialize(): String {
        dirty = false
        return sizes.entries.joinToString("\n") { (k, all) ->
            all.withIndex().filter { it.value.n > 0 }.joinToString("\n") { (i, s) -> "$k\t${'a' + i}\t${s.n.toInt()}\t${s.x}\t${s.y}" }
        }
    }

    companion object {
        private const val SIZES = 6
        private const val WINDOW = 300f
        private const val FAR = 1.1f
        /** Tyle stuknięć waży przypuszczenie, że ktoś chybia na tej literze tak jak na innych, i że nie chybia wcale. */
        private const val ONE = 20f
        private const val ANY = 60f
        /** Największe przesunięcie i środek klawisza, w którym litera zawsze zostaje. */
        private const val MOST = 0.3f
        private const val SURE = 0.25f

        fun parse(text: String): Aim {
            val a = Aim()
            for (line in text.lineSequence()) {
                val p = line.split('\t')
                val c = p.getOrNull(1)?.singleOrNull() ?: continue
                val v = p.drop(2).map { it.toFloatOrNull() ?: Float.NaN }
                if (c !in 'a'..'z' || v.size != 3 || v.any { !it.isFinite() } || v[0] < 1f || Math.abs(v[1]) > FAR || Math.abs(v[2]) > FAR) continue
                val s = a.sizes.getOrPut(p[0]) { Array(26) { Spot() } }[c - 'a']
                s.n = minOf(v[0], WINDOW)
                s.x = v[1]
                s.y = v[2]
            }
            while (a.sizes.size > SIZES) a.sizes.remove(a.sizes.keys.first())
            return a
        }
    }
}
