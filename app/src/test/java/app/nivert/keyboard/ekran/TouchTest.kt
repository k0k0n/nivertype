package app.nivert.keyboard.ekran

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.nivert.keyboard.BottomRow
import app.nivert.keyboard.EmojiSearch
import app.nivert.keyboard.Extra
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Layouts
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Tool

/** Dotyk: gest albo litera, przytrzymanie, karty schowka i strony. */
@RunWith(RobolectricTestRunner::class)
class TouchTest : KeyboardCase() {
    @Test
    fun poslizg() {
        nowa()
        v.setSwipeEnabled(true)
        val k = 108f
        val y = 200f
        fun raz(f: () -> Unit): List<String> {
            log.clear()
            f()
            return log.map { if (it.startsWith("onSwipe")) "gest" else it }
        }
        assertEquals("po", listOf("gest"), raz { ruch(9.5f * k, y, -1.0f * k, 160) })
        assertEquals(
            "szarpnięcie zostaje przy literze",
            listOf("onText[t]"),
            raz { ruch(4.5f * k, y, 1.4f * k, 60) },
        )
        assertEquals(
            "w środku słowa",
            listOf("onText[t]"),
            raz { ruch(4.5f * k, y, 1.8f * k, 150) },
        )
        assertEquals("daleki ruch to gest", listOf("gest"), raz { ruch(1.5f * k, y, 5f * k, 300) })
        assertEquals(
            "po geście nowe słowo",
            listOf("gest"),
            raz { ruch(4.5f * k, y, 1.4f * k, 200) },
        )
        tap(60f, y)
        tap(500f, v.height - 60f)
        assertEquals(
            "po spacji nowe słowo",
            listOf("gest"),
            raz { ruch(4.5f * k, y, 1.4f * k, 200) },
        )
        assertEquals(
            "mała poprawka klawisza jak dawniej",
            listOf("onText[y]"),
            raz { ruch(4.9f * k, y, 0.5f * k, 100) },
        )
    }

    @Test
    fun cyfry() {
        nowa()
        fun hold(x: Float): List<String> {
            log.clear()
            ev(DOWN, x, 200f)
            ms(400)
            ev(UP, x, 200f)
            return log.toList()
        }
        assertEquals(listOf("onText[1]"), hold(54f))
        assertEquals(listOf("onText[0]"), hold(1020f))
        assertEquals(listOf("onText[ę]"), hold(270f))
        assertEquals(listOf("onText[ó]"), hold(918f))
        log.clear()
        ev(DOWN, 270f, 200f)
        ms(400)
        ev(MOVE, 370f, 200f)
        shot()
        ev(UP, 370f, 200f)
        assertEquals(listOf("onText[3]"), log.toList())
        ms(500)
        shot()
        plansza("cyfry", 2)
    }

    @Test
    fun backspaceWSzukaniuNieKasujeWAplikacji() {
        nowa()
        v.setEmojiSearch(EmojiSearch.parse(""))
        v.wywolaj("startSearch")
        uloz() // szukanie dokłada rząd wyników
        for (x in listOf("s", "e", "r")) v.wywolaj("type", x)
        log.clear()
        val k = keys.first { it.type == KeyType.BACKSPACE }
        ev(DOWN, k.cx, k.cy)
        ms(3000)
        assertEquals(true, v.pole("emojiMode"))
        ev(UP, k.cx, k.cy)
        assertFalse(log.toString(), log.any { it.startsWith("onBackspace") })
    }

    @Test
    fun shiftPoEmojiISchowku() {
        nowa()
        v.setAutoShift(true)
        v.wywolaj("openEmoji")
        v.wywolaj("setPage", Page.LETTERS)
        assertEquals("ON", v.pole("shift").toString())
        v.setAutoShift(false)
        assertEquals("OFF", v.pole("shift").toString())
        v.ustaw("shift", KeyboardView.Shift.LOCK)
        v.openClips()
        v.closeClips()
        assertEquals("LOCK", v.pole("shift").toString())
        v.startField(Page.LETTERS, null, true)
        assertEquals("OFF", v.pole("shift").toString())
    }

    @Test
    fun spacjaILiteraNaraz() {
        nowa()
        v.wywolaj("setPage", Page.NUMBERS)
        v.wywolaj("type", "3")
        log.clear()
        val sp = keys.first { it.type == KeyType.SPACE }
        ev(DOWN, sp.cx, sp.cy)
        val t = SystemClock.uptimeMillis()
        val m =
            Layouts.build(
                    Page.LETTERS,
                    1080f,
                    v.pole("stripH") as Float,
                    v.pole("rowH") as Float,
                    v.pole("gapX") as Float,
                    v.pole("gapY") as Float,
                    Prefs(bottom = BottomRow(Extra.EMOJI, Extra.COMMA)).bottom,
                    0f,
                )
                .first { it.label == "m" }
        val pp =
            arrayOf(
                MotionEvent.PointerProperties().apply { id = 0 },
                MotionEvent.PointerProperties().apply { id = 1 },
            )
        val pc =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = sp.cx
                    y = sp.cy
                },
                MotionEvent.PointerCoords().apply {
                    x = m.cx
                    y = m.cy
                },
            )
        fun e(a: Int) {
            v.dispatchTouchEvent(MotionEvent.obtain(t, t, a, 2, pp, pc, 0, 0, 1f, 1f, 0, 0, 0, 0))
        }
        e(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8))
        e(MotionEvent.ACTION_POINTER_UP or (1 shl 8))
        assertEquals("[onSpace, onText[m]]", log.toString())
    }

    @Test
    fun wyglad() {
        nowa(Prefs(bottom = BottomRow(Extra.EMOJI, Extra.COMMA)))
        v.setTools(Tool.idle, true)
        ustalony()
        v.setTools(Tool.selection, true)
        ustalony()
        v.setTools(Tool.idle, false)
        v.setSuggestions(listOf("pomiędzy", "powiadomieniami"), "pomiedz")
        ustalony()
        v.setSuggestions(listOf("co", "ty", "ja"))
        tap(40f, 50f)
        ustalony()
        tap(40f, 50f)
        ustalony()
        v.openClips()
        ustalony()
        val img =
            Bitmap.createBitmap(500, 1000, Bitmap.Config.ARGB_8888).also {
                Canvas(it)
                    .drawPaint(
                        Paint().apply {
                            shader =
                                LinearGradient(
                                    0f,
                                    0f,
                                    500f,
                                    1000f,
                                    Color.CYAN,
                                    Color.RED,
                                    Shader.TileMode.CLAMP,
                                )
                        }
                    )
            }
        v.setClips(
            listOf(
                KeyboardView.ClipCard(1, "Krótki", null),
                KeyboardView.ClipCard(2, null, img),
                KeyboardView.ClipCard(
                    3,
                    "Dłuższy skopiowany tekst, który nie mieści się w jednej linii i musi się zawinąć na trzy, a potem uciąć z kropkami",
                    null,
                ),
                KeyboardView.ClipCard(4, "https://github.com/k0k0n", null),
            ) + (5L..12L).map { KeyboardView.ClipCard(it, "Wpis $it", null) }
        )
        ustalony()
        log.clear()
        hold(200f, 200f)
        ustalony()
        assertEquals("przytrzymanie tylko pokazuje przyciski", listOf<String>(), log)
        tap(200f, 200f)
        assertEquals(listOf("onClipDelete[1]"), log)
        log.clear()
        tap(200f, 200f)
        assertEquals(listOf("onClip[1]"), log)
        log.clear()
        ev(DOWN, 500f, 400f)
        ev(MOVE, 500f, 300f)
        ev(MOVE, 500f, 100f)
        ev(UP, 500f, 100f)
        ustalony()
        v.startField(Page.LETTERS, null, true)
        val y = v.height - 60f
        ev(DOWN, 850f, y)
        ms(600)
        ustalony()
        ev(UP, 850f, y)
        assertEquals("przytrzymany przecinek daje kropkę", listOf("onText[.]"), log)
        v.startField(Page.NUMBERS, null, true)
        ustalony()
        v.setTools(emptyList(), true)
        v.setSuggestions(emptyList())
        v.startField(Page.LETTERS, null, true)
        ustalony()
        plansza("wyglad", 3)
    }

    @Test
    @Config(qualifiers = JASNY)
    fun jasny() {
        nowa(Prefs())
        v.setTools(Tool.idle, true)
        ustalony()
        v.openClips()
        v.setClips(listOf(KeyboardView.ClipCard(1, "Tekst", null)))
        ustalony()
        v.closeClips()
        v.setSuggestions(listOf("a", "b"))
        ustalony()
        plansza("jasny", 3)
    }

    @Test
    fun pinezki() {
        nowa(Prefs())
        v.openClips()
        v.setClips(
            listOf(
                KeyboardView.ClipCard(
                    1,
                    "ul. Długa 5, 00-001 Warszawa, Polska, klatka B, domofon 12",
                    null,
                    true,
                ),
                KeyboardView.ClipCard(2, "Zwykły", null, false, true),
                KeyboardView.ClipCard(3, "Za długi", null),
            )
        )
        ustalony()
        for (x in listOf(200f to 200f, 700f to 200f, 200f to 400f)) {
            hold(x.first, x.second)
            ustalony()
            tap(900f, 700f)
        }
        /** Przytrzymana karta pokazuje dwa przyciski; [x2] to ten, w który potem trafia palec. */
        fun przycisk(x: Float, y: Float, x2: Float): List<String> {
            log.clear()
            hold(x, y)
            tap(x2, y)
            return log.toList()
        }
        assertEquals(listOf("onClipPin[1]"), przycisk(200f, 200f, 100f))
        assertEquals(listOf("onClipDelete[1]"), przycisk(200f, 200f, 450f))
        assertEquals(listOf("onClipPin[2]"), przycisk(700f, 200f, 600f))
        assertEquals(listOf("onClipDelete[2]"), przycisk(700f, 200f, 1000f))
        assertEquals(
            "za długiego nie da się przypiąć",
            listOf("onClipDelete[3]"),
            przycisk(200f, 400f, 100f),
        )
        plansza("pinezki", 3)
    }

    /** Mikrofon na stałe po prawej stronie paska: przy podpowiedziach, ikonach i na stronie ze znakami. */
    @Test
    fun mikrofonWPasku() {
        nowa(Prefs(emojiInSymbols = true))
        v.setMic(true)
        v.setTools(Tool.idle, true)
        val x = v.width - 40f
        fun mikrofon(co: String) {
            ustalony()
            log.clear()
            tap(x, 50f)
            assertEquals(co, listOf("onMic[]"), log.map { it.removeSuffix("[]") + "[]" })
        }
        mikrofon("ikony")
        v.setTools(Tool.idle, false)
        v.setSuggestions(listOf("co", "ty", "ja"))
        mikrofon("podpowiedzi")
        log.clear()
        tap(v.width - 200f, 50f)
        assertEquals("trzecie słowo tuż obok mikrofonu", listOf("onSuggestion[ja]"), log)
        v.startField(Page.NUMBERS, null, true)
        mikrofon("znaki i rząd emoji")
        v.startField(Page.LETTERS, null, true)
        log.clear()
        ev(DOWN, x, 50f)
        ms(600)
        ev(UP, x, 50f)
        assertEquals("przytrzymanie tylko mówi, co to", emptyList<String>(), log)
        ms(3000)
        v.setVoice("Słucham…")
        ustalony()
        log.clear()
        tap(300f, 50f)
        assertEquals("stuknięcie gdziekolwiek w pasku kończy", 1, log.size)
        v.setVoice(null)
        v.setMic(false)
        ustalony()
        log.clear()
        tap(x, 50f)
        assertTrue("$log", log.none { it.startsWith("onMic") })
        plansza("mikrofon", 3)
    }
}
