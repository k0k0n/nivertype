package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Teksty są w zasobach, więc test potrzebuje Androida. */
@RunWith(RobolectricTestRunner::class)
class SetupPageTest {
    @Test
    fun szukanie() {
        assertEquals(listOf(SetupPage.LOOK), SetupPage.search("wysokosc"))
        assertEquals(SetupPage.CLIPBOARD, SetupPage.search("Schow").first())
        assertEquals(SetupPage.EMOJI, SetupPage.search("emoji").first())   // tytuł przed opisem
        assertEquals(listOf(SetupPage.UPDATES), SetupPage.search("ota"))
        assertEquals(listOf(SetupPage.TYPING), SetupPage.search("wielka litera"))
        assertTrue(SetupPage.search("  ").isEmpty() && SetupPage.search("xyz").isEmpty())
    }
}
