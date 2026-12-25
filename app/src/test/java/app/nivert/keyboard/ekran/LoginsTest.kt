package app.nivert.keyboard.ekran

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Parcel
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.KeyboardFrame
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Logins
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Settings
import app.nivert.keyboard.Tool

/** Hasła z menedżera nad klawiszami i rząd cyfr. */
@RunWith(RobolectricTestRunner::class)
class LoginsTest {
    private val log = ArrayList<String>()

    /** Format „v1” z androidx.autofill: te same nazwy pól, które czytają menedżery haseł. */
    @Test
    fun formatPrzyciskow() {
        for (dark in listOf(true, false)) {
            val b = Logins.style(app, dark)
            val v1 = "androidx.autofill.inline.ui.version:v1"
            assertEquals(
                listOf(v1),
                b.getStringArrayList("androidx.autofill.inline.ui.version:key"),
            )
            val st = b.getBundle(v1)!!
            assertTrue(st.getBoolean("style_v1"))
            for (n in listOf("chip_style", "single_icon_chip_style")) {
                val x = st.getBundle(n)!!
                assertTrue(x.getBoolean("view_style"))
                assertEquals(4, x.getIntArray("padding")!!.size)
                assertNotNull(x.getParcelable("background", Icon::class.java))
            }
            for (n in listOf("title_style", "subtitle_style")) {
                val x = st.getBundle(n)!!
                assertTrue(x.getBoolean("text_view_style"))
                assertTrue(x.getFloat("text_size") > 10f)
            }
            assertEquals(
                if (dark) -1 else 0xFF0A0A0A.toInt(),
                st.getBundle("title_style")!!.getInt("text_color"),
            )
        }
    }

    fun wersje(b: Bundle) = b.getStringArrayList("androidx.autofill.inline.ui.version:key")!!

    fun chip(a: String, b: String): View {
        val l = LinearLayout(app).apply { gravity = Gravity.CENTER }
        val t =
            TextView(app).apply {
                text = a
                textSize = 14f
            }
        val s =
            TextView(app).apply {
                text = b
                textSize = 12f
            }
        l.addView(t)
        l.addView(s, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 12 })
        l.setPadding(32, 0, 32, 0)
        l.background =
            GradientDrawable().apply {
                setColor(0xFF58585C.toInt())
                cornerRadius = 22f
            }
        l.layoutParams = ViewGroup.LayoutParams(-2, 95)
        return l
    }

    @Test
    fun pasekHasel() {
        val v = KeyboardView(app, nasluch(log))
        val f = KeyboardFrame(app, v) {}
        f.applySettings(Prefs(numberRow = true))
        f.uloz()
        v.startField(Page.LETTERS, null, false)
        v.setSuggestions(listOf("słowo", "a", "b"))
        val a = chip("jan.kowalski@gmail.com", "••••••")
        val b = chip("praca", "••••")
        val c = chip("za długi, żeby się zmieścić obok pozostałych", "")
        f.setLogins(listOf(a, b, c))
        f.uloz()
        ms(500)
        f.obraz()
        ms(500)
        f.zapisz("hasla")
        val bar = a.parent as View
        assertEquals(View.VISIBLE, bar.visibility)
        assertTrue(a.left >= 0 && b.left > a.right && b.right <= 1080)
        assertEquals(View.INVISIBLE, c.visibility)
        f.stuknij(5f, 50f)
        f.stuknij(1070f, 50f)
        assertTrue("pasek pod spodem nie reaguje ${log}", log.isEmpty())
        val d = v.height - 60f
        f.stuknij(200f, d)
        assertEquals(View.GONE, bar.visibility)
        f.stuknij(60f, d)
        assertEquals("po emoji wraca", View.VISIBLE, bar.visibility)
        v.openClips()
        assertEquals(View.GONE, bar.visibility)
        v.closeClips()
        assertEquals(View.VISIBLE, bar.visibility)
        v.setVoice("Słucham…")
        assertEquals(View.GONE, bar.visibility)
        v.setVoice(null)
        assertEquals(View.VISIBLE, bar.visibility)
        f.dotyk(DOWN, 270f, 330f)
        ms(400)
        assertEquals("menu znaków", View.GONE, bar.visibility)
        f.dotyk(UP, 270f, 330f)
        assertEquals(View.VISIBLE, bar.visibility)
        assertEquals("onText[ę]", log.last())
        f.setLogins(emptyList())
        assertEquals(View.GONE, bar.visibility)
        log.clear()
        f.uloz()
        f.stuknij(540f, 50f)
        assertEquals(1, log.size)
    }

    @Test
    fun usluga() {
        val sp = Settings.prefs(app)
        val c = Robolectric.buildService(KeyboardService::class.java).create()
        val s = c.get()
        assertNotNull(
            "system pyta przed powstaniem widoku",
            s.onCreateInlineSuggestionsRequest(Bundle()),
        )
        val f = s.onCreateInputView() as KeyboardFrame
        f.uloz()
        val r = s.onCreateInlineSuggestionsRequest(Bundle())!!
        assertEquals(3, r.maxSuggestionCount)
        val sp0 = r.inlinePresentationSpecs[0]
        assertTrue(sp0.maxSize.height <= 46 * 2.625 && sp0.maxSize.width * 2 < 1080)
        assertEquals(1, wersje(sp0.style).size)
        val p = Parcel.obtain()
        r.writeToParcel(p, 0)
        p.setDataPosition(0)
        val q = InlineSuggestionsRequest.CREATOR.createFromParcel(p)
        assertEquals(
            "przeżywa wysłanie do innego procesu",
            1,
            wersje(q.inlinePresentationSpecs[0].style).size,
        )
        sp.edit().putBoolean(Settings.AUTOFILL, false).commit()
        ShadowLooper.idleMainLooper()
        assertNull(s.onCreateInlineSuggestionsRequest(Bundle()))
        val h = f.keyboard.height
        sp.edit().putBoolean(Settings.NUMBER_ROW, true).commit()
        ShadowLooper.idleMainLooper()
        f.uloz()
        assertTrue(f.keyboard.height > h + 100)
        sp.edit().putBoolean(Settings.NUMBER_ROW, false).commit()
        ShadowLooper.idleMainLooper()
        f.uloz()
        assertEquals(h, f.keyboard.height)
    }

    @Test
    fun rzadCyfr() {
        val v = KeyboardView(app, nasluch(log))
        v.applySettings(Prefs(numberRow = true))
        v.uloz()
        v.startField(Page.LETTERS, null, true)
        v.setTools(Tool.idle, true)
        v.setSwipeEnabled(true)
        v.obraz()
        ms(500)
        v.zapisz("rzad_cyfr")
        v.stuknij(54f, 170f)
        v.stuknij(1020f, 170f)
        v.stuknij(54f, 330f)
        assertEquals(listOf("onText[1]", "onText[0]", "onText[q]"), log)
        log.clear()
        v.dotyk(DOWN, 54f, 170f)
        for (i in 1..30) {
            ms(10)
            v.dotyk(MOVE, 54f + 20 * i, 170f)
        }
        v.dotyk(UP, 654f, 170f)
        assertTrue("po cyfrach nie ma gestu ${log}", log.none { "Swipe" in it })
        log.clear()
        ms(2000)
        v.dotyk(DOWN, 54f, 330f)
        for (i in 1..30) {
            ms(10)
            v.dotyk(MOVE, 54f + 20 * i, 330f)
        }
        v.dotyk(UP, 654f, 330f)
        assertTrue("${log}", log.any { "Swipe" in it })
        log.clear()
        v.dotyk(DOWN, 54f, 330f)
        ms(400)
        v.dotyk(UP, 54f, 330f)
        assertEquals("q bez cyfry pod spodem", listOf("onText[q]"), log)
        val d = v.height - 60f
        v.stuknij(60f, d)
        ms(500)
        v.zapisz("rzad_cyfr_znaki")
        v.stuknij(60f, d)
        v.stuknij(200f, d)
        ms(500)
        v.zapisz("rzad_cyfr_emoji")
        v.stuknij(60f, d)
        v.openClips()
        v.setClips(listOf(KeyboardView.ClipCard(1, "Tekst", null)))
        ms(500)
        v.zapisz("rzad_cyfr_schowek")
    }

    @Config(qualifiers = POZIOMO)
    @Test
    fun rzadCyfrNiePoziomo() {
        val v = KeyboardView(app, nasluch(log))
        v.applySettings(Prefs())
        v.uloz()
        val h = v.height
        v.applySettings(Prefs(numberRow = true))
        v.uloz()
        assertEquals(h, v.height)
    }
}
