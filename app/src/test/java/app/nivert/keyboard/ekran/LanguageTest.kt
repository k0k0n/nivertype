package app.nivert.keyboard.ekran

import app.nivert.keyboard.EnglishTest
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.Lang
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** Spacja: krótkie stuknięcie, zmiana języka i przesuwanie kursora nie wchodzą sobie w drogę. */
@RunWith(RobolectricTestRunner::class)
class SpaceSwipeTest : KeyboardCase() {
    private val dwa = Prefs(langs = listOf(Lang.PL, Lang.EN), lang = Lang.PL)
    private val sp get() = keys.first { it.type == KeyType.SPACE }

    override fun potem(co: String, a: Any?) {
        if (co == "onLanguage") v.applySettings(dwa.copy(lang = Lang.EN))
    }

    private fun ruch(dx: Float, t: Long): String { log.clear(); ruch(sp.cx, sp.cy, dx, t); return log.toString() }

    @Test fun ruchy() {
        nowa(dwa)
        val dp = v.resources.displayMetrics.density
        assertEquals("[onLanguage[1]]", ruch(-60 * dp, 120))
        nowa(dwa)
        assertEquals("w prawo", "[onLanguage[-1]]", ruch(60 * dp, 120))
        nowa(dwa)
        assertEquals("powolny ruch też", "[onLanguage[1]]", ruch(-60 * dp, 300))
        nowa(dwa)
        assertEquals("za krótki ruch to spacja", "[onSpace]", ruch(-30 * dp, 120))
        log.clear()
        tap(sp.cx, sp.cy)
        assertEquals("[onSpace]", log.toString())
        nowa()
        assertEquals("jeden język: nic nowego", "[onSpace]", ruch(-60 * dp, 120))
    }

    @Test fun przytrzymanieDalejPrzesuwaKursor() {
        nowa(dwa)
        log.clear()
        ev(DOWN, sp.cx, sp.cy)
        ms(500)
        for (i in 1..10) { ms(10); ev(MOVE, sp.cx + i * 12f, sp.cy) }
        ev(UP, sp.cx + 120f, sp.cy)
        assertEquals("bez zmiany języka i bez spacji", emptyList<String>(), log.filter { "Language" in it || "Space" in it })
        assert(log.any { "ursor" in it }) { log }
    }

    @Test fun wyglad() {
        nowa(dwa)
        ustalony()
        ev(DOWN, sp.cx, sp.cy)
        for (i in 1..4) { ms(16); ev(MOVE, sp.cx - i * 25f, sp.cy) }
        shot()
        for (i in 5..8) { ms(16); ev(MOVE, sp.cx - i * 25f, sp.cy) }
        shot()
        ev(UP, sp.cx - 200f, sp.cy)
        ms(50)
        shot()
        ustalony()
        plansza("jezyk", 1)
    }
}

/** Zmiana języka w całej usłudze: słownik, nauka i to, co zostaje wspólne. */
@RunWith(RobolectricTestRunner::class)
class LanguageTest : ServiceCase() {
    private fun lang() = (pack.pole("lang") as Lang)

    private fun angielski() {
        jezyki("en,pl")
        czekajAz("angielski") { pack.pole("fixer") != null && pack.pole("next") != null }
        pack.ustaw("dict", EnglishTest.dict)
    }

    @Test fun poAngielsku() {
        angielski()
        type("i dont recieve ")
        assertEquals("I don't receive ", t())
        field(zwykle)
        type("do")
        s.onText("n")
        s.onText("'")
        s.onText("t")
        s.onSpace()
        assertEquals("don't ", t())
    }

    @Test fun gramatykaPoAngielsku() {
        angielski()
        for ((typed, good) in listOf(
            "she dont know " to "She doesn't know ",
            "did you went there " to "Did you go there ",
            "but i going home " to "But I'm going home ",
            "i have went there " to "I have gone there ",
            "He go to work " to "He goes to work ",
            "i didnt saw him " to "I didn't see him ",
            "it takes a hour " to "It takes an hour ",
        )) {
            field(zwykle)
            type(typed)
            assertEquals(good.lowercase(), t().lowercase())
        }
        // Cofnięta poprawka zostaje cofnięta.
        field(zwykle)
        type("she go ")
        assertEquals("she goes ", t().lowercase())
        s.onBackspace(false)
        assertEquals("she go", t().lowercase().trim())
        if (!t().endsWith(" ")) type(" ")
        type("home ")
        assertEquals("she go home ", t().lowercase())
    }

    @Test fun slownikiSieNieMieszaja() {
        val polski = pack
        type("ze ")
        type("zolty ")
        assertEquals("ze żółty ", t())
        angielski()
        assertEquals(Lang.EN, lang())
        field(zwykle)
        type("teh ")
        assertEquals("the ", t())
        s.onLanguage(1)
        ShadowLooper.idleMainLooper()
        assertEquals(Lang.PL, lang())
        field(zwykle)
        type("zolty ")
        assertEquals("żółty ", t())
        assertSame("polski został w pamięci", polski, pack)
    }

    @Test fun zmianaWSrodkuSlowa() {
        jezyki("pl,en")
        type("hel")
        s.onLanguage(1)
        ShadowLooper.idleMainLooper()
        assertEquals("tekst bez zmian", "hel", t())
        assertEquals(Lang.EN, lang())
    }

    @Test fun jedenJezykSieNieZmienia() {
        s.onLanguage(1)
        ShadowLooper.idleMainLooper()
        assertEquals(Lang.PL, lang())
    }

    @Test fun pierwszyJezyk() {
        val sp = Settings.prefs(app)
        fun po(fresh: Boolean, vararg telefon: String): List<Lang> {
            sp.edit().remove(Settings.LANGS).remove(Settings.LANG).commit()
            Settings.firstLang(sp, fresh, telefon.toList())
            return Settings.langs(sp)
        }
        assertEquals("aktualizacja nic nie zmienia", listOf(Lang.PL), po(false, "en"))
        assertEquals(listOf(Lang.EN), po(true, "en"))
        assertEquals("polski gdziekolwiek na liście", listOf(Lang.PL), po(true, "en", "pl"))
        Settings.toggleLang(sp, Lang.PL, false)
        assertEquals("ostatni zostaje", listOf(Lang.PL), Settings.langs(sp))
        Settings.toggleLang(sp, Lang.EN, true)
        Settings.setLang(sp, Lang.EN)
        assertEquals(Lang.EN, Settings.load(sp).lang)
        Settings.toggleLang(sp, Lang.EN, false)
        assertEquals("wyłączony nie może być bieżący", Lang.PL, Settings.load(sp).lang)
        assertNull(Lang.of("xx"))
    }
}
