package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Słownik z 0.62: wielkie litery według pisowni z 2026, odmiana nazwisk, nowe słowa. */
class Pisownia2026Test {
    private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())

    @Test
    fun `narodowosci i mieszkancy miast wielka litera`() {
        for (w in listOf("Rosjanie", "Ukraińców", "Polacy", "Warszawianin", "Krakowianin", "Poznanianin"))
            assertEquals(w, d.correct(w.lowercase()))
    }

    @Test
    fun `zwykle slowa zostaja male`() {
        for (w in listOf("mieszkanka", "żurek", "banka", "koranie"))
            assertEquals(w, d.display(w))
    }

    @Test
    fun `nazwiska maja odmiane`() {
        for (w in listOf("Nawrockiego", "Nawrocka", "Sikorskiego", "Macrona", "Mentzena", "Świątkiem"))
            assertEquals(w, d.display(w.lowercase()))
    }

    @Test
    fun `nowych slow nie poprawia`() {
        for (w in listOf("butelkomatu", "promptu", "szponcić", "ministerka", "airfryer")) assertNull(w, d.correct(w))
        assertEquals("KSeF", d.correct("ksef"))
    }

    @Test
    fun `literowki przestaly udawac slowa`() {
        assertEquals("myślę", d.correct("myśle"))
        assertEquals("książę", d.correct("książe"))
        assertTrue(d.correct("niewiesz") == "nie wiesz")
    }

    @Test
    fun `slow z branzy nie zamienia na inne`() {
        for (w in listOf("merge", "widget", "widgety", "buildzie", "dock", "repo", "klatkuje", "nadpisz", "wdróż", "legitnie"))
            assertNull("$w -> ${d.correct(w)}", d.correct(w))
        assertEquals("Nivert", d.correct("nibert"))
        assertEquals("widgetów", d.correct("widgetow"))
    }
}
