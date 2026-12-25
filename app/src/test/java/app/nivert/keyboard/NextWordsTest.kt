package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NextWordsTest {

    @Test
    fun poprzednieSlowo() {
        assertEquals("ma", Words.previousWord("ala ma "))
        assertEquals("", Words.previousWord("ala ma"))
        assertEquals("", Words.previousWord("dom, "))
        assertEquals("", Words.previousWord(" "))
        // Gest sam dodaje spację, więc słowo tuż przed kursorem też się liczy.
        assertEquals("ma", Words.wordBeforeSwipe("ala ma"))
        assertEquals("ma", Words.wordBeforeSwipe("ala ma "))
        assertEquals("", Words.wordBeforeSwipe("dom, "))
        assertEquals("", Words.wordBeforeSwipe(null))
        assertEquals("ma" to "kota", Words.pairBefore("ala ma kota "))
        assertNull(Words.pairBefore("kota "))
        assertNull(Words.pairBefore("ala, kota "))
    }

    @Test
    fun podpowiedziZPliku() {
        val n = NextWords.parse("dzień\tdobry w i\nmam\tnadzieję na\n")
        assertEquals(listOf("dobry", "w", "i"), n.suggest("Dzień"))
        assertEquals(listOf("nadzieję"), n.suggest("mam", limit = 1))
        assertTrue(n.suggest("kot").isEmpty())
        // Początek innego słowa, słowo z prawej strony i pusty napis to nie trafienie.
        for (w in listOf("dzie", "ma", "dobry", "", "mamy")) assertTrue(w, n.suggest(w).isEmpty())
        // Brak nowej linii na końcu, puste i niepełne linie.
        val m = NextWords.parse("a\tb\n\nbez\n\tx\nżółw\tidzie")
        assertEquals(2, m.size)
        assertEquals(listOf("idzie"), m.suggest("ŻÓŁW"))
        assertTrue(m.suggest("bez").isEmpty())
        assertTrue(NextWords.parse("").suggest("a").isEmpty())
    }

    @Test
    fun nauczonePary() {
        val u = UserPairs()
        u.learn("Idę", "spać")
        val n = NextWords.parse("idę\tdo na z\n")
        // Od drugiego użycia nauczona para jest pierwsza.
        assertEquals(listOf("do", "na", "z"), n.suggest("idę", u))
        u.learn("idę", "spać")
        assertEquals(listOf("spać", "do", "na"), n.suggest("idę", u))
        u.learn("idę", "do")
        u.learn("idę", "do")
        u.learn("idę", "do")
        assertEquals(listOf("do", "spać", "na"), n.suggest("idę", u))
        // Same słowa, bez cyfr i znaków.
        u.learn("abc1", "x")
        assertEquals(0, u.count("abc1", "x"))
        val back = UserPairs.parse(u.serialize())
        assertEquals(3, back.count("idę", "do"))
        assertEquals(2, back.size)
    }

    @Test
    fun przepelnienie() {
        val u = UserPairs(maxPairs = 10)
        repeat(3) { u.learn("często", "razem") }
        for (i in 0 until 20) u.learn("słowo", "x" + "a".repeat(i + 1))
        assertTrue(u.size <= 10)
        assertEquals(3, u.count("często", "razem"))
    }

    @Test
    fun prawdziwePary() {
        val f = File("src/main/assets/pary.txt")
        assertTrue("brak ${f.absolutePath}", f.exists())
        val n = NextWords.parse(f.readText())
        assertTrue(n.size > 100000)
        // Każda linia pliku odnajduje się w tablicy.
        val lines = f.readLines()
        assertEquals(lines.size, n.size)
        for (l in lines) assertEquals(l.substringAfter('\t'), n.suggest(l.substringBefore('\t'), limit = 20).joinToString(" "))
        assertTrue(n.suggest("niemiecki").isNotEmpty())
        assertTrue("dobry" in n.suggest("dzień"))
        assertTrue("nadzieję" in n.suggest("mam"))
        // Każda podpowiedź jest w słowniku.
        val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        for (line in lines) {
            for (w in line.substringAfter('\t').split(' ')) assertTrue(w, d.contains(w))
        }
    }
}
