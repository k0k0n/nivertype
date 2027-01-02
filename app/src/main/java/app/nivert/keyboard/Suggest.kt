package app.nivert.keyboard

// Czysty Kotlin, bez zależności od Androida: podpowiedzi słów.

object Words {
    /** Litera bez ogonka. Bez mapy, bo przy starcie idzie przez to kilka milionów liter. */
    private fun plain(c: Char): Char = when (c) {
        'ą' -> 'a'
        'ć' -> 'c'
        'ę' -> 'e'
        'ł' -> 'l'
        'ń' -> 'n'
        'ó' -> 'o'
        'ś' -> 's'
        'ź', 'ż' -> 'z'
        else -> c
    }

    /** Znak, który ktoś musiał wpisać celowo: ogonek albo apostrof. */
    fun isMark(c: Char) = c == '\'' || plain(c) != c

    fun isApostrophe(c: Char) = c == '\'' || c == '’'

    /** Małe litery i prosty apostrof, tak jak w słownikach. */
    fun lower(s: String): String = s.lowercase().replace('’', '\'')

    /** Małe litery bez ogonków i apostrofów: "Żółw" -> "zolw", "don't" -> "dont". */
    fun fold(s: String): String {
        val low = lower(s)
        if (low.none(::isMark)) return low
        return buildString(low.length) { for (c in low) if (c != '\'') append(plain(c)) }
    }

    /** Słowo tuż przed kursorem: "ala ma ko" -> "ko". Apostrof liczy się tylko między literami: "don't". */
    fun currentWord(before: CharSequence?): String {
        if (before == null) return ""
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() ||
                i < before.length && i > 1 && isApostrophe(before[i - 1]) && before[i - 2].isLetter())) i--
        return before.subSequence(i, before.length).toString()
    }

    /**
     * „p9biera”: w środku słowa siedzi jedna cyfra z górnego rzędu, bo palec przytrzymał klawisz albo trafił wyżej.
     * Zwraca (wpisane, to samo z literą spod cyfry). Cyfra na początku albo końcu („mp3”, „3d”) to nie pomyłka.
     */
    fun digitSlip(before: CharSequence?): Pair<String, String>? {
        val tail = currentWord(before)
        if (before == null || tail.isEmpty()) return null
        val at = before.length - tail.length - 1
        if (at < 1 || before[at] !in '0'..'9') return null
        val head = currentWord(before.subSequence(0, at))
        if (head.isEmpty() || head.length + tail.length < 3) return null
        val start = at - head.length
        if (start > 0 && !before[start - 1].isWhitespace() && before[start - 1] !in "(„\"«[") return null
        val under = "qwertyuiop"[(before[at] - '1' + 10) % 10]
        return "$head${before[at]}$tail" to "$head$under$tail"
    }

    /** Reszta słowa za kursorem: "wo, i dalej" -> "wo". */
    fun wordAfter(after: CharSequence?): String {
        if (after == null) return ""
        var i = 0
        while (i < after.length && (after[i].isLetter() ||
                isApostrophe(after[i]) && i + 1 < after.length && after[i + 1].isLetter())) i++
        return after.subSequence(0, i).toString()
    }

    /** Słowo przed spacją za kursorem: "ala ma " -> "ma". Po interpunkcji albo bez spacji: "". */
    fun previousWord(before: CharSequence?): String {
        if (before == null || before.length < 2 || before[before.length - 1] != ' ') return ""
        return currentWord(before.subSequence(0, before.length - 1))
    }

    /**
     * Czy [word] na końcu [before] to kawałek adresu, e-maila albo nazwy użytkownika ("www.wroc", "jan@gmail",
     * "@jan_kow"). Takich nie poprawiamy i nie zapamiętujemy.
     */
    fun inAddress(before: CharSequence?, word: String): Boolean {
        val glued = before?.dropLast(word.length)?.takeLastWhile { !it.isWhitespace() } ?: return false
        if (missedSpace(before, word) != null) return false
        if (glued.isEmpty()) return false
        val last = glued[glued.length - 1]
        return glued.any { it in "@_#=&\\" } || "//" in glued ||
            last == '.' && glued.length > 1 && glued[glued.length - 2].isLetterOrDigit() ||
            last.isDigit() && glued.any { it.isLetter() }
    }

    /** W pasku adresu: ostatni kawałek bez spacji ma kropkę, ukośnik albo zaczyna się od „www”. */
    fun looksLikeAddress(before: CharSequence?): Boolean {
        val last = before?.takeLastWhile { !it.isWhitespace() } ?: return false
        return last.any { it in "./:@_#=&?\\%" } || last.startsWith("www", ignoreCase = true)
    }

    /**
     * „aoem.sie”: palec trafił w kropkę zamiast w spację. Zwraca słowo przed kropką albo null, gdy to adres
     * („onet.pl”, „www.wroc”), skrót („m.in”) albo coś z cyframi.
     */
    fun missedSpace(before: CharSequence?, word: String): String? {
        val glued = before?.dropLast(word.length)?.takeLastWhile { !it.isWhitespace() } ?: return null
        if (word.length < 2 || !word[0].isLowerCase() || word in DOMAINS || glued.length < 2 || glued.last() != '.') return null
        val a = currentWord(glued.dropLast(1))
        val rest = glued.dropLast(a.length + 1)
        if (a.isEmpty() || a.lowercase() in DOT_BEFORE || rest.any { it.isLetterOrDigit() || it in "@_#=&\\/:" }) return null
        return a
    }

    /** Końcówki adresów i plików. */
    val DOMAINS = "pl com org net eu info io gov edu biz de uk cz sk fr it es app dev tv me co ai gg html php pdf jpg png txt doc docx xls xlsx csv zip rar apk mp3 mp4 mkv gif webp svg md yml yaml json xml js ts css py kt kts sh exe log".split(' ').toSet()
    private val DOT_BEFORE = "www com np m in itp itd tj tzn tzw dr mgr prof ul al nr tel godz św ks inż pt min wg zł gr str art ust pkt tys mln mld os im red gen płk por woj ok ur zm lek hab prok ps ds cd".split(' ').toSet()

    /** Słowo, po którym wejdzie słowo z gestu: "ala ma" i "ala ma " -> "ma"; po interpunkcji "". */
    fun wordBeforeSwipe(before: CharSequence?): String = currentWord(before).ifEmpty { previousWord(before) }

    /** Dwa ostatnie słowa przed spacją, rozdzielone samą spacją: "ala ma kota " -> (ma, kota). */
    fun pairBefore(before: CharSequence?): Pair<String, String>? {
        val b = previousWord(before)
        if (b.isEmpty()) return null
        val rest = before!!.subSequence(0, before.length - 1 - b.length)
        val a = previousWord(rest)
        return if (a.isEmpty()) null else a to b
    }

    /**
     * Trzy ostatnie słowa (tekst kończy się słowem), rozdzielone samą spacją: "to jest dom" -> (to, jest, dom).
     * Pierwsze jest puste, gdy przed nim jest interpunkcja albo początek. Null, gdy nie ma dwóch.
     */
    fun lastThree(before: CharSequence?): Triple<String, String, String>? {
        val c = currentWord(before)
        if (c.isEmpty()) return null
        val rest = before!!.subSequence(0, before.length - c.length)
        val b = previousWord(rest)
        if (b.isEmpty()) return null
        return Triple(previousWord(rest.subSequence(0, rest.length - 1 - b.length)), b, c)
    }

    /** Początek bieżącego zdania, bez ostatniego słowa. [cut]: tekst czytany od środka, więc pierwsze słowo jest niepewne. */
    fun sentenceBefore(text: CharSequence, cut: Boolean): String {
        val end = text.length - currentWord(text).length
        var from = text.subSequence(0, end).indexOfLast { it in ".!?\n" } + 1
        if (from == 0 && cut) from = text.subSequence(0, end).indexOfFirst { it == ' ' } + 1
        return text.subSequence(from, end).toString().trimStart()
    }

    /** Wielkość liter jak w tym, co wpisano: "Ko" -> "Kot", "KO" -> "KOT". */
    fun matchCase(word: String, typed: String): String = when {
        typed.isEmpty() || !typed[0].isUpperCase() -> word
        typed.length > 1 && typed.all { it.isUpperCase() } -> word.uppercase()
        else -> word.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Słownik do podpowiedzi. [ranked] to słowa od najczęstszego: zwykłe małymi literami, a nazwy tak,
 * jak się je pisze („Wrocław”, „YouTube”). W środku wszystko jest małymi, pisownię dodaje [display].
 * Szukanie po początku słowa bez ogonków, kolejność według częstości.
 */
class Dictionary(ranked: List<String>, val lang: Lang = Lang.PL) {
    private val words = Array(ranked.size) { ranked[it].lowercase() }
    private val cased = HashMap<String, String>()
    private val keys: Array<String>
    private val ranks: IntArray
    // Skrót każdego klucza (zestaw liter, długość, ostatnia litera): odsiew bez zaglądania do napisów,
    // bo przeglądanie dziesiątek tysięcy napisów po kolei jest wolne.
    private val masks: IntArray
    private val lengths: ByteArray
    private val ends: CharArray

    init {
        for (i in words.indices) if (words[i] != ranked[i]) cased[words[i]] = ranked[i]
        val folded = Array(words.size) { Words.fold(words[it]) }
        ranks = sorted(folded)
        keys = Array(ranks.size) { folded[ranks[it]] }
        masks = IntArray(keys.size) { letters(keys[it]) }
        lengths = ByteArray(keys.size) { minOf(keys[it].length, 127).toByte() }
        ends = CharArray(keys.size) { keys[it].last() }
    }

    /** Kolejność alfabetyczna (przy równych częstsze pierwsze). Sortuje liczby, nie napisy: kilka razy szybciej. */
    private fun sorted(folded: Array<String>): IntArray {
        if (folded.size >= 1 shl INDEX_BITS || folded.any { w -> w.any { it !in 'a'..'z' } }) {
            return folded.indices.sortedWith(compareBy<Int> { folded[it] }.thenBy { it }).toIntArray()
        }
        val order = IntArray(folded.size) { it }
        fun sort(from: Int, to: Int, skip: Int) {
            // 8 liter po 5 bitów (0 = koniec słowa), a dalej numer słowa.
            val packed = LongArray(to - from) {
                val w = folded[order[from + it]]
                var x = 0L
                for (j in skip until skip + 8) x = (x shl 5) or (if (j < w.length) (w[j] - 'a' + 1).toLong() else 0L)
                (x shl INDEX_BITS) or order[from + it].toLong()
            }
            packed.sort()
            for (i in packed.indices) order[from + i] = (packed[i] and ((1L shl INDEX_BITS) - 1)).toInt()
            var i = 0
            while (i < packed.size) {
                val x = packed[i] ushr INDEX_BITS
                var end = i + 1
                while (end < packed.size && packed[end] ushr INDEX_BITS == x) end++
                // Te same 8 liter i ciąg dalszy: rozstrzygają następne.
                if (end - i > 1 && x and 31L != 0L) sort(from + i, from + end, skip + 8)
                i = end
            }
        }
        sort(0, order.size, 0)
        return order
    }

    val size get() = words.size

    /** Właściwa pisownia: "wrocław" -> "Wrocław"; zwykłe słowa bez zmian. */
    fun display(word: String): String = cased[word] ?: word

    /** [learned]: słowa użytkownika, wchodzą między słownikowe według tego, jak często były użyte. */
    fun suggest(typed: String, limit: Int = 3, learned: UserWords? = null, fits: ((String) -> Float)? = null): List<String> {
        if (typed.isEmpty() || limit <= 0) return emptyList()
        if (fits != null) return starting(typed, POOL, learned)
            .map { closer(it.first, fits(it.second)) to it.second }.sortedBy { it.first }.take(limit)
            .map { Words.matchCase(display(it.second), typed) }
        return starting(typed, limit, learned).map { Words.matchCase(display(it.second), typed) }
    }

    /** Najczęstsze słowa zaczynające się od [typed], z rangami. */
    private fun starting(typed: String, limit: Int, learned: UserWords?): List<Pair<Int, String>> {
        val low = Words.lower(typed)
        val prefix = Words.fold(low)
        // Pary (ranga, słowo): mniejsza ranga = lepsza podpowiedź.
        val best = ArrayList<Pair<Int, String>>(limit + 1)
        fun offer(rank: Int, word: String) {
            if (best.size == limit && rank >= best.last().first) return
            if (best.any { it.second == word }) return
            val at = best.indexOfFirst { it.first > rank }.let { if (it < 0) best.size else it }
            best.add(at, rank to word)
            if (best.size > limit) best.removeAt(limit)
        }
        for (i in lowerBound(prefix) until lowerBound(prefix + LAST_CHAR)) {
            val r = ranks[i]
            if (best.size == limit && r >= best.last().first) continue
            if (sameMarks(low, words[r])) offer(r, words[r])
        }
        learned?.forEachReady { w, rank ->
            if (Words.fold(w).startsWith(prefix) && sameMarks(low, w) && !isFoldTwin(w)) offer(rank, w)
        }
        return best
    }

    /**
     * Słowa podobne do [typed] (jedna literówka albo inne ogonki), od najlepszego: do wyboru, gdy ktoś
     * wraca kursorem na gotowe słowo. [expected]: słowa, które często stoją po poprzednim, idą wyżej.
     */
    fun similar(typed: String, expected: List<String> = emptyList(), limit: Int = 3, fits: ((String) -> Float)? = null): List<String> {
        val low = Words.lower(typed)
        if (low.length < 2 || !low.all { it.isLetter() }) return emptyList()
        val key = Words.fold(low)
        val found = HashMap<Int, Int>()
        for (e in Typos.edits(key) + key) {
            var i = lowerBound(e)
            while (i < keys.size && keys[i] == e) {
                val r = ranks[i++]
                if (r >= RARE_RANK || words[r] == low) continue
                val c = (r + 20) / (if (words[r] in expected) 50 else 1) / (if (e == key) 10 else 1)
                found[r] = if (fits == null) c else closer(c, fits(words[r]))
            }
        }
        return found.entries.sortedWith(compareBy({ it.value }, { it.key })).take(limit)
            .map { Words.matchCase(display(words[it.key]), typed) }
    }

    /**
     * Znane słowa o jedną pomyłkę od [w] (małe litery), dla poprawek z kontekstu. Drugi argument: różnią się
     * tylko ogonkami. Wpisane ogonki zostają. [any]: także rzadkie (gdy [w] nie ma w słowniku).
     */
    fun forEachNear(w: String, any: Boolean = false, block: (String, Boolean) -> Unit) {
        val key = Words.fold(w)
        val marks = w.filter { Words.isMark(it) }
        fun offer(e: String, same: Boolean) {
            var i = lowerBound(e)
            while (i < keys.size && keys[i] == e) {
                val r = ranks[i++]
                val x = words[r]
                if (r < (if (x.length <= 3) CONTEXT_SHORT else if (any || same) words.size else CONTEXT_RANK) && x != w && (if (same) sameMarks(w, x) else marks.all { it in x })) block(x, same)
            }
        }
        offer(key, true)
        for (e in Typos.edits(key)) offer(e, false)
    }

    /** Czy słowo jest w słowniku (bez względu na wielkość liter). */
    fun contains(word: String): Boolean {
        val low = Words.lower(word)
        val key = Words.fold(low)
        var i = lowerBound(key)
        while (i < keys.size && keys[i] == key) if (words[ranks[i++]] == low) return true
        return false
    }

    /**
     * Autokorekta: poprawka dla słowa albo null. Po kolei:
     * 1. Brak albo zły ogonek: "sie" -> "się", "zolw" -> "żółw", "żle" -> "źle".
     * 2. Jedna literówka (od 3 liter): sąsiedni klawisz, zamienione litery, litera za dużo
     *    lub za mało. Tylko na dość częste słowo, żeby nie psuć rzadkich odmian.
     * 3. Zgubiona spacja: "niewiem" -> "nie wiem" (oba słowa bardzo częste).
     * 4. Dwie literówki w dłuższym słowie (od 5 liter, pierwsza litera się zgadza).
     * Słowo, które jest w słowniku, ruszamy tylko, gdy jest bardzo rzadkie (słownik z napisów
     * ma trochę literówek), a obok jest dużo częstsze słowo tej samej długości.
     * Słów użytkownika i słów, które ktoś cofnął ([keep]), nie ruszamy.
     * [sentenceStart]: wielka litera z początku zdania, nie imię.
     * [pair]: czy drugie słowo często stoi po pierwszym. Dzięki temu rozdzielamy też rzadsze słowa
     * („znaminadzieję” nie, „mamnadzieję” tak) i trafienie w literę zamiast w spację („takbjest”).
     * [fits]: o ile bitów słowo jest częstsze po poprzednim słowie niż w ogóle ([ContextFixer.fits]): przy kilku
     * możliwych poprawkach wybieramy pasującą do zdania.
     * [deep]: także dwie literówki (wolniejsze, kilka ms): przy spacji tak, w pasku podczas pisania nie.
     */
    fun correct(
        typed: String, learned: UserWords? = null, keep: Set<String> = emptySet(),
        sentenceStart: Boolean = false, deep: Boolean = true,
        pair: ((String, String) -> Boolean)? = null, fits: ((String) -> Float)? = null,
    ): String? {
        val low = Words.lower(typed)
        if (low in keep) return null
        val fix = fixTypo(typed, learned, keep, sentenceStart, deep, pair, fits)
        // Angielskie „i” to „I”.
        if (typed.length == 1) return cased[low]?.takeIf { it != typed }
        // Nazwa dostaje swoją pisownię, także gdy literówki nie było: "wrocław" -> "Wrocław".
        val name = cased[fix?.lowercase() ?: low] ?: return fix
        if (typed.drop(1).any { it.isUpperCase() }) return fix
        return Words.matchCase(name, typed).takeIf { it != typed }
    }

    private fun fixTypo(
        typed: String, learned: UserWords?, keep: Set<String>, sentenceStart: Boolean, deep: Boolean,
        pair: ((String, String) -> Boolean)?, fits: ((String) -> Float)?,
    ): String? {
        if (typed.length < 2 || !typed.all { it.isLetter() || Words.isApostrophe(it) }) return null
        val low = Words.lower(typed)
        // Skróty i nazwy w stylu "USA", "iPhone", "McDonald": bez poprawiania.
        if (typed.drop(1).any { it.isUpperCase() }) return strayShift(typed, low, learned, keep)
        if (low in keep) return null
        if ('\'' in low) return movedApostrophe(low)?.let { Words.matchCase(it, typed) }
        // Przyimek stuknięty dwa razy: „ww domu”.
        if (low in lang.doubled) return Words.matchCase(low.take(1), typed)
        // Nauczone słowo chroni, chyba że to słowo ze słownika bez ogonków ("ktore"): takie
        // trafiały do nauczonych w 0.9, zanim była autokorekta.
        // Oczywista literówka („woec”) też potrafiła tam trafić, więc sama z siebie nie chroni.
        val uses = learned?.count(low) ?: 0
        if (uses >= UserWords.MIN_USES && !isFoldTwin(low) && (uses >= UserWords.SURE_USES || !isClearSlip(low))) return null
        val known = rankOf(low)
        if (known in 0 until RARE_RANK) return null
        val key = Words.fold(low)
        // Wielka litera w środku zdania to często imię ("Kasia" nie może stać się "Kasa"): tylko ogonki.
        val name = typed[0].isUpperCase() && !sentenceStart

        if (known < 0) {
            lang.fixed[key]?.let { return Words.matchCase(it, typed) }
            bestFolded(key, low)?.let { return Words.matchCase(slip(key, low, it, fits) ?: it, typed) }
        }
        // „ortografi” -> „ortografii”: po „f”, „g”, „k”, „l”, „r” i „n” drugie „i” ginie najłatwiej, a innego takiego słowa nie ma.
        if (lang == Lang.PL && known < 0 && low.length > 5 && low.endsWith("i") && low[low.length - 2] in "fgklrnmbp" && rankOf(low + "i") >= 0) return Words.matchCase(low + "i", typed)
        if (low.length < 3 || name) return null
        // Bez samogłosek to zwykle skrót ("nwm", "pzdr"). Poprawiamy tylko trafienie w sąsiedni klawisz
        // zamiast w samogłoskę i tylko na bardzo częste słowo: "jwst" -> "jest", "gdt" -> "gdy".
        if (low.none { it in VOWELS }) {
            return if (known < 0 && low !in lang.shortForms) (noVowel(key, fits) ?: twoKeys(key, TWO_KEYS_BARE, fits))?.let { Words.matchCase(it, typed) } else null
        }

        // "nie" z czasownikiem napisane razem: "niewiem" -> "nie wiem", "niemam" -> "nie mam".
        if (lang == Lang.PL && low.startsWith("nie") && low.length > 4) {
            val rest = low.substring(3)
            val verb = if (rest in NIE_VERBS) rest else if (known < 0) closest(rest).let { if (it >= 0) words[it] else rest } else rest
            if (verb in NIE_VERBS) return Words.matchCase("nie $verb", typed)
            if (known < 0 && rest.length >= 4) oneSlip(rest).let { if (it >= 0 && words[it] in NIE_VERBS) return Words.matchCase("nie " + words[it], typed) }
        }
        // Chybiony klawisz w samym „nie”: „noewiem”.
        if (lang == Lang.PL && known < 0 && low.length >= 6 && low.substring(3) in NIE_VERBS && Typos.onlyNeighbors(low.substring(0, 3), "nie", 1))
            return Words.matchCase("nie " + low.substring(3), typed)

        val joined = if (known < 0 && pair != null) splitPair(low, pair) else null

        // „skrajnycj”, „animacjs”: tak nie kończy się żadne słowo, więc to nie odmiana, tylko chybiony klawisz.
        val oddEnd = known < 0 && key.length >= 6 && (key.takeLast(2) !in endings || lang == Lang.PL && key.endsWith("cjs"))
        // Brakująca w słowniku odmiana ("wyglądowo", gdy jest tylko rzadkie "wyglądowi"): zostaje.
        // Zmieniamy je tylko na bardzo częste słowo, i to nie na końcu: "zorbić" -> "zrobić".
        val inflected = lang == Lang.PL && known < 0 && joined == null && !oddEnd && looksLikeInflection(key)

        var bestCost = if (inflected) INFLECTED_RANK else maxRank1(key.length)
        var best: String? = null
        val marks = low.filter { Words.isMark(it) }
        // Zgubiona albo dodatkowa litera to rzadsza pomyłka niż sąsiedni klawisz: ranga x2.
        fun cost(rank: Int, e: String) = if (e.length == key.length) rank else rank * 2
        // Słowo, które często stoi po poprzednim, liczy się jak odpowiednio częstsze.
        fun near(cost: Int, w: String) = if (fits == null || known in 0 until HIDDEN_RANK) cost else closer(cost, fits(w))
        for (e in Typos.edits(key)) {
            // Słowo ze słownika: bez skracania ("tnie" to nie literówka od "nie"),
            // a krótkie tylko z zamienionymi literami ("nei" -> "nie", ale "tal" zostaje).
            if (known >= 0 && (e.length < key.length || (key.length < 4 && !swapped(key, e)))) continue
            var j = lowerBound(e)
            while (j < keys.size && keys[j] == e) {
                val r = ranks[j++]
                val raw = cost(r, e)
                val c = near(raw, words[r])
                // Zdanie wybiera między poprawkami, ale nie zabrania jedynej: „pisałem hestem” to dalej literówka.
                if (if (best == null) minOf(raw, c) >= bestCost else c >= bestCost) continue
                // Inna końcówka na rzadkie słowo to raczej brakująca w słowniku odmiana niż
                // literówka: "wyglądowo" nie może stać się "wyglądowi".
                if ((inflected || known >= 0 || r > RARE_ENDING_RANK) && !oddEnd && endingOnly(key, e)) continue
                val w = words[r]
                if (marks.all { it in w }) { bestCost = c; best = w }
            }
        }
        if (known >= 0) {
            // Rzadkie słowo ze słownika: tylko gdy poprawka jest co najmniej 200 razy częstsza.
            // Bez rozdzielania: "aleja", "niekiedy" czy "niedobra" to poprawne słowa.
            val fix = best?.takeIf { bestCost * KNOWN_RATIO <= known } ?: if (low.length == 3 && marks.isEmpty() && known >= ODD_RANK) shortSlip(key) else null
            return fix?.let { Words.matchCase(it, typed) }
        }
        // Częste słowo użytkownika też może być poprawką.
        learned?.forEachReady { w, rank ->
            val f = Words.fold(w)
            if (cost(rank, f) < bestCost && Typos.oneEdit(key, f)) { bestCost = cost(rank, f); best = w }
        }
        // Dwa częste słowa obok siebie przebijają literówkę od rzadszego słowa.
        if (joined != null && joined.first <= bestCost.toLong() * JOINED) return Words.matchCase(joined.second, typed)
        best?.let {
            // Przed przysłówkiem przyimka nie ma: „wrewelacyjnie” -> „rewelacyjnie”.
            // "wnajbliższym": zamiast kasować pierwszą literę, oddzielamy ją jako przyimek albo spójnik.
            val b = low.substring(1)
            val alone = pair != null && it == b && (!b.endsWith("nie") || pair(low.substring(0, 1), b)) && low[0].toString() in lang.single &&
                low[0] != b[0] && low[0] !in Typos.neighbors(key[1])
            return Words.matchCase(if (alone) display(low.substring(0, 1)) + " " + display(b) else it, typed)
        }

        if (deep) gluedAnd(low)?.let { return Words.matchCase(it, typed) }
        if (inflected) return null
        split(low, SPLIT_RANK)?.let { return Words.matchCase(it, typed) }
        if (deep) splitLong(low, pair)?.let { return Words.matchCase(it, typed) }
        if (deep && pair != null) splitPlain(low)?.let { return Words.matchCase(it, typed) }
        // „kpge”, „kedt”. Dwie samogłoski to często imię albo nazwa: „vera”, „sudo”.
        if (marks.isEmpty() && low.count { it in VOWELS } == 1) twoKeys(key, TWO_KEYS_RANK, fits)?.let { return Words.matchCase(it, typed) }
        if (deep && low.length >= 5) twoEdits(key, marks, fits)?.let { return Words.matchCase(it, typed) }
        if (deep) (splitLoose(low) ?: splitTiny(low))?.let { return Words.matchCase(it, typed) }
        return null
    }

    /** Apostrof nie w tym miejscu: „do'nt” -> „don't”. Innych słów z apostrofem nie ruszamy („Kennedy'ego”). */
    private fun movedApostrophe(low: String): String? {
        if (rankOf(low) >= 0) return null
        val key = Words.fold(low)
        var i = lowerBound(key)
        while (i < keys.size && keys[i] == key) words[ranks[i++]].let { if ('\'' in it) return it }
        return null
    }

    /**
     * Litera znad spacji zamiast niej między dwoma częstymi słowami, które rzadko stoją obok siebie: „tocpowinna”,
     * „nanwideo”. Dopiero gdy nic innego nie pasuje, bo o tym, że to dwa słowa, świadczy sama litera.
     */
    private fun splitPlain(low: String): String? {
        if (low.length < 7) return null
        var best = 2 * PLAIN_RANK
        var out: String? = null
        for (i in 1 until low.length - 3) {
            if (low[i] !in OVER_SPACE) continue
            val a = low.substring(0, i)
            val b = low.substring(i + 1)
            // „numerbloku” to „numer bloku”, a nie „numer loku”: tu litera nie jest chybioną spacją.
            if (a.length == 1 && a !in lang.single || b.length < 4 ||
                low.length - i > 4 && closest(low.substring(i)) in 0 until HIDDEN_RANK) continue
            val x = if (a.length == 1) 0 else closest(a)
            val y = closest(b)
            if (x !in 0 until (if (a.length < 4) PLAIN_SHORT else PLAIN_RANK) || y !in 0 until PLAIN_RANK || x + y >= best) continue
            best = x + y
            out = (if (a.length == 1) display(a) else display(words[x])) + " " + display(words[y])
        }
        return out
    }

    /** Shift zahaczony w środku słowa: „podlacOne” -> „podłączone”. Tylko gdy małymi literami to zwykłe słowo. */
    private fun strayShift(typed: String, low: String, learned: UserWords?, keep: Set<String>): String? {
        if (low.length < 4 || low in keep || low in cased || typed[0].isUpperCase() || typed.count { it.isUpperCase() } != 1) return null
        if ((learned?.count(low) ?: 0) >= UserWords.MIN_USES) return null
        // Wielka druga litera to zwykle nazwa („iPhone”, „eBay”, „mBank”): tylko bardzo częste słowo („jEst”).
        val brand = typed[1].isUpperCase()
        var r = closest(low)
        if (r < 0 && !brand && low.length >= 7) r = fixTypo(low, learned, keep, false, false, null, null)?.let(::rankOf) ?: -1
        return if (r in 0 until (if (brand) BRAND_RANK else if (low.length < 6) RARE_RANK else HIDDEN_RANK) && words[r].lowercase() !in cased) words[r] else null
    }

    /** Wpisane bez ogonków pasuje do rzadkiego słowa, a o jedną pomyłkę obok jest dużo częstsze: „dziasla” to „działa”, nie „dziąsła”. */
    private fun slip(key: String, low: String, folded: String, fits: ((String) -> Float)?): String? {
        val rare = rankOf(folded)
        if (rare < RARE_RANK || key.length < 5 || low != key) return null
        var best: String? = null
        var bestCost = rare / SLIP
        for (e in Typos.edits(key)) {
            if (endingOnly(key, e)) continue
            var j = lowerBound(e)
            while (j < keys.size && keys[j] == e) {
                val r = ranks[j++]
                val c = (if (e.length == key.length) r else r * 2).let { if (fits == null) it else closer(it, fits(words[r])) }
                if (c < bestCost) { bestCost = c; best = words[r] }
            }
        }
        return best
    }

    /** Trzy litery, które są wyjątkowo rzadkim słowem, a jeden klawisz obok stoi bardzo częste: „gir” -> „git”. */
    private fun shortSlip(key: String): String? {
        var best = SHORT_RANK
        for (i in key.indices) for (c in Typos.neighbors(key[i])) {
            val r = foldRank(key.replaceRange(i, i + 1, c.toString()))
            if (r in 0 until best) best = r
        }
        return if (best < SHORT_RANK) words[best] else null
    }

    /** Sklejone „i” oraz jeden chybiony klawisz w długim słowie za nim: „iautokorekra” -> „i autokorekta”. */
    private fun gluedAnd(low: String): String? {
        if (lang.prefixes == null || low[0] != 'i' || low.length < GLUED_LENGTH + 1) return null
        val rest = low.substring(1)
        if (closest(rest) >= 0) return null
        val key = Words.fold(rest)
        var best = GLUED_RANK
        for (i in key.indices) for (c in Typos.neighbors(key[i])) {
            val r = foldRank(key.replaceRange(i, i + 1, c.toString()))
            if (r in 0 until best && rest.all { !Words.isMark(it) || it in words[r] }) best = r
        }
        return if (best < GLUED_RANK) "i " + display(words[best]) else null
    }

    /** Bardzo częste słowo z jednym chybionym klawiszem: „woem” -> „wiem”. Ranga albo -1. */
    private fun oneSlip(w: String): Int {
        val key = Words.fold(w)
        var best = SLIP_PART
        for (i in key.indices) for (c in Typos.neighbors(key[i])) {
            val e = key.substring(0, i) + c + key.substring(i + 1)
            var j = lowerBound(e)
            while (j < keys.size && keys[j] == e) best = minOf(best, ranks[j++])
        }
        return if (best < SLIP_PART) best else -1
    }

    /**
     * Czy słowo wygląda na odmianę spoza słownika: są słowa różniące się tylko ostatnią literą,
     * ale wszystkie rzadkie. Gdy któreś jest częste ("jesten" -> "jestem"), to raczej literówka.
     */
    private fun looksLikeInflection(key: String): Boolean {
        if (key.length < 6) return false
        val stem = key.dropLast(1)
        var any = false
        var i = lowerBound(stem)
        while (i < keys.size && keys[i].startsWith(stem)) {
            if (keys[i].length <= key.length + 1) {
                if (ranks[i] <= RARE_ENDING_RANK) return false
                any = true
            }
            i++
        }
        return any
    }

    /** Dwie ostatnie litery zwykłych słów. Rzadkie słowa pomijamy, bo są wśród nich obce i skróty. */
    private val endings: Set<String> by lazy {
        val out = HashSet<String>()
        for (i in 0 until minOf(words.size, ENDINGS_RANK)) if (words[i].length > 3) out += Words.fold(words[i].takeLast(2))
        out
    }

    /** Czy [a] i [b] różnią się tylko na samym końcu (ostatnia litera inna, dodana lub ucięta). */
    private fun endingOnly(a: String, b: String): Boolean {
        val n = minOf(a.length, b.length)
        if (Math.abs(a.length - b.length) > 1) return false
        val common = if (a.length == b.length) n - 1 else n
        return a.regionMatches(0, b, 0, common)
    }

    private fun swapped(a: String, b: String) =
        a.length == b.length && a != b && a.toCharArray().sorted() == b.toCharArray().sorted()

    /** Najczęstsze słowo o tym samym zapisie bez ogonków; najpierw z ogonkami jak wpisane. */
    private fun bestFolded(key: String, low: String): String? {
        var any: String? = null
        var i = lowerBound(key)
        while (i < keys.size && keys[i] == key) {
            val w = words[ranks[i++]]
            if (sameMarks(low, w)) return w
            if (any == null) any = w
        }
        return any
    }

    /** "niewiem" -> "nie wiem": oba kawałki muszą być bardzo częstymi słowami. */
    private fun split(low: String, maxRank: Int): String? {
        if (low.length < 4) return null
        var best: String? = null
        var bestCost = maxRank
        for (i in 1 until low.length) {
            val a = low.substring(0, i)
            val b = low.substring(i)
            if (a.length == 1 && a !in lang.single || b.length == 1 && b !in lang.single) continue
            // Także bez ogonków: „nobede” -> „no będę”.
            val ra = closest(a)
            val rb = closest(b)
            if (ra < 0 || rb < 0) continue
            val c = maxOf(ra, rb)
            if (c < bestCost) { bestCost = c; best = display(words[ra]) + " " + display(words[rb]) }
        }
        return best
    }

    /**
     * Dwa słowa, które często stoją obok siebie, napisane razem albo z literą znad spacji zamiast niej.
     * Zwraca (koszt, "a b"). Brakujące ogonki dopisujemy: "takjestesmy" -> "tak jesteśmy".
     */
    private fun splitPair(low: String, pair: (String, String) -> Boolean): Pair<Int, String>? {
        if (low.length < 4) return null
        var best: Pair<Int, String>? = null
        fun offer(a: String, b: String, times: Int) {
            if (a.length == 1 && a !in lang.single || b.length == 1 && b !in lang.single) return
            // Ta sama litera dwa razy to podwójne stuknięcie: "ziemii", "wwoda".
            if (a.length == 1 && a[0] == b[0] || b.length == 1 && a.last() == b[0]) return
            val ra = closest(a)
            if (ra < 0 || ra >= PAIR_RANK) return
            val rb = closest(b)
            if (rb < 0 || rb >= PAIR_RANK) return
            // Pojedyncza litera na końcu częściej jest literówką ("uciekłw" to "uciekła").
            val cost = maxOf(ra, rb, 50) * times * (if (b.length == 1) 8 else 1)
            if (best?.let { cost >= it.first } == true || !pair(words[ra], words[rb])) return
            best = cost to display(words[ra]) + " " + display(words[rb])
        }
        for (i in 1 until low.length) {
            offer(low.substring(0, i), low.substring(i), 1)
            if (i + 1 < low.length && low[i] in OVER_SPACE) offer(low.substring(0, i), low.substring(i + 1), 4)
        }
        return best
    }

    /**
     * Dwa dłuższe słowa z literą znad spacji zamiast niej: „zalozeniamicpolskiej” -> „założeniami polskiej”.
     * Tak długi zlepek nie jest zwykłym słowem, więc nie muszą często stać obok siebie. Gdy stoją ([pair]),
     * jedno z nich może mieć jeszcze literówkę: „leoiejcjak” -> „lepiej jak”.
     */
    private fun splitLong(low: String, pair: ((String, String) -> Boolean)?): String? {
        var best: String? = null
        var bestCost = Long.MAX_VALUE
        for (i in 2 until low.length - 2) {
            if (low[i] !in OVER_SPACE) continue
            val a = low.substring(0, i)
            val b = low.substring(i + 1)
            val ra = closest(a)
            val rb = closest(b)
            // Literówka po obu stronach: „noenwoem” -> „nie wiem” (Noe to rzadkie imię).
            if (pair != null && minOf(a.length, b.length) >= 3 && ra !in 0 until TYPO_PART_RANK && rb !in 0 until TYPO_PART_RANK) {
                val x = oneSlip(a)
                val y = oneSlip(b)
                if (x >= 0 && y >= 0 && (pair(words[x], words[y]) || words[x] == "nie" && words[y] in NIE_VERBS)) {
                    val c = maxOf(x, y, 100) * TYPO_PART * 2
                    if (c < bestCost) { bestCost = c; best = display(words[x]) + " " + display(words[y]) }
                    continue
                }
            }
            if (ra >= 0 && rb >= 0) {
                // Dwa bardzo częste słowa mogą być krótsze: „czycrowniez” -> „czy również”.
                val common = ra < SPLIT_RANK && rb < SPLIT_RANK && minOf(a.length, b.length) >= 3
                if (!common && (minOf(a.length, b.length) < LONG_PART || a.length + b.length < 2 * LONG_PART + 1)) continue
                val c = maxOf(ra, rb).toLong()
                if (c < bestCost) { bestCost = c; best = display(words[ra]) + " " + display(words[rb]) }
            } else if (pair != null && (ra in 0 until SPLIT_RANK || rb in 0 until SPLIT_RANK) && a.length + b.length >= 7) {
                val typo = if (ra < 0) a else b
                val good = words[if (ra < 0) rb else ra]
                if (typo.length < 4) continue
                for (e in Typos.edits(Words.fold(typo))) {
                    val r = bestFolded(e, typo)?.let(::rankOf) ?: continue
                    val c = maxOf(r, 100) * TYPO_PART
                    if (r >= TYPO_PART_RANK || c >= bestCost) continue
                    val (x, y) = if (ra < 0) words[r] to good else good to words[r]
                    // Dwa bardzo częste słowa nie muszą być w danych obok siebie.
                    if (pair(x, y) || r < SPLIT_RANK && good.length > 2 || r < SLIP_PART && good in lang.beforeAny && typo.length > 4) { bestCost = c; best = display(x) + " " + display(y) }
                }
            }
        }
        return best
    }

    /** Zgubiona spacja po bardzo częstym słowie, a drugie może być rzadkie: „takwkladaj” -> „tak wkładaj”. Ostatnia próba. */
    private fun splitLoose(low: String): String? {
        val prefixes = lang.prefixes ?: return null
        var best: String? = null
        var bestCost = LOOSE_RANK
        for (i in 3..low.length - 5) {
            val a = low.substring(0, i)
            if (a in prefixes) continue
            val ra = closest(a)
            if (ra !in 0 until LOOSE_FIRST) continue
            val rb = closest(low.substring(i))
            if (rb in 0 until bestCost) { bestCost = rb; best = display(words[ra]) + " " + display(words[rb]) }
        }
        return best
    }

    /** Litera znad spacji i chybiony klawisz w dwuliterowym słowie: „alenfo” -> „ale to”. Tylko najczęstsze słowa. */
    private fun splitTiny(low: String): String? {
        if (lang.prefixes == null) return null
        var best: String? = null
        var bestCost = TINY_RANK
        fun offer(good: String, tiny: String, first: Boolean) {
            if (good.length < 3 || tiny.length != 2 || closest(good) !in 0 until TINY_BESIDE || closest(tiny) in 0 until TINY_KNOWN) return
            val key = Words.fold(tiny)
            for (i in 0..1) for (c in Typos.neighbors(key[i])) {
                val r = foldRank(key.replaceRange(i, i + 1, c.toString()))
                if (r !in 0 until bestCost) continue
                bestCost = r
                val g = display(words[closest(good)])
                best = if (first) display(words[r]) + " " + g else g + " " + display(words[r])
            }
        }
        for (i in 2 until low.length - 2) if (low[i] in OVER_SPACE) {
            offer(low.substring(0, i), low.substring(i + 1), false)
            offer(low.substring(i + 1), low.substring(0, i), true)
        }
        return best
    }

    /** Ranga słowa, a gdy go nie ma: tego samego z ogonkami. -1: nie ma żadnego. */
    private fun closest(w: String): Int {
        val r = rankOf(w)
        return if (r >= 0) r else bestFolded(Words.fold(w), w)?.let(::rankOf) ?: -1
    }

    /** Zestaw liter słowa jako bity (a = 0). */
    private fun letters(s: String): Int {
        var m = 0
        for (c in s) m = m or (1 shl ((c - 'a') and 31))
        return m
    }

    /** [bits]: ile razy (log2) słowo jest częstsze po poprzednim słowie niż w ogóle. */
    private fun closer(cost: Int, bits: Float): Int = if (bits == 0f) cost else ((cost + 10) / Math.pow(2.0, bits.toDouble())).toInt()

    /** Bez samogłosek: palec trafił obok samogłoski ("jwst" -> "jest"). */
    private fun noVowel(key: String, fits: ((String) -> Float)?): String? {
        var best: String? = null
        var bestCost = NO_VOWEL_RANK
        for (i in key.indices) for (c in Typos.neighbors(key[i])) {
            if (c !in VOWELS) continue
            val e = key.substring(0, i) + c + key.substring(i + 1)
            var j = lowerBound(e)
            while (j < keys.size && keys[j] == e) {
                val r = ranks[j++]
                val cost = if (fits == null) r else closer(r, fits(words[r]))
                if (cost < bestCost) { bestCost = cost; best = words[r] }
            }
        }
        return best
    }

    /** Dwa chybione klawisze w krótkim słowie: „twgk” -> „tego”, „ksst” -> „jest”. Tylko na najczęstsze słowa. */
    private fun twoKeys(key: String, limit: Int, fits: ((String) -> Float)?): String? {
        if (key.length !in 4..5) return null
        var best: String? = null
        var bestCost = Int.MAX_VALUE
        for (r in 0 until minOf(limit, words.size)) {
            val w = words[r]
            if (w.length != key.length) continue
            val k = Words.fold(w)
            if (!Typos.onlyNeighbors(key, k, 2)) continue
            val c = if (fits == null) r else closer(r, fits(w))
            if (c < bestCost) { bestCost = c; best = w }
        }
        return best
    }

    /** Dwie literówki: przeglądamy słowa na tę samą literę i podobnej długości. */
    private fun twoEdits(key: String, marks: String, fits: ((String) -> Float)?): String? {
        var best: String? = null
        var bestCost = Int.MAX_VALUE
        val limit = maxRank2(key.length)
        val mask = letters(key)
        // Pierwsza litera zwykle się zgadza; w długich słowach dopuszczamy też sąsiedni klawisz
        // ("zensownwgo" -> "sensownego").
        val firsts = if (key.length >= 7) key[0] + Typos.neighbors(key[0]) else key.substring(0, 1)
        for (first in firsts) {
            val from = lowerBound(first.toString())
            val to = lowerBound((first + 1).toString())
            for (i in from until to) {
                val r = ranks[i]
                if (r >= limit || fits == null && r / CLOSER >= bestCost) continue
                if (Math.abs(lengths[i] - key.length) > 2) continue
                // Dwie literówki zmieniają najwyżej 4 litery zestawu: tani odsiew przed liczeniem odległości.
                val three = if (lengths[i].toInt() == key.length) key.length >= 8 else key.length >= LONG && lengths[i].toInt() == key.length + 1
                if (Integer.bitCount(masks[i] xor mask) > (if (three) 6 else 4)) continue
                val k = keys[i]
                // Samo ucięcie końcówki to nie poprawka: „powiadomieniami” nie może stać się „powiadomienia”.
                if (key.length > k.length && key.startsWith(k)) continue
                val w = words[r]
                if (!marks.all { it in w }) continue
                // Jedna zmieniona litera (daleki klawisz: „systemowimi”) przebija dwie zmienione.
                val dist = Typos.distance(key, k, 2)
                // Trzy sąsiednie klawisze naraz tylko w długim słowie: „klawoatiru” -> „klawiatury”.
                // W bardzo długim jedna z trzech pomyłek może być zgubioną literą: „ibteligstnej” -> „inteligentnej”.
                if (dist > 2 && !(three && (Typos.onlyNeighbors(key, k, 3) || Typos.neighborsAndLost(key, k)))) continue
                // Dwa sąsiednie klawisze to częstsza pomyłka niż dwie zgubione litery.
                val far = if (dist <= 1) r / CLOSER else if (dist > 2) r * 4 + 40000 else if (Typos.onlyNeighbors(key, k, 2)) r / 4 else if (Math.abs(k.length - key.length) == 2) r * 4 else r
                val c = if (fits == null) far else closer(far, fits(w))
                if (c < bestCost) { bestCost = c; best = w }
            }
        }
        return best
    }

    /**
     * Słowo spoza słownika, które w słowniku jest z ogonkami ("ktore" -> "które").
     * Takich nie uczymy się i nie podpowiadamy: to literówka, nie nowe słowo.
     */
    fun isFoldTwin(word: String): Boolean {
        val low = Words.lower(word)
        if (rankOf(low) >= 0) return false
        val key = Words.fold(low)
        val i = lowerBound(key)
        return i < keys.size && keys[i] == key
    }

    /**
     * Słowa od 2 liter na literę [first], kończące się jedną z [last], o miejscu w [among]. Forma [folded]: bez ogonków.
     * [maybe] dostaje zestaw liter (bity, a = 0), długość i miejsce, i może odrzucić słowo bez zaglądania do niego.
     */
    inline fun forEachBetween(
        first: Char, last: List<Char>, among: IntRange,
        maybe: (letters: Int, length: Int, rank: Int) -> Boolean,
        block: (word: String, folded: String, rank: Int) -> Unit,
    ) {
        val tails = BooleanArray(128).also { for (c in last) if (c.code < 128) it[c.code] = true }
        for (i in lettersFrom(first) until lettersFrom(first + 1)) {
            val r = rankAt(i)
            if (r in among && fits(i, tails) && maybe(maskAt(i), lengthAt(i), r)) block(wordAt(r), keyAt(i), r)
        }
    }

    /** Słowa zaczynające się tak jak [prefix], ogonki nie mają znaczenia. */
    fun forEachStarting(prefix: String, block: (word: String, rank: Int) -> Unit) {
        val key = Words.fold(prefix)
        var i = lowerBound(key)
        while (i < keys.size && keys[i].startsWith(key)) block(words[ranks[i]], ranks[i++])
    }

    /** Słowa o najwyżej [max] literówek od [folded] (bez ogonków). Przegląda cały słownik, ale do napisów zagląda rzadko. */
    fun forEachClose(folded: String, max: Int, block: (word: String) -> Unit) {
        val mask = letters(folded)
        val n = folded.length
        for (i in keys.indices) {
            if (Math.abs(lengths[i] - n) > max) continue
            val m = masks[i]
            if (Integer.bitCount(m and mask.inv()) > max || Integer.bitCount(mask and m.inv()) > max) continue
            if (Typos.distance(folded, keys[i], max) <= max) block(words[ranks[i]])
        }
    }

    /** Słowa o tych samych literach, ogonki nie mają znaczenia. */
    fun forEachSame(word: String, block: (word: String) -> Unit) {
        val key = Words.fold(word)
        var i = lowerBound(key)
        while (i < keys.size && keys[i] == key) block(words[ranks[i++]])
    }

    @PublishedApi internal fun lettersFrom(c: Char) = lowerBound(c.toString())
    @PublishedApi internal fun rankAt(i: Int) = ranks[i]
    @PublishedApi internal fun wordAt(rank: Int) = words[rank]
    @PublishedApi internal fun keyAt(i: Int) = keys[i]
    @PublishedApi internal fun maskAt(i: Int) = masks[i]
    @PublishedApi internal fun lengthAt(i: Int) = lengths[i].toInt()
    @PublishedApi internal fun fits(i: Int, tails: BooleanArray) = lengths[i] >= 2 && ends[i].code < 128 && tails[ends[i].code]

    /** Jeden chybiony klawisz od bardzo częstego słowa: „woec”, „czrmu”. Takich słów nie uczymy się same z siebie. */
    fun isClearSlip(word: String): Boolean {
        val low = Words.lower(word)
        if (low.length < SLIP_LETTERS || low.any { it !in 'a'..'z' } || rankOf(low) >= 0) return false
        for (i in low.indices) for (c in Typos.neighbors(low[i])) {
            val key = low.replaceRange(i, i + 1, c.toString())
            var j = lowerBound(key)
            while (j < keys.size && keys[j] == key) if (ranks[j++] < SPLIT_RANK) return true
        }
        return false
    }

    /** Miejsce najczęstszego słowa o tych samych literach bez ogonków i apostrofu („zolty”, „dont”) albo -1. */
    fun foldRank(word: String): Int {
        val key = Words.fold(Words.lower(word))
        var i = lowerBound(key)
        var best = -1
        while (i < keys.size && keys[i] == key) { val r = ranks[i++]; if (best < 0 || r < best) best = r }
        return best
    }

    /** Ranga słowa w słowniku (0 = najczęstsze) albo -1. */
    fun rankOf(word: String): Int {
        val low = Words.lower(word)
        val key = Words.fold(low)
        var i = lowerBound(key)
        while (i < keys.size && keys[i] == key) {
            val r = ranks[i++]
            if (words[r] == low) return r
        }
        return -1
    }

    /** Ogonek wpisany ręcznie musi się zgadzać: "że" nie podpowie "ze". */
    private fun sameMarks(typed: String, word: String): Boolean {
        for (j in typed.indices) {
            if (Words.isMark(typed[j]) && (j >= word.length || word[j] != typed[j])) return false
        }
        return true
    }

    private fun lowerBound(prefix: String): Int {
        var lo = 0
        var hi = keys.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (keys[mid] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        /** Większy niż każda litera: koniec słów o wspólnym początku. */
        private const val LAST_CHAR = '\uffff'
        /** Tyle bitów na numer słowa przy sortowaniu (ponad 8 mln słów). */
        private const val INDEX_BITS = 23

        /**
         * Na jak rzadkie słowo wolno poprawić literówkę. Krótkie słowa mają wielu sąsiadów,
         * więc tylko na częste; długie (od 7 liter) prawie nie mają, więc na dowolne ze słownika.
         */
        /** Rzadsze niż to słowo nie jest celem poprawki samej końcówki. */
        const val RARE_ENDING_RANK = 40000

        fun maxRank1(len: Int) = when {
            len <= 4 -> 15000
            len <= 6 -> 40000
            else -> Int.MAX_VALUE / 4
        }

        /** To samo dla dwóch literówek (liczone dopiero od 5 liter). */
        fun maxRank2(len: Int) = if (len <= 6) 8000 else Int.MAX_VALUE / 4
        /** O ile mocniejsza jest poprawka jednej litery niż dwóch (dzielnik rangi). */
        private const val CLOSER = 10
        /** Słowo ze słownika rzadsze niż to może być literówką. */
        const val RARE_RANK = 25000
        /** Zgubiona spacja: oba słowa z pierwszych 1000. */
        const val SPLIT_RANK = 1000
        /** Miejsca słów w [splitLoose]: pierwszego i drugiego. */
        private const val LOOSE_FIRST = 300
        private const val LOOSE_RANK = 60_000
        /** Miejsca słów w [splitTiny]: poprawianego, sąsiada i od którego dwie litery nie są zwykłym słowem. */
        private const val TINY_RANK = 20
        private const val TINY_BESIDE = 60
        private const val TINY_KNOWN = 3000
        /** [shortSlip]: od którego miejsca słowo jest wyjątkowo rzadkie i jak częsta musi być poprawka. */
        private const val ODD_RANK = 200_000
        private const val SHORT_RANK = 1500
        /** [gluedAnd]: długość słowa po „i” i jak częste musi być. */
        private const val GLUED_LENGTH = 7
        private const val GLUED_RANK = 20_000
        /** Zgubiona spacja między słowami, które często stoją obok siebie: mogą być rzadsze. */
        const val PAIR_RANK = 60000
        /** Ile razy rzadsze od literówki może być rozdzielenie, żeby i tak wygrało. */
        const val JOINED = 1L
        /** Z tylu najczęstszych słów o danym początku wybiera zdanie. */
        private const val POOL = 60
        /** Rzadszych słów nie proponujemy na podstawie samego kontekstu. */
        const val CONTEXT_RANK = 30000
        const val CONTEXT_SHORT = 1500
        /** Rozdzielanie bez dowodu, że słowa stoją obok siebie: tyle liter ma mieć każde. */
        private const val LONG_PART = 4
        private const val TYPO_PART = 20L
        private const val TYPO_PART_RANK = 5000
        /** Klawisze nad spacją: trafione zamiast niej. */
        private const val OVER_SPACE = "cvbnm"
        /** [splitPlain]: oba słowa częste, a krótkie pierwsze („to”, „na”, „jak”) bardzo częste. */
        private const val PLAIN_RANK = 6_000
        private const val PLAIN_SHORT = 300
        private const val ENDINGS_RANK = 60_000
        /** Tyle razy częstsze musi być słowo obok, żeby przebić rzadkie słowo bez ogonków. */
        private const val SLIP = 30
        private const val SLIP_PART = 300
        /** W krótszych słowach sąsiedni klawisz to zbyt często inny skrót albo imię. */
        private const val SLIP_LETTERS = 4
        private const val BRAND_RANK = 3000
        /** Od tylu liter trzy pomyłki mogą być dwiema chybionymi i jedną zgubioną. */
        private const val LONG = 10
        /**
         * Częste czasowniki, które z „nie” bywają pisane razem przez pomyłkę („niewiem”). Bez tych, z którymi
         * powstaje inne poprawne słowo. Wybrał je Morfeusz z 2,5 tys. najczęstszych słów.
         */
        private val NIE_VERBS = (
            "jest jestem jesteś wiem będzie masz mogę proszę chcę chcesz możesz przepraszam dziękuję zrobić będę musisz jesteśmy " +
                "powiedzieć musimy chce możemy chodzi stało będziesz robisz myślisz powiedział daj chodź powiedz wygląda mówi wie " +
                "znaczy rozumiem będziemy iść pomóc byłem wiedzieć robić mówisz zobaczyć kocham mówię myślałem idź chciałem będą widzę " +
                "mógł widzisz potrzebuję znaleźć powiem zrobił chciał widziałem znam zostać został żyje mówić porozmawiać spójrz mogą " +
                "byłam jesteście posłuchaj powiedziałem powinniśmy zrobię wiemy wydaje byłeś powiedziała mówiłem powinieneś pamiętasz " +
                "sądzę myślałam idziemy znasz chodźmy chciałam musiał idę rozumiesz wystarczy dać powinienem weź zamknij pozwól " +
                "wiedziałem wrócić chcą mówił czujesz powiedziałeś pamiętam powiesz wyglądasz widzieć zrobiłem brzmi wierzę trzymaj " +
                "robię potrzebuje pójdę zrobiłeś wybacz chcemy słyszałem wiedział wiecie mówią cieszę poznać witam udało powinien " +
                "została witaj mogła dostać oznacza zostaw zabrać martw rozmawiać nazywa widziałam zabił możecie potrzebujemy powinnaś " +
                "zrobimy słucham widziałeś chciała zrobisz byliśmy zgadza idziesz powinnam byłaś mogłem należy zaczekaj powiedziałam " +
                "uwierzyć zostało potrzebujesz obchodzi chcecie uważaj poczekaj zależy wziąć powinno robimy znalazłem lubisz wrócę " +
                "czeka zobaczymy wiedziałam widział dawaj zna zrobi pracować sądzisz spotkać sprawdzić mówiłeś robią jechać spać " +
                "pracuje myśleć mówiłam pogadać powiedziałaś dał pomoże zrobiła zatrzymać zmienić pomóż nazywam zacząć zaczyna pozwolić " +
                "pokaż musiałem wracaj zapomnij pomyślałem słyszysz przyszedł trzymać musicie dowiedzieć obiecuję zadzwonić czekać " +
                "jedziemy dasz zrobiłam zostawić zobacz pokazać powie chciałeś ruszaj wróci musiała uważam będziecie mówiła popatrz " +
                "znaleźliśmy pracuję zajmę zamierzam istnieje uważasz spróbuj znajdziemy kupić spróbować wezmę walczyć wrócił słyszałeś " +
                "leci zająć zadzwonię przyjdzie próbuję daje słyszałam wracam wracać zrobiłaś mogłam pasuje nienawidzę przysięgam " +
                "umrzeć znalazł zostały przestać zadzwoń zabierz powstrzymać żartujesz kochasz grać uwielbiam robił potrafię zrozumieć " +
                "mogłeś słyszę uciec widziałaś zapytać poszedł musieli obawiam otwórz szukam zabiję chodziło poszło chodźcie wiedziała " +
                "pozwolę stój uspokój dajcie dostał uważa martwić zobaczysz szukać dostałem zaczął dostaniesz chronić potrafi pomogę " +
                "zobaczę skończy pójdzie pójdziesz mogło próbował skończyć chcieli ruszać zamierzasz widzi zjeść znalazłam patrzeć " +
                "usiądź wierzysz zabije słuchać próbowałem próbuje usłyszeć staram jedź zatrzymaj pamiętaj jeść pójdziemy uratować " +
                "robicie prosić wiedziałeś jadę pomyśl powiedzieli pracujesz wejdź brakuje sprawdź otworzyć znajdziesz przyszedłem " +
                "mówiłaś wstawaj patrzcie zrobili spotkamy wyjaśnić boisz poproszę pracował wychodzi pokażę puść siedzieć prowadzi " +
                "załatwić zgadzam zostanę pomyślałam słuchajcie zabiłeś zabrał nauczyć siadaj złapać zostawił wyszedł zamknąć potrafisz " +
                "zniszczyć umarł potrzebował dziękujemy naprawić znajdź przyznać wyjdzie zostaniesz odebrać stał wierzyć znamy musiałam " +
                "zginął zapomnieć znalazłeś zróbmy twierdzi przygotować chciałaś zaczynamy kończy witamy poczekać znaleźli odzyskać " +
                "podaj założę chodzić zapomniałem nazywasz szuka rozmawialiśmy dałem poszła oddać wyglądam zobaczmy zdaje zostałem " +
                "sprawia zrozumiałem trzyma żyjesz bierz wygrać doceniam jedzie zabiłem przychodzi usiąść zmieni wziął wrócisz szukamy " +
                "uciekaj wraca błagam zapłacić odejdź mówimy liczy żyją szukasz wydarzyło idźcie pomaga siedzi dzwonił zrobiliśmy " +
                "spójrzcie zmienia rozmawiałem dostanę spojrzeć stracić działać dziękuje wyglądają zostaje czekam gadać podać zaczynam " +
                "widzimy zastanawiam wyjdź zacznie poradzę wybaczyć kochać przekonać wynoś umrze kazał oddaj wybrać opuścić pomożesz " +
                "wyprawiasz widzicie doczekać wysłać zaufaj straciłem oglądać przestańcie przyszedłeś przynieś wyglądać dała widziała " +
                "uciekł pytasz zmarł wątpię myślicie biorę spodoba lecieć wydostać martwię uciekać zaczęło zaufać wróciła zniknął odłóż " +
                "umiem podziękować myślałeś potrzebują wyszła uwierz utrzymać widzieliśmy sprawdzę skończyłem pomyśleć wiedzieli myślał " +
                "wrócimy interesuje prowadzić zmieniło udowodnić zabiorę mówili powiedzmy zobaczyłem minęło rzuć mogłaś słyszeć bawić " +
                "bierze zachować pozwoli znaczyć wychodzę przypomina żegnaj czułem musiało spróbuję znalazła dzwoni stracił zajmuje " +
                "szkodzi odnaleźć słyszałaś odszedł sprzedać pytam ufać porozmawiamy zaczęła nadchodzi zostali upewnić idą zaczniemy " +
                "wyszło ufam spytać dostałam trwa zobaczy pojechać założyć zmienił daję pochodzi próbujesz umiera wracamy musiałeś " +
                "poznałem próbowałam spędzić przyjdę wróciłem żyję przyszłam strzelać przeszkadza dałeś mogliśmy zadzwonił znajduje " +
                "przejmuj nazywają wyglądało przekazać robiłem skończył jedziesz posłuchać zostawię skrzywdzić przeprosić sądziłem " +
                "dotykaj zabij pamięta ocalić zacząłem opowiedz móc zdarza uczyć śpi obudź napisał dostałeś umiesz wyobrazić " +
                "potrzebować wróć byliście okazało wyjechać czekajcie wiedziałaś używać doszło wyluzuj pieprzyć liczyć wymaga czyni " +
                "zechcesz udawać czytać dzwonię przyjechał zostaną wyjdziesz wykorzystać pomógł czekają powinniście tęsknię przyniosę " +
                "wyciągnąć mieszkam pojawił potrwa bierzesz zabiła przynieść spadaj zaczekać odpowiada dajesz chcieliśmy spotkałem " +
                "napisać poradzić trzymasz zadać podejdź wchodzi patrzysz poszedłem zabrali zobaczył wyjdę mieszkać pozwala pierdol " +
                "zapomniałam patrzę ukradł wróciłeś wybaczcie czułam wydawało pokonać czekamy znał dowiemy skończyliśmy wysłał gadasz " +
                "nosić przypuszczam zacznij zabili nadszedł żałuję zrobią obejrzeć pozwolisz żartuję kontrolować kupiłem mieszkasz " +
                "dzwoń zabija straciliśmy przyjąć zostałeś robiłeś dotrzeć pospiesz działa niewiem wiesz mam ma może było lubię muszę " +
                "miałem miałam miałeś miałaś cierpię znoszę chciałbym chciałabym"
            ).split(' ').toSet()
        /** Rzadkie słowo ze słownika zmieniamy na co najmniej tyle razy częstsze. */
        const val KNOWN_RATIO = 200
        /** Dalej niż to miejsce słowo uchodzi za literówkę także wtedy, gdy poprawka pasuje do poprzedniego słowa. */
        private const val HIDDEN_RANK = 100_000
        private const val VOWELS = "aeiouyąęó"
        /** Słowo bez samogłosek poprawiamy tylko na słowo z tylu najczęstszych (bliżej, gdy pasuje do poprzedniego). */
        /** Miejsce słowa w [twoKeys]: gdy wpisane nie ma samogłosek i gdy je ma. */
        private const val TWO_KEYS_BARE = 1000
        private const val TWO_KEYS_RANK = 300
        private const val NO_VOWEL_RANK = 1500
        /** To, co wygląda na nieznaną odmianę, poprawiamy tylko na słowo z tylu najczęstszych. */
        private const val INFLECTED_RANK = 1000

        /** Plik: jedno słowo w linii, od najczęstszego. */
        fun parse(text: String, lang: Lang = Lang.PL): Dictionary {
            val list = ArrayList<String>(400_000)
            var start = 0
            while (start < text.length) {
                val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
                val w = text.substring(start, end).trim()
                if (w.isNotEmpty()) list += w
                start = end + 1
            }
            return Dictionary(list, lang)
        }
    }
}

/** Literówki na QWERTY. Działa na słowach bez ogonków (po [Words.fold]). */
object Typos {
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    // Przesunięcie rzędów jak na klawiaturze: a pod q-w, z pod s-d.
    private val offsets = floatArrayOf(0f, 0.5f, 1.5f)
    private const val LETTERS = "abcdefghijklmnopqrstuvwxyz"

    private val near: Map<Char, String> = buildMap {
        for ((r, row) in rows.withIndex()) for ((i, c) in row.withIndex()) {
            val x = i + offsets[r]
            put(c, buildString {
                for ((r2, row2) in rows.withIndex()) for ((i2, c2) in row2.withIndex()) {
                    val dx = Math.abs(i2 + offsets[r2] - x)
                    if (c2 != c && ((r2 == r && dx <= 1f) || (Math.abs(r2 - r) == 1 && dx <= 1f))) append(c2)
                }
            })
        }
    }

    fun neighbors(c: Char): String = near[c] ?: ""

    /** Wszystkie słowa o jedną literówkę od [w]. */
    fun edits(w: String): Set<String> {
        val out = LinkedHashSet<String>()
        for (i in w.indices) {
            out += w.removeRange(i, i + 1)                                  // litera za dużo
            for (n in neighbors(w[i])) out += w.substring(0, i) + n + w.substring(i + 1)  // sąsiedni klawisz
            if (i + 1 < w.length) out += w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2)  // zamiana
        }
        for (i in 0..w.length) for (c in LETTERS) out += w.substring(0, i) + c + w.substring(i)  // brakująca
        out -= w
        return out
    }

    /** Odległość edycyjna z zamianą sąsiednich liter, ucięta: wynik > [max] znaczy „za daleko”. */
    fun distance(a: String, b: String, max: Int): Int {
        if (Math.abs(a.length - b.length) > max) return max + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = i
            for (j in 1..b.length) {
                val sub = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + sub)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Czy słowa tej samej długości różnią się tylko trafieniem w sąsiednie klawisze, najwyżej [max] razy. */
    fun onlyNeighbors(a: String, b: String, max: Int): Boolean {
        if (a.length != b.length) return false
        var n = 0
        for (i in a.indices) if (a[i] != b[i]) { if (++n > max || b[i] !in neighbors(a[i])) return false }
        return true
    }

    /** Czy w [a] brakuje jednej litery z [b] (nie ostatniej), a reszta to najwyżej dwa trafienia w sąsiednie klawisze. */
    fun neighborsAndLost(a: String, b: String): Boolean {
        if (b.length != a.length + 1) return false
        for (lost in 1 until b.length - 1) {
            var n = 0
            for (i in a.indices) {
                val good = b[if (i < lost) i else i + 1]
                if (a[i] != good && (++n > 2 || good !in neighbors(a[i]))) { n = 3; break }
            }
            if (n <= 2) return true
        }
        return false
    }

    /** Czy [b] jest o jedną literówkę od [a] (zamiana dowolnej litery też się liczy). */
    fun oneEdit(a: String, b: String): Boolean {
        if (a == b || Math.abs(a.length - b.length) > 1) return false
        if (a.length == b.length) {
            val diff = a.indices.filter { a[it] != b[it] }
            return diff.size == 1 ||
                (diff.size == 2 && diff[1] == diff[0] + 1 && a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]])
        }
        val (s, l) = if (a.length < b.length) a to b else b to a
        var i = 0
        while (i < s.length && s[i] == l[i]) i++
        return s.substring(i) == l.substring(i + 1)
    }
}

/**
 * Słowa, których nie ma w słowniku, a użytkownik ich używa (imiona, slang).
 * Trzymamy same słowa z licznikiem użyć: bez zdań, kolejności ani kontekstu.
 */
class UserWords(private val maxWords: Int = 5000) {
    private val counts = HashMap<String, Int>()
    var dirty = false
        private set

    val size get() = counts.size

    fun learn(word: String) {
        val w = word.lowercase()
        if (!ok(w)) return
        counts[w] = (counts[w] ?: 0) + 1
        dirty = true
        if (counts.size > maxWords) prune()
    }

    /** Cofa jedno [learn]: okazało się, że to literówka. */
    fun unlearn(word: String) {
        val w = word.lowercase()
        val n = counts[w] ?: return
        if (n > 1) counts[w] = n - 1 else counts.remove(w)
        dirty = true
    }

    /** Zapomina słowo: ktoś wybrał zamiast niego poprawkę. */
    fun forget(word: String) {
        val w = word.lowercase()
        if (gone?.add(w) == true) dirty = true
        if (counts.remove(w) != null) dirty = true
    }

    /** Słowa zapomniane, zanim wczytał się plik. Null, gdy na nic nie czekamy. */
    private var gone: HashSet<String>? = null

    /** Zaraz przyjdą słowa z pliku ([restore]), a uczyć się można już teraz. */
    fun expect() { gone = HashSet() }

    /** Dokłada słowa z pliku do tych, których użyto od startu. */
    fun restore(from: UserWords) {
        for ((w, n) in from.counts) if (gone?.contains(w) != true) counts[w] = (counts[w] ?: 0) + n
        gone = null
        if (counts.size > maxWords) prune()
    }

    fun count(word: String) = counts[word.lowercase()] ?: 0

    fun clear() {
        counts.clear()
        dirty = false
    }

    /** Wszystkie słowa z licznikiem użyć. */
    fun all(): List<Pair<String, Int>> = counts.map { it.key to it.value }

    /** Słowa użyte co najmniej dwa razy, z rangą: im częściej, tym wyżej w podpowiedziach. */
    fun forEachReady(block: (String, Int) -> Unit) {
        for ((w, n) in counts) if (n >= MIN_USES) block(w, rank(n))
    }

    /** Zapis się nie udał: spróbujemy przy następnej okazji. */
    fun notSaved() { dirty = true }

    fun serialize(): String {
        dirty = false
        return counts.entries.joinToString("\n") { "${it.key}\t${it.value}" }
    }

    /** Dokłada słowa z kopii: większy licznik z dwóch. */
    fun merge(from: UserWords) {
        for ((w, n) in from.counts) if (ok(w) && n > 0) counts[w] = maxOf(counts[w] ?: 0, n)
        dirty = true
        if (counts.size > maxWords) prune()
    }

    /** Przy przepełnieniu zostawiamy najczęściej używane. */
    private fun prune() {
        val keep = counts.entries.sortedByDescending { it.value }.take(maxWords * 4 / 5)
        counts.clear()
        keep.forEach { counts[it.key] = it.value }
    }

    companion object {
        const val MIN_USES = 2

        /** Tyle dostaje słowo, które ktoś sam wybrał zamiast poprawki: nie ruszamy go, nawet gdy wygląda na literówkę. */
        const val SURE_USES = 40
        /** Literówka stuknięta w pasku pierwszy raz: mogła być pomyłką, więc jeszcze nie chroni poza tym polem. */
        const val ONCE_USES = 20

        private fun ok(w: String) = w.length in 2..40 && w.all { it.isLetter() }

        /** 2 użycia: mniej więcej poziom słowa nr 1500 w słowniku; 10 użyć: nr 300. */
        fun rank(uses: Int) = 3000 / uses

        fun parse(text: String, maxWords: Int = 5000): UserWords {
            val u = UserWords(maxWords)
            for (line in text.lineSequence()) {
                val tab = line.indexOf('\t')
                if (tab <= 0) continue
                val n = line.substring(tab + 1).toIntOrNull() ?: continue
                u.counts[line.substring(0, tab)] = n
            }
            return u
        }
    }
}

/**
 * Zamiana tekstu: skrót (same litery) -> fraza. Zapisywane lokalnie za zgodą
 * użytkownika, tylko to, co sam wpisał w ustawieniach.
 */
class Shortcuts {
    private val map = HashMap<String, String>()

    val size get() = map.size

    /** Od A do Z po skrócie. */
    val entries: List<Pair<String, String>>
        get() = map.entries.map { it.key to it.value }.sortedBy { it.first }

    /** False, gdy skrót albo fraza są niepoprawne (zob. [validShortcut], [cleanPhrase]). */
    fun put(shortcut: String, phrase: String): Boolean {
        val k = shortcut.trim().lowercase()
        val v = cleanPhrase(phrase)
        if (!validShortcut(k) || v.isEmpty()) return false
        map[k] = v
        return true
    }

    fun remove(shortcut: String) {
        map.remove(shortcut.trim().lowercase())
    }

    operator fun get(shortcut: String): String? = map[shortcut.trim().lowercase()]

    /** Fraza dla wpisanego skrótu; "Zw" na początku zdania daje "Zaraz wracam". */
    fun expand(typed: String): String? {
        if (typed.isEmpty()) return null
        val p = map[typed.lowercase()] ?: return null
        return if (typed[0].isUpperCase() && p[0].isLowerCase()) p.replaceFirstChar { it.uppercase() } else p
    }

    fun serialize(): String = entries.joinToString("\n") { "${it.first}\t${it.second}" }

    companion object {
        const val MAX_SHORTCUT = 20
        const val MAX_PHRASE = 300

        /** Skrót: same litery (tak klawiatura widzi słowo przed kursorem), do 20 znaków. */
        fun validShortcut(s: String) = s.length in 1..MAX_SHORTCUT && s.all { it.isLetter() }

        /** Fraza w jednej linii, bez tabulatorów, do 300 znaków. */
        fun cleanPhrase(s: String) =
            s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim().take(MAX_PHRASE)

        fun parse(text: String) = Shortcuts().also { s ->
            for (line in text.lineSequence()) {
                val tab = line.indexOf('\t')
                if (tab > 0) s.put(line.substring(0, tab), line.substring(tab + 1))
            }
        }
    }
}

/**
 * Podpowiedzi następnego słowa: dla słowa lista najczęstszych następnych (z korpusu napisów,
 * plik `pary.txt`; pasek bierze 3, gesty więcej), a przed nimi pary nauczone na telefonie.
 */
class NextWords private constructor(private val data: ByteArray, private val slots: IntArray, val size: Int) {

    /** [prev]: słowo przed kursorem (wielkość liter bez znaczenia). */
    fun suggest(prev: String, learned: UserPairs? = null, limit: Int = 3, like: ((String) -> Float)? = null): List<String> {
        val p = Words.lower(prev)
        val out = ArrayList<String>(limit)
        learned?.next(p)?.forEach { if (it !in out && out.size < limit) out += it }
        val file = fromFile(p)?.split(' ').orEmpty()
        // Zdanie wybiera wśród częstych następnych: po „czy ty” co innego niż po „a ty”.
        val best = if (like == null) file else file.withIndex().sortedBy { Math.log(it.index + 2.0) / Math.log(2.0) - LIKE * like(it.value) }.map { it.value }
        best.forEach { if (it !in out && out.size < limit) out += it }
        return out
    }

    /** Wszystkie słowa, które bywają podpowiadane jako następne. */
    fun all(): Set<String> {
        val out = HashSet<String>()
        for (s in slots) if (s > 0) {
            var end = s - 1
            while (end < data.size && data[end] != '\n'.code.toByte()) end++
            String(data, s - 1, end - s + 1).split('\t', ' ').drop(1).forEach { if (it.length > 1 || it in "aiouwz") out += it }
        }
        return out
    }

    /** Czy [word] jest wśród słów, które często stoją po [prev]. */
    fun follows(prev: String, word: String): Boolean = fromFile(prev)?.split(' ')?.contains(word) == true

    private fun fromFile(p: String): String? {
        val key = p.toByteArray()
        if (key.isEmpty()) return null
        var i = hash(key, 0, key.size) and (slots.size - 1)
        while (true) {
            val at = slots[i] - 1
            if (at < 0) return null
            if (at + key.size < data.size && data[at + key.size] == TAB && key.indices.all { data[at + it] == key[it] }) {
                val from = at + key.size + 1
                var end = from
                while (end < data.size && data[end] != NEW_LINE) end++
                return String(data, from, end - from)
            }
            i = (i + 1) and (slots.size - 1)
        }
    }

    /**
     * Plik zostaje w pamięci tak, jak jest (bajty), a obok leży tablica z początkami linii.
     * Osobne napisy dla ponad 100 tysięcy słów zajęłyby kilka razy więcej.
     */
    companion object {
        private const val LIKE = 0.8f
        private const val TAB = '\t'.code.toByte()
        private const val NEW_LINE = '\n'.code.toByte()

        private fun hash(b: ByteArray, from: Int, to: Int): Int {
            var h = 0
            for (i in from until to) h = h * 31 + b[i]
            return h xor (h ushr 15)
        }

        fun parse(text: String) = parse(text.toByteArray())

        fun parse(data: ByteArray): NextWords {
            val lines = data.count { it == NEW_LINE } + 1
            // Co najmniej połowa miejsc pusta, więc szukanie zawsze się kończy.
            val slots = IntArray(Integer.highestOneBit(lines) * 4)
            var size = 0
            var start = 0
            while (start < data.size) {
                var end = start
                var tab = -1
                while (end < data.size && data[end] != NEW_LINE) {
                    if (tab < 0 && data[end] == TAB) tab = end
                    end++
                }
                if (tab > start) {
                    var i = hash(data, start, tab) and (slots.size - 1)
                    while (slots[i] != 0) i = (i + 1) and (slots.size - 1)
                    slots[i] = start + 1
                    size++
                }
                start = end + 1
            }
            return NextWords(data, slots, size)
        }
    }
}

/**
 * Pary słów nauczone na telefonie (za zgodą): samo „słowo -> następne słowo” z licznikiem,
 * bez zdań, kolejności w czasie ani kontekstu. Podpowiadamy od drugiego użycia.
 */
class UserPairs(private val maxPairs: Int = 20_000) {
    private val counts = HashMap<String, HashMap<String, Int>>()
    private var total = 0
    /** Ile razy pisane było każde słowo i ile wszystkich: liczone z par, więc zapominanie pary zapomina i to. */
    private var words: HashMap<String, Int>? = null
    private var sum = 0
    var dirty = false
        private set

    val size get() = total

    fun learn(prev: String, word: String) {
        val a = Words.lower(prev)
        val b = Words.lower(word)
        if (!ok(a) || !ok(b)) return
        val m = counts.getOrPut(a) { HashMap() }
        if (b !in m) total++
        m[b] = (m[b] ?: 0) + 1
        words?.let { it[b] = (it[b] ?: 0) + 1; sum++ }
        dirty = true
        if (total > maxPairs) prune()
    }

    /** Sumy po parach. Liczone przy pierwszym pytaniu, potem [learn] tylko dolicza. */
    private fun words(): HashMap<String, Int> = words ?: HashMap<String, Int>().also { all ->
        sum = 0
        for (m in counts.values) for ((b, n) in m) { all[b] = (all[b] ?: 0) + n; sum += n }
        words = all
    }

    /** Ile słów już policzono. */
    val uses: Int get() { words(); return sum }
    fun usesOf(word: String) = words()[word] ?: 0
    fun usesAfter(prev: String) = counts[prev]?.values?.sum() ?: 0
    fun kindsAfter(prev: String) = counts[prev]?.size ?: 0

    fun count(prev: String, word: String) = counts[prev.lowercase()]?.get(word.lowercase()) ?: 0

    /** Wszystkie pary z licznikiem użyć. */
    fun all(): List<Triple<String, String, Int>> = counts.flatMap { (a, m) -> m.map { Triple(a, it.key, it.value) } }

    /** Pary zapomniane, zanim wczytał się plik. Null, gdy na nic nie czekamy. */
    private var gone: HashSet<Pair<String, String>>? = null

    /** Zaraz przyjdą pary z pliku ([restore]), a uczyć się można już teraz. */
    fun expect() { gone = HashSet() }

    /** Dokłada pary z pliku do tych, których użyto od startu. */
    fun restore(from: UserPairs) {
        for ((a, m) in from.counts) for ((b, n) in m) {
            if (gone?.contains(a to b) == true) continue
            val mine = counts.getOrPut(a) { HashMap() }
            if (b !in mine) total++
            mine[b] = (mine[b] ?: 0) + n
        }
        gone = null
        words = null
        if (total > maxPairs) prune()
    }

    fun forget(prev: String, word: String) {
        if (gone?.add(prev to word) == true) dirty = true
        val m = counts[prev] ?: return
        if (m.remove(word) == null) return
        if (m.isEmpty()) counts.remove(prev)
        words = null
        total--
        dirty = true
    }

    /** Następne słowa użyte co najmniej dwa razy, od najczęstszego. */
    fun next(prev: String): List<String> =
        counts[Words.lower(prev)]?.entries?.filter { it.value >= MIN_USES }
            ?.sortedByDescending { it.value }?.map { it.key } ?: emptyList()

    /** Zapis się nie udał: spróbujemy przy następnej okazji. */
    fun notSaved() { dirty = true }

    fun serialize(): String {
        dirty = false
        val sb = StringBuilder()
        for ((a, m) in counts) for ((b, n) in m) sb.append(a).append('\t').append(b).append('\t').append(n).append('\n')
        return sb.toString()
    }

    /** Dokłada pary z kopii: większy licznik z dwóch. */
    fun merge(from: UserPairs) {
        for ((a, m) in from.counts) for ((b, n) in m) {
            if (n <= 0) continue
            val mine = counts.getOrPut(a) { HashMap() }
            if (b !in mine) total++
            mine[b] = maxOf(mine[b] ?: 0, n)
        }
        dirty = true
        words = null
        if (total > maxPairs) prune()
    }

    /** Przy przepełnieniu zostawiamy najczęściej używane pary. */
    private fun prune() {
        val all = counts.flatMap { (a, m) -> m.map { Triple(a, it.key, it.value) } }
            .sortedByDescending { it.third }.take(maxPairs * 4 / 5)
        counts.clear()
        words = null
        total = 0
        for ((a, b, n) in all) { counts.getOrPut(a) { HashMap() }[b] = n; total++ }
    }

    companion object {
        const val MIN_USES = 2

        private fun ok(w: String) = w.isNotEmpty() && w.length <= 40 && w.all { it.isLetter() || it == '\'' }

        fun parse(text: String, maxPairs: Int = 20_000): UserPairs {
            val u = UserPairs(maxPairs)
            for (line in text.lineSequence()) {
                val parts = line.split('\t')
                if (parts.size != 3) continue
                val n = parts[2].toIntOrNull() ?: continue
                if (!ok(parts[0]) || !ok(parts[1])) continue
                val m = u.counts.getOrPut(parts[0]) { HashMap() }
                if (parts[1] !in m) u.total++
                m[parts[1]] = n
            }
            return u
        }
    }
}
