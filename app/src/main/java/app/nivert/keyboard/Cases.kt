package app.nivert.keyboard

import app.nivert.keyboard.Inflection.Companion.ACC
import app.nivert.keyboard.Inflection.Companion.ADJECTIVE
import app.nivert.keyboard.Inflection.Companion.CASES
import app.nivert.keyboard.Inflection.Companion.DAT
import app.nivert.keyboard.Inflection.Companion.GEN
import app.nivert.keyboard.Inflection.Companion.GENDERS
import app.nivert.keyboard.Inflection.Companion.INST
import app.nivert.keyboard.Inflection.Companion.LOC
import app.nivert.keyboard.Inflection.Companion.NOM
import app.nivert.keyboard.Inflection.Companion.PLURAL
import app.nivert.keyboard.Inflection.Companion.UNINFLECTED
import app.nivert.keyboard.Inflection.Companion.VERB
import app.nivert.keyboard.Inflection.Companion.VOC

/**
 * Zły przypadek: „do szkoła” -> „do szkoły”, „wymaga aktualizacje” -> „wymaga aktualizacji”. Rusza słowo tylko wtedy,
 * gdy żadne jego odczytanie nie pasuje do sąsiada, i zamienia je wyłącznie na inną formę tego samego słowa.
 */
class Cases(private val words: Inflection, private val near: Neighbors) {

    /** Małe litery. [before]: słowo wcześniej albo "". */
    fun fix(before: String, a: String, b: String, keepA: Boolean, keepB: Boolean): Pair<String, String>? {
        if (b.length < 3) return null
        val r = words.readings(b) ?: return null
        if (r.any { it and UNINFLECTED != 0 }) return null
        if (!keepA) preposition(a, b, r)?.let { return it to b }
        if (!keepB) (after(before, a, b, r) ?: joined(before, a, b, r) ?: described(before, a, b, r) ?: wanted(before, a, b, r))?.let { return a to it }
        return pair(before, a, b, r, keepA, keepB)
    }

    /** Dwie formy jednego słowa. */
    fun sameWord(a: String, b: String) = b in words.forms(a)

    /** „po wodą” -> „pod wodą”, „na dachem” -> „nad dachem”: po „po” i „na” narzędnika nie ma. „Na liczbą” to raczej „na liczbę”. */
    private fun preposition(a: String, b: String, r: IntArray): String? =
        if ((a == "po" || a == "na" && !b.endsWith("ą")) && r.all { it and (CASES and INST.inv()) == 0 }) a + "d" else null

    /** „do szkoła” -> „do szkoły”. */
    private fun after(before: String, a: String, b: String, r: IntArray): String? {
        val wanted = PREPOSITIONS[a] ?: return null
        if (r.any { it and wanted != 0 } || b in AFTER_PREPOSITION) return null
        // „co za pech”, „jest za młoda”, „ze” zamiast „że”, „dzięki, stary”: tu mianownik jest na miejscu.
        if (a in LOOSE && r.any { it and (NOM or VOC) != 0 } && (a != "za" || before in WHAT || r.any { it and ADJECTIVE != 0 })) return null
        // „O panno!”, „po staremu”, „z godzinę”.
        if (a == "o" && r.any { it and VOC != 0 && it and NOM == 0 }) return null
        if (a == "po" && r.any { it and DAT != 0 && it and ADJECTIVE != 0 }) return null
        if ((a == "z" || a == "ze") && b in ABOUT) return null
        return best(a, b, r) { it and wanted != 0 }
    }

    /** „angielskim i polski” -> „angielskim i polskim”: przymiotniki połączone „i” są w tym samym przypadku. */
    private fun joined(before: String, a: String, b: String, r: IntArray): String? {
        if (a !in AND || r.none { it and ADJECTIVE != 0 }) return null
        val x = words.readings(before)?.takeIf { x -> x.any { it and ADJECTIVE != 0 } && x.none { it and UNINFLECTED != 0 } } ?: return null
        // Tylko mianownik po innym przypadku. W „polski i angielskim” zły jest pierwszy, a drugiego nie psujemy.
        if (x.any { it and (NOM or ACC) != 0 } || r.none { it and NOM != 0 }) return null
        return best(a, b, r, 1) { q -> q and ADJECTIVE != 0 && x.any { p -> p and q and CASES != 0 && p and q and GENDERS != 0 && (p xor q) and PLURAL == 0 } }
    }

    /** „w języku polski” -> „w języku polskim”: tylko gdy poprawiona para jest w tekstach częsta, a wpisana się nie zdarza. */
    private fun described(before: String, a: String, b: String, r: IntArray): String? {
        val wanted = PREPOSITIONS[before] ?: return null
        if (r.none { it and ADJECTIVE != 0 && it and NOM != 0 }) return null
        val x = words.readings(a)?.takeIf { x -> x.none { it and (UNINFLECTED or ADJECTIVE) != 0 } }?.filter { it and wanted != 0 }.orEmpty()
        if (x.isEmpty() || x.any { p -> r.any { p and it and CASES != 0 } } || r.any { it and GEN != 0 }) return null
        val h = Neighbors.hash(a)
        near.pair(h, Neighbors.hash(b))
        if (near.seen) return null
        val now = best(a, b, r) { q -> q and ADJECTIVE != 0 && x.any { p -> p and q and CASES and wanted != 0 && p and q and GENDERS != 0 && (p xor q) and PLURAL == 0 } } ?: return null
        val score = near.pair(h, Neighbors.hash(now))
        return now.takeIf { near.seen && score - near.chance(near.word(h), near.word(Neighbors.hash(now))) > OFTEN }
    }

    /** „wymaga aktualizacje” -> „wymaga aktualizacji”, „nie lubię kawę” -> „nie lubię kawy”: dopełniacz. */
    private fun wanted(before: String, a: String, b: String, r: IntArray): String? {
        if (b in TIME || r.any { it and (GEN or DAT or INST or ADJECTIVE) != 0 }) return null
        // Liczba mnoga i „-ę”. „Potrzebuje pan” i „szuka dwór” zostają, bo to może być podmiot.
        val object4 = b.endsWith("ę") || a in WANTS_GENITIVE && r.all { it and PLURAL != 0 && it and PEOPLE == 0 }
        val not = before == "nie" && b.endsWith("ę") && a !in NOT_NEGATED && words.readings(a)?.all { it and VERB != 0 } == true
        if (!object4 || a !in WANTS_GENITIVE && !not) return null
        return best(a, b, r) { it and GEN != 0 }
    }

    /** „przez kolejna godzinę” -> „kolejną godzinę”: przymiotnik i rzeczownik nie zgadzają się przez zgubiony ogonek. */
    private fun pair(before: String, a: String, b: String, r: IntArray, keepA: Boolean, keepB: Boolean): Pair<String, String>? {
        if (a in ALONE || a.startsWith("któr") || r.any { it and ADJECTIVE != 0 }) return null
        val x = adjective(a) ?: return null
        if (x.any { p -> r.any { agrees(p, it) } }) return null
        // „objęta tajemnicą” to dobre zdanie, więc narzędnik poprawiamy tylko po przyimku: „z kamienna twarzą”.
        val wanted = PREPOSITIONS[before] ?: (CASES and INST.inv())
        val out = ArrayList<Pair<Pair<String, String>, Float>>()
        if (!keepB) for (w in close(b)) if (words.readings(w)!!.any { q -> x.any { agrees(it, q) && it and q and wanted != 0 } }) out += (a to w) to score(a, w)
        if (!keepA) for (w in close(a)) if (adjective(w)?.any { p -> r.any { agrees(p, it) && it and p and wanted != 0 } } == true) out += (w to b) to score(w, b)
        return out.maxByOrNull { it.second }?.first
    }

    private fun score(a: String, b: String) = near.pair(Neighbors.hash(a), Neighbors.hash(b))

    private fun agrees(p: Int, q: Int) = p and q and CASES != 0 && p and q and GENDERS != 0 && (p xor q) and PLURAL == 0

    private fun adjective(w: String) = words.readings(w)?.takeIf { r -> r.all { it and UNINFLECTED == 0 && it and ADJECTIVE != 0 } }

    /** Formy, które od [w] różnią się samymi ogonkami. Ogonków nie ubywa, bo zgubić je łatwiej niż dodać. */
    private fun close(w: String): List<String> {
        val key = Words.fold(w)
        val marks = w.count { Words.isMark(it) }
        return words.forms(w).filter { it != w && Words.fold(it) == key && it.count { c -> Words.isMark(c) } >= marks }
    }

    /** Najlepsza forma [word] po [prev]: jak najmniej zmieniona i taka, jaka stoi po nim w tekstach. Liczba i rodzaj zostają. */
    private fun best(prev: String, word: String, was: IntArray, most: Int = 3, fits: (Int) -> Boolean): String? {
        val h = Neighbors.hash(prev)
        val key = Words.fold(word)
        return words.forms(word).mapNotNull { w ->
            if (w == word || words.readings(w)!!.none { q -> q and UNINFLECTED == 0 && fits(q) && was.any { (it xor q) and (PLURAL or ADJECTIVE) == 0 && it and q and GENDERS != 0 } }) return@mapNotNull null
            val x = Words.fold(w)
            val edits = if (x == key) 0 else Typos.distance(key, x, most)
            if (edits > most) null else w to near.pair(h, Neighbors.hash(w)) - EDIT * edits
        }.maxByOrNull { it.second }?.first
    }

    companion object {
        private val PREPOSITIONS: Map<String, Int> = HashMap<String, Int>().apply {
            for (p in "do od bez dla u spod znad sprzed spoza zza wokół obok podczas według oprócz zamiast koło wśród".split(' ')) put(p, GEN)
            for (p in "ku dzięki przeciwko wbrew".split(' ')) put(p, DAT)
            for (p in listOf("w", "we", "na", "po", "o")) put(p, ACC or LOC)
            for (p in listOf("nad", "pod", "przed", "między")) put(p, ACC or INST)
            for (p in listOf("z", "ze")) put(p, GEN or INST)
            put("przez", ACC); put("przy", LOC); put("za", ACC or INST or GEN)
        }
        private val LOOSE = setOf("za", "ze", "dzięki")
        private val WHAT = setOf("co", "cóż", "to", "a", "")
        private val AFTER_PREPOSITION = setOf("grubsza", "stopni")
        private val ABOUT = "godzinę godziny minutę tydzień miesiąc rok kilometr metr metry kilogram tonę funt setkę dekadę milion tysiąc raz razy chwilę".split(' ').toSet()
        private val AND = setOf("i", "oraz", "lub", "albo")
        /** Słowa, które bywają same: „sama kawę piję”, „która książki czyta”. */
        private val ALONE = "sam sama samo same sami który która które którzy jaki jaka jakie jeden jedna jedno ten ta te ci taki taka takie każdy każda każde wszystkie wszyscy inny inna inne inni winna winien winni dłużna dłużny gotowa pierwsza pewien pewna pewne".split(' ').toSet()
        private val WANTS_GENITIVE = (
            "wymaga wymagają wymagał wymagała wymagało wymagały wymagać potrzebuje potrzebuję potrzebujesz potrzebujemy potrzebują potrzebować potrzebował potrzebowała " +
                "używa używam używasz używamy używają używać używał używała użyj użyć użyłem użyłam szukam szuka szukasz szukamy szukają szukać szukał szukała szukaj " +
                "słucham słucha słuchasz słuchamy słuchają słuchać brakuje brakowało zabrakło nienawidzę nienawidzi nienawidzisz pilnuj pilnuję pilnować bronić unikaj unikać unikam"
            ).split(' ').toSet()
        /** „nie śpię godzinę”: czas zostaje w bierniku. */
        private val TIME = "godzinę minutę sekundę chwilę noc dobę sobotę niedzielę środę zimę wiosnę dekadę połowę trochę odrobinę całość tonę złotówkę raz".split(' ').toSet()
        private val NOT_NEGATED = setOf("boli", "bolała", "bolą", "swędzi", "piecze", "kosztuje", "trwa", "waży")
        private const val EDIT = 1.5f
        private const val OFTEN = 2f
        private const val PEOPLE = 1 shl 7
    }
}
