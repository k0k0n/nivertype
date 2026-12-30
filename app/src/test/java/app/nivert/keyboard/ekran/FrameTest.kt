package app.nivert.keyboard.ekran

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.BottomRow
import app.nivert.keyboard.Extra
import app.nivert.keyboard.Hand
import app.nivert.keyboard.KeyboardFrame
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Settings
import app.nivert.keyboard.Tool

/** Ramka: tryb jednej ręki i pasek ikon. */
@RunWith(RobolectricTestRunner::class)
class FrameTest {
    private val log = ArrayList<String>()

    private fun View.dziecko(i: Int) = (this as ViewGroup).getChildAt(i)

    @Test
    fun jednaReka() {
        val v = KeyboardView(app, nasluch(log))
        var h: Hand? = null
        val f = KeyboardFrame(app, v) { h = it }
        val act = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        act.setContentView(f)
        ShadowLooper.idleMainLooper()
        f.applySettings(Prefs())
        f.uloz()
        v.startField(Page.LETTERS, null, true)
        v.setTools(Tool.idle, true)
        assertEquals(1080, v.width)
        f.zapisz("ramka_pelna")
        f.applySettings(Prefs(hand = Hand.RIGHT))
        f.uloz()
        ms(1000)
        f.uloz()
        assertEquals(864, v.width)
        assertEquals(216, v.left)
        assertEquals(1f, v.scaleX)
        f.zapisz("ramka_prawa")
        val swap = f.dziecko(1)
        val exp = f.dziecko(2)
        assertTrue(swap.left >= 0 && swap.right <= v.left && exp.bottom <= f.height && swap.top > 0)
        // litera trafia w zwężonym widoku: q i p na brzegach
        val y = 46 * 2.625f + 60
        f.uloz()
        f.stuknij(216 + 40f, y)
        f.stuknij(1080 - 40f, y)
        assertEquals(listOf("onText[q]", "onText[p]"), log)
        f.stuknij(5f, y)
        assertEquals(2, log.size)
        assertNull(h) // obok przycisków nic się nie dzieje
        f.stuknij(swap.left + 30f, swap.top + 30f)
        assertEquals(Hand.LEFT, h)
        f.stuknij(exp.left + 30f, exp.top + 30f)
        assertEquals(Hand.OFF, h)
        f.applySettings(Prefs(hand = Hand.LEFT))
        f.uloz()
        ms(1000)
        f.uloz()
        assertEquals(0, v.left)
        assertTrue(swap.left >= v.right)
        v.setTools(Tool.idle, false)
        v.setSuggestions(listOf("pomiędzy", "powiadomieniami"), "pomiedz")
        ms(1000)
        f.uloz()
        f.obraz()
        ms(1000)
        f.zapisz("ramka_lewa_poprawka")
        v.openClips()
        v.setClips(
            listOf(
                KeyboardView.ClipCard(1, "Długa 5, Kraków, wejście od podwórka", null, true, true),
                KeyboardView.ClipCard(2, "drugi", null),
            )
        )
        f.obraz()
        ms(1000)
        f.zapisz("ramka_schowek")
        v.closeClips()
        v.wywolaj("openEmoji")
        f.obraz()
        ms(1000)
        f.zapisz("ramka_emoji")
        v.setSuggestions(emptyList())
        v.startField(Page.NUMBERS, "Szukaj", true)
        f.zapisz("ramka_cyfry")
        f.applySettings(Prefs())
        f.uloz()
        ms(1000)
        f.uloz()
        assertEquals(1080, v.width)
        assertEquals(View.GONE, swap.visibility)
    }

    @Test
    fun zaokragloneRogi() {
        val v = KeyboardView(app, nasluch(log))
        val f = KeyboardFrame(app, v) {}
        f.applySettings(Prefs())
        f.uloz()
        v.startField(Page.LETTERS, null, true)
        v.setSuggestions(listOf("spotkanie", "spotkania"), "spotk")
        f.obraz()
        ms(1000)
        f.zapisz("ramka_rogi")
        fun rogi() = f.obraz().let { b -> listOf(b.getPixel(1, 1), b.getPixel(b.width - 2, 1), b.getPixel(1, b.height - 2)) }
        assertEquals("góra przezroczysta, dół pełny", listOf(0, 0, v.backgroundColorInt), rogi())
        // dymek w samym rogu
        v.dotyk(DOWN, 40f, 46 * 2.625f + 60)
        f.obraz()
        ms(200)
        f.zapisz("ramka_rogi_dymek")
        v.dotyk(UP, 40f, 46 * 2.625f + 60)
        f.applySettings(Prefs(roundTop = false))
        assertEquals("wyłączone od razu", List(3) { v.backgroundColorInt }, rogi())
    }

    @Test
    fun jednaRekaZUslugi() {
        val sp = Settings.prefs(app)
        val c = Robolectric.buildService(KeyboardService::class.java).create()
        val s = c.get()
        val f = s.onCreateInputView() as KeyboardFrame
        f.uloz()
        assertEquals(1080, f.keyboard.width)
        s.onTool(Tool.ONE_HAND)
        f.uloz()
        assertEquals(Hand.RIGHT, Settings.load(sp).hand)
        assertEquals(216, f.keyboard.left)
        f.zapisz("ramka_usluga")
        f.dziecko(1).performClick()
        f.uloz()
        assertEquals(Hand.LEFT, Settings.load(sp).hand)
        assertEquals(0, f.keyboard.left)
        assertEquals(864, f.keyboard.width)
        f.dziecko(2).performClick()
        f.uloz()
        assertEquals(1080, f.keyboard.width)
        s.onTool(Tool.ONE_HAND)
        assertEquals("ostatnia strona", Hand.LEFT, Settings.load(sp).hand)
    }

    @Config(qualifiers = POZIOMO)
    @Test
    fun poziomo() {
        val v = KeyboardView(app, nasluch(log))
        val f = KeyboardFrame(app, v) {}
        f.applySettings(Prefs(hand = Hand.LEFT))
        f.uloz()
        assertEquals(1080, v.width)
    }

    @Test
    fun nazwy() {
        val v = KeyboardView(app, nasluch(log))
        v.applySettings(Prefs())
        v.uloz()
        v.startField(Page.LETTERS, null, true)
        v.setTools(Tool.idle, true, setOf(Tool.PASTE, Tool.SELECT_ALL))
        v.zapisz("ramka_ikony")
        ms(1000)
        Tool.idle.forEachIndexed { i, t ->
            val x = (i + 0.5f) * 180
            v.dotyk(DOWN, x, 50f)
            ms(500)
            assertEquals(t.about, v.pole("note"))
            v.dotyk(UP, x, 50f)
            assertTrue(log.isEmpty())
            if (t == Tool.ONE_HAND) {
                v.obraz()
                ms(300)
                v.zapisz("ramka_ikony_nazwa")
            }
            v.stuknij(x, 50f)
            assertNull(v.pole("note"))
            assertTrue("stuknięcie w napis tylko go chowa", log.isEmpty())
            v.stuknij(x, 50f)
            assertEquals(listOf("onTool[$t]"), log)
            log.clear()
        }
        // litera od razu, także pod napisem
        v.showNote("x")
        v.stuknij(40f, 180f)
        assertEquals(listOf("onText[q]"), log)
    }

    /** Do 1.8 mikrofon stał obok spacji. Po aktualizacji jest w pasku, a na dole zostaje co najmniej kropka. */
    @Test
    fun mikrofonPrzechodziDoPaska() {
        val sp = Settings.prefs(app)
        fun po(l: String, l2: String, r: String): BottomRow {
            sp.edit().putString("lewy_klawisz", l).putString(Settings.LEFT2, l2).putString("prawy_klawisz", r).commit()
            return Settings.load(sp).bottom
        }
        assertEquals(BottomRow(Extra.EMOJI, Extra.PERIOD), po("EMOJI", "MIC", "PERIOD"))
        assertEquals(BottomRow(Extra.EMOJI, Extra.PERIOD), po("EMOJI", "MIC", "NONE"))
        assertEquals(BottomRow(Extra.EMOJI, Extra.PERIOD), po("EMOJI", "NONE", "MIC"))
        assertEquals(BottomRow(Extra.EMOJI, Extra.NONE, Extra.COMMA), po("EMOJI", "COMMA", "MIC"))
        assertEquals("kto sam nie chciał kropki, nie dostaje jej", BottomRow(Extra.EMOJI, Extra.NONE), po("EMOJI", "NONE", "NONE"))
        assertTrue(Settings.load(sp).mic)
    }
}
