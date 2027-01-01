package app.nivert.keyboard.ekran

import app.nivert.keyboard.EnglishTest
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.Lang
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Pt
import app.nivert.keyboard.Settings
import app.nivert.keyboard.Swipe
import app.nivert.keyboard.Words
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

    private fun oba(glowny: String = "pl,en") {
        ustawienie(Settings.BILINGUAL, true)
        jezyki(glowny)
        czekajAz("oba języki") {
            val drugi = s.pole("second")
            // Baza testów czyści polski kontekst, więc wkładamy go z powrotem.
            if (drugi != null) for (p in listOf(pack, drugi)) if (p.pole("lang") == Lang.PL && p.pole("fixer") == null) kontekst(p)
            drugi != null && listOf(pack, drugi).all { it.pole("dict") != null && it.pole("fixer") != null && it.pole("next") != null }
        }
    }

    @Test fun obaJezykiNaraz() {
        oba()
        for ((typed, good) in listOf(
            "ide na meeting " to "idę na meeting ",
            "ide na meetnig " to "idę na meeting ",
            "musze wyslac feedback do klienta " to "muszę wysłać feedback do klienta ",
            "napisalem mu see you tomorow " to "napisałem mu see you tomorrow ",
            "i think its broken " to "I think it's broken ",
            "zolty kot i pies " to "żółty kot i pies ",
            "i dont know why ale zrob to dzis " to "I don't know why ale zrób to dziś ",
            "wiec " to "więc ", "woec " to "więc ", "czrmu " to "czemu ",
        )) {
            field(zwykle)
            type(typed)
            assertEquals(good.lowercase(), t().lowercase().replace(",", ""))
        }
        assertEquals("spacja dalej pokazuje główny język", Lang.PL, s.pole("base"))
    }

    @Test fun obaZGlownymAngielskim() {
        oba("en,pl")
        for ((typed, good) in listOf(
            "she dont like pierogi " to "she doesn't like pierogi ",
            "do you know co to znaczy " to "do you know co to znaczy ",
            "dziekuje i do zobaczenia " to "dziękuję i do zobaczenia ",
        )) {
            field(zwykle)
            type(typed)
            assertEquals(good, t().lowercase())
        }
    }

    /** Zgłoszone z telefonu: po angielskich słowach „znalazło” gestem wchodziło jako „Zhangjiakou”. */
    @Test fun gestyWObuJezykach() {
        val keys = HashMap<Char, Pt>()
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (l, o) ->
            l.forEachIndexed { i, c -> keys[c] = Pt(108f * (i + o + 0.5f), 163f * (r + 0.5f)) }
        }
        for (glowny in listOf("pl,en", "en,pl")) {
            oba(glowny)
            for (zdanie in listOf(
                "how are you, czyli nie znalazło", "testujemy nowy adres grupy how are you", "what are you doing dzisiaj wieczorem", "napisz do mnie when you are ready",
            )) {
                field(zwykle)
                for (w in zdanie.split(' ')) s.onSwipe(Swipe.resample(Swipe.idealPath(Words.fold(w.trimEnd(',')), keys)!!, 60), keys, 108f, false)
                assertEquals(glowny, zdanie, t().lowercase())
            }
        }
    }

    @Test fun wylaczoneObaNicNieZmieniaja() {
        jezyki("pl,en")
        assertEquals(null, s.pole("second"))
        oba()
        ustawienie(Settings.BILINGUAL, false)
        assertEquals(null, s.pole("second"))
        assertEquals(Lang.PL, lang())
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
        for (t in listOf("en", "en-US", "en_GB", "EN", "en-Latn-US")) assertEquals(t, Lang.EN, Lang.of(t))
        for (t in listOf("pl", "pl_PL", "PL-pl")) assertEquals(t, Lang.PL, Lang.of(t))
        for (t in listOf(null, "", "-", "english", "plx")) assertNull(t, Lang.of(t))
    }
}
