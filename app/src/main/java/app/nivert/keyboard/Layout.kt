package app.nivert.keyboard

// Czysty Kotlin, bez zależności od Androida: układ klawiszy i logika tekstu.

/** EMOJI otwiera panel emoji, EMOJI_TAB to kategoria na dolnym pasku panelu. */
enum class KeyType { CHAR, SHIFT, BACKSPACE, ENTER, SPACE, PAGE, GLOBE, EMOJI, EMOJI_TAB, MIC }
enum class Page { LETTERS, NUMBERS, SYMBOLS }

/** Klawisz dodatkowy obok spacji, wybierany w ustawieniach. */
enum class Extra(private val titleId: Int) {
    NONE(R.string.none), GLOBE(R.string.globe_switch_keyboard), EMOJI(R.string.emoji_hold_switch_keyboard), PERIOD(R.string.period_hold), COMMA(R.string.comma),
    MIC(R.string.microphone_hold);

    val title: String get() = t(titleId)
}

/** Co stoi obok spacji: po lewej do dwóch klawiszy ([left2] bliżej spacji), po prawej jeden. */
data class BottomRow(val left: Extra = Extra.GLOBE, val right: Extra = Extra.NONE, val left2: Extra = Extra.NONE) {

    /** Mikrofon z prawej strony spacji przechodzi na lewą: prawy kciuk trafiał w niego przy pisaniu. */
    fun micToLeft(): BottomRow = when {
        right != Extra.MIC -> this
        left == Extra.NONE -> copy(left = Extra.MIC, right = Extra.NONE)
        else -> copy(left2 = Extra.MIC, right = Extra.NONE)
    }

    fun all() = listOf(left, left2, right)

    fun without(e: Extra): BottomRow =
        all().map { if (it == e) Extra.NONE else it }.let { BottomRow(left = it[0], left2 = it[1], right = it[2]) }

    /** Nowy klawisz na miejscu [i] (jak w [all]). Ten sam w innym miejscu znika, żeby nie było dwóch. */
    fun with(i: Int, e: Extra): BottomRow {
        val l = all().mapIndexed { j, old -> if (j == i) e else if (old == e) Extra.NONE else old }
        return BottomRow(left = l[0], left2 = l[1], right = l[2])
    }
}

/** Pole dotyku (cell*) wypełnia cały wiersz bez dziur, a l/t/r/b to widoczny klawisz. */
class Key(
    val type: KeyType,
    val label: String,
    val target: Page?,
    val cellL: Float, val cellT: Float, val cellR: Float, val cellB: Float,
    val l: Float, val t: Float, val r: Float, val b: Float,
) {
    val cx get() = (l + r) / 2
    val cy get() = (t + b) / 2
}

private class Spec(
    val type: KeyType,
    val label: String = "",
    val weight: Float = 1f,
    val padL: Float = 0f,
    val padR: Float = 0f,
    val target: Page? = null,
)

object Layouts {
    private const val DIGITS = "1 2 3 4 5 6 7 8 9 0"

    private fun chars(s: String, weight: Float = 1f) =
        s.split(" ").map { Spec(KeyType.CHAR, it, weight) }

    private fun extra(e: Extra, weight: Float): Spec? = when (e) {
        Extra.NONE -> null
        Extra.GLOBE -> Spec(KeyType.GLOBE, weight = weight)
        Extra.EMOJI -> Spec(KeyType.EMOJI, weight = weight)
        Extra.PERIOD -> Spec(KeyType.CHAR, ".", weight)
        Extra.COMMA -> Spec(KeyType.CHAR, ",", weight)
        Extra.MIC -> Spec(KeyType.MIC, weight = weight)
    }

    private fun rows(page: Page, extras: BottomRow, lang: Lang): List<List<Spec>> {
        val bksp = Spec(KeyType.BACKSPACE, weight = 1.25f, padL = 0.25f)
        val pageKey = if (page == Page.LETTERS) Spec(KeyType.PAGE, "?123", 1.25f, target = Page.NUMBERS)
            else Spec(KeyType.PAGE, "ABC", 1.25f, target = Page.LETTERS)
        // Dwa klawisze po lewej są trochę węższe, żeby nie zabierać spacji.
        val two = extras.left != Extra.NONE && extras.left2 != Extra.NONE
        // Strony ze znakami: przy spacji zawsze stoi przecinek i kropka albo < i >.
        val left = if (page == Page.LETTERS) extra(extras.left, if (two) 1f else 1.25f)
            else Spec(KeyType.CHAR, if (page == Page.NUMBERS) "," else "<")
        val left2 = if (page == Page.LETTERS) extra(extras.left2, if (two) 1f else 1.25f) else null
        val right = if (page == Page.LETTERS) extra(extras.right, 1f)
            else Spec(KeyType.CHAR, if (page == Page.NUMBERS) "." else ">")
        // Węższy enter: spacja dostaje więcej miejsca.
        val enter = Spec(KeyType.ENTER, weight = 1.75f)
        // Spacja zajmuje resztę, więc pozostałe klawisze mają zawsze tę samą szerokość.
        val taken = listOfNotNull(pageKey, left, left2, right, enter).sumOf { it.weight.toDouble() }.toFloat()
        val bottom = listOfNotNull(pageKey, left, left2, Spec(KeyType.SPACE, weight = 10f - taken), right, enter)
        return when (page) {
            Page.LETTERS -> listOf(
                chars("q w e r t y u i o p"),
                listOf(Spec(KeyType.CHAR, "a", padL = 0.5f)) +
                    chars("s d f g h j k") +
                    Spec(KeyType.CHAR, "l", padR = 0.5f),
                listOf(Spec(KeyType.SHIFT, weight = 1.25f, padR = 0.25f)) +
                    chars("z x c v b n m") + bksp,
                bottom,
            )
            Page.NUMBERS -> listOf(
                chars(DIGITS),
                chars(if (lang == Lang.PL) "@ # zł _ & - + ( ) /" else "@ # $ _ & - + ( ) /"),
                listOf(Spec(KeyType.PAGE, "=\\<", 1.25f, padR = 0.25f, target = Page.SYMBOLS)) +
                    chars("* \" ' : ; ! ?") + bksp,
                bottom,
            )
            Page.SYMBOLS -> listOf(
                chars("~ ` | • √ π ÷ × § ∆"),
                chars("£ € $ ¢ ^ ° = { } \\"),
                listOf(Spec(KeyType.PAGE, "?123", 1.25f, padR = 0.25f, target = Page.NUMBERS)) +
                    chars("% © ® ™ ✓ [ ]") + bksp,
                bottom,
            )
        }
    }

    /**
     * [digitsH] > 0: nad klawiszami stoi rząd cyfr o tej wysokości. Strona „?123” ma wtedy
     * w pierwszym rzędzie znaki zamiast tych samych cyfr.
     */
    fun build(
        page: Page, width: Float, top: Float, rowH: Float, gapX: Float, gapY: Float,
        extras: BottomRow = BottomRow(), digitsH: Float = 0f, lang: Lang = Lang.PL,
    ): List<Key> {
        val rows = rows(page, extras, lang)
        if (digitsH <= 0f) return place(rows, width, top, rowH, gapX, gapY)
        val below = if (page == Page.NUMBERS) listOf(chars("% = € $ < > [ ] { }")) + rows.drop(1) else rows
        return place(listOf(chars(DIGITS)), width, top, digitsH, gapX, gapY) +
            place(below, width, top + digitsH, rowH, gapX, gapY)
    }

    /** Dolny pasek panelu emoji: ABC, kategorie, backspace. */
    fun emojiBar(icons: List<String>, width: Float, top: Float, rowH: Float, gapX: Float, gapY: Float): List<Key> {
        val row = listOf(Spec(KeyType.PAGE, "ABC", 1.5f, target = Page.LETTERS)) +
            icons.map { Spec(KeyType.EMOJI_TAB, it) } +
            Spec(KeyType.BACKSPACE, weight = 1.5f)
        return place(listOf(row), width, top, rowH, gapX, gapY)
    }

    /** Dolny pasek schowka: ABC, spacja, backspace. */
    fun clipBar(width: Float, top: Float, rowH: Float, gapX: Float, gapY: Float): List<Key> = place(
        listOf(listOf(
            Spec(KeyType.PAGE, "ABC", 1.5f, target = Page.LETTERS),
            Spec(KeyType.SPACE, weight = 7f),
            Spec(KeyType.BACKSPACE, weight = 1.5f),
        )),
        width, top, rowH, gapX, gapY,
    )

    private fun place(
        rows: List<List<Spec>>, width: Float, top: Float, rowH: Float, gapX: Float, gapY: Float,
    ): List<Key> {
        val out = ArrayList<Key>()
        rows.forEachIndexed { i, row ->
            val unit = width / row.sumOf { (it.weight + it.padL + it.padR).toDouble() }.toFloat()
            val y = top + i * rowH
            var x = 0f
            for (s in row) {
                val end = x + (s.weight + s.padL + s.padR) * unit
                out += Key(
                    s.type, s.label, s.target,
                    x, y, end, y + rowH,
                    x + s.padL * unit + gapX / 2, y + gapY / 2,
                    end - s.padR * unit - gapX / 2, y + rowH - gapY / 2,
                )
                x = end
            }
        }
        return out
    }

    fun hit(keys: List<Key>, x: Float, y: Float): Key? {
        if (keys.isEmpty()) return null
        val cx = x.coerceIn(0f, keys.last().cellR - 0.5f)
        val cy = y.coerceIn(keys.first().cellT, keys.last().cellB - 0.5f)
        return keys.firstOrNull { cx >= it.cellL && cx < it.cellR && cy >= it.cellT && cy < it.cellB }
    }
}

object TextLogic {
    /** Pierwszy wariant jest domyślny: przytrzymaj i puść, żeby go wpisać. */
    private val variants = mapOf(
        "a" to "ą á à â ä ã å æ", "c" to "ć č ç", "e" to "ę é è ê ë", "i" to "í î ï ì",
        "l" to "ł", "n" to "ń ñ", "o" to "ó ö ô ò õ ø", "s" to "ś š ß", "u" to "ú ü û ù",
        "y" to "ý ÿ", "z" to "ż ź ž", "x" to "ź",
        "-" to "– —", "/" to "\\", "zł" to "€ $ £", "&" to "§", "\"" to "„ ” « »",
        "(" to "< [ {", ")" to "> ] }", "#" to "№", "*" to "† ‡ ★", "+" to "±", "_" to "–", ":" to "; …", "<" to "≤ « ‹", ">" to "≥ » ›",
        "1" to "¹ ½ ⅓ ¼", "2" to "² ⅔", "3" to "³ ¾", "•" to "♪ ♥ ♠ ♦ ♣", "π" to "Ω μ α β", "^" to "↑ ↓ ← →", "°" to "′ ″", "§" to "¶",
        "€" to "¥ ₴", "✓" to "✗", "[" to "{ (", "]" to "} )", "{" to "[ (", "}" to "] )", "√" to "∛ ∞",
        "." to ", ? ! : ; - …", "," to ". ? ! : ; -", "?" to "¿", "!" to "¡", "'" to "’ ‘", "0" to "°", "%" to "‰", "=" to "≠ ≈",
    ).mapValues { it.value.split(" ") }

    /** W angielskim ogonki są rzadkie: najpierw cyfra, potem litery z innych języków, a polskie na końcu. */
    private val english = mapOf(
        "a" to "à á â ä ã å æ ą", "c" to "ç ć č", "e" to "é è ê ë ę", "i" to "í î ï ì", "l" to "ł", "n" to "ñ ń",
        "o" to "ó ö ô ò õ ø œ", "s" to "ß š ś", "u" to "ü ú û ù", "y" to "ý ÿ", "z" to "ž ż ź", "x" to "",
        "$" to "€ £ ¥ zł", "\"" to "“ ” « »",
    ).mapValues { it.value.split(" ").filter(String::isNotEmpty) }

    /** Przytrzymany mikrofon: znaki bez wchodzenia w „123”, gdy obok spacji nie ma kropki. */
    val micVariants = listOf(".", ",", "?", "!", ":", ";", "-")

    /** Cyfry pod górnym rzędem liter: q to 1, p to 0. */
    fun digitOf(label: String): String? =
        if (label.length != 1) null else "qwertyuiop".indexOf(label[0]).takeIf { it >= 0 }?.let { ((it + 1) % 10).toString() }

    /**
     * Cyfra jest pierwsza, chyba że litera ma polski znak: wtedy zaraz po nim.
     * [digits] = false: bez cyfr, bo stoją w osobnym rzędzie.
     */
    fun variantsOf(label: String, digits: Boolean = true, lang: Lang = Lang.PL): List<String> {
        val list = english[label]?.takeIf { lang == Lang.EN } ?: variants[label] ?: emptyList()
        val digit = digitOf(label)?.takeIf { digits } ?: return list
        val at = if (lang == Lang.EN) 0 else if (label == "e" || label == "o") 1 else 0
        return list.take(at) + digit + list.drop(at)
    }

    /** "zł" zostaje bez zmian; wielkie litery dotyczą tylko pojedynczych znaków. */
    fun cased(s: String, upper: Boolean): String =
        if (upper && s.length == 1 && s != "ß") s.uppercase() else s

    /** „a ”, „w ”, „że ”: tu zdanie się nie kończy, więc druga spacja to pomyłka (nie wchodzi ani ona, ani kropka). */
    fun spaceIsExtra(before: CharSequence?, lang: Lang = Lang.PL): Boolean {
        if (before == null || before.length < 2 || before[before.length - 1] != ' ') return false
        val word = before.dropLast(1).takeLastWhile { it.isLetterOrDigit() }.toString()
        // Wielkie „A” na końcu to raczej nazwa („witamina A.”).
        return word in if (lang == Lang.PL) NOT_LAST else NOT_LAST_EN
    }

    private val NOT_LAST = (
        "a i w z o u ze we ale że żeby bo oraz albo lub czy jeśli jeżeli gdy do na po od za przed przy nad pod dla bez przez " +
            "który która które którzy której którego których którym którą"
        ).split(' ').toSet()

    private val NOT_LAST_EN = "a an the and or but because if my your our their every".split(' ').toSet()

    /** Czy drugi stuk w spację ma zamienić "słowo " na "słowo. ". */
    fun doubleSpaceMakesPeriod(before: CharSequence?): Boolean {
        if (before == null || before.length < 2 || before[before.length - 1] != ' ') return false
        val c = before[before.length - 2]
        return c.isLetterOrDigit() || c == ')' || c == '"' || c == '”'
    }

    private fun openingQuote(lang: Lang) = if (lang == Lang.PL) '„' else '“'

    /** Zamiana znaku przy wpisywaniu: ile znaków przed kursorem usunąć i co wstawić. */
    data class Smart(val delete: Int, val text: String)

    /**
     * Inteligentna interpunkcja: " daje „ na początku słowa (po angielsku “) i ” na końcu,
     * ' daje ‘ albo ’, a -- zamienia się w —. Null, gdy nie ma czego zmieniać.
     */
    fun smartPunctuation(text: String, before: CharSequence?, lang: Lang = Lang.PL): Smart? {
        val prev = before?.lastOrNull()
        val opening = prev == null || prev.isWhitespace() || prev in "([{„“‘—–/"
        return when (text) {
            "\"" -> Smart(0, if (opening) openingQuote(lang).toString() else "”")
            // W angielskim to prawie zawsze apostrof („don't”), a słownik zna prosty.
            "'" -> if (lang == Lang.EN) null else Smart(0, if (opening) "‘" else "’")
            "-" -> if (prev == '-') Smart(1, "—") else null
            else -> null
        }
    }

    /**
     * Znak interpunkcyjny po spacji: "pomysł " + "?" -> "pomysł?". [ours]: spację dodała klawiatura
     * (po podpowiedzi albo po poprzednim znaku), więc zostaje za znakiem: "słowo " + "," -> "słowo, ".
     * Po ręcznej spacji dwukropka i średnika nie ruszamy, bo to może być buźka. Null: bez zmian.
     */
    fun punctuationAfterSpace(text: String, before: CharSequence?, ours: Boolean): Smart? {
        if (before == null || before.length < 2 || text.length != 1 || before[before.length - 1] != ' ') return null
        val prev = before[before.length - 2]
        // "super " + ":" + ")": jednak buźka.
        if (ours && text == ")" && prev in ":;") return Smart(2, " $prev)")
        val word = prev.isLetterOrDigit() || prev in ")”\"’"
        return when {
            ours && text[0] in ".,?!:;" && (word || prev in ".,?!…") -> Smart(1, "$text ")
            !ours && text[0] in ".,?!" && word -> Smart(1, text)
            else -> null
        }
    }

    /**
     * Zamknięcie cudzysłowu albo nawiasu po spacji dodanej przez klawiaturę: "(jutro " + ")" -> "(jutro) ".
     * Null, gdy nic nie jest otwarte. [smart]: cudzysłowy drukarskie.
     */
    fun closingAfterSpace(text: String, before: CharSequence?, smart: Boolean, lang: Lang = Lang.PL): Smart? {
        if (before == null || before.length < 2 || before[before.length - 1] != ' ') return null
        val open = when (text) {
            "\"" -> if (smart) before.count { it == openingQuote(lang) } > before.count { it == '”' } else before.count { it == '"' } % 2 == 1
            // ":(" to buźka, nie nawias.
            ")" -> before[before.length - 2] !in ":;" &&
                before.indices.count { before[it] == '(' && (it == 0 || before[it - 1] !in ":;") } > before.count { it == ')' }
            else -> false
        }
        return if (open) Smart(1, (if (text == "\"" && smart) "”" else text) + " ") else null
    }

    // Przecinek przed spójnikiem (polska interpunkcja). Tylko pewne przypadki: słowa, które
    // bywają też czymś innym ("jak", "czy", "co", "więc", "choć"), pomijamy.
    private val commaWords = setOf(
        "że", "żeby", "aby", "bo", "ponieważ", "gdyż", "ale", "lecz", "a", "czyli", "zaś",
        "jeśli", "jeżeli", "gdyby", "kiedy", "gdy", "gdzie", "dlaczego", "dopóki", "zanim",
        "który", "która", "które", "którego", "której", "któremu", "którym", "którą", "którzy",
        "których", "którymi",
    )
    // Po tych słowach przecinka nie ma ("i że", "mimo że", "nawet jeśli", "podczas gdy").
    private val noCommaAfter = setOf(
        "i", "oraz", "albo", "lub", "ani", "bądź", "a", "ale", "lecz", "że", "bo", "czy", "no",
        "nawet", "zwłaszcza", "chyba", "tylko", "mimo", "pomimo", "podczas", "dlatego", "jako",
        "aż", "zaś", "czyli", "niż", "jak", "jakby", "żeby", "aby", "gdy", "kiedy", "jeśli",
        "więc", "razie", "dopiero", "szczególnie", "akurat",
    )
    // "nie ma gdzie", "byle kiedy", "To gdzie idziemy?": pytanie albo jedno wyrażenie, nie zdanie podrzędne.
    private val questions = setOf("gdzie", "kiedy", "dlaczego")
    private val noCommaBeforeQuestion = setOf(
        "to", "nie", "ma", "mam", "masz", "mamy", "macie", "mają", "miał", "miała", "mieć", "byle", "mało", "rzadko",
    )
    // "tak że", "tak żeby": bez przecinka; "tak, ale": z przecinkiem.
    private val noCommaAfterTak = setOf("że", "żeby", "aby")
    private val prepositions = setOf(
        "w", "we", "na", "z", "ze", "do", "o", "od", "przy", "dla", "po", "za", "przez", "pod",
        "nad", "przed", "u", "bez", "ku", "między", "obok", "wśród", "według", "dzięki", "mimo",
    )

    /**
     * Gdzie wstawić przecinek, gdy [before] kończy się spójnikiem (i ewentualnie jedną spacją).
     * Zwraca indeks w [before] (przecinek idzie tuż za poprzednim słowem) albo null.
     * "wiem że" -> 4 ("wiem, że"), "dom w którym" -> 3 ("dom, w którym").
     */
    fun commaAt(before: CharSequence?): Int? {
        if (before == null) return null
        var end = before.length
        if (end > 0 && before[end - 1] == ' ') end--
        val (cs, ce) = wordBefore(before, end) ?: return null
        val conj = before.substring(cs, ce).lowercase()
        if (conj !in commaWords) return null
        val (ps, pe) = wordAfterSpace(before, cs) ?: return null
        val prev = before.substring(ps, pe).lowercase()
        // „napisałeś więc, ale”: „więc że” zostaje bez przecinka.
        if (prev in noCommaAfter && !(prev == "więc" && conj == "ale")) return null
        if (prev == "tak" && conj in noCommaAfterTak) return null
        if (conj in questions && prev in noCommaBeforeQuestion) return null
        // "tym bardziej że"
        if (prev == "bardziej" && conj == "że") return null
        if (conj.startsWith("któr") && prev in prepositions) {
            // Przecinek przed przyimkiem: "dom, w którym".
            val (_, qe) = wordAfterSpace(before, ps) ?: return null
            return qe
        }
        // "od kiedy", "do gdzie", "od a do z": przyimek łączy się ze spójnikiem.
        if (prev in prepositions) return null
        return pe
    }

    private const val VOWELS = "aąeęioóuy"
    // Po przyimku "ze" idą zaimki: "ze mną", "ze sobą".
    private val zeWords = setOf("mną", "mnie", "sobą", "sobie")
    // "ze dwa razy" i "wiem, że dwa" zdarzają się równie często: tego nie zgadujemy.
    private val zeUnsure = setOf(
        "dwa", "dwie", "dwóch", "dwoma", "dwiema", "dwanaście", "dwadzieścia", "dwieście",
        "trzy", "trzech", "trzema", "trzydzieści", "trzysta",
    )

    /**
     * "ze" napisane bez ogonka zamiast "że", rozpoznane po następnym słowie [before] = "... X ze Y".
     * Przyimek "ze" stoi przed zbitką spółgłosek: "ze szkoły", "ze względu", "ze mną", "ze złości".
     * Wtedy null. W przeciwnym razie "wiem ze jest" -> (4, ", że jest"): indeks w [before]
     * i nowa końcówka. Przecinek tylko, gdy [comma] i gdy pasuje (nie po "mimo", "i", "tak").
     */
    fun zeFix(before: CharSequence?, comma: Boolean): Pair<Int, String>? {
        if (before == null) return null
        val (ys, ye) = wordBefore(before, before.length) ?: return null
        if (ye != before.length) return null
        val (zs, ze) = wordAfterSpace(before, ys) ?: return null
        if (before.substring(zs, ze) != "ze") return null
        val (xs, xe) = wordAfterSpace(before, zs) ?: return null
        val y = before.substring(ys, ye).lowercase()
        val x = before.substring(xs, xe).lowercase()
        if (x in prepositions && x != "mimo") return null
        val c1 = y.getOrNull(1)
        val cluster = c1 != null && c1 !in VOWELS &&
            (y[0] in "sśzźżwł" && !y.startsWith("zr") || y.startsWith("mn") || y.startsWith("cz") ||
                y.startsWith("ms") || y.startsWith("lw"))
        if (cluster || y in zeWords || y in zeUnsure) return null
        val withComma = comma && x !in noCommaAfter && !(x == "tak")
        return xe to (if (withComma) "," else "") + " że " + before.substring(ys, ye)
    }

    /** Słowo kończące się w [end]: (początek, koniec) albo null. */
    private fun wordBefore(s: CharSequence, end: Int): Pair<Int, Int>? {
        var i = end
        while (i > 0 && s[i - 1].isLetter()) i--
        return if (i < end) i to end else null
    }

    /**
     * Poprzednie słowo przed pozycją [start], oddzielone dokładnie jedną spacją.
     * Null, gdy przed spacją jest interpunkcja (już jest przecinek, kropka) albo początek tekstu.
     */
    private fun wordAfterSpace(s: CharSequence, start: Int): Pair<Int, Int>? {
        if (start < 2 || s[start - 1] != ' ') return null
        val c = s[start - 2]
        if (!c.isLetterOrDigit()) return null
        var i = start - 1
        while (i > 0 && s[i - 1].isLetterOrDigit()) i--
        return i to start - 1
    }

    /** Ile znaków usunąć, żeby zniknęło ostatnie słowo razem ze spacjami za nim. */
    fun lastWordLength(before: CharSequence): Int {
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        return before.length - i
    }
}
