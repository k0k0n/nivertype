package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Sklejone „i” z literówką za nim oraz trzyliterowe rzadkie słowa obok bardzo częstych. */
class GluedAndTest {
    private val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
    private fun fix(w: String) = d.correct(w, null, emptySet(), true, true, { _, _ -> false }, null)

    @Test
    fun sklejoneI() {
        assertEquals("i autokorekta", fix("iautokorekra"))
        assertEquals("i telefon", fix("itelefpn"))
        assertEquals("i aplikacje", fix("iaplikacke"))
        for (w in listOf("inwestycja", "implikacje", "internetowy", "ikona")) assertNull(w, fix(w))
    }

    @Test
    fun trzyLitery() {
        assertEquals("git", fix("gir"))
        assertEquals("jak", fix("kak"))
        for (w in listOf("nuć", "toń", "ość", "lwi", "buc", "wiś", "gam", "śle")) assertNull(w, fix(w))
        assertEquals("testujemy", fix("testujemu"))
    }

    @Test
    fun dwaKlawiszeWKrotkimSlowie() {
        for ((typed, good) in listOf("twgk" to "tego", "ksst" to "jest", "kpge" to "mogę", "kedt" to "jest", "workflor" to "workflow", "fzn" to "tzn"))
            assertEquals(typed, good, fix(typed))
        for (w in listOf("sudo", "vera", "toji", "nwm", "pzdr", "tldr", "tzn", "tzw")) assertNull(w, fix(w))
    }
}
