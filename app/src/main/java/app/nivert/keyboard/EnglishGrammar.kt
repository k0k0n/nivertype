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

    /** Para na pewno dobra: sąsiednie słowa nie mają jej zmieniać, nawet gdy inna jest częstsza („too often”). */
    fun good(before: String, a: String, b: String): Boolean = false

    /** Czy [now] to poprawka z reguły dla [typed]: następne słowo ma jej nie cofać. */
    fun settled(typed: String, now: String): Boolean
}

/**
 * Trzy słowa to mało, żeby rozebrać zdanie, więc są tu tylko błędy, które widać z najbliższych sąsiadów. Tam, gdzie podmiot
 * bywa dopełnieniem („make it work”, „one of you is”), reguła działa tylko na początku zdania i po spójniku.
 */
class EnglishGrammar(
    /** `czasowniki_en.txt`: podstawa, he/she, przeszły, trzecia forma, „-ing” i „v”, gdy to tylko czasownik. */
    table: List<String>,
    /** Stałe zwroty (`zwroty_en.txt`): „with out” -> „without”. */
    private val phrases: Map<String, String> = emptyMap(),
) : Grammar {
    private class Verb(val base: String, val third: String, val past: String, val done: String, val ing: String, val only: Boolean)

    private val verbs = table.map { l -> l.split(' ').let { Verb(it[0], it[1], it[2], it[3], it[4], it.size > 5) } }
    // Częstsze czasowniki są pierwsze i one wygrywają, gdy forma jest wspólna („saw”, „lay”).
    private val byBase = verbs.asReversed().associateBy { it.base }
    private val byThird = verbs.asReversed().associateBy { it.third }
    private val byPast = verbs.asReversed().associateBy { it.past } + ("were" to verbs[0])
    private val byDone = verbs.asReversed().associateBy { it.done }
    private val byIng = verbs.asReversed().associateBy { it.ing }

    /** Podstawowa forma, której nie da się wziąć za rzeczownik ani przymiotnik. */
    private fun verbOnly(b: String) = b in VERB_ONLY || byBase[b]?.only == true

    /** „he go”: te czasowniki dostają „-s”. Bez „be”, które ma osobne reguły. */
    private fun third(b: String) = byBase[b]?.takeIf { it.base != "be" && it.past != b && (it.only || b in COMMON) }?.third

    /** „did you went”, „doesn't likes”: z powrotem podstawowa forma. „What do you got” i „didn't used to” ludzie piszą celowo. */
    private fun base(b: String, past: Boolean = true): String? {
        if (b in byBase && b !in PAST_ONLY) return null
        return (byThird[b]?.takeIf { it.only || it.base in COMMON } ?: if (past && b != "got" && b != "used") byPast[b] else null)?.base?.takeIf { it != "be" }
    }

    /** „don't going”, „should getting”. */
    private fun fromIng(b: String) = byIng[b]?.base?.takeIf { it != "be" && b !in byBase && b !in SWEARING }

    /** „have went” -> „have gone”. Tylko tam, gdzie obie formy się różnią. */
    private fun done(b: String) = byPast[b]?.takeIf { it.past != it.done && it.base !in LOOSE_DONE && (b !in byBase || b in PAST_ONLY) }?.done?.takeIf { b != "were" && b != "was" }

    private fun participle(b: String) = byBase[b]?.done

    private fun phrase(before: String, a: String, b: String): List<String>? =
        phrases["$before $a $b"]?.split(' ')?.drop(1) ?: phrases["$a $b"]?.split(' ')

    /** „with out” -> „without”, „more easier” -> „easier”, „I am agree” -> „I agree”. */
    override fun join(before: String, a: String, b: String): String? = when {
        a == b && a in TWICE -> a
        a == "more" && b in COMPARATIVE && before != "no" && before != "any" -> b
        before == "i" && a == "am" && b == "agree" -> b
        else -> phrase(before, a, b)?.singleOrNull()
    }

    override fun fix(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean): Pair<String, String>? {
        phrase(before, a, b)?.takeIf { it.size > 1 }?.let { now ->
            // Trzecie słowo zwrotu zostaje przy drugim: „of course” ma dwa pola, „have to go” też.
            val x = now[0]
            val y = now.drop(1).joinToString(" ")
            if ((!keepA || x == a) && (!keepB || y == b)) return x to y
        }
        if (a in AGREED && b == "agree" && !keepA && before in CLAUSE) return a.substringBefore('\'') to b
        if (!keepA) swapped(before, a, b)?.let { if (it != a) return it to b }
        val x = if (keepB) null else second(before, a, b)
        if (x != null) return if (x == b) null else a to x
        val y = if (keepA) null else first(before, a, b)
        return if (y == null || y == a) null else y to b
    }

    override fun good(before: String, a: String, b: String) = when (a) {
        "too" -> b in TOO_MUCH || b in TOO_ONLY || b.endsWith("ly")
        "its" -> before in PREPOSITIONS && b !in AFTER_IT_IS
        "it's" -> b in AFTER_IT_IS || b in AFTER_IS
        "nor" -> true
        // „too” ktoś wpisał celowo. Jeśli niesłusznie („want too go”), widać to dopiero po następnym słowie.
        else -> b == "nor" || b == "too"
    }

    /** Słowa mylone, bo brzmią albo wyglądają podobnie. Tylko tam, gdzie sąsiedzi nie zostawiają wątpliwości. */
    private fun swapped(before: String, a: String, b: String): String? = when (a) {
        "to", "two" -> if (b in TOO_MUCH && (before in BEFORE_TOO || b == "much" && a == "two") || a == "to" && b in TOO_ONLY && (before in IS || before in FAR)) "too" else null
        "its" -> if (b in AFTER_IT_IS || b == "time" && before in CLAUSE) "it's" else null
        "it's" -> if (b == "own" || before in PREPOSITIONS && b !in AFTER_IT_IS && b !in AFTER_IS && b !in byIng && b !in byDone) "its" else null
        "your" -> if (b == "sure" && before in setOf("are", "aren't")) "you" else if (b in AFTER_YOU_ARE && before !in PREPOSITIONS || b in YOU_ARE_DOING && before in CLAUSE || b == "welcome" && before in START_YOUR) "you're" else null
        "you're" -> if (b == "own" || before in PREPOSITIONS && b in YOUR_THINGS) "your" else null
        "you" -> if (before in PREPOSITIONS && b in YOUR_THINGS) "your" else null
        "then", "that" -> if (before in COMPARATIVE && (a == "then" && b in AFTER_THAN || a == "that" && (b == "a" || b == "the"))) "than" else null
        "than" -> if (before in BEFORE_THEN && b in SUBJECTS) "then" else null
        "off" -> if (before in OF_WORDS) "of" else null
        "by" -> if (b in BOUGHT && (before in MODAL || before in WILL_SHORT || before in WANT_TO || before == "to")) "buy" else null
        "here" -> if (b in HEARD && (before in MODAL || before in DO || before == "to")) "hear" else null
        "hear" -> if (b == "is" && before == "" || before in PLACE_BE) "here" else null
        "no" -> if ((before in DO || before in MODAL) && verbOnly(b)) "not" else null
        "were" -> if (before in BEFORE_WHERE && (b in SUBJECTS || b in THINGS) || b == "else") "where" else null
        "an" -> if (b in AFTER_AND) "and" else null
        "the" -> if (b in AFTER_THEY) "they" else null
        "this" -> if (b in MANY_THINGS || b == "are" && before in CLAUSE && before != "if") "these" else null
        "these" -> if (b in ONE_THING) "this" else null
        "not" -> if (before in HAVE && b in NOT_ANY) "no" else null
        "much" -> if (b in COUNTED && before in HOW) "many" else null
        "many" -> if (b in UNCOUNTED) "much" else null
        "is" -> if ((before == "there" || before == "here") && b in SEVERAL) "are" else null
        "was" -> if (before == "there" && b in SEVERAL) "were" else null
        else -> null
    }

    /** Nowe drugie słowo. */
    private fun second(before: String, a: String, b: String): String? {
        val clause = before in CLAUSE
        // „did not worked”, „can you sent”.
        if (a == "not" && (before in DO || before in MODAL)) base(b)?.let { return it }
        if (a == "you" && before in MODAL) base(b)?.takeIf { b in byPast }?.let { return it }
        // Pytania: „did you went”, „does he has”, „can she goes”, „have you saw”.
        if (a in SUBJECTS) {
            if (before in DO) base(b)?.let { return it }
            if (before in MODAL && a in HE) base(b, past = false)?.let { return it }
            if (before in HAVE && a != "it") { if (b in ASKED) return participle(b); if (before != "had") done(b)?.let { return it } }
        }
        // „don't went”, „doesn't likes”.
        if (a.endsWith("n't") && a in DO) return base(b) ?: fromIng(b)
        if (a in AM) return DOING[b]
        if (a in WILL_SHORT || a in MODAL && (a !in MODAL_NOUN || before in SUBJECTS)) return base(b) ?: fromIng(b)
        // „I will setup”: jako czasownik to dwa słowa.
        if (a in MODAL || a in DO || a in WILL_SHORT || a == "please" || a == "to" && before in TO_AFTER) SPLIT[b]?.let { return it }
        if (a == "to" && before == "forward") return byBase[b]?.takeIf { it.only || b in COMMON }?.ing
        if (a == "to" && before in TO_AFTER) return base(b)?.takeIf { b in byPast || b == "has" || b == "goes" || b == "does" || b == "says" }
        if (a in THEN_ING && verbOnly(b)) return byBase[b]?.ing
        // „I want go”: zgubione „to”.
        if ((a in WANT && (before in SUBJECTS || before in DO || before in WANTS_BEFORE) || a in TRY && (before in CLAUSE || before in SUBJECTS || before == "to") ||
                a == "like" && before in WOULD) && (verbOnly(b) || b in WANTED)) return "to $b"
        if (a == "been" && b !in DOING && b != "go" && verbOnly(b)) return participle(b)
        if ((a == "we" || a == "they") && b == "where" && before in CLAUSE) return "were"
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
        if (before in HE && a in ADVERB) return when (b) { "don't" -> "doesn't"; "haven't" -> "hasn't"; "aren't" -> "isn't"; else -> null }
        if (a in SOMEONE && before == "") return when (b) { "have" -> "has"; "want", "know", "need", "think" -> third(b); "are" -> "is"; "don't" -> "doesn't"; else -> null }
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
        if (a in SUBJECTS && b == "able" && before in CLAUSE && before !in QUESTION) return when (a) { "i" -> "i'm"; "he", "she", "it" -> "$a's"; else -> "$a're" }
        if (a == "a" && b.length > 2 && b !in AFTER_LETTER_A && vowelSound(b)) return "an"
        if (a == "an" && b.length > 2 && consonantSound(b)) return "a"
        if (a == "were" && b == "are") return "where"
        // „he need not go”: dopiero „not” pokazuje, że bez „-s” było dobrze.
        if (a == "needs" && b == "not" && before in HE) return "need"
        // „I going to”: zgubione „am”.
        if (b == "going" && before in CLAUSE && before !in QUESTION) return when (a) {
            "i" -> "i'm"
            "we", "they", "you" -> "$a're"
            "he", "she" -> "$a's"
            else -> null
        }
        return null
    }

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

    /** Podstawy, od których słowo może pochodzić: „saw” to „saw” i „see”. */
    private fun lemmas(w: String): Set<String> = when (w) {
        "is", "are", "am", "was", "were", "isn't", "aren't", "wasn't", "weren't" -> setOf("be")
        "don't", "doesn't" -> setOf("do")
        "haven't", "hasn't" -> setOf("have")
        else -> listOf(byBase, byThird, byPast, byDone, byIng).mapNotNullTo(HashSet()) { it[w]?.base }
    }

    override fun settled(typed: String, now: String): Boolean = typed != now && (
        lemmas(typed).any { it in lemmas(now) } || typed == "a" && now == "an" || typed == "an" && now == "a" ||
            now in SWAPS[typed].orEmpty() || now == "$typed'm" || now == "$typed're" || now == "$typed's")

    companion object {
        fun load(open: (String) -> ByteArray): EnglishGrammar {
            fun lines(name: String) = String(open(name)).split('\n').filter { it.isNotEmpty() }
            return EnglishGrammar(lines("czasowniki_en.txt"), lines("zwroty_en.txt").associate { it.substringBefore('\t') to it.substringAfter('\t') })
        }

        private fun words(s: String) = s.trim().split(Regex("\\s+")).toSet()

        /** Po „have” obie formy bywają uznawane za dobre. */
        private val LOOSE_DONE = setOf("forget", "break")

        /** „have see”, „I've finish”: te słowa po „have” nie są rzeczownikami, więc brakuje im trzeciej formy. */
        private val VERB_ONLY = words("be go see make come say ask tell eat give take write speak finish decide receive explain visit become know choose begin understand learn forget arrive")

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

        /** „if I were you”, „as it were”. */
        private val UNREAL = setOf("if", "wish", "though", "as", "unless", "suppose", "than", "were", "wished", "wishes", "only")

        private val START_YOUR = setOf("", "and", "but", "well", "so", "yes", "no", "ok", "okay", "hey", "always")
        private val MANY = setOf("many", "most", "some", "because", "when", "if", "but", "", "think", "so")
        private val TO_AFTER = setOf("want", "wants", "wanted", "need", "needs", "needed", "going", "have", "has", "had", "like", "love", "try", "trying", "how", "able", "ready", "decided")

        /** „vitamin a is”, „a or b”: litera, nie przedimek. */
        private val AFTER_LETTER_A = setOf("and", "are", "into", "out", "over", "under", "its", "even", "all", "also", "again", "after", "about", "around", "any", "am", "is", "our", "off", "only", "above")
        private val SILENT_H = listOf("hour", "honest", "honor", "honour", "heir", "homage")
        private val YOU_SOUND = listOf("use", "usu", "usa", "uti", "eu", "ubi", "ura", "uri", "uro", "ure", "url", "ute", "uto", "one", "once", "ukr", "uku", "ufo", "uk", "unanim")

        /** Czasowniki, które bywają też rzeczownikiem, ale po „he” i „she” prawie zawsze są czasownikiem. */
        private val COMMON = words(
            """have do go see come take get make know think give find tell leave feel keep hold write stand hear mean meet run pay sit fall build
            draw break drive buy wear drink sleep win teach catch sell fight throw fly steal swim ride say lie want need work like look use try ask help
            talk turn start play move live love call walk wait serve stay open change follow stop watch visit finish miss worry hope care smoke cook clean
            wash carry study travel laugh cry smile kiss hate offer pass check join save hurry matter wonder promise share taste smell sound own"""
        )
        /** Przeszłe formy, które są też innym czasownikiem. */
        private val PAST_ONLY = setOf("saw", "felt")
        private val TWICE = setOf("a", "i", "the", "to", "of", "and", "for", "with", "my")
        private val COMPARATIVE = words(
            """more less better worse bigger smaller faster slower older younger taller higher lower longer shorter stronger weaker easier harder
            cheaper greater larger hotter colder warmer cooler smarter funnier nicer happier prettier richer poorer louder quieter safer heavier
            lighter darker brighter deeper wider closer busier simpler rather"""
        )
        private val AGREED = setOf("i'm", "you're", "we're", "they're")
        private val IS = setOf("is", "it's", "are", "was", "were", "be", "that's", "i'm", "you're", "he's", "she's", "we're", "they're", "am", "isn't", "not")
        private val BEFORE_TOO = IS + setOf("way", "far", "spend", "spent", "talk", "talked", "drink", "drank", "eat", "ate", "cost", "costs", "ask", "asking", "asked", "worry", "bit", "little", "just")
        private val TOO_MUCH = setOf("much", "many", "late", "early", "often")
        private val TOO_ONLY = setOf("small", "big", "expensive", "hard", "difficult", "easy", "bad", "tired", "far", "soon", "fast", "new", "good", "high", "low", "strong", "loud", "sweet", "long", "old", "young", "hot", "cold", "short", "busy", "heavy", "dangerous", "sad", "weak", "lazy")
        /** Po „it's” i „its” tylko te słowa nie zostawiają wątpliwości. */
        private val AFTER_IT_IS = words("a an the not been my your his our their gonna going just already always never really okay ok so too me you him them easy impossible hard about")
        private val AFTER_IS = words("ok fine true good bad great nice better worse more less all only still also what where who how why when if that this there here in on at up over out off no one two hot cold raining")
        private val AFTER_YOU_ARE = words("a an the not gonna so always never really just gone sure able too in on at from")
        private val YOU_ARE_DOING = words("going doing trying making getting talking looking saying being welcome")
        private val YOUR_THINGS = words("help support name phone email reply response attention interest account house car family friends friend mother father brother sister mom dad life birthday order kind time message patience advice feedback understanding cooperation work job room computer")
        private val PREPOSITIONS = setOf("of", "for", "with", "in", "on", "from", "at", "into", "about", "to", "by", "under", "without", "through")
        private val AFTER_THAN = words("i me you him he her she it us we them they the a an that this my your his our their any anyone ever before last one two what when usual just expected others other most")
        private val BEFORE_THEN = setOf("and", "since", "until", "till", "but", "if")
        private val OF_WORDS = setOf("kind", "sort", "because", "lot", "lots", "instead", "front", "most", "some", "none", "first", "out", "part", "couple", "bunch", "middle")
        private val BOUGHT = words("a an the it some this that new one you me him her them my your another something more milk food tickets")
        private val WANT_TO = setOf("wanna", "gonna", "gotta", "let's")
        private val HEARD = words("you that it me from about him her them the what your my this anything something")
        private val PLACE_BE = setOf("over", "right", "around", "come", "in")
        private val BEFORE_WHERE = words("know knows knew find see remember ask wonder place that's is guess matter sure idea forgot show tell")
        private val AFTER_AND = words("i me you he she the my your his her their our then so it we they now")
        private val AFTER_THEY = words("are were don't can't won't didn't aren't weren't haven't wouldn't couldn't should would could do did")
        private val MANY_THINGS = words("things days guys kids men women children boys girls words shoes pictures photos types questions problems people")
        private val ONE_THING = words("morning afternoon evening week month year thing time")
        private val COUNTED = words("people things friends times years days books cars questions problems words kids children men women games languages countries hours minutes students girls boys places")
        private val UNCOUNTED = words("money information advice homework")
        private val SEVERAL = words("many several two three four five six seven eight nine ten people things")
        private val THEN_ING = setOf("without", "enjoy", "enjoys", "enjoyed", "avoid", "keep", "keeps", "kept", "practise", "finished")
        private val WANT = setOf("want", "wants", "wanted", "need", "needs", "needed", "decided", "plan")
        private val WANTS_BEFORE = setOf("just", "really", "only", "also", "still")
        private val ADVERB = setOf("really", "just", "still", "also", "always", "even", "probably")
        private val SOMEONE = setOf("everyone", "everybody", "someone", "somebody", "nobody", "something", "everything", "nothing")
        /** „I don't freaking know”: to nie czasownik. */
        private val SWEARING = setOf("fucking", "freaking", "frigging", "fricking", "flipping", "bleeding")
        private val HOW = setOf("", "how", "so", "too", "as", "not", "that")
        private val FAR = setOf("way", "far", "little", "bit", "just")
        private val THINGS = setOf("the", "my", "your", "his", "her", "our", "their")
        private val NOT_ANY = words("idea time money choice problem reason clue doubt chance")
        private val TRY = setOf("try", "tried", "trying")
        private val WOULD = setOf("would", "i'd", "you'd", "he'd", "she'd", "we'd", "they'd")
        /** „I want have”: po „want” to już nie rzeczownik. */
        private val WANTED = words("have do bring get buy keep leave meet play sleep stay sit tell pay hear")
        private val SPLIT = mapOf("setup" to "set up", "login" to "log in", "logout" to "log out", "checkout" to "check out", "followup" to "follow up",
            "backup" to "back up", "signup" to "sign up", "cleanup" to "clean up", "wakeup" to "wake up", "workout" to "work out", "pickup" to "pick up",
            "shutdown" to "shut down")
        /** Zamienione słowa, których sąsiad nie może cofnąć. */
        private val SWAPS = mapOf(
            "to" to setOf("too"), "two" to setOf("too"), "its" to setOf("it's"), "it's" to setOf("its"), "your" to setOf("you're", "you"),
            "you're" to setOf("your"), "you" to setOf("your"), "then" to setOf("than"), "that" to setOf("than"), "than" to setOf("then"),
            "off" to setOf("of"), "by" to setOf("buy"), "here" to setOf("hear"), "hear" to setOf("here"), "no" to setOf("not"), "not" to setOf("no"), "where" to setOf("were"), "were" to setOf("where"),
            "an" to setOf("and"), "the" to setOf("they"), "this" to setOf("these"), "these" to setOf("this"), "much" to setOf("many"), "many" to setOf("much"),
        )
    }
}
