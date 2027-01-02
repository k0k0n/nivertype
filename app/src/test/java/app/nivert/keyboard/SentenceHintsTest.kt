package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Podpowiedzi do słów, które nie pasują do zdania. */
class SentenceHintsTest {
    private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
    private val h = SentenceHints(WordModel(File("src/main/assets/model.bin").readBytes(), d), d)
    private fun ask(text: String) = h.find(text, false)?.let { "${it.word} → ${it.better}" }

    @Test
    fun podpowiada() {
        assertEquals("chce → chcę", ask("a nie chce, żeby "))
        assertEquals("że → ze", ask("daj znać że wszystkimi zmianami."))
        assertEquals("podpowiedz → podpowiedź", ask("Wczoraj był mecz. dorób te podpowiedz."))
        assertEquals(21, h.find("Dobrze jest. a nie   chce, żeby ", false)?.at)
    }

    @Test
    fun zostawia() {
        for (ok in listOf("Jutro jadę do lekarza na ósmą.", "Kupiłem chleb i masło ", "Kasia ma nowego psa.", "to jest ", "a. b. c.", "", "   ", "...", "123 456 "))
            assertNull(ok, ask(ok))
        assertNull(h.find("a nie chce, żeby ", false, skip = { it == "chce" }))
        assertNull(h.find("a nie chce, żeby ", false, tired = { a, b -> a == "chce" && b == "chcę" }))
    }

    @Test
    fun modelNieRuszaPrawdziwychSlow() {
        val m = WordModel(File("src/main/assets/model.bin").readBytes(), d)
        fun b(before: String, w: String, after: String) = m.better(w, w, before.split(" "), listOf(after))?.joinToString(" ")
        assertNull(b("potwierdzenie przed", "nadpisaniem", "go"))
        assertNull(b("nie", "zdziwimy", "się"))
        assertNull(b("home lub", "gest", "home"))
        assertNull(b("trzeba zrobić", "repo", "publiczne"))
        // Prawdziwe literówki dalej poprawia.
        assertEquals("mogę", b("nie", "kpge", "tego"))
    }
}
