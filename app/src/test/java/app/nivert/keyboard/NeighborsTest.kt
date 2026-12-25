package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeighborsTest {
    companion object {
        private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        private val near = Neighbors(File("src/main/assets/kontekst.bin").readBytes())
        private val f = ContextFixer(d, near, Agreement(d, near, File("src/main/assets/zgoda.txt").readLines().toSet()), SentenceShape(File("src/main/assets/zdanie.bin").readBytes()))
        private val pairs = NextWords.parse(File("src/main/assets/pary.txt").readBytes())
    }

    /** Jak w klawiaturze: po każdym słowie patrzymy na dwa ostatnie i jedno przed nimi. */
    private fun type(text: String): String {
        val w = ArrayList<String>()
        for (x in text.split(" ")) {
            w += d.correct(x) ?: x
            val n = w.size
            if (n > 1) f.fix(if (n > 2) w[n - 3] else "", w[n - 2], w[n - 1])?.let { w[n - 2] = it.first; w[n - 1] = it.second }
        }
        return w.joinToString(" ")
    }

    @Test fun plik() {
        fun pair(a: String, b: String) = near.pair(Neighbors.hash(a), Neighbors.hash(b))
        assertTrue(pair("tak", "jest") > 16)
        assertTrue(pair("i", "rób") > pair("u", "rób") + 6)
        assertTrue(near.word(Neighbors.hash("i")) > near.word(Neighbors.hash("wieczorem")))
    }

    @Test fun poprawki() {
        for ((typed, good) in listOf(
            "u rob to dobrze" to "i rób to dobrze",
            "bo tal jest poprawnie" to "bo tak jest poprawnie",
            "przyszło mo na myśl" to "przyszło mi na myśl",
            "idę do domu u wracam" to "idę do domu i wracam",
            "nie wiem vo robić" to "nie wiem co robić",
            "to nie jest ro samo" to "to nie jest to samo",
            "nie na problemu" to "nie ma problemu",
            "moja mama u tata" to "moja mama i tata",
            "ja robie obiad" to "ja robię obiad",
            "idę ma spacer" to "idę na spacer",
        )) assertEquals(good, type(typed))
    }

    @Test fun dobreZostaje() {
        for (s in listOf(
            "byłem u babci", "u nas i u was", "ona robi to za mnie", "pije kawę z mlekiem", "kot i pies", "nie ma na to czasu",
            "ona dziękuje za pomoc", "on ma dziewięć lat", "ona ma dziesięć lat", "co u ciebie", "mam na imię", "daj mi to",
        )) assertEquals(s, type(s))
    }

    @Test fun bezZmian() {
        assertNull(f.fix("", "u", "rób", keepA = true, keepB = true))
        assertNull(f.fix("", "xqzw", "rób"))
        assertEquals(Triple("to", "jest", "dom"), Words.lastThree("no to jest dom"))
        assertEquals(Triple("", "jest", "dom"), Words.lastThree("to, jest dom"))
        assertNull(Words.lastThree("jest, dom"))
        assertNull(Words.lastThree("dom"))
        assertNull(Words.lastThree("jest dom "))
    }

    /** Sklejone słowa, których druga część nie jest wśród najczęstszych następnych. */
    @Test
    fun joinedWords() {
        fun fix(w: String) = d.correct(w, pair = f::joins)
        assertEquals("dla testu", fix("dlantestu"))
        assertEquals("dla testu", fix("dlatestu"))
        assertEquals("mam czas", fix("mamnczas"))
        assertTrue(!f.joins("się", "że") && !f.joins("w", "robić"))
        assertTrue(f.joins("dla", "testu") && !pairs.follows("dla", "testu"))
    }

    /** Jak w klawiaturze, razem z pamięcią o tym, co naprawdę wpisano. */
    private fun typeFully(text: String): String {
        val next = pairs
        val typed = ArrayList<String>()
        val now = ArrayList<String>()
        for (x in text.split(" ")) {
            val c = d.correct(x, pair = { a, b -> next.follows(a, b) || f.joins(a, b) }, fits = f.fits(now.lastOrNull() ?: "")) ?: x
            val split = ' ' in c
            for (p in c.split(" ")) { now += p.lowercase(); typed += if (split) p.lowercase() else x }
            val n = now.size
            if (n > 1) f.fix(if (n > 2) now[n - 3] else "", now[n - 2], now[n - 1], typedA = typed[n - 2], typedB = typed[n - 1])
                ?.let { now[n - 2] = it.first; now[n - 1] = it.second }
        }
        return now.joinToString(" ")
    }

    /** Rzadkie słowa ze słownika i słowa, które dopiero następne wyjaśnia. */
    @Test
    fun typedWordIsReconsidered() {
        for ((typed, good) in listOf(
            "z testów kak na razie" to "z testów jak na razie",
            "w tej widomości" to "w tej wiadomości",
            "problemy z wylapywaniem błędów" to "problemy z wyłapywaniem błędów",
            "zgodnie z zalozeniamicpolskiej ortografii" to "zgodnie z założeniami polskiej ortografii",
            "albo jal mamy" to "albo jak mamy",
            "mega mądra pod katem poprawek" to "mega mądra pod kątem poprawek",
            "zgodnie z gramatyka polską" to "zgodnie z gramatyką polską",
            "wyłapywał take rzeczy" to "wyłapywał takie rzeczy",
            "sprawdź tą klawiaturę" to "sprawdź tę klawiaturę",
            "do klawoatiru jak" to "do klawiatury jak",
            "nawet leoiejcjak są" to "nawet lepiej jak są",
        )) assertEquals(good, typeFully(typed))
        for (s in listOf("z tą klawiaturą", "kilkugodzinny lot", "z wyłapywaniem", "tą drogą idę", "ogarniam ortografię"))
            assertEquals(s, typeFully(s))
    }

    /** Zgubiona litera, a to, co zostało, też jest słowem. */
    @Test
    fun missingLetter() {
        for ((typed, good) in listOf("tak jes dobrze" to "tak jest dobrze", "teraz jest got" to "teraz jest git", "ale powiem cię szacunek" to "ale powiem ci szacunek", "bardzo kocham cię bardzo" to "bardzo kocham cię bardzo", "nie ma si czym martwić" to "nie ma się czym martwić", "stało si coś" to "stało się coś"))
            assertEquals(good, typeFully(typed))
        for (s in listOf("on robił to wczoraj", "ona robiła to wczoraj", "dwa lata temu", "wiele lat temu", "sto lat w zdrowiu", "nikt nie był tam", "no będę testować", "hej jest ktoś", "no zobaczymy", "jak na razie", "ja na to nie pójdę"))
            assertEquals(s, typeFully(s))
    }

    /** Kilka możliwych poprawek: wygrywa ta, która pasuje do poprzedniego słowa. */
    @Test
    fun typoFixedToFitPreviousWord() {
        fun fix(prev: String, typed: String) = d.correct(typed, fits = f.fits(prev))
        assertEquals("jednej", fix("do", "jrdnej"))
        assertEquals("zrobić", fix("to", "zorbić"))
        assertEquals("jest", fix("to", "jwst"))
        assertEquals("gdy", fix("", "gdt"))
        // Dopóki nic nie wiemy o poprzednim słowie, wybór jest taki sam jak bez niego.
        assertEquals(d.correct("jrdnej"), fix("qqq", "jrdnej"))
        assertNull("bez wzorców zdań początek nic nie mówi", ContextFixer(d, near).fits(""))
        for (w in listOf("nwm", "pzdr", "btw", "tzn", "pdf", "jbc", "mgr")) assertNull(w, fix("to", w))
        assertNull(fix("to", "wyglądowo"))
    }
}
