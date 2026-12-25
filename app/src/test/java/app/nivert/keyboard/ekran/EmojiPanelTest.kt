package app.nivert.keyboard.ekran

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.nivert.keyboard.BottomRow
import app.nivert.keyboard.EmojiSearch
import app.nivert.keyboard.Extra
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Tool

/** Panel emoji: szukanie, rząd emoji nad klawiszami i przy znakach, wielkość. */
@RunWith(RobolectricTestRunner::class)
class EmojiPanelTest : KeyboardCase() {
    override val stuk = 30L

    private val dol = BottomRow(Extra.EMOJI, Extra.NONE, Extra.MIC)
    private val ostatnie = listOf("😂", "❤️", "👍")
    private val emoji =
        EmojiSearch.parse(
            File("src/main/assets/emoji_pl.txt").readText(),
            File("src/main/assets/emoji_hasla_pl.txt").readText(),
        )

    /** Usługa po każdym emoji podaje nową listę ostatnich, z tym na początku. */
    override fun potem(co: String, a: Any?) {
        if (co == "onEmoji") v.setRecentEmoji(listOf(a as String) + ostatnie.filter { it != a })
    }

    /** Klawiatura gotowa do szukania emoji. */
    private fun otworz(w: Int = 1080) {
        szerokosc = w
        nowa(Prefs(bottom = dol), "Wyślij")
        v.setEmojiSearch(emoji)
        v.setRecentEmoji(ostatnie)
        ustalony()
    }

    /** Klawiatura w trakcie pisania, z podpowiedziami w pasku. */
    private fun pisze(p: Prefs) {
        nowa(p, "Wyślij")
        v.setRecentEmoji(ostatnie)
        v.setTools(Tool.idle, false)
        v.setSuggestions(listOf("dzień", "dzieci", "dziecko"))
        log.clear()
    }

    @Test
    fun szukanie() {
        otworz()
        val h0 = v.height
        val d = v.resources.displayMetrics.density
        v.setAutoShift(true)
        v.wywolaj("openEmoji")
        uloz()
        ustalony()
        assertEquals(h0, v.height)
        tap(400f, 50f)
        ustalony()
        assertTrue(
            "wyższa: ${v.height} $h0",
            v.height == h0 + (48 * d).toInt() || v.height == h0 + (48 * d).toInt() + 1,
        )
        assertTrue("bez mikrofonu", keys.none { it.type == KeyType.MIC })
        log.clear()
        for (x in "serc") key(x.toString())
        assertTrue(log.toString(), log.none { it.startsWith("onText") })
        ustalony()
        val r = (52 + 20) * d
        tap(30f, r)
        assertEquals("onEmoji[❤️]", log.last { it.startsWith("on") })
        // przewijanie nie wstawia, a rozpęd działa i staje
        log.clear()
        ev(DOWN, 900f, r)
        for (i in 1..8) {
            ms(12)
            ev(MOVE, 900f - 70 * i, r)
        }
        ev(UP, 340f, r)
        assertTrue(log.toString(), log.none { it.startsWith("onEmoji") })
        val s1 = v.pole("resultScroll") as Float
        assertTrue("$s1", s1 > 400)
        ms(1500)
        val s2 = v.pole("resultScroll") as Float
        assertTrue("$s2", s2 >= s1)
        ustalony()
        // stuknięcie w pole nic nie zamyka, krzyżyk czyści, potem wraca do siatki
        tap(300f, 50f)
        assertEquals("serc", v.pole("query").toString())
        tap(1010f, 50f)
        assertEquals("", v.pole("query").toString())
        assertEquals(true, v.pole("searchMode"))
        ustalony()
        for (x in "qxqx") key(x.toString())
        ustalony()
        repeat(4) { key { it.type == KeyType.BACKSPACE } }
        tap(1010f, 50f)
        assertEquals(true, v.pole("emojiMode"))
        assertEquals(h0, v.height)
        // „Gotowe” wraca do liter, nic nie wysyła
        tap(400f, 50f)
        log.clear()
        key { it.type == KeyType.ENTER }
        assertEquals(false, v.pole("emojiMode"))
        assertEquals(false, v.pole("searchMode"))
        assertTrue(log.none { it.startsWith("onEnter") })
        assertEquals(h0, v.height)
        assertEquals("ON", v.pole("shift").toString())
        ustalony()
        plansza("szukaj", 3)
    }

    @Test
    fun animacjaSzukania() {
        otworz()
        obrazy.clear()
        v.wywolaj("openEmoji")
        uloz()
        ustalony()
        ev(DOWN, 400f, 50f)
        for (x in listOf(20L, 40, 40, 60, 80)) {
            ms(x)
            shot()
        }
        ev(UP, 400f, 50f)
        ustalony()
        key { it.type == KeyType.ENTER }
        for (x in listOf(5L, 50, 50)) {
            ms(x)
            shot()
        }
        plansza("szukaj_anim", 5)
    }

    @Config(qualifiers = POZIOMO_JASNY)
    @Test
    fun szukaniePoziomo() {
        otworz(2340)
        obrazy.clear()
        val h0 = v.height
        v.wywolaj("openEmoji")
        uloz()
        tap(400f, 50f)
        ustalony()
        assertEquals(h0, v.height)
        for (x in "kot") key(x.toString())
        ustalony()
        log.clear()
        tap(szerokosc * 0.36f + 40, 50f)
        assertEquals("onEmoji[🐱]", log.last())
        plansza("szukaj_poz", 1)
    }

    @Test
    fun codzienneSlowa() {
        val slowa =
            "płacz smutny kocham serduszko buziak okej super dzięki proszę wódka kawa kotek psy auto " +
                "wakacje słońce deszcz święta mikołaj sylwester śmieję zły wkurzony myślę zmęczony rzygam " +
                "kasa praca piłka siłownia taniec kwiatki anioł oczy cześć pa tak nie serec smiehc usmeich " +
                "oczko czas dom kotami pizzę krowa małpa książka nożyczki śniadanie truskawka hiszpania góra"
        val brak = slowa.split(" ").filter { emoji.search(it, 9).isEmpty() }
        assertEquals("słowa, do których nie ma emoji", listOf<String>(), brak)
    }

    @Test
    fun strony() {
        pisze(Prefs(bottom = dol))
        ustalony()
        key("?123")
        ustalony()
        key("=\\<")
        ustalony()
        key("✓")
        assertEquals("onText[✓]", log.last())
        key("ABC")
        v.applySettings(Prefs(bottom = dol, numberRow = true))
        uloz()
        key("?123")
        ustalony()
        key("=\\<")
        ustalony()
        pisze(Prefs(bottom = dol, emojiInSymbols = true))
        val h = v.height
        assertFalse("litery bez rzędu", log.isNotEmpty())
        key("?123")
        ustalony()
        assertEquals(h, v.height)
        tap(160f, 50f)
        assertEquals("onEmoji[❤️]", log.last())
        key("ABC")
        tap(540f, 50f)
        assertTrue(log.last(), log.last().startsWith("onSuggestion"))
        plansza("strony", 3)
    }

    @Test
    fun pasek() {
        pisze(Prefs(bottom = dol))
        val d = v.height
        pisze(Prefs(bottom = dol, emojiBar = true))
        val h = v.height
        assertTrue(h >= d + 47 * 2.6)
        ustalony()
        val y = 72 * 2.625f
        tap(280f, y)
        assertEquals("onEmoji[👍]", log.last())
        assertEquals("nie skacze pod palcem", "😂", (v.pole("quick") as List<*>)[0])
        tap(540f, 50f)
        assertTrue(log.last(), log.last().startsWith("onSuggestion"))
        log.clear()
        ev(DOWN, 900f, y)
        for (i in 1..8) {
            ms(12)
            ev(MOVE, 900f - 70 * i, y)
        }
        ev(UP, 340f, y)
        assertTrue(log.toString(), log.isEmpty())
        ms(1500)
        assertTrue((v.pole("resultScroll") as Float) > 300)
        ustalony()
        key("g")
        assertEquals("onText[g]", log.last())
        key("q")
        assertEquals("onText[q]", log.last())
        key("?123")
        ustalony()
        assertEquals(h, v.height)
        key("ABC")
        v.setEmojiSearch(EmojiSearch.parse("❤️\tserce"))
        v.wywolaj("openEmoji")
        uloz()
        assertEquals(h, v.height)
        ustalony()
        tap(400f, 50f)
        assertEquals("szukanie bez skoku", h, v.height)
        assertEquals(true, v.pole("searchMode"))
        ustalony()
        key { it.type == KeyType.ENTER }
        assertEquals(h, v.height)
        // hasło, liczby: bez rzędu
        v.startField(Page.LETTERS, null, false, false)
        uloz()
        assertEquals(d, v.height)
        v.startField(Page.LETTERS, null, true, true)
        uloz()
        assertEquals(h, v.height)
        v.updateField(null, true, false)
        uloz()
        assertEquals(d, v.height)
        plansza("pasek", 3)
    }

    @Test
    fun wielkosc() {
        for (n in listOf(5, 6, 8, 10)) {
            pisze(Prefs(bottom = dol, emojiCols = n))
            v.wywolaj("openEmoji")
            uloz()
            ustalony()
            log.clear()
            tap(szerokosc - 40f, 60 * 2.625f + 1080f / n + 20)
            assertTrue(log.last(), log.last().startsWith("onEmoji"))
        }
        plansza("wielkosc", 4)
    }

    @Config(qualifiers = POZIOMO_JASNY)
    @Test
    fun rzadPoziomo() {
        szerokosc = 2340
        pisze(Prefs(bottom = dol, emojiBar = true, emojiInSymbols = true))
        ustalony()
        key("?123")
        ustalony()
        tap(160f, 50f)
        assertEquals("onEmoji[❤️]", log.last())
        plansza("pasek_poz", 1)
    }
}
