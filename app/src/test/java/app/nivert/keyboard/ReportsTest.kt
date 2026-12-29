package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportsTest {
    @Test
    fun savedAndReadBack() {
        val r = Reports.make("lista  losy\tNivert\n", "", "lista listy Nivert")!!
        assertEquals("lista losy Nivert", r.typed)
        val back = Reports.parse(Reports.serialize(Reports.add(emptyList(), r)))
        assertEquals(listOf("lista losy Nivert", "", "lista listy Nivert"), back.single().let { listOf(it.typed, it.got, it.wanted) })
        assertEquals("Nivertype 9.9\nlista losy Nivert | - | lista listy Nivert", Reports.share(back, "9.9"))
    }

    @Test
    fun nothingToReport() {
        assertNull(Reports.make("", "", "coś"))
        assertNull(Reports.make("dobrze", "", "dobrze "))
        assertNull(Reports.make("bez coli", "bez woli", "bez woli"))
        // Dobre słowo zepsute przez klawiaturę: wpisane i oczekiwane są takie same.
        assertEquals("bez woli", Reports.make("bez coli", "bez woli", "bez coli")!!.got)
    }

    @Test
    fun limitAndRepeats() {
        var l = emptyList<Report>()
        for (i in 0..Reports.MAX) l = Reports.add(l, Reports.make("a$i", "", "b")!!)
        assertEquals(Reports.MAX, l.size)
        assertEquals("a1", l.first().typed)
        assertEquals(Reports.MAX, Reports.add(l, Reports.make("a7", "", "b")!!).size)
        assertEquals(1, Reports.parse("zepsuta linia\na\t\tb\n").size)
    }

    @Test
    fun sentence() {
        assertEquals("Idę do ", Words.sentenceBefore("Było fajnie. Idę do szkoła", false))
        assertEquals("do ", Words.sentenceBefore("ęte do szkoła", true))
        assertEquals("", Words.sentenceBefore("szkoła", false))
    }
}
