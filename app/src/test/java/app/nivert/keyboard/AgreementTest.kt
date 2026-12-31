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
        private val g = Agreement.load(d, near) { File("src/main/assets/$it").readBytes() }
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
    fun jaIBy() {
        assertEquals("jak ja napiszę żebyś", type("jak ja napisze żebyś"))
        assertEquals("ja też chcę", type("ja też chce"))
        assertEquals("skrót tzn. taki", type("skrót tzn taki"))
        for (ok in listOf("ja wole widzę", "ona ja napisała", "on też chce", "moja mama napisze")) assertEquals(ok, type(ok))
        assertEquals("mogłoby", g.join("co", "mogło", "by"))
        assertEquals("chciałbym", g.join("", "chciał", "bym"))
        assertEquals("moglibyśmy", g.join("", "mogli", "byśmy"))
        assertEquals("mógłby", g.join("", "mógł", "by"))
        for (a in listOf("zadzwonił", "poszedł", "można", "warto", "szkoła", "trzeba")) assertNull(a, g.join("", a, "by"))
    }

    @Test
    fun zgubioneOgonkiZTekstowUzytkownikow() {
        for ((typed, good) in listOf(
            "wydaj z ta aktualizacja" to "wydaj z tą aktualizacją",
            "z ta nowa wersją" to "z tą nową wersją",
            "na chwile obecna" to "na chwilę obecną",
            "robię to co chwile" to "robię to co chwilę",
            "sprawdź pod katem błędów" to "sprawdź pod kątem błędów",
            "nad razie nie" to "na razie nie",
            "uwzględniamy gramatykę poprawna" to "uwzględniamy gramatykę poprawną",
            "mam lepsza animacje" to "mam lepszą animację",
            "będziemy działa z tym" to "będziemy działać z tym",
            "zmienić ta okropną" to "zmienić tę okropną",
            "polszczyzny która zbierasz" to "polszczyzny którą zbierasz",
            "widać ze nie działa" to "widać że nie działa",
        )) assertEquals(good, type(typed))
        for (ok in listOf(
            "plik zawierająca informacje", "trochę inna sprawa", "moja samotnie spędzona noc", "to będzie gra", "która godzina",
            "książka która leży", "te chwile były dobre", "bo ta nowa działa", "widać ze szczytu", "kobieta która myszy łapie", "po co chwilę czekać",
        )) assertEquals(ok, type(ok))
        for ((typed, good) in listOf("ortografi" to "ortografii", "fotografi" to "fotografii")) assertEquals(good, d.correct(typed))
        for (ok in listOf("lekarzami", "drugi", "obramówki")) assertNull(ok, d.correct(ok))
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
