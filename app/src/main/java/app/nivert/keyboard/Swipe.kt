package app.nivert.keyboard

// Czysty Kotlin, bez Androida: pisanie gestem (przeciągnięcie palcem po literach).

/** Punkt na klawiaturze, w pikselach. */
data class Pt(val x: Float, val y: Float)

/**
 * Rozpoznawanie słowa z przeciągnięcia. Dla każdego kandydata szukamy najlepszego dopasowania
 * kolejnych liter do kolejnych punktów śladu (litery muszą iść po kolei), a potem sprawdzamy,
 * czy ślad między literami biegnie prosto, bez rogów, których słowo nie tłumaczy.
 * Do tego częstość słowa. Chybiona litera kosztuje, ale nie wyklucza słowa.
 * Ogonki wychodzą same ("się" ma kształt "sie").
 */
object Swipe {
    /** Na tyle równo rozłożonych punktów przeliczamy ślad. */
    const val N = 48
    /** Na tyle kawałków dzielimy ślad przy szybkim przesiewie (dzielnik [N]). */
    private const val ROUGH = 8
    /** Od tego miejsca w słowniku słowa są rzadsze szybciej, niż wynikałoby to z samego miejsca. */
    private const val TAIL_FROM = 60000
    /** Dla tylu miejsc w słowniku mamy policzoną karę, dalsze dostają ostatnią. */
    private const val RANKS = 600000
    /** Tylu najlepszych kandydatów po literach przechodzi do sprawdzenia całego śladu. */
    private const val SHORTLIST = 400
    /** Słowa sprawdzamy od najczęstszych: po każdej rundzie próg jest ostrzejszy. */
    private val ROUNDS = listOf(0 until 1000, 1000 until 15000, 15000..Int.MAX_VALUE)
    /** Zapas na zaokrąglenia przy odrzucaniu słów. */
    private const val ROUNDING = 0.01f
    /** Koszt litery chybionej o jeden klawisz. */
    private const val LETTER = 0.5f
    /** Pierwsza i ostatnia litera: tam palec dotyka i puszcza, więc trafia dokładniej niż po drodze. */
    private const val FIRST = 2f
    private const val LAST = 2.5f
    /** Koszt śladu odchylonego (średnio) o jeden klawisz od linii między literami. */
    private const val SHAPE = 55f
    /** Koszt śladu odchylonego (średnio) o jeden klawisz od całego kształtu słowa, przebytego równym tempem. */
    private const val WHOLE = 3f
    /** Jaką część kary za przesunięcie całego śladu wybaczamy. */
    private const val SHIFT = 0.5f
    /** Waga częstości słowa. */
    private const val FREQ = 1.6f
    /** Dodatkowa kara za rzadkość od miejsca [TAIL_FROM]. */
    private const val TAIL = 0.9f
    /** Premia za każdą dopasowaną literę: bez niej wygrywają słowa krótkie. */
    private const val BONUS = 1.8f
    /**
     * Premia za słowo, którego spodziewamy się po poprzednim: stała część i część za to, o ile
     * wyżej stoi po tym słowie niż w ogóle („mam” → „nadzieję” to wskazówka, „mam” → „w” prawie nie).
     */
    private const val NEXT = 0.5f
    private const val NEXT_LIFT = 0.22f
    /**
     * Ile (w kosztach) znaczy bit za to, że słowo stoi po poprzednim częściej niż w ogóle ([ContextFixer.fits]),
     * i bit od modelu języka. Wagi dobrane na 13 tysiącach gestów z całych zdań.
     */
    private const val PAIRS_ALONE = 0.45f
    private const val PAIRS = 0.25f
    private const val MODEL = 0.5f
    /** Bit za to, że ktoś tak zwykle pisze ([Habits]). */
    const val HABIT = 0.5f
    /** Niepasujące słowo traci najwyżej tyle, ile pasujące zyskuje. */
    private const val CONTEXT_MAX = 6f

    /** Jak słowo pasuje do zdania, w kosztach gestu: [pairs] z sąsiednich słów, [model] z modelu języka. */
    fun fits(pairs: ((String) -> Float)?, model: ((String) -> Float)?): ((String) -> Float)? = when {
        model != null -> { w -> PAIRS * (pairs?.invoke(w) ?: 0f) + MODEL * model(w) }
        pairs != null -> { w -> PAIRS_ALONE * pairs(w) }
        else -> null
    }
    /**
     * Rzadsze słowa premii nie dostają. Pary uczą się też z pomyłek, więc „hesterami” wpisane dwa razy
     * po tym samym słowie wygrywałoby potem zawsze.
     */
    private const val LIFT_RANK = 60000
    /** Słowo użytkownika nie wygra samą częstością ze zwykłymi słowami o podobnym ruchu. */
    private const val LEARNED_RANK = 5000
    /** Tyle spodziewanych następnych słów warto podać do [decode]. */
    const val EXPECTED = 20
    /** Jak daleko od początku i końca śladu (w klawiszach) szukamy pierwszej i ostatniej litery. */
    private const val START_R = 1.6f
    private const val END_R = 2.1f

    /** Ruch krótszy (w klawiszach) to zwykłe stuknięcie. */
    const val MOVE = 0.9f
    /** W środku słowa pisanego stukaniem: tyle klawiszy, bo palec często się ślizga. */
    private const val MOVE_TYPING = 2.5f
    /** Tyle ms po stukniętej literze nadal „piszemy stukaniem”. */
    private const val TYPING = 1500L
    /** Krócej niż tyle ms: poślizg palca, a nie gest. */
    private const val MIN_TIME = 100L

    /**
     * Czy ruch od litery to już gest. [far]: odległość od miejsca dotknięcia w klawiszach, [ms]: od
     * dotknięcia, [sinceLetter]: ile ms przed dotknięciem weszła stuknięta litera tego samego słowa.
     */
    fun starts(far: Float, ms: Long, sinceLetter: Long): Boolean =
        ms >= MIN_TIME && far > if (sinceLetter < TYPING) MOVE_TYPING else MOVE

    /** [total]: razem z karą za kształt, liczony dopiero, gdy słowo ma szansę. */
    private class Found(val cost: Float, val word: String, val folded: String) {
        var total = Float.NaN
    }

    /**
     * [keys]: środki klawiszy liter (a-z), [keyW]: szerokość klawisza. Zwraca do [limit] słów,
     * najlepsze pierwsze. [expected]: spodziewane słowa po poprzednim, od najczęstszego; mają
     * pierwszeństwo przy podobnym kształcie, ale nie wygrają z wyraźnie innym ruchem.
     * [fits]: jak słowo pasuje do zdania, z funkcji [Swipe.fits].
     */
    fun decode(
        path: List<Pt>, keys: Map<Char, Pt>, keyW: Float, dict: Dictionary, limit: Int = 3,
        expected: List<String> = emptyList(), fits: ((String) -> Float)? = null,
    ): List<String> = hits(path, keys, keyW, dict, limit, expected, fits).map { it.word }

    /** Słowo i jego koszt: im niższy, tym lepiej pasuje. Koszty z dwóch słowników można porównywać. */
    class Hit(val word: String, val cost: Float)

    /** Jak [decode], ale z kosztami. [learned]: słowa użytkownika spoza słownika (imiona, skróty), też można je przeciągnąć. */
    fun hits(
        path: List<Pt>, keys: Map<Char, Pt>, keyW: Float, dict: Dictionary, limit: Int = 3,
        expected: List<String> = emptyList(), fits: ((String) -> Float)? = null, learned: UserWords? = null,
    ): List<Hit> {
        if (path.size < 2 || keyW <= 0f) return emptyList()
        val place = IntArray(expected.size) { dict.rankOf(expected[it]) }
        val u = resample(path.map { Pt(it.x / keyW, it.y / keyW) }, N)
        val k = keys.mapValues { Pt(it.value.x / keyW, it.value.y / keyW) }
        // Koszt „litera c w punkcie i” policzony raz dla wszystkich słów.
        val near = arrayOfNulls<FloatArray>(26)
        for ((c, p) in k) if (c in 'a'..'z') near[c - 'a'] = FloatArray(N) { i -> LETTER * dist2(p, u[i]) - BONUS }
        val trace = Trace(near)
        val ends = around(u.last(), k, END_R)

        val top = ArrayList<Found>(SHORTLIST + 1)
        val row = FloatArray(N)
        val short = FloatArray(ROUGH)
        // Najpierw częste słowa: szybko ustawiają próg, na którym odpada większość rzadkich.
        val starts = around(u.first(), k, START_R)
        var best = emptyList<Found>()
        fun offer(cost: Float, word: String, folded: String) {
            var at = top.size
            while (at > 0 && top[at - 1].cost > cost) at--
            top.add(at, Found(cost, word, folded))
            if (top.size > SHORTLIST) top.removeAt(SHORTLIST)
        }
        learned?.forEachReady { word, rank ->
            val folded = Words.fold(word)
            if (folded.length < 2 || folded[0] !in starts || folded.last() !in ends || dict.contains(word)) return@forEachReady
            val cost = letters(folded, trace, near, row, Float.MAX_VALUE)
            // Zapamiętana literówka zostaje literówką.
            if (cost < Float.MAX_VALUE && !dict.isFoldTwin(word) && !dict.isClearSlip(word)) offer(cost + rarity(maxOf(rank, LEARNED_RANK)), word, folded)
        }
        for (among in ROUNDS) {
            // Gorszy niż ostatni na podium już po samych literach: nie ma po co go sprawdzać.
            val podium = if (best.size == limit) best.last().total else Float.MAX_VALUE
            for (s in starts) dict.forEachBetween(s, ends, among, maybe = { letters, length, rank ->
                val worst = if (top.size < SHORTLIST) podium else minOf(podium, top.last().cost)
                rank in place || rarity(rank) + atLeast(letters, length, trace) <= worst + ROUNDING
            }) { word, folded, rank ->
                val worst = if (top.size < SHORTLIST) podium else minOf(podium, top.last().cost)
                val next = place.indexOf(rank).takeIf { it >= 0 && rank < LIFT_RANK }?.let { maxOf(0f, NEXT + NEXT_LIFT * Math.log((rank + 3.0) / (it + 1.0)).toFloat()) } ?: 0f
                val freq = rarity(rank) - next
                if (freq + letters(folded, trace, trace.rough, short, worst - freq) > worst + ROUNDING) return@forEachBetween
                val cost = freq + letters(folded, trace, near, row, worst - freq)
                if (cost >= worst) return@forEachBetween
                offer(cost, word, folded)
            }
            best = podium(top, limit) {
                SHAPE * shape(it.folded, near, k, u) + WHOLE * whole(it.folded, k, u) +
                    CONTEXT_MAX - (fits?.invoke(it.word)?.coerceIn(-CONTEXT_MAX, CONTEXT_MAX) ?: 0f)
            }
        }
        return best.map { Hit(it.word, it.total) }
    }

    /** Kara za rzadkość, policzona raz: logarytm dla stu tysięcy słów trwa dłużej niż reszta odsiewu. */
    private val rarity = FloatArray(RANKS) {
        FREQ * Math.log(it + 3.0).toFloat() + if (it > TAIL_FROM) TAIL * Math.log(it / TAIL_FROM.toDouble()).toFloat() else 0f
    }

    private fun rarity(rank: Int) = rarity[minOf(rank, RANKS - 1)]

    /** Koszt liter z zestawu [letters], gdyby każda trafiła idealnie. Powtórzone liczymy po najtańszej. */
    private fun atLeast(letters: Int, length: Int, t: Trace): Float {
        var sum = (length - Integer.bitCount(letters)) * t.lowest
        var m = letters
        while (m != 0) {
            val i = Integer.numberOfTrailingZeros(m)
            if (i < 26) sum += t.least[i]
            m = m and (m - 1)
        }
        return sum
    }

    /**
     * Najlepsze słowa z [top] (od najtańszych). Kara za kształt tylko dodaje, więc gdy sam koszt liter
     * przegrywa z ostatnim miejscem na podium, dalszych nie trzeba sprawdzać.
     */
    private inline fun podium(top: List<Found>, limit: Int, shape: (Found) -> Float): List<Found> {
        val best = ArrayList<Found>(limit + 1)
        for (f in top) {
            if (best.size == limit && f.cost >= best.last().total) break
            if (f.total.isNaN()) f.total = f.cost + shape(f)
            val at = best.indexOfFirst { it.total > f.total }.let { if (it < 0) best.size else it }
            best.add(at, f)
            if (best.size > limit) best.removeAt(limit)
        }
        return best
    }

    /**
     * Najniższy koszt ułożenia liter po kolei wzdłuż śladu: pierwsza na początku, ostatnia na końcu.
     * [near]: koszt litery w kolejnych punktach śladu albo ([Trace.rough]) najniższy w kolejnych jego kawałkach;
     * wtedy wynik jest za niski, ale nigdy za wysoki. Przerywa, gdy koszt przekroczy [max].
     */
    private fun letters(w: String, t: Trace, near: Array<FloatArray?>, row: FloatArray, max: Float): Float {
        val first = w[0] - 'a'
        val last = w[w.length - 1] - 'a'
        // Tyle co najmniej dołożą litery, których jeszcze nie ułożyliśmy. Ostatnia ma stałe miejsce.
        var rest = 0f
        for (j in 1 until w.length) {
            if (w[j] == w[j - 1]) continue
            if (near.getOrNull(w[j] - 'a') == null) return Float.MAX_VALUE
            rest += t.least[w[j] - 'a']
        }
        if (w[w.length - 1] != w[w.length - 2]) rest += t.end[last] - t.least[last]
        if (t.start[first] + rest > max + ROUNDING) return Float.MAX_VALUE
        row.fill(t.start[first])
        for (j in 1 until w.length) {
            if (w[j] == w[j - 1]) continue
            if (j == w.length - 1) return row[row.size - 1] + t.end[last]
            val c = near[w[j] - 'a']!!
            var best = Float.MAX_VALUE
            for (i in row.indices) {
                val v = row[i] + c[i]
                if (v < best) best = v
                row[i] = best
            }
            rest -= t.least[w[j] - 'a']
            if (best + rest > max + ROUNDING) return Float.MAX_VALUE
        }
        return row[row.size - 1]
    }

    /** Koszty liter dla jednego śladu, policzone raz dla wszystkich słów. */
    private class Trace(val near: Array<FloatArray?>) {
        /** Na początku i na końcu śladu. */
        val start = FloatArray(26) { c -> near[c]?.let { FIRST * (it.first() + BONUS) - BONUS } ?: 0f }
        val end = FloatArray(26) { c -> near[c]?.let { LAST * (it.last() + BONUS) - BONUS } ?: 0f }
        /** Najtańsze możliwe miejsce: słowo, któremu nawet tak brakuje do najlepszych, odpada od razu. */
        val least = FloatArray(26) { near[it]?.min() ?: 0f }
        val lowest = minOf(0f, least.min())
        /** Najtaniej w każdym kawałku śladu: szybki przesiew przed dokładnym liczeniem. */
        val rough = Array(26) { c -> near[c]?.let { n -> FloatArray(ROUGH) { i -> var m = Float.MAX_VALUE; for (x in 0 until N / ROUGH) m = minOf(m, n[i * (N / ROUGH) + x]); m } } }
    }

    /** Średni kwadrat odchylenia śladu od linii prostych między dopasowanymi literami. */
    private fun shape(w: String, near: Array<FloatArray?>, k: Map<Char, Pt>, u: List<Pt>): Float {
        val ls = w.filterIndexed { i, c -> i == 0 || w[i - 1] != c }
        val m = ls.length
        val pos = IntArray(m)
        if (m > 1) pos[m - 1] = N - 1
        if (m > 2) {
            // To samo co w letters(), ale z zapamiętaniem, w którym punkcie wypadła litera.
            val from = Array(m) { IntArray(N) }
            val row = FloatArray(N)
            for (j in 1 until m - 1) {
                val c = near[ls[j] - 'a']!!
                var best = Float.MAX_VALUE
                var arg = 0
                for (i in 0 until N) {
                    val v = row[i] + c[i]
                    if (v < best) { best = v; arg = i }
                    row[i] = best
                    from[j][i] = arg
                }
            }
            for (j in m - 2 downTo 1) pos[j] = from[j][pos[j + 1]]
        }
        val off = Offsets()
        for (j in 1 until m) {
            val a = k.getValue(ls[j - 1])
            val b = k.getValue(ls[j])
            for (i in pos[j - 1] until pos[j]) off.toSegment(u[i], a, b)
        }
        return off.cost()
    }

    /**
     * Średni kwadrat odchylenia w kolejnych punktach śladu. Kciuk często przesuwa cały ruch w jedną stronę
     * (prawy nie dociąga do „a”), więc wspólne przesunięcie kosztuje mniej niż takie samo, ale przypadkowe.
     */
    private class Offsets {
        private var n = 0
        private var sx = 0f
        private var sy = 0f
        private var sum = 0f

        fun add(dx: Float, dy: Float) {
            n++
            sx += dx
            sy += dy
            sum += dx * dx + dy * dy
        }

        fun toSegment(p: Pt, a: Pt, b: Pt) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = dx * dx + dy * dy
            val t = if (len == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0f, 1f)
            add(p.x - a.x - t * dx, p.y - a.y - t * dy)
        }

        fun cost(): Float = if (n == 0) 0f else sum / N - SHIFT * (sx * sx + sy * sy) / n / N
    }

    /**
     * Średni kwadrat odległości między śladem a idealnym ruchem dla słowa, punkt po punkcie. Łapie słowa
     * z zakrętami, których palec nie zrobił: „hesterami” zamiast „gestami”.
     */
    private fun whole(w: String, k: Map<Char, Pt>, u: List<Pt>): Float {
        val ideal = resample(idealPath(w, k) ?: return 0f, N)
        val off = Offsets()
        for (i in 0 until N) off.add(u[i].x - ideal[i].x, u[i].y - ideal[i].y)
        return off.cost()
    }

    /** Linia przez środki klawiszy liter słowa; podwójne litery to jeden punkt. Null: znak spoza klawiszy. */
    fun idealPath(folded: String, keys: Map<Char, Pt>): List<Pt>? {
        val out = ArrayList<Pt>(folded.length)
        var prev = ' '
        for (c in folded) {
            if (c == prev) continue
            out += keys[c] ?: return null
            prev = c
        }
        return out
    }

    /** Klawisze w promieniu [r] (w szerokościach klawisza), a gdy brak: najbliższy. */
    private fun around(p: Pt, keys: Map<Char, Pt>, r: Float): List<Char> {
        val within = keys.filter { dist2(it.value, p) <= r * r }.keys.toList()
        return within.ifEmpty { listOfNotNull(keys.minByOrNull { dist2(it.value, p) }?.key) }
    }

    fun length(p: List<Pt>): Float {
        var s = 0f
        for (i in 1 until p.size) s += dist(p[i - 1], p[i])
        return s
    }

    /** [n] punktów rozłożonych równo wzdłuż linii. */
    fun resample(p: List<Pt>, n: Int): List<Pt> {
        if (p.isEmpty()) return emptyList()
        val total = length(p)
        if (total == 0f || p.size == 1) return List(n) { p[0] }
        val step = total / (n - 1)
        val out = ArrayList<Pt>(n)
        out += p[0]
        var acc = 0f
        var prev = p[0]
        var i = 1
        while (i < p.size && out.size < n) {
            val cur = p[i]
            val d = dist(prev, cur)
            if (acc + d >= step && d > 0f) {
                val t = (step - acc) / d
                val q = Pt(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out += q
                prev = q
                acc = 0f
            } else {
                acc += d
                prev = cur
                i++
            }
        }
        while (out.size < n) out += p.last()
        return out
    }

    fun dist(a: Pt, b: Pt): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    }

    private fun dist2(a: Pt, b: Pt): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return dx * dx + dy * dy
    }
}
