package app.nivert.keyboard.ekran

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.nivert.keyboard.BottomRow
import app.nivert.keyboard.Extra
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Tool

/** Animacje: ruszają się, kończą, niczego nie zdradzają i nie opóźniają dotyku. */
@RunWith(RobolectricTestRunner::class)
class AnimationTest : KeyboardCase() {
    private fun film(vararg t: Long) {
        for (x in t) {
            ms(x)
            shot()
        }
    }

    private fun spokoj() {
        img()
        ms(1000)
        img()
        assertFalse(moving())
    }

    @Test
    fun klatki() {
        nowa()
        val g = 480f to 360f // g
        ev(DOWN, g.first, g.second)
        shot()
        ms(20)
        shot()
        ms(60)
        shot()
        ev(UP, g.first, g.second)
        assertEquals(listOf("onText[f]"), log.toList())
        ms(40)
        shot()
        ms(40)
        shot()
        assertTrue(moving())
        ms(60)
        shot()
        assertFalse(moving())
        // kolejne litery szybko, potem spacja i backspace
        for (x in listOf(60f, 380f, 700f)) {
            ev(DOWN, x, 200f)
            ms(30)
            ev(UP, x, 200f)
            ms(15)
        }
        shot()
        val sp = v.height - 60f
        ms(500)
        ev(DOWN, 500f, sp)
        shot()
        ev(UP, 500f, sp)
        ms(60)
        shot()
        ms(200)
        shot()
        assertFalse(moving())
        // przytrzymanie i jazda po menu
        ev(DOWN, 120f, 360f)
        ms(330)
        shot()
        ms(40)
        shot()
        ms(200)
        ev(MOVE, 260f, 360f)
        ms(20)
        shot()
        ms(100)
        shot()
        ev(UP, 260f, 360f)
        ms(50)
        shot()
        ms(200)
        // kursor
        ev(DOWN, 500f, sp)
        ms(400)
        shot()
        ms(70)
        shot()
        ms(100)
        shot()
        ev(UP, 500f, sp)
        ms(70)
        shot()
        ms(200)
        // gest
        v.setSwipeEnabled(true)
        ev(DOWN, 60f, 200f)
        for (i in 1..40) {
            if (i % 2 == 0) ms(16)
            ev(
                2,
                60f + 23f * i,
                200f + 160f * Math.sin(i / 6.0).toFloat().let { if (it > 0) it else 0f },
            )
        }
        shot()
        ev(UP, 980f, 250f)
        ms(80)
        shot()
        ms(200)
        shot()
        assertFalse(moving())
        plansza("animacje", 4)
    }

    @Test
    fun haslo() {
        nowa(dymki = false)
        val a = img()
        ev(DOWN, 480f, 360f)
        assertTrue(a.sameAs(img()))
        ms(40)
        assertTrue(a.sameAs(img()))
        ev(UP, 480f, 360f)
        ms(30)
        assertTrue("po puszczeniu nic nie widać", a.sameAs(img()))
    }

    @Test
    fun bezDymkow() {
        nowa(Prefs(previews = false))
        val a = img()
        ev(DOWN, 480f, 360f)
        assertFalse(a.sameAs(img()))
        ev(UP, 480f, 360f)
        ms(400)
        assertTrue(a.sameAs(img()))
    }

    @Test
    fun wylaczoneAnimacje() {
        animacje(false)
        nowa()
        val a = img()
        ev(DOWN, 480f, 360f)
        val d = img()
        assertFalse(moving())
        ms(100)
        assertTrue(d.sameAs(img()))
        ev(UP, 480f, 360f)
        assertTrue(a.sameAs(img()))
        assertFalse(moving())
    }

    @Test
    fun przejscia() {
        nowa()
        val d = v.height - 60f
        val lit = img()
        v.setRecentEmoji(emptyList())
        v.setTools(Tool.idle, true)
        spokoj()
        tap(60f, d)
        film(0, 50, 60, 200)
        spokoj()
        tap(60f, d)
        spokoj() // 123 i z powrotem
        tap(220f, d)
        film(30, 40, 60, 200)
        spokoj() // emoji
        ev(DOWN, 200f, 300f)
        ms(90)
        shot()
        ev(UP, 200f, 300f)
        tap(700f, d)
        film(60, 80, 80, 200)
        spokoj() // powiększenie, kategoria
        tap(60f, d)
        film(30, 40, 60, 200)
        spokoj() // zamknięcie emoji
        v.openClips()
        val k = (1L..6L).map { KeyboardView.ClipCard(it, "Wpis $it", null, false, true) }
        v.setClips(k)
        spokoj()
        v.setClips(k.filter { it.id != 1L })
        film(30, 50, 60, 200)
        spokoj()
        v.setClips(listOf(KeyboardView.ClipCard(9, "Nowy", null)) + k.drop(1))
        film(30, 50, 60, 200)
        spokoj()
        v.setClips(emptyList())
        film(60)
        spokoj()
        v.closeClips()
        spokoj()
        v.setTools(Tool.idle, false)
        v.setSuggestions(listOf("dom", "domu", "domy"))
        film(20, 40, 40, 200)
        v.setSuggestions(listOf("domek", "domu", "domy"), "domk")
        film(0, 40, 40, 200)
        spokoj()
        v.setAutoShift(true)
        film(0, 40, 40, 200)
        spokoj()
        plansza("przejscia", 4)
        v.setAutoShift(false)
        v.setSuggestions(emptyList())
        v.setTools(emptyList(), false)
        spokoj()
        assertTrue("wraca dokładnie do początku", lit.sameAs(img()))
    }

    @Test
    fun dotykWTrakcie() {
        nowa()
        val d = v.height - 60f
        log.clear()
        tap(60f, d)
        tap(60f, 200f)
        assertEquals(listOf("onText[1]"), log.toList())
        tap(60f, d)
        tap(60f, 200f)
        assertEquals("onText[q]", log.last())
        log.clear()
        tap(220f, d)
        tap(200f, 300f)
        assertEquals("panel prosi o szukanie, potem samo emoji", 2, log.size)
        assertTrue(log[0].startsWith("onEmojiOpen"))
        assertTrue(log[1].startsWith("onEmoji["))
    }

    @Test
    fun bezPustejKlatki() {
        nowa()
        var min = 99999
        for (x in listOf(220f, 60f)) {
            img()
            tap(x, v.height - 60f)
            for (i in 0..21) {
                val b = img()
                val bg = b.getPixel(2, 2)
                var n = 0
                for (px in 0 until b.width step 9) for (py in 150 until b.height step 9) {
                    val c = b.getPixel(px, py)
                    if (Math.abs(Color.red(c) - 36) + Math.abs(Color.green(c) - 36) > 16) n++
                }
                min = minOf(min, n)
                ms(10)
            }
            ms(500)
        }
        assertTrue("$min", min > 500)
    }

    @Test
    fun nowePole() {
        nowa()
        tap(60f, v.height - 60f)
        img()
        v.startField(Page.LETTERS, null, false)
        val a = img()
        assertFalse(moving())
        ms(500)
        assertTrue(a.sameAs(img()))
    }

    @Test
    fun bezAnimacjiPrzejscia() {
        animacje(false)
        nowa()
        v.setTools(Tool.idle, true)
        for (x in listOf(60f, 60f, 220f, 700f)) {
            tap(x, v.height - 60f)
            val a = img()
            assertFalse(moving())
            ms(300)
            assertTrue(a.sameAs(img()))
        }
    }

    @Config(qualifiers = JASNY)
    @Test
    fun strona() {
        nowa(Prefs(bottom = BottomRow(Extra.EMOJI, Extra.PERIOD, Extra.COMMA)))
        v.setTools(Tool.idle, true)
        spokoj()
        val d = v.height - 60f
        tap(60f, d)
        film(0, 25, 25, 25, 25, 25, 40, 100)
        assertFalse(moving())
        val a = img()
        ms(500)
        assertTrue(a.sameAs(img()))
        tap(60f, d)
        film(0, 25, 25, 25, 25, 25, 40, 100)
        plansza("strona", 4)
    }
}
