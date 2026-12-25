package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SentenceShapeTest {
    private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
    private val f = ContextFixer(d, Neighbors(File("src/main/assets/kontekst.bin").readBytes()), null, SentenceShape(File("src/main/assets/zdanie.bin").readBytes()))

    /** Ta sama literówka w różnych zdaniach to różne słowa. */
    @Test
    fun zdanieWybieraPoprawke() {
        for ((q, p, w) in listOf(Triple("nie", "pisałem", "gestem"), Triple("już", "nie", "jestem"), Triple("", "ja", "jestem"), Triple("", "", "jestem")))
            assertEquals("$q $p", w, d.correct("hestem", fits = f.fits(p, q)))
    }

    /** Podpowiedzi podczas pisania pasują formą do zdania. */
    @Test
    fun zdanieWybieraPodpowiedz() {
        fun s(q: String, p: String, t: String) = d.suggest(t, fits = f.fits(p, q))
        assertTrue("gestem" in s("nie", "pisałem", "gest"))
        assertTrue("telefonie" in s("w", "nowym", "te"))
        assertTrue("aplikację" in s("nową", "ładną", "ap"))
        // Pominięty przecinek: spójnik pasuje po każdym słowie.
        assertEquals("więc", d.correct("woec", fits = f.fits("efektywność", "zwiększać")))
    }
}
