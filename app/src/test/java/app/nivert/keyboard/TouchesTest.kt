package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchesTest {
    private val keys = buildMap {
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (l, o) ->
            l.forEachIndexed { i, c -> put(c, Pt(100f * (i + o + 0.5f), 150f * (r + 0.5f))) }
        }
    }

    private fun Touches.tap(c: Char, dx: Float = 0f) = keys.getValue(c).let { add(c, Pt(it.x + dx, it.y), keys, 100f, 150f) }

    @Test
    fun krawedzKlawisza() {
        val t = Touches()
        "do".forEach { t.tap(it) }
        t.tap('n', 45f)
        t.add(" ")
        val w = t.of("don")!!
        assertTrue(w.bits(2, 'm') > 0f && w.bits(2, 'b') < 0f)
        assertTrue("środek klawisza: raczej nie literówka", w.bits(0, 's') < 0f)
        assertEquals(0f, w.bits(2, 'n'), 0f)
        assertTrue(w.fits("dom") > w.fits("dob"))
        assertEquals("inna długość: nie wiadomo", 0f, w.fits("domu"), 0f)
    }

    @Test
    fun zgodnoscZNapisem() {
        val t = Touches()
        "kot".forEach { t.tap(it) }
        assertEquals("kawałek słowa to nie słowo", null, t.of("ot"))
        assertEquals(null, t.of("kos"))
        t.back()
        t.tap('s')
        assertTrue(t.of("Kos") != null)
        t.add("ą")
        assertTrue(t.of("kosą") != null)
        t.clear()
        assertEquals(null, t.of("kosą"))
    }
}
