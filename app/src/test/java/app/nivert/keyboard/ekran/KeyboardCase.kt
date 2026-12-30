package app.nivert.keyboard.ekran

import android.graphics.Bitmap
import app.nivert.keyboard.BottomRow
import app.nivert.keyboard.Extra
import app.nivert.keyboard.Key
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs

/** Sama klawiatura, bez usługi: dotyk, czas i obraz. Prośby do usługi trafiają do [log]. */
abstract class KeyboardCase {
    val log = ArrayList<String>()
    lateinit var v: KeyboardView
    val obrazy = ArrayList<Bitmap>()
    var szerokosc = 1080

    /** Ile trwa dotknięcie i przerwa po nim. */
    open val stuk = 0L

    open fun potem(co: String, a: Any?) = Unit

    fun nowa(
        p: Prefs = Prefs(bottom = BottomRow(Extra.EMOJI, Extra.COMMA)),
        enter: String? = null,
        dymki: Boolean = true,
    ) {
        ms(1000)
        v = KeyboardView(app, nasluch(log, ::potem))
        v.applySettings(p)
        uloz()
        v.startField(Page.LETTERS, enter, dymki)
        uloz()
    }

    fun uloz() = v.uloz(szerokosc)

    fun ev(akcja: Int, x: Float, y: Float) {
        v.dotyk(akcja, x, y)
        uloz()
    }

    fun tap(x: Float, y: Float) {
        ev(DOWN, x, y)
        if (stuk > 0) ms(stuk)
        ev(UP, x, y)
        if (stuk > 0) ms(stuk)
    }

    fun hold(x: Float, y: Float, czas: Long = 600) {
        ev(DOWN, x, y)
        ms(czas)
        ev(UP, x, y)
    }

    /** Ruch palca od ([x], [y]) o [dx] w czasie [t] ms. */
    fun ruch(x: Float, y: Float, dx: Float, t: Long) {
        ev(DOWN, x, y)
        val n = (t / 10).toInt()
        for (i in 1..n) {
            ms(10)
            ev(MOVE, x + dx * i / n, y)
        }
        ev(UP, x + dx, y)
    }

    @Suppress("UNCHECKED_CAST")
    val keys
        get() = v.pole("keys") as List<Key>

    fun key(f: (Key) -> Boolean) = keys.first(f).let { tap(it.cx, it.cy) }

    fun key(napis: String) = key { it.label == napis }

    fun moving() = v.pole("moving") as Boolean

    fun img() = v.obraz()

    fun shot() {
        obrazy += img()
    }

    /** Obraz po zakończeniu animacji. */
    fun ustalony() {
        img()
        ms(900)
        shot()
    }

    fun plansza(nazwa: String, kolumny: Int) {
        obrazy.plansza(nazwa, kolumny)
        obrazy.clear()
    }
}
