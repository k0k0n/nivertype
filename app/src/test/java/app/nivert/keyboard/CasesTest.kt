package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Przypadki z Morfeusza i stałe zwroty: „do szkoła”, „tak na prawdę”. */
class CasesTest {
    companion object {
        private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        private val near = Neighbors(File("src/main/assets/kontekst.bin").readBytes())
        private val g = Agreement.load(d, near) { File("src/main/assets/$it").readBytes() }
        private val words = Inflection(File("src/main/assets/odmiana.bin").readBytes(), d)
    }

    /** Po każdym słowie, tak jak w klawiaturze. */
    private fun type(text: String): String {
        val w = ArrayList<String>()
        for (x in text.split(" ")) {
            w += x
            val n = w.size
            if (n < 2) continue
            val before = if (n > 2) w[n - 3] else ""
            val one = g.join(before, w[n - 2], w[n - 1])
            if (one != null) { w.removeAt(n - 1); w[n - 2] = one; continue }
            (g.fix(before, w[n - 2], w[n - 1]) ?: g.fixLast(before, w[n - 2], w[n - 1], false, false))?.let { w[n - 2] = it.first; w[n - 1] = it.second }
        }
        return w.joinToString(" ")
    }

    @Test
    fun dictionaryAndInflectionMatch() {
        assertTrue(words.readings("aktualizacje")!!.all { it and Inflection.PLURAL != 0 })
        assertTrue(words.forms("aktualizacje").containsAll(listOf("aktualizacja", "aktualizacji", "aktualizacją")))
        assertTrue(words.readings("szkoły")!!.any { it and Inflection.GEN != 0 })
        assertNull(words.readings("qwrtz"))
        // Ostatnie słowo listy: przesunięcie o jeden wyszłoby właśnie tutaj.
        val last = File("src/main/assets/slowa.txt").readLines().last { it.isNotEmpty() }
        assertTrue(words.readings(last)!!.isNotEmpty())
    }

    @Test
    fun wrongCaseIsFixed() {
        for ((typed, good) in listOf(
            "idę do szkoła" to "idę do szkoły",
            "widziałem przed chwila" to "widziałem przed chwilą",
            "to wymaga aktualizacje" to "to wymaga aktualizacji",
            "nie lubię kawę" to "nie lubię kawy",
            "po angielskim i polski" to "po angielskim i polskim",
            "mam moja propozycje" to "mam moją propozycję",
            "samolot leci po miastem" to "samolot leci pod miastem",
            "przez kolejna godzinę" to "przez kolejną godzinę",
        )) assertEquals(good, type(typed))
    }

    @Test
    fun phrases() {
        for ((typed, good) in listOf(
            "tak na prawdę" to "tak naprawdę",
            "po za tym" to "poza tym",
            "co raz lepiej" to "coraz lepiej",
            "puki co" to "póki co",
            "tak wiec" to "tak więc",
            "a a chcemy" to "a chcemy",
            "np jakiegoś" to "np. jakiegoś",
        )) assertEquals(good, type(typed))
    }

    @Test
    fun goodSentencesStay() {
        for (ok in listOf(
            "co za niespodzianka", "ona jest za młoda", "zrobił to po staremu", "zaczynam od nowa", "znam ją z daleka", "z grubsza tak",
            "nie śpię godzinę", "nie potrzebuje pan", "szuka pan pracy", "bardzo bardzo dobrze", "nie nie chcę", "stół polski i angielski",
            "jest objęta tajemnicą", "dom pełen ludzi", "do domu cały wrócił", "była trochę zmęczona", "tylko przez nieuwagę", "z nim i z nią",
            "w moim nowym domu", "na liczbę większą", "o moja droga", "o panno moja", "idę do kina", "mówię po polsku", "w celu ponownego uruchomienia",
            "której nazwa jest długa", "sama książki czytała", "daj mi to", "pracuję w domu", "przede mną", "robię to na raty", "dzięki stary",
        )) assertEquals(ok, type(ok))
    }
}
