package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Zgubione ogonki w odmianie: „z moja aplikacja”. */
class AgreementTest {
    companion object {
        private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        private val near = Neighbors(File("src/main/assets/kontekst.bin").readBytes())
        private val g = Agreement(d, near, File("src/main/assets/zgoda.txt").readLines().toSet())
    }

    /** Po każdym słowie, tak jak w klawiaturze. */
    private fun type(text: String): String {
        val w = ArrayList<String>()
        for (x in text.split(" ")) {
            w += x
            val n = w.size
            if (n > 1) g.fix(if (n > 2) w[n - 3] else "", w[n - 2], w[n - 1])?.let { w[n - 2] = it.first; w[n - 1] = it.second }
        }
        return w.joinToString(" ")
    }

    @Test
    fun poprawia() {
        for ((typed, good) in listOf(
            "z moja aplikacja" to "z moją aplikacją",
            "zróbmy małą aktualizacje" to "zróbmy małą aktualizację",
            "masz taką aktualizacje" to "masz taką aktualizację",
            "z nowa aktualizacja" to "z nową aktualizacją",
            "pod kropla wody" to "pod kroplą wody",
            "środek jest za mgła" to "środek jest za mgłą",
            "poczekaj za chwila" to "poczekaj za chwilę",
            "jakąś delikatną animacja" to "jakąś delikatną animację",
            "dodajmy druga ikonkę" to "dodajmy drugą ikonkę",
            "zmień ta animację" to "zmień tę animację",
            "dodajmy bramkę zabezpieczająca" to "dodajmy bramkę zabezpieczającą",
            "dodałem ta informacje" to "dodałem tę informację",
            "trzeba zmniejszyć ta mleczność" to "trzeba zmniejszyć tę mleczność",
            "muszę wykorzystać ta możliwość" to "muszę wykorzystać tę możliwość",
            "wszystko jest że sobą spójne" to "wszystko jest ze sobą spójne",
            "daj znać że wszystkimi zmianami" to "daj znać ze wszystkimi zmianami",
            "małego okna o góry" to "małego okna u góry",
        )) assertEquals(good, type(typed))
        assertEquals("międzyczasie", g.join("w", "między", "czasie"))
        assertEquals("skrajnych", d.correct("skrajnycj"))
        // Następne słowo nie cofa końcówki.
        val f = ContextFixer(d, near, g)
        assertNull(f.fix("pod", "kroplą", "wody", typedA = "kropla")?.takeIf { it.first != "kroplą" })
        assertNull(g.join("był", "między", "czasem"))
    }

    @Test
    fun dobreZostaje() {
        for (s in listOf(
            "z daleka widać dom", "za mała kawa", "co za różnica", "podniosła rękę", "książka którą mama kupiła",
            "mama która książkę czyta", "była trochę zmęczona", "od nowa tablicę", "może zniknąć ta możliwość", "musi być ta wartość", "powinna zostać ta ilość", "może istnieć ta zależność", "że mama wróciła", "chodzi o góry",
            "z brata nic nie będzie", "przed chwilą", "za każdą cenę", "moja mama kawę pije", "druga część",
        )) assertEquals(s, type(s))
    }

    /** Słowa o telefonie stały za nisko i przegrywały ze słowami z filmów. */
    @Test
    fun slowaZTelefonu() {
        for ((typed, good) in listOf(
            "klilam" to "klikam", "kliknalem" to "kliknąłem", "ustawenia" to "ustawienia", "dolder" to "folder", "przewijsm" to "przewijam",
            "zainstalowslem" to "zainstalowałem", "ekraky" to "ekrany", "aplikscja" to "aplikacja",
        )) assertEquals(good, d.correct(typed))
        for (w in listOf("kupiłam", "ustalenia", "jestem", "klimat")) assertNull(d.correct(w))
        assertEquals("jestem", d.correct("hestem"))
    }

    @Test
    fun literaZamiastSpacji() {
        val p: (String, String) -> Boolean = { _, _ -> false }
        assertEquals("to powinna", d.correct("tocpowinna", pair = p))
        assertEquals("na wideo", d.correct("nanwideo", pair = p))
    }
}
