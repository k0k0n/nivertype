package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ClipsTest {

    private val gone = ArrayList<String>()
    private val clips = Clips(maxTexts = 3, maxImages = 2, ttl = 1000, dropped = { gone += it.name })

    @Test
    fun `najnowsze pierwsze, bez powtorek, z limitem`() {
        listOf("a", "b", "c", "a", "d").forEachIndexed { i, t -> clips.addText(t, i.toLong()) }
        assertEquals(listOf("d", "a", "c"), clips.items.map { it.text })
    }

    @Test
    fun `pustych i ogromnych tekstow nie trzymamy`() {
        assertFalse(clips.addText("  \n", 0))
        assertFalse(clips.addText("x".repeat(Clips.MAX_TEXT + 1), 0))
        assertTrue(clips.items.isEmpty())
    }

    @Test
    fun `usuniety obraz kasuje plik`() {
        clips.addText("tekst", 0)
        for (i in 1..3) clips.addImage(File("$i.png"), "image/png", i.toLong())
        assertEquals(listOf("1.png"), gone)   // limit 2 obrazów, tekst zostaje
        assertEquals(3, clips.items.size)
        clips.remove(clips.items.first().id)
        assertEquals(listOf("1.png", "3.png"), gone)
        clips.clear()
        assertEquals(listOf("1.png", "3.png", "2.png"), gone)
    }

    @Test
    fun `po czasie znika`() {
        clips.addText("stare", 0)
        clips.addText("nowe", 500)
        clips.expire(1000)
        assertEquals(listOf("nowe"), clips.items.map { it.text })
    }

    @Test
    fun `przypiete stoja pierwsze i nie znikaja`() {
        listOf("adres", "b", "c").forEach { clips.addText(it, 0) }
        assertTrue(clips.pin(clips.items.last().id))
        for (t in listOf("d", "e", "f")) clips.addText(t, 1)
        assertEquals(listOf("adres", "f", "e", "d"), clips.items.map { it.text })
        assertFalse(clips.addText("adres", 2))   // skopiowane ponownie nie dubluje się
        clips.expire(5000)
        clips.clear()
        assertEquals(listOf("adres"), clips.items.map { it.text })
        // Odpięty ma jeszcze godzinę i dopiero wtedy znika.
        clips.unpin(clips.items.first().id, 5000)
        clips.expire(5999)
        assertEquals(1, clips.items.size)
        clips.expire(6000)
        assertTrue(clips.items.isEmpty())
    }

    @Test
    fun `przypiete przezywaja zapis i odczyt`() {
        val teksty = listOf("ul. Długa 5\nKraków", "C:\\nowy\\\\x", "\\", "a\r\n\tb", "😀")
        teksty.reversed().forEach { clips.addText(it, 0); clips.pin(clips.items.first { c -> !c.pinned }.id) }
        val nowe = Clips()
        nowe.loadPins(clips.serializePins())
        assertEquals(teksty, nowe.items.map { it.text })
        assertTrue(nowe.items.all { it.pinned })
        nowe.loadPins("")
        assertEquals(teksty.size, nowe.pins)
        nowe.clearPins()
        assertEquals("", nowe.serializePins())
    }

    @Test
    fun `limity przypinania`() {
        clips.addImage(File("1.png"), "image/png", 0)
        assertFalse(clips.pin(clips.items.first().id))
        clips.addText("x".repeat(Clips.MAX_PIN_TEXT + 1), 0)
        assertFalse(clips.canPin(clips.items.first()))
        for (i in 1..Clips.MAX_PINS + 1) {
            clips.addText("t$i", 0)
            assertEquals(i <= Clips.MAX_PINS, clips.pin(clips.items.first { !it.pinned }.id))
        }
    }

    @Test
    fun `tylko nasze nazwy plikow`() {
        assertTrue(Clips.validName("1734800000000.png"))
        for (zla in listOf("../1.png", "a.png", "1.apk", "1.png/..", ".png", "1.png\n", "")) assertFalse(zla, Clips.validName(zla))
        assertEquals("jpg", Clips.extension("image/jpeg"))
        assertNull(Clips.extension("text/html"))
        assertEquals("image/webp", Clips.mimeOf("5.webp"))
    }

    @Test fun formatDoWyslania() {
        assertEquals("image/webp", Clips.sendAs("image/webp", listOf("image/*")))
        assertEquals("image/jpeg", Clips.sendAs("image/jpeg", listOf("image/png", "image/jpeg")))
        assertEquals("image/png", Clips.sendAs("image/webp", listOf("image/gif", "image/png")))
        assertEquals("image/jpeg", Clips.sendAs("image/png", listOf("image/jpeg")))
        assertNull(Clips.sendAs("image/png", listOf("image/gif", "video/*")))
        assertNull(Clips.sendAs("image/png", emptyList()))
    }

    @Test fun zrzutyEkranu() {
        val now = 10_000_000L
        fun shot(id: String, ago: Long, mime: String = "image/png", name: String = "$id.png", size: Long = 1000) = Shot(id, name, mime, now - ago, size)
        val all = listOf(
            shot("nowy", 1_000), shot("starszy", 60_000), shot("wczorajszy", 3_700_000), shot("film", 5, "video/mp4"),
            shot("zapis", 5, name = ".pending-1.png"), shot("duzy", 5, size = 50_000_000L), shot("byl", 5),
        )
        assertEquals(listOf("starszy", "nowy"), Shots.pick(all, now, setOf("byl")).map { it.id })
        assertEquals(listOf("nowy"), Shots.pick(all, now, setOf("byl"), max = 1).map { it.id })
        assertEquals(listOf("Screenshots", "screenshots_2", "Zrzuty ekranu"), listOf("Camera", "Screenshots", "screenshots_2", "Zrzuty ekranu", "Facebook").filter(Shots::isFolder))
    }
}
