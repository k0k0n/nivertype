package app.nivert.keyboard

// Czysty Kotlin, bez Androida: nauka na błędach.

/**
 * Co ktoś poprawił sam: „wpisane -> chciane”, i które poprawki klawiatury cofnął. Same słowa z licznikiem, bez zdań.
 * Działa od drugiego razu, bo pojedyncze cofnięcie bywa przypadkiem.
 */
class Mistakes(private val most: Int = 2000) {
    // Najdawniej używane na początku: przy przepełnieniu to one odpadają.
    private val wanted = LinkedHashMap<Pair<String, String>, Int>()
    private val refused = LinkedHashMap<Pair<String, String>, Int>()
    var dirty = false
        private set

    /** Zamiast [typed] miało być [word]. */
    fun learn(typed: String, word: String) = add(wanted, refused, typed, word)

    /** [typed] poprawione na [word] było błędem klawiatury. */
    fun refuse(typed: String, word: String) = add(refused, wanted, typed, word)

    private fun add(to: LinkedHashMap<Pair<String, String>, Int>, other: LinkedHashMap<Pair<String, String>, Int>, typed: String, word: String) {
        val k = Words.lower(typed) to Words.lower(word)
        if (k.first == k.second || !ok(k.first) || !ok(k.second)) return
        // Zmiana zdania: najpierw znika to, co było wcześniej.
        val n = other.remove(k) ?: 0
        if (n > 1) other[k] = n - 1 else to[k] = (to.remove(k) ?: 0) + 1
        while (to.size > most) to.remove(to.keys.first())
        dirty = true
    }

    /** Słowa, na które ktoś już co najmniej dwa razy poprawił [typed], z licznikiem. */
    fun wanted(typed: String): Map<String, Int> = pick(wanted, typed)

    fun refused(typed: String): Set<String> = pick(refused, typed).keys

    private fun pick(from: Map<Pair<String, String>, Int>, typed: String): Map<String, Int> {
        val low = Words.lower(typed)
        return from.entries.filter { it.value >= MIN_USES && it.key.first == low }.associate { it.key.second to it.value }
    }

    /** Wszystkie własne poprawki: wpisane, chciane, licznik. */
    fun all(): List<Triple<String, String, Int>> = wanted.map { (k, n) -> Triple(k.first, k.second, n) }

    fun forget(typed: String, word: String) { if (wanted.remove(typed to word) != null) dirty = true }

    /** Dokłada z pliku albo z kopii: większy licznik z dwóch. */
    fun merge(from: Mistakes) {
        for ((mine, theirs) in listOf(wanted to from.wanted, refused to from.refused)) {
            val now = LinkedHashMap(mine)
            mine.clear()
            mine.putAll(theirs)
            for ((k, n) in now) mine[k] = maxOf(n, mine.remove(k) ?: 0)
            while (mine.size > most) mine.remove(mine.keys.first())
        }
        dirty = true
    }

    fun notSaved() { dirty = true }

    fun serialize(): String {
        dirty = false
        return (wanted.map { (k, n) -> "${k.first}\t${k.second}\t$n" } + refused.map { (k, n) -> "${k.first}\t${k.second}\t-$n" }).joinToString("\n")
    }

    companion object {
        const val MIN_USES = 2

        private fun ok(w: String) = w.length in 2..60 && w.all { it.isLetter() || it == '\'' || it == ' ' }

        fun parse(text: String): Mistakes {
            val m = Mistakes()
            for (line in text.lineSequence()) {
                val p = line.split('\t')
                val n = p.getOrNull(2)?.toIntOrNull() ?: continue
                if (p.size != 3 || n == 0 || !ok(p[0]) || !ok(p[1])) continue
                (if (n > 0) m.wanted else m.refused)[p[0] to p[1]] = Math.abs(n)
            }
            return m
        }
    }
}
