package app.nivert.keyboard.ekran

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings as AndroidSettings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import app.nivert.keyboard.EnglishTest
import app.nivert.keyboard.Guide
import app.nivert.keyboard.Key
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.Lesson
import app.nivert.keyboard.LessonActivity
import app.nivert.keyboard.LessonMove
import app.nivert.keyboard.R
import app.nivert.keyboard.Settings
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.SetupPage
import app.nivert.keyboard.t

/** Nauka na prawdziwej klawiaturze: palec dotyka klawiszy, a tekst trafia do pola nauki. */
@RunWith(RobolectricTestRunner::class)
class LessonTest : ServiceCase() {
    private lateinit var a: LessonActivity
    private val obrazy = mutableListOf<Bitmap>()

    private fun wybrana(tak: Boolean) {
        AndroidSettings.Secure.putString(app.contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD,
            if (tak) ComponentName(app, KeyboardService::class.java).flattenToShortString() else "inna/.Klawiatura")
    }

    private fun otworzNauke() {
        a = otworz()
        polacz()
        view.uloz()
        ms(300)
    }

    /** Pole nauki dostaje klawiaturę tak, jak podłącza ją system. */
    private fun polacz() {
        et = a.widoki().filterIsInstance<EditText>().single()
        val info = EditorInfo()
        val ic = et.onCreateInputConnection(info)!!
        assertTrue("pole nauki niczego nie uczy", info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        s.ustaw("mStartedInputConnection", ic)
        s.ustaw("mInputEditorInfo", info)
        s.onStartInputView(info, false)
    }

    private fun widac() = a.widoki().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }

    private fun stoi(napis: String) = widac().let { assertTrue("Brakuje „$napis” w $it", napis in it) }

    private fun zdjecie() {
        a.uloz()
        obrazy += a.window.decorView.obraz()
    }

    /** Po zaliczeniu chwila pochwały, potem ćwiczenie [tytul]. */
    private fun zaliczone(tytul: Int) {
        ms(100)
        stoi(t(R.string.lesson_well_done))
        ms(LessonActivity.PRAISE + 100)
        stoi(t(tytul))
        zdjecie()
    }

    private fun klucz(f: (Key) -> Boolean) = (view.pole("keys") as List<*>).map { it as Key }.first(f)

    private fun stuk(k: Key) = view.stuknij(k.cx, k.cy)

    private fun pisz(slowo: String) = slowo.forEach { c ->
        stuk(if (c == ' ') klucz { it.type == KeyType.SPACE } else klucz { it.type == KeyType.CHAR && it.label == c.toString() })
        ms(120)
    }

    @Test
    fun calaNaukaPalcem() {
        wybrana(true)
        otworzNauke()
        stoi("Ćwiczenie 1 z 9")
        stoi(t(R.string.lesson_fix_text, "dziekuje"))
        zdjecie()
        pisz("dom ")
        ms(3000)
        stoi("Ćwiczenie 1 z 9")   // dobre słowo to jeszcze nie poprawka
        pisz("dziekuje ")
        assertTrue(t().contains("dziękuję"))
        zaliczone(R.string.lesson_undo)
        stoi(t(R.string.lesson_undo_text))
        stuk(klucz { it.type == KeyType.BACKSPACE })
        assertTrue(t().endsWith("dziekuje"))
        zaliczone(R.string.lesson_suggest)
        assertEquals("", t())
        pisz("dzi")
        kursor(3)   // system mówi klawiaturze o kursorze, a ona odświeża podpowiedzi
        ms(100)
        view.stuknij(view.width / 2f, 20f)
        assertTrue(t(), t().length > 3)
        zaliczone(R.string.lesson_hold)
        val o = klucz { it.label == "o" }
        view.dotyk(DOWN, o.cx, o.cy)
        ms(600)
        view.dotyk(UP, o.cx, o.cy)
        assertTrue(t(), t().endsWith("ó"))
        zaliczone(R.string.lesson_swipe)
        val droga = "dom".map { c -> klucz { it.label == c.toString() } }
        view.dotyk(DOWN, droga[0].cx, droga[0].cy)
        droga.zipWithNext { p, q -> for (i in 1..8) { ms(20); view.dotyk(MOVE, p.cx + (q.cx - p.cx) * i / 8, p.cy + (q.cy - p.cy) * i / 8) } }
        view.dotyk(UP, droga[2].cx, droga[2].cy)
        zaliczone(R.string.lesson_digits)
        stuk(klucz { it.label == "?123" })
        ms(50)
        stoi(t(R.string.lesson_digits_pick))
        stuk(klucz { it.label == "5" })
        ms(50)
        stoi(t(R.string.lesson_letters))
        stuk(klucz { it.label == "ABC" })
        zaliczone(R.string.lesson_emoji)
        stuk(klucz { it.type == KeyType.EMOJI })
        ms(50)
        stoi(t(R.string.lesson_emoji_pick))
        view.stuknij(view.width / 2f, view.height / 2f)
        ms(50)
        stoi(t(R.string.lesson_letters))
        stuk(klucz { it.label == "ABC" })
        zaliczone(R.string.lesson_cursor)
        val sp = klucz { it.type == KeyType.SPACE }
        view.dotyk(DOWN, sp.cx, sp.cy)
        ms(500)
        view.dotyk(MOVE, sp.cx - 200, sp.cy)
        view.dotyk(UP, sp.cx - 200, sp.cy)
        zaliczone(R.string.lesson_delete)
        et.setSelection(t().length)
        val del = klucz { it.type == KeyType.BACKSPACE }
        view.dotyk(DOWN, del.cx, del.cy)
        ms(8000)
        view.dotyk(UP, del.cx, del.cy)
        assertEquals("", t())
        ms(LessonActivity.PRAISE + 200)
        stoi(t(R.string.lesson_end))
        zdjecie()
        obrazy.plansza("nauka", 4)
        a.kliknij(t(R.string.lesson_close))
        assertTrue(a.isFinishing)
    }

    @Test
    fun angielskiPrzykladNaprawdeSiePoprawia() {
        jezyki("en")
        czekajAz("angielski") { pack.pole("fixer") != null && pack.pole("next") != null }
        pack.ustaw("dict", EnglishTest.dict)
        wybrana(true)
        otworzNauke()
        stoi(t(R.string.lesson_fix_text, "becuase"))
        pisz("becuase ")
        assertEquals("because ", t().lowercase())
        zaliczone(R.string.lesson_undo)
    }

    @Test
    fun innaKlawiaturaNajpierwProsiOWybranie() {
        wybrana(false)
        a = otworz()
        stoi(t(R.string.turn_on_the_keyboard))
        Shadows.shadowOf(app.getSystemService(InputMethodManager::class.java)).setEnabledInputMethodInfoList(
            listOf(InputMethodInfo(app.packageName, KeyboardService::class.java.name, "Nivertype", null)))
        a.onWindowFocusChanged(true)
        stoi(t(R.string.lesson_not_selected))
        stoi(t(R.string.select_the_keyboard))
        zdjecie()
        obrazy.plansza("nauka_wybierz", 1)
        wybrana(true)
        a.onWindowFocusChanged(true)
        stoi("Ćwiczenie 1 z 9")
        assertFalse(t(R.string.select_the_keyboard) in widac())
    }

    @Test
    fun pomijanieZamykanieIWylaczoneRzeczy() {
        wybrana(true)
        ustawienie(Settings.SWIPE, false)
        otworzNauke()
        stoi("Ćwiczenie 1 z 8")
        repeat(4) { a.kliknij(t(R.string.lesson_skip)) }
        stoi(t(R.string.lesson_digits))
        // Pominięte w połowie: klawiatura została na cyfrach.
        stuk(klucz { it.label == "?123" })
        a.kliknij(t(R.string.lesson_skip))
        a.kliknij(t(R.string.lesson_skip))
        stoi(t(R.string.lesson_cursor))
        stoi(t(R.string.lesson_letters))
        assertEquals("jest na czym ćwiczyć", t(R.string.lesson_sample), t())
        a.kliknij(t(R.string.lesson_stop))
        assertTrue(a.isFinishing)
    }

    @Test
    fun obrotZostajeNaTymSamymCwiczeniuAPozaNaukaNiktNieSlucha() {
        wybrana(true)
        val c = Robolectric.buildActivity(LessonActivity::class.java, Intent()).setup()
        a = c.get()
        a.uloz()
        repeat(2) { a.kliknij(t(R.string.lesson_skip)) }
        stoi(t(R.string.lesson_suggest))
        c.recreate()
        a = c.get()
        a.uloz()
        stoi(t(R.string.lesson_suggest))
        c.pause()
        assertNull(Lesson.listener)
        Lesson.saw(LessonMove.SUGGEST)
        ms(3000)
        stoi(t(R.string.lesson_suggest))
    }

    @Test
    fun wUstawieniachJestWierszNauki() {
        Guide.done(app)
        val u = otworz<SetupActivity>()
        u.kliknij(SetupPage.LESSON.title)
        assertEquals(LessonActivity::class.java.name, Shadows.shadowOf(app).nextStartedActivity.component!!.className)
    }
}
