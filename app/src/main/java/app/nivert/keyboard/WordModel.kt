package app.nivert.keyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder

// Czysty Kotlin, bez Androida: mały model języka (`model.bin`, uczy go `tools/model_ucz.py`).

/**
 * Ocenia, które słowo pasuje do pięciu słów przed nim i kilku po nim. Działa w telefonie, bez internetu, i tam też uczy się
 * dalej ([learn]). Wiersz 0 to brak słowa, 1 nieznane, dalej słowa od najczęstszego.
 */
class WordModel(data: ByteArray, private val dict: Dictionary) {
    private val rows: Int
    private val dim: Int
    private val vectors: ByteArray
    private val from: Int
    private val scale: FloatArray
    private val bias: FloatArray
    /** Skrót słowa w starszych bitach, numer wiersza w młodszych. */
    private val index: LongArray
    private val layers: List<Layer>
    /** Czego nauczył się w telefonie. */
    val lesson: ModelLesson

    private class Layer(val weights: FloatArray, val bias: FloatArray)

    init {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        require(b.int == MAGIC) { "model.bin" }
        rows = b.int
        dim = b.int
        val h1 = b.int
        val h2 = b.int
        index = LongArray(rows) { (b.int.toLong() shl 32) or it.toLong() }
        index[0] = Long.MAX_VALUE
        index[1] = Long.MAX_VALUE
        index.sort()
        fun bytes(): FloatArray {
            val lo = b.float
            val step = b.float
            return FloatArray(rows) { lo + (b.get().toInt() and 0xFF) * step }
        }
        scale = bytes().also { for (i in it.indices) it[i] = Math.exp(it[i].toDouble()).toFloat() / 127f }
        bias = bytes()
        from = b.position()
        vectors = data
        b.position(from + rows * dim)
        fun floats(n: Int): FloatArray {
            val s = b.float
            return FloatArray(n) { b.short * s }
        }
        layers = listOf(CONTEXT * dim to h1, h1 to h2, h2 to dim).map { (a, z) -> Layer(floats(a * z), floats(z)) }
        lesson = ModelLesson(data.contentHashCode(), h2, dim, rows)
    }

    private fun row(w: String): Int {
        val h = Neighbors.hash(w).toInt().toLong() shl 32
        var lo = 0
        var hi = rows
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (index[mid] < h) lo = mid + 1 else hi = mid
        }
        return if (lo < rows && index[lo] shr 32 == h shr 32) (index[lo] and 0xFFFFFFFFL).toInt() else UNKNOWN
    }

    fun knows(w: String) = row(w) != UNKNOWN

    /** Słowo oczekiwane w miejscu między [before] i [after], jako wektor. */
    private fun expect(before: List<String>, after: List<String>): FloatArray = last(hidden(before, after))

    /** Ostatnia warstwa, razem z nauką z telefonu. */
    private fun last(x: FloatArray): FloatArray {
        val l = layers.last()
        val own = lesson.layer
        return FloatArray(dim) { i ->
            val at = i * x.size
            var s = l.bias[i] + own[dim * x.size + i]
            for (j in x.indices) s += (l.weights[at + j] + own[at + j]) * x[j]
            s
        }
    }

    private fun hidden(before: List<String>, after: List<String>): FloatArray {
        var x = FloatArray(CONTEXT * dim)
        for (i in 0 until CONTEXT) {
            val w = if (i < SIDE) before.getOrNull(before.size - SIDE + i) else after.getOrNull(i - SIDE)
            val r = if (w == null) 0 else row(w)
            for (j in 0 until dim) x[i * dim + j] = vectors[from + r * dim + j] * scale[r]
        }
        for (l in layers.dropLast(1)) {
            val y = FloatArray(l.bias.size)
            for (i in y.indices) {
                var s = l.bias[i]
                val at = i * x.size
                for (j in x.indices) s += l.weights[at + j] * x[j]
                y[i] = maxOf(0f, s)
            }
            x = y
        }
        return x
    }

    private fun score(h: FloatArray, r: Int): Float {
        var s = 0f
        val at = from + r * dim
        for (j in 0 until dim) s += h[j] * vectors[at + j]
        s = s * scale[r] + bias[r]
        val own = lesson.words[r] ?: return s
        for (j in 0 until dim) s += h[j] * own[j]
        return s + own[dim]
    }

    /** Zapomina wszystko, czego nauczył się o słowie [w]. */
    @Synchronized
    fun forget(w: String) {
        if (lesson.words[row(w)] != null) { lesson.words[row(w)] = null; lesson.dirty = true }
    }

    /**
     * Uczy się, że po [before] stało [word]. Jeden mały krok, kilka milisekund; z jednego wątku naraz.
     * Dostrajamy tylko ostatnią warstwę i słowa: to wystarcza, a gotowa wiedza o języku zostaje.
     */
    @Synchronized
    fun learn(before: List<String>, word: String) {
        val r = row(word)
        if (r == UNKNOWN || before.isEmpty()) return
        val x = hidden(before, emptyList())
        val h = last(x)
        val n = minOf(COMMON, rows - 2)
        val p = FloatArray(n) { score(h, it + 2) }
        val top = p.max()
        var sum = 0f
        for (i in p.indices) { p[i] = Math.exp((p[i] - top).toDouble()).toFloat(); sum += p[i] }
        val mine = minOf(1.0, Math.exp((score(h, r) - top).toDouble()) / sum).toFloat()
        // W którą stronę powinno pójść oczekiwanie: do tego słowa, a od tych, których model się spodziewał.
        val g = FloatArray(dim)
        fun toward(row: Int, part: Float) {
            val at = from + row * dim
            val k = part * scale[row]
            val own = lesson.words[row]
            for (j in 0 until dim) g[j] += k * vectors[at + j] + if (own == null) 0f else part * own[j]
        }
        toward(r, 1f)
        for (i in p.indices) { p[i] /= sum; if (p[i] > 1e-6f) toward(i + 2, -p[i]) }
        val far = Math.sqrt(g.sumOf { (it * it).toDouble() }).toFloat()
        val part = (if (r >= n + 2) 1 - mine else 1f) * minOf(1f, 3f / maxOf(far, 1e-6f))
        val own = lesson.layer.copyOf()
        val step = NET_STEP * part / (1 + x.sumOf { (it * it).toDouble() }.toFloat())
        for (i in 0 until dim) {
            val s = step * g[i]
            for (j in x.indices) own[i * x.size + j] += s * x[j]
            own[dim * x.size + i] += NET_STEP * part * g[i]
        }
        val size = 1 + h.sumOf { (it * it).toDouble() }.toFloat()
        fun nudge(row: Int, by: Float) {
            val w = lesson.words[row]?.copyOf() ?: FloatArray(dim + 1)
            for (j in 0 until dim) w[j] += WORD_STEP * by * h[j] / size
            w[dim] += USE_STEP * by
            lesson.words[row] = w
        }
        nudge(r, 1 - mine)
        for (i in p.indices) if (p[i] > 0.01f && i + 2 != r) nudge(i + 2, -p[i])
        lesson.layer = own
        lesson.steps++
        if (lesson.steps % FADE_EVERY == 0) lesson.fade(FADE)
        lesson.dirty = true
    }

    /** Wspólna miara dla różnych miejsc w zdaniu. Częste słowa mają prawie całą wagę, więc reszty nie liczymy. */
    private fun total(h: FloatArray): Float {
        val s = FloatArray(minOf(COMMON, rows - 2)) { score(h, it + 2) }
        val top = s.max()
        var sum = 0.0
        for (v in s) sum += Math.exp((v - top).toDouble())
        return top + Math.log(sum).toFloat()
    }

    private fun chance(w: String, before: List<String>, after: List<String>): Float {
        val r = row(w)
        if (r == UNKNOWN) return STRANGE
        val h = expect(before, after)
        return score(h, r) - total(h)
    }

    /**
     * O ile bitów (log2) słowo jest po [before] częstsze niż w ogóle, jak [ContextFixer.fits]. Zdanie liczymy raz,
     * potem każde słowo jest tanie. [after]: słowa, które już stoją dalej. Null: bez sąsiadów model nic nie wie.
     */
    fun fits(before: List<String>, after: List<String> = emptyList()): ((String) -> Float)? {
        if (before.isEmpty() && after.isEmpty()) return null
        val h = expect(before, after)
        val all = total(h)
        return { w ->
            val r = row(w)
            val rank = dict.rankOf(w)
            if (r == UNKNOWN || rank < 0) 0f else ((score(h, r) - all) / LN2 + Math.log(rank + 10.0).toFloat() / LN2 + USUAL).coerceIn(-FITS, FITS)
        }
    }

    /** Najbardziej prawdopodobne następne słowa, od najlepszego. */
    fun next(before: List<String>, limit: Int): List<String> {
        val h = expect(before, emptyList())
        val best = ArrayList<Pair<String, Float>>(limit + 1)
        for ((w, r) in offers) {
            val s = score(h, r)
            if (best.size == limit && s <= best.last().second) continue
            best.add(best.indexOfFirst { it.second < s }.let { if (it < 0) best.size else it }, w to s)
            if (best.size > limit) best.removeAt(limit)
        }
        return best.map { it.first }
    }

    /** Słowa, które wolno podpowiadać jako następne: bez wulgaryzmów, więc z gotowej listy, a nie z całego słownika. */
    fun offer(words: Collection<String>) {
        offers = words.map { it to row(it) }.filter { it.second != UNKNOWN }
    }

    @Volatile private var offers: List<Pair<String, Int>> = emptyList()

    private class Near(val word: String, val row: Int, val slips: Float)

    /** Słowa, które ktoś mógł chcieć wpisać zamiast [typed], od najbliższego. */
    private fun near(typed: String, touch: Touches.Word? = null): List<Near> {
        val found = ArrayList<Pair<Float, Near>>()
        dict.forEachClose(Words.fold(typed), if (typed.length < 4) 1 else 2) { w ->
            val r = row(w)
            if (r != UNKNOWN) {
                val s = slips(typed, w, touch)
                found += s + 0.12f * Math.log(r - 1.0).toFloat() to Near(w, r, s)
            }
        }
        return found.sortedBy { it.first }.take(NEAR).map { it.second }
    }

    /**
     * Lepsze słowo (albo dwa) zamiast [now] albo null. [typed]: co naprawdę wpisano, [before] i [after]: słowa tego samego
     * zdania. Wszystko małymi literami.
     */
    fun better(typed: String, now: String, before: List<String>, after: List<String>, spare: Float = SPARE, touch: Touches.Word? = null): List<String>? {
        if (typed.isEmpty() || typed.length > LONGEST || !typed.all { it.isLetter() }) return null
        val h = expect(before, after)
        val all by lazy(LazyThreadSafetyMode.NONE) { total(h) }
        fun extra(w: String) = (if (w == now) KEEP else 0f) + if (w == typed) AS_TYPED else 0f
        val r = row(now)
        // Wszystko porównujemy z obecnym słowem. Nieznane dostaje stałą ocenę.
        val old = (if (r == UNKNOWN) STRANGE + all else score(h, r)) - SLIP * slips(typed, now, touch) + (if (r == UNKNOWN) KEEP else extra(now)) +
            if (now == typed) guard(now, r, before.lastOrNull(), after.firstOrNull()) else 0f
        var best = old + spare
        var out: List<String>? = null
        for (c in near(typed, touch)) if (c.word != now) {
            val s = score(h, c.row) - SLIP * c.slips + extra(c.word)
            if (s > best) {
                best = s
                out = listOf(c.word)
            }
        }
        if (typed.length >= SPLIT && row(typed).let { it == UNKNOWN || it > RARE }) for ((a, b, cost) in halves(typed)) {
            if ("$a $b" == now) continue
            val s = all + chance(a, before, listOf(b) + after) + chance(b, before + a, after) - SLIP * cost
            if (s > best) {
                best = s
                out = listOf(a, b)
            }
        }
        return out
    }

    /** O ile pewniejszy musi być model, żeby ruszyć prawdziwe słowo wpisane co do litery. */
    private fun guard(word: String, row: Int, left: String?, right: String?): Float {
        val rank = dict.rankOf(word)
        if (rank < 0) return 0f
        fun strange(x: String?) = x != null && row(x) == UNKNOWN
        return (if (row == UNKNOWN) REAL_WORD else 0f) + (if (word.length > 3 && rank < Dictionary.RARE_RANK) PLAIN_WORD else 0f) +
            if (strange(left) || strange(right)) STRANGE_SIDE else 0f
    }

    // Szukanie podobnych słów jest najdroższe, a po każdej spacji pytamy prawie o te same.
    private val close = object : LinkedHashMap<String, List<Near>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<Near>>) = size > 24
    }

    /**
     * Słowo ze słownika, które pasuje do zdania lepiej niż [word], i o ile lepiej (powyżej zera [better] zmieniłby je sam).
     * Do podpowiedzi, z jednego wątku naraz.
     */
    @Synchronized
    fun doubt(word: String, before: List<String>, after: List<String>): Pair<String, Float>? {
        if (word.length !in 2..LONGEST) return null
        val r = row(word)
        if (r == UNKNOWN) return null
        val h = expect(before, after)
        val old = score(h, r) + KEEP + AS_TYPED
        return close.getOrPut(word) { near(word) }.filter { it.word != word }
            .map { it.word to score(h, it.row) - SLIP * it.slips - old }.maxByOrNull { it.second }
    }

    /** „takwkladaj” -> „tak” „wkładaj”, „drugabezecz” -> „druga” „rzecz”. Jedna strona musi się zgadzać co do litery. */
    private fun halves(typed: String): List<Triple<String, String, Float>> {
        val out = ArrayList<Pair<Float, Triple<String, String, Float>>>()
        fun exact(s: String): List<Near> {
            if (s.length == 1) return if (s in SINGLE) listOf(Near(s, row(s), 0f)) else emptyList()
            val found = ArrayList<Near>()
            dict.forEachSame(s) { w -> val r = row(w); if (r != UNKNOWN) found += Near(w, r, slips(s, w)) }
            return found.sortedBy { it.row }.take(2)
        }
        fun loose(s: String): List<Near> = if (s.length < 4) emptyList() else near(s).filter { it.slips <= 1f }.take(3)
        fun offer(l: String, r: String) {
            val a = exact(l)
            val b = exact(r)
            if (a.isEmpty() && b.isEmpty()) return
            // Dalekie szukanie tylko przy częstym słowie obok, bo wolne.
            fun sure(x: List<Near>) = x.any { it.row < OFTEN }
            for (x in a.ifEmpty { if (sure(b)) loose(l) else a }) for (y in b.ifEmpty { if (sure(a)) loose(r) else b }) {
                val cost = 0.5f + x.slips + y.slips
                if (cost <= 1.8f) out += cost + 0.06f * Math.log((x.row - 1.0) * (y.row - 1.0)).toFloat() to Triple(x.word, y.word, cost)
            }
        }
        for (i in 1 until typed.length) {
            offer(typed.substring(0, i), typed.substring(i))
            // Zamiast spacji wszedł klawisz nad nią.
            if (typed[i] in ABOVE_SPACE && i < typed.length - 1) offer(typed.substring(0, i), typed.substring(i + 1))
        }
        return out.sortedBy { it.first }.map { it.second }.distinct().take(PAIRS)
    }

    companion object {
        private const val MAGIC = 0x314D564E   // „NVM1”
        private const val SIDE = 5
        private const val CONTEXT = 2 * SIDE
        private const val UNKNOWN = 1
        private const val COMMON = 10_000
        private const val NEAR = 30
        private const val PAIRS = 6
        private const val SPLIT = 5
        private const val RARE = 30_000
        private const val OFTEN = 5_000
        private const val LONGEST = 24
        private const val SINGLE = "aiouwz"
        private const val ABOVE_SPACE = "cvbnm"

        // Wagi dobrane na zdaniach z literówkami, innych niż te do sprawdzania.
        /** Ocena słowa, którego model nie zna. */
        private const val STRANGE = -16f
        private const val SLIP = 3f
        private const val KEEP = 4f
        private const val AS_TYPED = 4f
        /** Model go nie zna, ale słownik tak: „nadpisaniem” to słowo, nie literówka od „napisaniem”. */
        private const val REAL_WORD = 4f
        /** Zwykłe słowo: „gest”, „repo”. */
        private const val PLAIN_WORD = 2f
        /** Obok stoi słowo, którego model nie zna, więc gorzej widzi zdanie. */
        private const val STRANGE_SIDE = 3f
        const val SPARE = 0f
        /** Bit z miejsca dotknięcia w jednostkach [slips]. */
        private const val TOUCH = 0.23f
        private const val LN2 = 0.6931472f
        // Nauka w telefonie: kroki dobrane na prawdziwych wiadomościach, sprawdzone na innych.
        private const val NET_STEP = 0.02f
        private const val WORD_STEP = 0.5f
        private const val USE_STEP = 0.1f
        private const val FADE_EVERY = 100
        private const val FADE = 0.01f
        /** Słowo z miejsca r trafia się mniej więcej co 10·r słów. */
        private const val USUAL = 3.3f
        private const val FITS = 12f

        /** Ile kosztuje wpisanie [t] zamiast [w]: brak ogonka tanio, sąsiedni klawisz średnio, daleki drogo. */
        fun slips(t: String, w: String, touch: Touches.Word? = null): Float {
            val n = t.length
            val k = w.length
            val ft = Words.fold(t)
            val fw = Words.fold(w)
            if (ft.length != n || fw.length != k) return 9f
            val d = Array(n + 1) { i -> FloatArray(k + 1) { j -> if (i == 0) j.toFloat() else if (j == 0) i.toFloat() else 0f } }
            for (i in 1..n) for (j in 1..k) {
                val a = t[i - 1]
                val b = w[j - 1]
                val x = ft[i - 1]
                val same = when {
                    a == b -> 0f
                    x == fw[j - 1] -> if (a == x) 0.25f else 0.6f
                    fw[j - 1] in Typos.neighbors(x) -> if (touch == null) 0.7f else (0.7f - TOUCH * touch.bits(i - 1, fw[j - 1])).coerceIn(0.4f, 1.2f)
                    else -> 1.2f
                }
                val added = if (i > 1 && (a == t[i - 2] || ft[i - 2] in Typos.neighbors(x))) 0.7f else 1.1f
                val lost = if (j > 1 && w[j - 2] == b) 0.7f else 1f
                var v = minOf(d[i - 1][j - 1] + same, d[i - 1][j] + added, d[i][j - 1] + lost)
                if (i > 1 && j > 1 && a == w[j - 2] && t[i - 2] == b) v = minOf(v, d[i - 2][j - 2] + 0.8f)
                d[i][j] = v
            }
            return d[n][k]
        }
    }
}
