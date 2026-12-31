package app.nivert.keyboard

// Czysty Kotlin, bez Androida: poprawki z odmiany („z moja aplikacja” -> „z moją aplikacją”).

/**
 * Zgubione „ą” i „ę” na końcu słów rodzaju żeńskiego oraz kilka stałych pomyłek. Rodzaj i przypadek poznaje po tym,
 * jakie inne końcówki słowa są w słowniku: „nowa” ma „nowej” i „nowych”, a „mapa” ma „mapę” i „mapą”.
 * [wrong]: słowa, przy których ten domysł zawodzi (`zgoda.txt`, buduje `tools/zgoda.py`).
 */
class Agreement(private val dict: Dictionary, private val near: Neighbors, private val wrong: Set<String>,
    /** Stałe zwroty (`zwroty.txt`): „tak na prawdę” -> „tak naprawdę”. */
    private val phrases: Map<String, String> = emptyMap(),
    private val cases: Cases? = null,
) : Grammar {

    /** „nowa”, „moja”, „druga”: przymiotnik w mianowniku. */
    private fun adjective(w: String): Boolean {
        if (w.length < 3 || !w.endsWith("a") || w in wrong || !dict.contains(w)) return false
        val s = w.dropLast(1)
        return dict.contains(s + "ą") && (dict.contains(s + "ej") || dict.contains(s + "iej")) &&
            (dict.contains(s + "ych") || dict.contains(s + "ich") || s.endsWith("j") && dict.contains(s.dropLast(1) + "ich"))
    }

    /** „mapa”, „aplikacja”: rzeczownik, który stoi tak tylko w mianowniku. */
    private fun noun(w: String): Boolean {
        if (w.length < 3 || !w.endsWith("a") || w in wrong || !dict.contains(w)) return false
        val s = w.dropLast(1)
        return dict.contains(s + "ą") && dict.contains(s + "ę") && !adjective(w)
    }

    /** „gramatykę”: sama końcówka mówi, że to biernik, więc wyjątki z [wrong] tu nie przeszkadzają. */
    private fun accusative(w: String): Boolean {
        val s = w.dropLast(1)
        return listOf("a", "ą").all { dict.contains(s + it) } && (dict.contains(s + "y") || dict.contains(s + "i"))
    }

    /** „napisze”, ale nie „wole”: obok są „napiszę” i „napiszesz”. */
    private fun firstPerson(w: String) = w.length > 2 && w.endsWith("e") && dict.contains(w.dropLast(1) + "ę") && dict.contains(w + "sz")

    /** „samotnie” od „samotny” to nie „samotnia”. */
    private fun adverb(w: String) = w.endsWith("nie") && dict.contains(w.dropLast(2) + "y")

    private fun pair(a: String, b: String) = near.pair(Neighbors.hash(a), Neighbors.hash(b))

    /** „chodzi o”, „walka o”: stoją razem dużo częściej, niż wynikałoby z przypadku. */
    private fun together(a: String, b: String): Boolean {
        if (a.isEmpty()) return false
        val x = near.word(Neighbors.hash(a))
        val y = near.word(Neighbors.hash(b))
        val p = near.pair(Neighbors.hash(a), Neighbors.hash(b), x, y)
        return near.seen && p - near.chance(x, y) > 2f
    }

    /** „ze” stoi tylko przed zbitką spółgłosek. Gdzie indziej to raczej „że” bez kropki. */
    private fun cluster(w: String) = w.length > 1 && w[0] !in VOWELS && w[1] !in VOWELS

    /** O ile bitów „-ą” jest po [prev] częstsze niż „-ę”. */
    private fun leansTo(prev: String, stem: String) = pair(prev, stem + "ą") - pair(prev, stem + "ę")

    /** [before]: słowo przed nimi albo "", wszystko małymi literami. Zwraca poprawioną parę albo null. */
    override fun fix(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean): Pair<String, String>? {
        phrase(before, a, b)?.let { now ->
            val (x, y) = now.takeIf { it.size == 2 } ?: return@let
            if ((!keepA || x == a) && (!keepB || y == b)) return x to y
        }
        if (!keepA && a in DOTTED) return "$a." to b
        // „ja napisze” -> „ja napiszę”, „ja nie chce” -> „ja nie chcę”.
        if (!keepB && (a == "ja" || before == "ja" && a in AFTER_I) && firstPerson(b)) return a to b.dropLast(1) + "ę"
        if (!keepB) {
            // „co chwile”, „na chwile” -> „na chwilę”.
            if (b == "chwile" && a in MOMENT) return a to "chwilę"
            // „z ta aktualizacja” -> „z tą”.
            if (b == "ta" && a in WITH && a != "za") return a to "tą"
            // „z tą aktualizacja” -> „z tą aktualizacją”, „z tą nowa” -> „z tą nową”.
            if (a == "tą" && before in WITH && (noun(b) || adjective(b))) return a to b.dropLast(1) + "ą"
            // „będziemy działa” -> „będziemy działać”. „Będzie” zostaje, bo „będzie gra” to dobre zdanie.
            if (a in WILL && b.length > 4 && b.endsWith("a") && VERB.all { dict.contains(b + it) } && !noun(b)) return a to b + "ć"
            val s = b.dropLast(1)
            // „z moja” -> „z moją”, „pod kropla” -> „pod kroplą”: po tych przyimkach nigdy nie ma mianownika.
            if (a in WITH && (a != "ze" || cluster(b)) && b !in SET_PHRASES && !(before == "co" && a == "za")) {
                // „za mała” to nie „za małą”.
                if (adjective(b)) return if (a == "za") null else a to s + "ą"
                if (noun(b)) return a to s + if (a == "z" || a == "ze" || a == "przed" || leansTo(a, s) >= if (a == "za") 0f else -SURE) "ą" else "ę"
            }
            // „nową aplikacja” -> „nową aplikację”, a po „z” „nową aplikacją”.
            if (a.endsWith("ą") && a !in LINKS && noun(b) && adjective(a.dropLast(1) + "a")) {
                // „z tą nową aplikacja” i „widzę tą nową aplikacja” wyglądają stąd tak samo, więc nie zgadujemy.
                if (before == "tą") return null
                val lean = leansTo(a, s)
                return a to s + if (before == "z" || before == "ze" || before in WITH && lean > -EVEN || before in BEING || lean > SURE) "ą" else "ę"
            }
        }
        // „małą aktualizacje” -> „małą aktualizację”: przymiotnik na „-ą” nie łączy się z liczbą mnogą.
        if (!keepB && b.length > 3 && b.endsWith("e") && a.endsWith("ą") && a !in LINKS && adjective(a.dropLast(1) + "a") && noun(b.dropLast(1) + "a")) {
            val s = b.dropLast(1)
            return a to s + if (before == "z" || before == "ze" || before in BEING) "ą" else "ę"
        }
        // „lepsza animacje” -> „lepszą animację”: przymiotnik na „-a” też nie łączy się z liczbą mnogą. „Zawierająca informacje” to co innego.
        if (!keepA && !keepB && b.length > 4 && b.endsWith("e") && a !in ALONE && !a.endsWith("ąca") && !adverb(b) && adjective(a) && noun(b.dropLast(1) + "a")) {
            val end = if (before == "z" || before == "ze" || before in BEING) "ą" else "ę"
            return a.dropLast(1) + "ą" to b.dropLast(1) + end
        }
        // „na chwilę obecna” -> „na chwilę obecną”, „gramatykę poprawna” -> „poprawną”.
        if (!keepB && a.length > 3 && a.endsWith("ę") && a !in ABIT && b !in ALONE && accusative(a) && adjective(b)) return a to b.dropLast(1) + "ą"
        // „bramkę zabezpieczająca” -> „bramkę zabezpieczającą”.
        if (!keepB && b.length > 5 && b.endsWith("ąca") && a.length > 3 && a !in ABIT && (a.endsWith("ę") || a.endsWith("ą")) && noun(a.dropLast(1) + "a") && adjective(b)) return a to b.dropLast(1) + "ą"
        if (keepA) return null
        // „ta informacje” -> „tę informację”.
        if (!keepB && a == "ta" && b.length > 4 && b.endsWith("e") && noun(b.dropLast(1) + "a")) return "tę" to b.dropLast(1) + "ę"
        // „popupu o góry” -> „u góry”, ale „chodzi o góry” zostaje.
        if (a == "o" && b == "góry" && !together(before, a)) return "u" to b
        // „zmienić ta okropną” -> „tę okropną”, a „z ta okropną” -> „z tą okropną”.
        if (a == "ta" && b.length > 3 && b.endsWith("ą") && b !in LINKS && before.endsWith("ć") && before !in BEING && adjective(b.dropLast(1) + "a")) return "tę" to b
        // „polszczyzna, która zbierasz” -> „którą zbierasz”: „która” nie łączy się z „ty”.
        if (a == "która" && b.length > 4 && b.endsWith("sz") && dict.contains(b.dropLast(2)) && dict.contains(b.dropLast(2) + "my")) return "którą" to b
        // „widać ze nie” -> „że nie”.
        if (a == "ze" && before in SAYS && b[0] !in "sszśźżwm") return "że" to b
        // „druga ikonkę” -> „drugą ikonkę”, „ta animację” -> „tę animację”.
        if (b.length > 3 && b.endsWith("ę") && b != "trochę" && a !in ALONE && noun(b.dropLast(1) + "a")) {
            if (before == "od") return null   // „od nowa tablicę…”
            if (a == "ta") return "tę" to b
            if (adjective(a)) return a.dropLast(1) + "ą" to b
        }
        // „zmniejszyć ta mleczność” -> „tę mleczność”, ale „może zniknąć ta możliwość” zostaje.
        if (a == "ta" && b.endsWith("ość") && before.endsWith("ć") && before !in BEING && pair(before, "tę") - pair(before, "ta") > SURE) return "tę" to b
        if (a == "że" && b in SELF) return "ze" to b
        return null
    }

    /** „do szkoła” -> „do szkoły”. Po sąsiadach, bo „nie na problemu” to „nie ma problemu”, a nie „na problem”. */
    override fun fixLast(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean) = cases?.fix(before, a, b, keepA, keepB)

    /** Następne słowo nie ma z „kroplą” zrobić z powrotem „kropla”. */
    override fun settled(typed: String, now: String) =
        typed != now && ((typed.endsWith("a") || typed.endsWith("e")) && now.dropLast(1) == typed.dropLast(1) && (now.endsWith("ą") || now.endsWith("ę")) ||
            cases?.sameWord(typed, now) == true)

    /** Poprawiony zwrot bez pierwszego słowa, jeśli patrzyliśmy na trzy. */
    private fun phrase(before: String, a: String, b: String): List<String>? =
        phrases["$before $a $b"]?.split(' ')?.drop(1) ?: phrases["$a $b"]?.split(' ')

    /** „w między czasie” -> „w międzyczasie”, „po za” -> „poza”, „że że” -> „że”. Zwraca słowo, w które sklejają się oba. */
    override fun join(before: String, a: String, b: String): String? = when {
        before == "w" && a == "między" && b in TIME -> "międzyczasie"
        a == b && a in TWICE -> a
        b in WOULD && a in COULD && dict.contains(a + b) -> a + b
        else -> phrase(before, a, b)?.singleOrNull()
    }

    companion object {
        /** Wszystkie reguły naraz. [open] czyta plik z assets. */
        fun load(dict: Dictionary, near: Neighbors, open: (String) -> ByteArray): Agreement {
            fun lines(name: String) = String(open(name)).split('\n').filter { it.isNotEmpty() }
            return Agreement(
                dict, near, lines("zgoda.txt").toSet(),
                lines("zwroty.txt").associate { it.substringBefore('\t') to it.substringAfter('\t') },
                Cases(Inflection(open("odmiana.bin"), dict), near),
            )
        }

        private val MOMENT = setOf("co", "na", "przez", "za")
        private val WILL = setOf("będę", "będziesz", "będziemy", "będziecie", "będą")
        private val VERB = listOf("ć", "m", "my", "sz")
        /** Po nich „ze” to zawsze „że” bez kropki. */
        private val SAYS = setOf("widać", "wiem", "wiesz", "wiadomo", "myślę", "mówi", "mówił", "mówiła", "uważam", "szkoda", "wydaje", "widzę", "dlatego", "okazuje", "pamiętaj", "mimo", "tylko", "chyba", "zauważyłem", "zauważyłam", "możliwe", "pewne")
        /** „Ja też chce”, „ja się ucze”: między „ja” a czasownikiem. */
        private val AFTER_I = setOf("nie", "też", "się", "już", "to", "tylko", "zawsze", "teraz", "zaraz", "tego", "ci", "cię", "go")
        /** „Mogło by” -> „mogłoby”. Innych czasowników nie sklejamy, bo „zadzwonił by zapytać” to „żeby”. */
        private val WOULD = setOf("by", "bym", "byś", "byśmy", "byście")
        private val COULD = listOf("mog", "by", "chcia", "mia", "musia", "wola", "przyda", "powin").flatMap { s ->
            if (s == "powin") listOf("powinno") else listOf("ł", "ła", "ło", "ły").map { s + it } + (if (s == "mog") "mogli" else if (s == "by") "byli" else s.dropLast(1) + "eli")
        }.toSet() + "mógł"
        private val WITH = setOf("z", "ze", "pod", "nad", "przed", "między", "za")
        private val BEING = setOf("jest", "jestem", "jesteś", "była", "byłam", "byłaś", "będzie", "będę", "będziesz", "zostanie", "zostanę", "została", "zostałam", "być", "zostać")
        /** Po nich zaczyna się nowe zdanie, więc mianownik jest dobry: „książka, którą mama kupiła”. */
        private val LINKS = setOf("którą", "jaką", "samą", "tą", "jedyną")
        /** Te stoją bez rzeczownika: „mama, która książkę czyta”, „sama kawę piję”. */
        private val ALONE = setOf("która", "jaka", "sama", "żadna", "każda", "jedna", "pewna", "ona")
        /** „z daleka”, „z grubsza”: stare zwroty, które wyglądają jak mianownik. */
        private val SET_PHRASES = setOf("daleka", "bliska", "wolna", "cicha", "lekka", "grubsza", "osobna", "głupia", "rzadka", "nagła", "dawna", "prosta", "pełna", "sucha", "gorąca", "pusta", "czysta", "niska", "wysoka", "polska", "ruska", "francuska", "angielska", "niemiecka", "włoska", "wiejska", "cudzoziemska", "obca", "świecka", "pańska", "chińska", "japońska", "amerykańska")
        /** Skróty, które przed następnym słowem dostają kropkę. */
        private val DOTTED = setOf("np", "itd", "itp", "tj", "tzn", "tzw")
        /** Tych słów nikt nie pisze celowo dwa razy pod rząd. */
        private val TWICE = setOf("a", "i", "w", "z", "na", "do", "od", "że", "się", "jest", "dla", "ale", "żeby")
        private const val VOWELS = "aeiouyąęó"
        private val SELF = setOf("sobą", "mną", "wszystkimi")
        private val TIME = setOf("czasie", "czas", "czasów", "czasu", "czasem")
        /** „Była trochę zmęczona”: to miara, a nie rzeczownik, do którego należy przymiotnik. */
        private val ABIT = setOf("trochę", "odrobinę")
        private const val EVEN = 1f
        private const val SURE = 3f
    }
}
