package app.nivert.keyboard

// Czysty Kotlin, bez Androida: poprawki z kontekstu („u rob” -> „i rób”).

/**
 * Jak często dwa słowa stoją obok siebie w polskich tekstach (`kontekst.bin`, buduje `tools/kontekst.py`).
 * W pliku są same odciski par i liczby, bez słów. Czytany raz, tylko z pamięci.
 */
class Neighbors(private val data: ByteArray) {
    private val n = int(4)
    /** Początki co 16. kubełka; w środku dodajemy rozmiary. */
    private val starts = IntArray(n / 16 + 1)

    init {
        require(data.size > 8 && String(data, 0, 4) == "VKON")
        var sum = 0
        for (i in 0 until n) {
            if (i % 16 == 0) starts[i / 16] = sum
            sum += data[8 + i].toInt() and 0xFF
        }
    }

    private fun int(at: Int) = (0..3).fold(0) { a, i -> a or ((data[at + i].toInt() and 0xFF) shl (8 * i)) }

    /** Poziom 0..15 albo -1, gdy pary nie ma. */
    private fun level(key: Long): Int {
        val b = (((key ushr 32) * n) ushr 32).toInt()
        var at = starts[b / 16]
        for (i in b / 16 * 16 until b) at += data[8 + i].toInt() and 0xFF
        val mark = (key and 0xFFF).toInt()
        var p = 8 + n + 2 * at
        repeat(data[8 + b].toInt() and 0xFF) {
            val v = (data[p].toInt() and 0xFF) or ((data[p + 1].toInt() and 0xFF) shl 8)
            if (v ushr 4 == mark) return v and 15
            p += 2
        }
        return -1
    }

    /** log2 liczby wystąpień słowa (skrót z [hash]). */
    fun word(h: Long): Float = level(key(h, 0)).let { if (it < 0) RARE_WORD else WORD_MIN + it }

    /**
     * log2 liczby wystąpień pary. Gdy pary nie ma w pliku, wiemy tylko, że jest rzadka: mniej, niż wynikałoby
     * z przypadku, i mniej niż próg pliku. [seen] dostaje wtedy false.
     */
    fun pair(a: Long, b: Long, wa: Float = word(a), wb: Float = word(b)): Float {
        val l = level(key(a, b))
        seen = l >= 0
        return if (seen) PAIR_MIN + l else minOf(wa + wb - TOTAL - ABSENT, UNSEEN)
    }

    /** Tyle wystąpień pary (log2) dałby sam przypadek. */
    fun chance(wa: Float, wb: Float): Float = wa + wb - TOTAL

    /** Czy ostatnia [pair] była w pliku. Jeden wątek na raz. */
    var seen = false
        private set

    companion object {
        const val PAIR_MIN = 3.585f     // log2(12)
        private const val WORD_MIN = 7.644f     // log2(200)
        private const val RARE_WORD = 6f
        private const val TOTAL = 28.87f        // log2 liczby wszystkich słów
        private const val UNSEEN = 1f
        private const val ABSENT = 3f

        fun hash(w: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (b in w.toByteArray()) h = (h xor (b.toLong() and 0xFF)) * 0x100000001B3L
            return h
        }

        fun key(a: Long, b: Long): Long {
            var x = a * -0x61c8864680b583ebL + b
            x = (x xor (x ushr 32)) * -0x2917014799a6026dL
            x = (x xor (x ushr 32)) * -0x2917014799a6026dL
            return x xor (x ushr 32)
        }
    }
}

/**
 * Poprawia słowa, które same są poprawne, ale nie pasują do sąsiadów: po spacji patrzy na dwa ostatnie słowa
 * i jedno przed nimi. Porównuje, jak często tekst wygląda tak jak wpisany, a jak często tak jak po poprawce,
 * i odejmuje karę za założenie, że ktoś się pomylił.
 */
class ContextFixer(private val dict: Dictionary, private val near: Neighbors, private val agreement: Grammar? = null, private val shape: SentenceShape? = null) {

    /** Dwa słowa, które powinny być jednym: „w między czasie”. */
    fun join(before: String, a: String, b: String): String? = agreement?.join(before, a, b)

    private class Cand(val word: String, val cost: Float, val h: Long, val count: Float, val marks: Boolean = false)

    /** „I”, „I'm”: wielka litera nie znaczy, że to nazwa. */
    private fun String.isEnglishI() = this == "i" || startsWith("i'")

    /**
     * Możliwe zamiary: [w] (to, co teraz stoi w tekście, zawsze pierwsze) i słowa o jedną pomyłkę od [typed]
     * (to, co naprawdę wpisano, zanim zmieniła to autokorekta).
     */
    private fun candidates(w: String, typed: String, fixed: Boolean): List<Cand> {
        val known = dict.contains(typed)
        fun cand(x: String, cost: Float, marks: Boolean = false): Cand {
            val h = Neighbors.hash(x)
            // Nazwa pisana małą literą to rzadkość: „rob” to raczej „rób” niż „Rob”.
            val c = if (x == typed && !known) UNKNOWN_COUNT else near.word(h)
            return Cand(x, cost + (if (dict.display(x) != x && !x.isEnglishI()) NAME else 0f), h, c, marks)
        }
        // Rzadko która pomyłka daje akurat inne długie słowo, więc takie zwykle jest celowe.
        val meant = if (known && typed.length > 4) MEANT else 0f
        fun cost(x: String, marks: Boolean) = if (marks) MARKS else meant + when {
            x.length > typed.length -> MISSING
            x.length != typed.length -> LETTER
            // Sama końcówka to zwykle celowa odmiana („początki”), nie pomyłka.
            typed.length > 3 && x.dropLast(1) == typed.dropLast(1) -> KEY + ENDING
            else -> KEY
        }
        val out = arrayListOf(cand(w, if (w == typed) 0f else TWO))
        if (fixed) return out
        if (w != typed && known) out += cand(typed, 0f)
        dict.forEachNear(typed, !known) { x, marks ->
            if (x == w) out[0] = cand(w, cost(x, marks), marks)
            else if (!known || !x.startsWith(typed) && !typed.startsWith(x)) out += cand(x, cost(x, marks), marks)
            // Zgubiona ostatnia litera: „jes” -> „jest”. Dodanej nie ucinamy, bo „robiła” to nie „robił”.
            else if (x.startsWith(typed)) out += cand(x, meant + MISSING)
        }
        dict.lang.soundsLike[typed]?.forEach { x -> if (out.none { it.word == x }) out += cand(x, SOUND) }
        // „tą wiadomość” -> „tę wiadomość”: o tym, czy to biernik, decyduje następne słowo.
        if (typed == "tą") out += cand("tę", MARKS, true)
        // „powiem cię” -> „powiem ci”: inaczej nie ucinamy końcówek, ale te dwa słowa łatwo pomylić.
        if (typed == "cię" && w == typed) out += cand("ci", KEY)
        return out
    }

    /**
     * O ile bitów (log2) słowo jest częstsze po [prev] niż w ogóle; 0, gdy takiej pary nie znamy.
     * Do wyboru między kilkoma poprawkami literówki. Null: nie ma poprzedniego słowa.
     */
    fun fits(prev: String, prev2: String = ""): ((String) -> Float)? {
        val like = shape?.fits(prev2.lowercase(), prev.lowercase())
        if (prev.isEmpty()) return like?.let { l -> { w -> SHAPE * l(w) } }
        val h = Neighbors.hash(prev.lowercase())
        val c = near.word(h)
        return { w ->
            val x = Neighbors.hash(w)
            val n = near.word(x)
            val p = near.pair(h, x, c, n)
            val l = like?.invoke(w) ?: 0f
            // Dwa częste słowa, które nigdy nie stały obok siebie („pisałem jestem”), raczej do siebie nie pasują.
            if (near.seen) p - near.chance(c, n) + SHAPE_SEEN * l
            else SHAPE * l - if (like == null || w in SentenceShape.CLAUSE) 0f else ABSENT * (near.chance(c, n) - Neighbors.PAIR_MIN).coerceIn(0f, ABSENT_MAX)
        }
    }

    /** Sam wzorzec zdania, bez par słów. */
    fun like(prev: String, prev2: String): ((String) -> Float)? = shape?.fits(prev2.lowercase(), prev.lowercase())

    /** Czy [b] bywa zaraz po [a]. */
    fun together(a: String, b: String): Boolean {
        near.pair(Neighbors.hash(a.lowercase()), Neighbors.hash(b.lowercase()))
        return near.seen
    }

    /** Czy [b] stoi po [a] wyraźnie częściej, niż wynikałoby z przypadku (dla sklejonych: „dlantestu”). */
    fun joins(a: String, b: String): Boolean {
        // „niezawodowa”, „nienaukowy”: razem to zwykle poprawne słowo.
        if (a == "nie") return false
        val x = Neighbors.hash(a.lowercase())
        val y = Neighbors.hash(b.lowercase())
        val wx = near.word(x)
        val wy = near.word(y)
        val p = near.pair(x, y, wx, wy)
        return near.seen && p - near.chance(wx, wy) >= (if (minOf(a.length, b.length) < 3) JOINS_SHORT else 0f)
    }

    /**
     * [before]: słowo przed nimi albo "" (początek zdania), [a] i [b]: dwa ostatnie, małymi literami.
     * [keepA], [keepB]: tych nie ruszamy (imię, cofnięte przez użytkownika). Zwraca poprawioną parę albo null.
     * [typedA], [typedB]: co naprawdę wpisano, gdy autokorekta już coś zmieniła. Po następnym słowie wybieramy
     * jeszcze raz: „mape” to „mapę”, ale w „mape dziewczynki” raczej „małe”.
     * [margin]: o ile bitów poprawka musi być lepsza. Przy 0 to tylko propozycja do stuknięcia.
     */
    fun fix(
        before: String, a: String, b: String, keepA: Boolean = false, keepB: Boolean = false, margin: Float = MARGIN,
        typedA: String = a, typedB: String = b,
    ): Pair<String, String>? {
        agreement?.fix(before, a, b, keepA, keepB)?.let { return it }
        if (agreement?.good(before, a, b) == true) return null
        // Końcówka poprawiona z odmiany zostaje.
        val inflected = agreement?.settled(typedA, a) == true
        val first = before.isEmpty()
        val hb = if (first) 0 else Neighbors.hash(before)
        val cb = if (first) 0f else near.word(hb)
        val right = candidates(b, typedB, keepB)
        val left = candidates(a, if (inflected) a else typedA, keepA || inflected || first && a == typedA && a in OPENERS)
        // Czy to, co stoi w tekście, w ogóle spotyka się obok sąsiadów.
        val t = left[0]
        if (!first) near.pair(hb, t.h, cb, t.count)
        val knownLeft = !first && near.seen
        near.pair(t.h, right[0].h, t.count, right[0].count)
        val knownRight = near.seen
        var typed = 0f
        var typedMarks = 0f
        fun r0(r: Float, marks: Boolean) = if (marks || t.count <= DOUBT) r else maxOf(r, FLOOR)
        var best = Float.NEGATIVE_INFINITY
        var ba = left[0]
        var bb = right[0]
        for (x in left) {
            val l = if (first) x.count else near.pair(hb, x.h, cb, x.count)
            val seenLeft = first || near.seen
            // Zmienione słowo musi stać w tekstach obok sąsiadów, inaczej wygrywałyby rzadkie słowa. Jednego
            // sąsiada może nie znać tylko wtedy, gdy wpisane też go nie zna („testów kak na”).
            if (x !== left[0] && !seenLeft && knownLeft) continue
            // Zmienione słowo nie może pasować do poprzedniego gorzej niż wpisane: „wpisałem gestem więc” to nie „jestem”.
            val worse = if (first || x === left[0] || x.marks || shape == null) 0f else FORM * (shape.after(before, x.word) - shape.after(before, left[0].word)).coerceAtMost(0f)
            // Autokorekta wybrała już słowo pasujące do zdania: następne nie zamieni go na wyraźnie niepasujące.
            if (!first && x !== left[0] && x.word != a && a != typedA && !x.marks && shape != null &&
                shape.after(before, x.word) < shape.after(before, a) - MISFIT) continue
            for (y in right) {
                val r = near.pair(x.h, y.h, x.count, y.count)
                val same = x === left[0] && y === right[0]
                var s = l + r0(r, x.marks || y.marks) - x.count - x.cost - y.cost + worse
                if (!same && !(near.seen && seenLeft)) {
                    if (!near.seen && (knownRight || first || y !== right[0]) || !near.seen && !seenLeft) continue
                    if (!(x.marks || y.marks)) s -= ONE
                }
                if (same) { typed = s; typedMarks = l + r - x.count - x.cost - y.cost }
                // Ostatnie słowo nie ma jeszcze prawego sąsiada, więc zmiana musi być pewniejsza.
                if (y !== right[0]) s -= if (y.marks) LAST_MARKS else LAST
                s -= if (x.marks || y.marks) typedMarks else typed
                if (s > best) { best = s; ba = x; bb = y }
            }
        }
        if (best < margin || ba === left[0] && bb === right[0]) {
            // Biernik widać też po końcówce, gdy słów nie ma w danych: „tą klawiaturę”.
            val accusative = b.length > 4 && b.endsWith("ę") && !(b.endsWith("ję") && b[b.length - 3] in "aeuyi")
            return if (a == "tą" && !keepA && accusative && before !in WITH && dict.contains(b)) "tę" to b else agreement?.fixLast(before, a, b, keepA || inflected, keepB)
        }
        // „she dont” -> „she doesn't”: wybór między literówkami nie może wrócić do „don't”, skoro reguła znów by je zmieniła.
        if (ba !== left[0] && agreement?.fix("", before, ba.word)?.second == a) return if (bb === right[0]) null else a to bb.word
        return ba.word to bb.word
    }

    companion object {
        /** Na początku zdania zwykle z przecinkiem, więc w danych mało par: „no będę” to nie „bo będę”. */
        private val OPENERS = setOf("no", "ej", "oj", "hej", "ach", "och", "ok", "tak", "nie", "ee", "eh", "aha", "cóż", "dobra", "dzięki",
            "yes", "yeah", "yep", "nope", "well", "hi", "hello", "oh", "okay", "so", "thanks", "sorry", "please", "right")
        /** Po tych przyimkach „tą” jest dobre. */
        private val WITH = setOf("z", "ze", "za", "nad", "pod", "przed", "między", "poza", "ponad")
        // Kary w bitach (log2 szansy na pomyłkę).
        const val MARKS = 2f
        const val KEY = 6f
        const val LETTER = 10f
        /** Słowa mylone ze słuchu: „your” i „you're”. */
        const val SOUND = 4f
        /** Waga tego, że zamienione słowo gorzej pasuje do poprzedniego. */
        private const val FORM = 0.5f
        /** O tyle bitów gorzej do poprzedniego słowa: wyraźnie nie pasuje. */
        private const val MISFIT = 2f
        const val NAME = 4f
        const val LAST = 3f
        const val ENDING = 2f
        /** Poprawka, której nie da się opisać jedną pomyłką. */
        const val TWO = 12f
        /** Słowo spoza słownika: rzadsze niż każde znane. */
        const val UNKNOWN_COUNT = 4f
        /** Do tylu (log2 wystąpień) wpisane słowo samo jest podejrzane. */
        const val DOUBT = 7f
        /** Zgubiona litera: częstsza pomyłka niż dodana. */
        const val MISSING = 8f
        /** O tyle bitów częściej niż przypadkiem muszą stać obok siebie słowa, gdy jedno ma 1–2 litery („i cloud”). */
        const val JOINS_SHORT = 4f
        /** Długie słowo ze słownika rzadko powstaje przez pomyłkę. */
        const val MEANT = 4f
        /** Zmienione słowo zna tylko jednego sąsiada. */
        const val ONE = 2f
        /** Dopisanie ogonka w ostatnim słowie. */
        const val LAST_MARKS = 1f
        /** Rzadkiej pary nie karzemy bardziej, chyba że chodzi tylko o ogonek. */
        const val FLOOR = -4f
        const val MARGIN = 3f
        /** Do paska, gdy ktoś sam wrócił na słowo. */
        const val HINT = 0f
        /** Waga wzorca zdania, gdy pary słów nie znamy i gdy znamy. */
        private const val SHAPE = 1.15f
        private const val SHAPE_SEEN = 0.4f
        private const val ABSENT = 0.6f
        private const val ABSENT_MAX = 8f
    }
}
