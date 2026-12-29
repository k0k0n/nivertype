package app.nivert.keyboard

// Czysty Kotlin, bez Androida: angielska odmiana i czasy („he go” -> „he goes”, „did you went” -> „did you go”).

/** Poprawki z reguł języka, a nie z częstości. Wszystko małymi literami. */
interface Grammar {
    /** [before]: słowo przed parą albo "" (początek zdania). Zwraca poprawioną parę albo null. */
    fun fix(before: String, a: String, b: String, keepA: Boolean = false, keepB: Boolean = false): Pair<String, String>?

    /** Dwa słowa, które powinny być jednym. */
    fun join(before: String, a: String, b: String): String? = null

    /** Reguły, które sprawdzamy dopiero wtedy, gdy sąsiednie słowa nie podpowiedziały nic lepszego. */
    fun fixLast(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean): Pair<String, String>? = null

    /** Czy [now] to poprawka z reguły dla [typed]: następne słowo ma jej nie cofać. */
    fun settled(typed: String, now: String): Boolean
}

/**
 * Trzy słowa to mało, żeby rozebrać zdanie, więc są tu tylko błędy, które widać z najbliższych sąsiadów. Tam, gdzie podmiot
 * bywa dopełnieniem („make it work”, „one of you is”), reguła działa tylko na początku zdania i po spójniku.
 */
object EnglishGrammar : Grammar {
    private class Verb(val base: String, val third: String, val past: String, val done: String)

    private fun words(s: String) = s.trim().split(Regex("\\s+"))

    /** Podstawa, przeszły i trzecia forma. */
    private val irregular = words(
        """be/was/been have/had/had do/did/done go/went/gone see/saw/seen come/came/come take/took/taken get/got/got make/made/made
        know/knew/known think/thought/thought give/gave/given find/found/found tell/told/told become/became/become leave/left/left
        feel/felt/felt bring/brought/brought begin/began/begun keep/kept/kept hold/held/held write/wrote/written stand/stood/stood
        hear/heard/heard mean/meant/meant meet/met/met run/ran/run pay/paid/paid sit/sat/sat speak/spoke/spoken grow/grew/grown
        lose/lost/lost fall/fell/fallen send/sent/sent build/built/built understand/understood/understood draw/drew/drawn
        break/broke/broken spend/spent/spent drive/drove/driven buy/bought/bought wear/wore/worn choose/chose/chosen eat/ate/eaten
        drink/drank/drunk sleep/slept/slept win/won/won teach/taught/taught catch/caught/caught sell/sold/sold fight/fought/fought
        throw/threw/thrown fly/flew/flown sing/sang/sung forget/forgot/forgotten steal/stole/stolen swim/swam/swum ride/rode/ridden
        say/said/said lie/lied/lied"""
    ).map { it.split('/').let { (b, p, d) -> Verb(b, thirdOf(b), p, d) } }

    private val regular = words(
        """want need work like look use try ask seem help talk turn start play move live believe happen love call walk wait serve
        stay open learn change follow stop create remember consider appear watch agree visit enjoy finish miss worry hope care smoke
        cook clean wash carry study decide explain receive arrive prefer listen travel laugh cry smile kiss hate depend
        allow add offer pass check join save belong hurry marry relax rain matter exist deserve admit accept
        refuse wonder realize expect complain promise share taste smell sound own"""
    ).map { Verb(it, thirdOf(it), pastOf(it), pastOf(it)) }

    private fun thirdOf(b: String) = when {
        b == "be" -> "is"
        b == "have" -> "has"
        b.endsWith("y") && b[b.length - 2] !in "aeiou" -> b.dropLast(1) + "ies"
        b.endsWith("s") || b.endsWith("sh") || b.endsWith("ch") || b.endsWith("x") || b == "go" || b == "do" -> b + "es"
        else -> b + "s"
    }

    private fun pastOf(b: String) = when {
        b in DOUBLE -> b + b.last() + "ed"
        b.endsWith("e") -> b + "d"
        b.endsWith("y") && b[b.length - 2] !in "aeiou" -> b.dropLast(1) + "ied"
        else -> b + "ed"
    }

    private val DOUBLE get() = setOf("stop", "admit", "prefer")

    private val verbs = irregular + regular
    private val byBase = verbs.associateBy { it.base }
    private val byThird = verbs.associateBy { it.third }
    private val byPast = verbs.associateBy { it.past } + ("were" to verbs[0])

    /** „he go”: te czasowniki dostają „-s”. Bez „be”, które ma osobne reguły. */
    private fun third(b: String) = byBase[b]?.takeIf { it.base != "be" }?.third

    /** „did you went”, „doesn't likes”: z powrotem podstawowa forma. „What do you got” i „didn't used to” ludzie piszą celowo. */
    private fun base(b: String, past: Boolean = true) =
        (byThird[b] ?: if (past && b != "got" && b != "used") byPast[b] else null)?.base?.takeIf { it != "be" }

    /** „have went” -> „have gone”. Tylko tam, gdzie obie formy się różnią. */
    private fun done(b: String) = byPast[b]?.takeIf { it.past != it.done && it.base !in LOOSE_DONE }?.done?.takeIf { b != "were" && b != "was" }

    /** Po „have” obie formy bywają uznawane za dobre. */
    private val LOOSE_DONE = setOf("forget", "break")

    /** „have see”, „I've finish”: te słowa po „have” nie są rzeczownikami, więc brakuje im trzeciej formy. */
    private val VERB_ONLY = words("be go see eat give take write speak finish decide receive explain visit become know choose begin understand learn forget arrive")

    /** „have you see”, ale „I'll have you know” jest dobre. */
    private val ASKED = setOf("be", "see", "finish")

    /** „I'm go” -> „I'm going”. */
    private val DOING = words("go/going try/trying wait/waiting look/looking talk/talking eat/eating make/making think/thinking write/writing learn/learning do/doing")
        .associate { it.split('/').let { (b, d) -> b to d } }
    private val AM = setOf("am", "i'm", "we're", "they're")

    private val SUBJECTS = setOf("i", "you", "he", "she", "it", "we", "they")
    private val HE = setOf("he", "she", "it")

    /** Po nich zaczyna się zdanie z własnym podmiotem. */
    private val CLAUSE = setOf("", "but", "because", "cause", "cuz", "when", "whenever", "if", "so", "since", "although", "though", "while", "until",
        "why", "how", "where", "what", "yes", "no", "maybe", "well", "think", "hope", "guess", "sometimes", "usually", "today", "now")

    private val DO = setOf("do", "does", "did", "don't", "doesn't", "didn't")
    private val MODAL = setOf("can", "could", "will", "would", "should", "must", "might", "may", "shall", "can't", "couldn't", "won't", "wouldn't",
        "shouldn't", "mustn't", "cannot")
    /** Bywają rzeczownikiem albo imieniem („Will went home”), więc same nie wystarczą. */
    private val MODAL_NOUN = setOf("can", "will", "must", "might", "may")
    private val HAVE = setOf("have", "has", "had", "haven't", "hasn't", "hadn't")
    private val HAVE_SHORT = setOf("i've", "you've", "we've", "they've", "should've", "would've", "could've", "must've", "might've")
    private val WILL_SHORT = setOf("i'll", "you'll", "he'll", "she'll", "it'll", "we'll", "they'll")
    private val HE_SHORT = setOf("he's", "she's")
    private val BETWEEN = setOf("already", "never", "just", "ever", "not", "always", "finally", "recently", "also")

    /** Przed „he” i „she”: dalej ma stać podstawowa forma albo podmiot jest podwójny („my dad and he go”). */
    private val NOT_BEFORE_HE = DO + MODAL + HAVE + setOf("and", "or", "nor", "let", "make", "that", "lest", "insist", "insisting", "suggest", "suggested", "demand", "demanded", "is", "was", "than", "need", "dare", "rather", "ought")

    /** „where you going” to skrót całego pytania, nie zgubione „you're”. */
    private val QUESTION = setOf("why", "how", "where", "what", "when")

    /** „those who have be”, „to let you have go”: rzadkie, ale tu „have” bywa zwykłym czasownikiem. */
    private val SPLIT_HAVE = setOf("let", "make", "makes", "made", "you'd", "i'd")

    private fun participle(b: String) = byBase[b]?.done

    /** „if I were you”, „as it were”. */
    private val UNREAL = setOf("if", "wish", "though", "as", "unless", "suppose", "than", "were", "wished", "wishes", "only")

    private val START_YOUR = setOf("", "and", "but", "well", "so", "yes", "no", "ok", "okay", "hey", "always")
    private val MANY = setOf("many", "most", "some", "because", "when", "if", "but", "", "think", "so")
    private val TO_AFTER = setOf("want", "wants", "wanted", "need", "needs", "needed", "going", "have", "has", "had", "like", "love", "try", "trying", "how", "able", "ready", "decided")

    override fun fix(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean): Pair<String, String>? {
        val x = if (keepB) null else second(before, a, b)
        if (x != null) return if (x == b) null else a to x
        val y = if (keepA) null else first(before, a, b)
        return if (y == null || y == a) null else y to b
    }

    /** Nowe drugie słowo. */
    private fun second(before: String, a: String, b: String): String? {
        val clause = before in CLAUSE
        // Pytania: „did you went”, „does he has”, „can she goes”, „have you saw”.
        if (a in SUBJECTS) {
            if (before in DO) base(b)?.let { return it }
            if (before in MODAL && a in HE) base(b, past = false)?.let { return it }
            if (before in HAVE && a != "it") { if (b in ASKED) return participle(b); if (before != "had") done(b)?.let { return it } }
        }
        // „don't went”, „doesn't likes”.
        if (a.endsWith("n't") && a in DO) return base(b)
        if (a in AM) return DOING[b]
        if (a in WILL_SHORT || a in MODAL && (a !in MODAL_NOUN || before in SUBJECTS)) return base(b)
        if (a == "to" && before in TO_AFTER && b != "saw") return byPast[b]?.takeIf { it.past != it.base }?.base
        if (a in HAVE || a in HAVE_SHORT) {
            if (b in VERB_ONLY && a != "had" && before !in SPLIT_HAVE) return participle(b)
            // „all we had went well”: to „had” kończy zdanie podrzędne.
            if (a != "had" && !(before in HAVE || before in HAVE_SHORT)) return done(b)
            return null
        }
        if (a in HE_SHORT) return done(b)
        if (a in BETWEEN && (before in HAVE || before in HAVE_SHORT)) return if (b in VERB_ONLY) participle(b) else done(b)
        if (a == "he" || a == "she" || a == "it" && clause) {
            // „where'd he go”, „what's he want”, „isn't she like”.
            if (before in NOT_BEFORE_HE || before.endsWith("'d") || before.endsWith("'s") || before.endsWith("n't")) return null
            if (a == "it" && (b == "need" || b == "like")) return null
            when (b) {
                "don't" -> return "doesn't"
                "haven't" -> return "hasn't"
                "are", "am" -> return "is"
                "aren't" -> return "isn't"
                "were" -> return if (before in UNREAL) null else "was"
                "weren't" -> return if (before in UNREAL) null else "wasn't"
            }
            return third(b)
        }
        if (a == "i" && clause) when (b) {
            "is", "are" -> return "am"
            "has" -> return "have"
            "does" -> return "do"
            "doesn't" -> return "don't"
            "hasn't" -> return "haven't"
        }
        if (a == "we" || a == "they" || a == "you" && clause) return plural(b)
        if (a == "people" && before in MANY || (a == "these" || a == "those") && clause) return plural(b)
        if ((a == "everyone" || a == "everybody" || a == "nobody") && clause) return when (b) { "are" -> "is"; "don't" -> "doesn't"; else -> null }
        return null
    }

    private fun plural(b: String) = when (b) {
        "is" -> "are"
        "isn't" -> "aren't"
        "was" -> "were"
        "wasn't" -> "weren't"
        "has" -> "have"
        "hasn't" -> "haven't"
        "does" -> "do"
        "doesn't" -> "don't"
        else -> null
    }

    /** Nowe pierwsze słowo. */
    private fun first(before: String, a: String, b: String): String? {
        if (a == "a" && b.length > 2 && b !in AFTER_LETTER_A && vowelSound(b)) return "an"
        if (a == "an" && b.length > 2 && consonantSound(b)) return "a"
        if (a == "were" && b == "are") return "where"
        // „he need not go”: dopiero „not” pokazuje, że bez „-s” było dobrze.
        if (a == "needs" && b == "not" && before in HE) return "need"
        if (a == "your" && b == "welcome" && before in START_YOUR) return "you're"
        // „I going to”: zgubione „am”.
        if (b == "going" && before in CLAUSE && before !in QUESTION) return when (a) {
            "i" -> "i'm"
            "we", "they", "you" -> "$a're"
            "he", "she" -> "$a's"
            else -> null
        }
        return null
    }

    /** „vitamin a is”, „a or b”: litera, nie przedimek. */
    private val AFTER_LETTER_A = setOf("and", "are", "into", "out", "over", "under", "its", "even", "all", "also", "again", "after", "about", "around", "any", "am", "is", "our", "off", "only", "above")
    private val SILENT_H = listOf("hour", "honest", "honor", "honour", "heir", "homage")
    private val YOU_SOUND = listOf("use", "usu", "usa", "uti", "eu", "ubi", "ura", "uri", "uro", "ure", "url", "ute", "uto", "one", "once", "ukr", "uku", "ufo", "uk", "unanim")

    private fun youSound(w: String) = YOU_SOUND.any { w.startsWith(it) } ||
        w.startsWith("uni") && listOf("unin", "unim", "unid").none { w.startsWith(it) }

    private fun vowelSound(w: String) = if (w[0] in "aeiou") !youSound(w) else w != "homage" && SILENT_H.any { w.startsWith(it) }

    /** Skróty czytane po literze („an MRI”, „an FBI agent”) zostają. */
    private fun consonantSound(w: String): Boolean = when {
        !w[0].isLetter() || w.none { it in "aeiouy" } -> false
        w[0] in "aeiou" -> youSound(w)
        w[0] == 'h' -> SILENT_H.none { w.startsWith(it) } && listOf("hist", "herb", "hallu", "habit").none { w.startsWith(it) }
        w[0] in "flmnrsx" -> w.length > 4
        else -> true
    }

    private fun lemma(w: String) = when (w) {
        "is", "are", "am", "was", "were", "isn't", "aren't", "wasn't", "weren't" -> "be"
        "don't", "doesn't" -> "do"
        "haven't", "hasn't" -> "have"
        in DOING.values -> DOING.entries.first { it.value == w }.key
        else -> (byBase[w] ?: byThird[w] ?: byPast[w] ?: byDone[w])?.base
    }

    private val byDone = verbs.associateBy { it.done }

    override fun settled(typed: String, now: String): Boolean = typed != now && (
        lemma(typed).let { it != null && it == lemma(now) } || typed == "a" && now == "an" || typed == "an" && now == "a" ||
            typed == "were" && now == "where" || typed == "your" && now == "you're" || now == "$typed'm" || now == "$typed're" || now == "$typed's")
}
