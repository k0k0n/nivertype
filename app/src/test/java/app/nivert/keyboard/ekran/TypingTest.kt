package app.nivert.keyboard.ekran

import android.os.SystemClock
import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.nivert.keyboard.Key
import app.nivert.keyboard.KeyType
import app.nivert.keyboard.Mistakes
import app.nivert.keyboard.ModelLesson
import app.nivert.keyboard.NextWords
import app.nivert.keyboard.ContextFixer
import app.nivert.keyboard.Pt
import app.nivert.keyboard.Reason
import app.nivert.keyboard.Reasons
import app.nivert.keyboard.Settings
import app.nivert.keyboard.Swipe
import app.nivert.keyboard.UserPairs
import app.nivert.keyboard.UserWords
import app.nivert.keyboard.WordModel
import org.robolectric.shadows.ShadowLooper

/** Pisanie w prawdziwym polu: poprawki, spacje, kontekst i cofanie. */
@RunWith(RobolectricTestRunner::class)
open class TypingTest : ServiceCase() {
    @Test
    fun cofanie() {
        type("uzywa ")
        assertEquals("używa ", t())
        s.onBackspace(false)
        assertEquals("uzywa", t())
        type(" ")
        assertEquals("używa ", t())
        field(zwykle)
        type("zrobikem ")
        assertEquals("zrobiłem ", t())
        s.onBackspace(false)
        type(" ")
        assertEquals("zrobikem ", t())
    }

    @Test
    fun cyfraWSrodkuSlowa() {
        type("p9biera ")
        assertEquals("pobiera ", t())
        s.onBackspace(false)
        assertEquals("p9biera", t())
        type(" ")
        assertEquals("p9biera ", t())
        field(zwykle)
        type("zr9bi3my ")
        assertEquals("zr9bi3my ", t())
        for (zostaje in listOf("mp3 ", "3d ", "b2b ", "covid19 ", "www.p9biera ", "jan@p9biera ", "a1b ")) {
            field(zwykle)
            type(zostaje)
            assertEquals(zostaje, t())
        }
        field(zwykle)
        type("Dzi3ń ")
        assertEquals("Dzień ", t())
    }

    @Test
    fun spacje() {
        s.onSuggestion("island")
        type(",")
        assertEquals("island, ", t())
        type(" jak")
        assertEquals("island, jak", t())
        field(zwykle)
        type("pomysł ?")
        assertEquals("pomysł?", t())
        field(zwykle)
        type("powiadomieniami ")
        assertEquals("powiadomieniami ", t())
    }

    @Test
    fun powrotNaSlowo() {
        kontekst()
        field(zwykle, text = "to jest zrobikem dzisiaj")
        ms(1000)
        for (at in listOf(8, 11, 16)) {
            kursor(at)
            ms(200)
            assertEquals("zrobikem", pasek().second)
            assertEquals("zrobiłem", pasek().first[0])
        }
        kursor(11)
        ms(200)
        s.onSuggestion("zrobiłem")
        assertEquals("to jest zrobiłem dzisiaj", t())
        assertEquals(16, et.selectionStart)
        // Tekst zmienił się w międzyczasie: nic nie psujemy.
        kursor(12)
        ms(200)
        et.setText("coś innego")
        et.setSelection(10)
        s.onSuggestion("zrobiłam")
        assertEquals("coś innego", t())
    }

    @Test
    fun powrotNaSlowoNieWHasle() {
        for (t in
            listOf(haslo, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            field(t, text = "to zrobikem x")
            ms(1000)
            kursor(6)
            ms(500)
            assertEquals(emptyList<String>(), pasek().first)
        }
    }

    @Test
    fun pisanieWSrodku() {
        kontekst()
        field(zwykle, text = "ala  ma")
        ms(1000)
        kursor(4)
        ms(500)
        for (c in "zrob") {
            val o = et.selectionStart
            s.onText(c.toString())
            s.onUpdateSelection(o, o, o + 1, o + 1, -1, -1)
            ms(300)
        }
        assertNull(s.pole("target"))
        s.onSuggestion("zrobić")
        assertEquals("ala zrobić ma", t())
    }

    @Test
    fun sklejone() {
        kontekst()
        field(zwykle)
        type("takjest ")
        assertEquals("tak jest ", t())
        s.onBackspace(false)
        assertEquals("takjest", t())
        field(zwykle)
        type("Chyba takbjest.")
        assertEquals("Chyba tak jest.", t().trim())
        field(zwykle)
        type("napewno wogole ")
        assertEquals("na pewno w ogóle ", t())
    }

    @Test
    fun kontekstZdania() {
        kontekst()
        field(zwykle)
        type("U rob ")
        assertEquals("I rób ", t())
        s.onBackspace(false)
        assertEquals("U rob", t())
        field(zwykle)
        type("U rob to dobrze ")
        assertEquals("I rób to dobrze ", t())
        field(zwykle)
        type("bo tal jest.")
        assertEquals("bo tak jest.", t().trim())
        field(zwykle)
        type("domu u wracam ")
        assertEquals("domu i wracam ", t())
        s.onBackspace(false)
        assertEquals("domu u wracam", t())
        type(" do ")
        assertEquals("domu u wracam do ", t())
    }

    @Test
    fun kontekstBezZmian() {
        kontekst()
        field(zwykle)
        s.onSuggestion("tal")
        type("jest ")
        assertEquals("tal jest ", t()) // wybrane w pasku
        field(zwykle)
        type("domu U wracam ")
        assertEquals("domu U wracam ", t())
        field(haslo)
        type("domu u wracam ")
        assertEquals("domu u wracam ", t())
        ustawienie(Settings.CONTEXT, false)
        field(zwykle)
        type("domu u wracam ")
        assertEquals("domu u wracam ", t())
    }

    @Test
    fun kontekstZPaska() {
        kontekst()
        field(zwykle)
        type("domu u wra")
        s.onSuggestion("wracam")
        assertEquals("domu i wracam ", t())
        s.onBackspace(false)
        assertEquals("domu u wracam", t())
        field(zwykle, text = "bo tal jest poprawnie")
        ms(1000)
        kursor(4)
        ms(200)
        assertEquals("tak", pasek().first[0])
    }

    /**
     * Ile razy klawiatura czeka na odpowiedź aplikacji przy jednym klawiszu (z ruchem kursora po
     * nim).
     */
    @Test
    fun maloPytanDoAplikacji() {
        field(zwykle, text = "ala ma ko")
        fun kursor() {
            val n = et.selectionEnd
            s.onUpdateSelection(n, n, n, n, -1, -1)
        }
        kursor()
        pytan = 0
        s.onText("t")
        kursor()
        val l = pytan
        pytan = 0
        s.onSpace()
        kursor()
        val sp = pytan
        pytan = 0
        s.onBackspace(false)
        kursor()
        assertTrue(l <= 4 && sp <= 8)
    }

    /** Tekst zmieniony przez aplikację między klawiszami nie może zostać w pamięci klawiatury. */
    @Test
    fun zmianaPrzezAplikacje() {
        field(zwykle)
        type("zrobikem")
        et.setText("dobrze niewiem")
        et.setSelection(14)
        s.onSpace()
        assertEquals("dobrze nie wiem ", t())
        et.setText("x")
        et.setSelection(1)
        s.onSuggestion("kot")
        assertEquals("kot ", t())
    }

    /** Poprawka dobrana do poprzedniego slowa, backspace cofa. */
    @Test
    fun poprawkaPoPoprzednimSlowie() {
        field(zwykle)
        type("do jrdnej")
        s.onSpace()
        assertEquals("do jednej ", t())
        s.onBackspace(false)
        assertEquals("do jrdnej", t().trimEnd())
    }

    @Test
    fun cofnietyPrzecinekNieWraca() {
        type("wiem \u017ce ")
        assertEquals("wiem, \u017ce ", t())
        s.onBackspace(false)
        assertEquals("wiem \u017ce", t())
        type(" ")
        assertEquals("wiem \u017ce ", t())
        type("on wie \u017ce ")
        assertEquals("wiem \u017ce on wie, \u017ce ", t())
    }

    @Test
    fun adresyBezPoprawek() {
        type("www.wroclaw")
        type(".")
        assertEquals("www.wroclaw.", t())
        field(zwykle)
        type("jan@gmail ")
        assertEquals("jan@gmail ", t())
        field(zwykle)
        type("wroclaw ")
        assertEquals("Wroc\u0142aw ", t())
    }

    @Test
    fun spacjaPoPrzesunieciuKursora() {
        type("ala ")
        s.onSuggestion("dom")
        assertEquals("ala dom ", t())
        SystemClock.sleep(600)
        et.setSelection(0, 3)
        s.onUpdateSelection(8, 8, 0, 3, -1, -1)
        et.setSelection(4, 7)
        s.onUpdateSelection(0, 3, 4, 7, -1, -1)
        s.onSpace()
        assertEquals("ala   ", t())
    }

    @Test
    fun cudzyslowINawiasPoPodpowiedzi() {
        type("\"dzie\u0144 ")
        s.onSuggestion("dobry")
        type("\"")
        assertEquals("\u201edzie\u0144 dobry\u201d ", t())
        type(".")
        assertEquals("\u201edzie\u0144 dobry\u201d. ", t())
        field(zwykle)
        type("(")
        s.onSuggestion("jutro")
        type(")")
        assertEquals("(jutro) ", t())
    }

    @Test
    fun drugaSzansaPoNastepnymSlowie() {
        kontekst()
        type("albo jal ")
        type("mamy ")
        assertEquals("albo jak mamy ", t())
        field(zwykle)
        type("dam ci taz ")
        type("jeszcze ")
        assertEquals("dam ci raz jeszcze ", t())
        s.onBackspace(false)
        assertEquals("dam ci taz jeszcze", t())
        type(" dziś ")
        assertEquals("dam ci taz jeszcze dziś ", t())
        field(zwykle)
        type("z testów kak na razie jest ok ")
        assertEquals("z testów jak na razie jest ok ", t())
        field(zwykle)
        type("z testów kak ")
        assertEquals("z testów jak ", t())
        s.onBackspace(false)
        assertEquals("poprawka od razu też się cofa", "z testów kak", t().trimEnd())
        field(zwykle)
        type("jest w tej widomości ")
        assertEquals("jest w tej wiadomości ", t())
        field(zwykle)
        type("zgodnie z zalozeniamicpolskiej ortografii.")
        assertEquals("zgodnie z założeniami polskiej ortografii.", t().trim())
        field(zwykle)
        type("Jal mamy czas ")
        assertEquals("Jak mamy czas ", t())
        field(zwykle)
        type("jest USA i Kaczmarek ma mb ")
        assertEquals("jest USA i Kaczmarek ma mb ", t())
    }

    @Test
    fun kropkaZamiastSpacji() {
        kontekst()
        type("nie wiem czy.sie udało ")
        assertEquals("nie wiem czy się udało ", t())
        field(zwykle)
        type("nie wiem czy.sie ")
        s.onBackspace(false)
        type(" ")
        assertTrue(t(), t().contains("czy.sie "))
        field(zwykle)
        type("jestem w domu.potem ")
        assertEquals("jestem w domu. Potem ", t())
        for (x in
            listOf(
                "onet.pl ",
                "qwtest.pl ",
                "zrobikem.pl ",
                "www.wroc ",
                "wejdź na allegro.com ",
                "m.in. ",
                "np. tak ",
                "godz.szósta ",
                "a@b.nowa ",
            )) {
            field(zwykle)
            type(x)
            assertEquals(x, t())
        }
        field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        type("strona.nowa ")
        assertEquals("strona.nowa ", t())
    }

    @Test
    fun literowkaNieJestUczona() {
        kontekst()
        val u = s.pole("user") as UserWords
        ustawienie(Settings.LEARNING, true)
        repeat(3) {
            field(zwykle)
            type("tu mq problemy ")
        }
        assertEquals("tu ma problemy ", t())
        assertEquals("literowka nie zostaje na liscie", 0, u.count("mq"))
        field(haslo)
        type("albo jal mamy.sie ")
        assertEquals("albo jal mamy.sie ", t())
    }

    /** Literówka zapisana jako „nauczone słowo” zostawała na zawsze. */
    @Test
    fun nauczonaLiterowkaNieBlokujePoprawek() {
        kontekst()
        val u = s.pole("user") as UserWords
        ustawienie(Settings.LEARNING, true)
        repeat(4) { u.learn("woec"); u.learn("czrmu") }
        field(zwykle)
        type("sensowne woec sobie nie wiem czrmu, ")
        assertEquals("sensowne więc sobie nie wiem czemu, ", t())
        // Bez poprawek literówka zostaje, ale klawiatura się jej nie uczy.
        ustawienie(Settings.AUTO_CORRECT, false)
        repeat(3) { field(zwykle); type("dlacxego tak ") }
        ustawienie(Settings.AUTO_CORRECT, true)
        assertEquals(0, u.count("dlacxego"))
        // Cofnięcie działa w tym polu, ale nie na zawsze.
        field(zwykle)
        type("to woec ")
        s.onBackspace(false)
        type(" ")
        assertEquals("po cofnięciu druga możliwość", "to wobec ", t())
        s.onBackspace(false)
        type(" ")
        assertEquals("to woec ", t())
        field(zwykle)
        type("to woec ")
        assertEquals("to więc ", t())
        // Wybrane w pasku raz zostaje tylko w tym polu (to mogła być pomyłka), a drugi raz na stałe.
        field(zwykle)
        type("to woec")
        s.onSuggestion("woec")
        type("to woec ")
        assertEquals("to woec to woec ", t())
        field(zwykle)
        type("to woec ")
        assertEquals("to więc ", t())
        field(zwykle)
        type("to woec")
        s.onSuggestion("woec")
        field(zwykle)
        type("to woec ")
        assertEquals("to woec ", t())
    }

    @Test
    fun sklejoneLitera() {
        kontekst()
        type("to zdanie dlantestu ")
        assertEquals("to zdanie dla testu ", t())
        s.onBackspace(false)
        assertEquals("to zdanie dlantestu", t())
        type(" ")
        assertEquals("to zdanie dlantestu ", t())
    }

    @Test
    fun zdaniaWlasciciela() {
        kontekst()
        type("Nobede testować ")
        assertEquals("No będę testować ", t())
        field(zwykle)
        type("a nie olan, ")
        assertEquals("a nie plan, ", t())
        field(zwykle)
        type("nie tak, a  xo jest ok ")
        assertEquals("nie tak, a co jest ok ", t())
        field(zwykle)
        type("ok  ")
        assertEquals("ok. ", t())
        field(zwykle)
        type("wiem że  jest")
        assertEquals("wiem, że jest", t())
        field(haslo)
        type("a  b")
        assertEquals("a  b", t())
    }

    @Test
    fun poleBezPodpowiedzi() {
        val N = InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val T = InputType.TYPE_CLASS_TEXT
        fun wynik(typ: Int): String {
            field(typ)
            type("zrobikem to ")
            return t()
        }
        assertEquals("zrobiłem to ", wynik(T or N or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertEquals("zrobiłem to ", wynik(T or N or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertEquals("zrobikem to ", wynik(T or N))
        assertEquals(
            "zrobikem to ",
            wynik(
                T or
                    N or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            ),
        )
        assertEquals(
            "zrobikem to ",
            wynik(
                T or
                    N or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            ),
        )
        ustawienie(Settings.EVERYWHERE, false)
        assertEquals("zrobikem to ", wynik(T or N or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
    }

    /**
     * Ruch w pół drogi między „też” a „teraz”: decyduje poprzednie słowo (zgłoszone: „czasami
     * teraz”).
     */
    @Test
    fun gestPoPoprzednimSlowie() {
        kontekst()
        pack.ustaw("next", null)
        val keys = HashMap<Char, Pt>()
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed {
            r,
            (l, o) ->
            l.forEachIndexed { i, c -> keys[c] = Pt(108f * (i + o + 0.5f), 163f * (r + 0.5f)) }
        }
        val a = Swipe.resample(Swipe.idealPath("tez", keys)!!, 60)
        val b = Swipe.resample(Swipe.idealPath("teraz", keys)!!, 60)
        val fits = (pack.pole("fixer") as ContextFixer).fits("czasami")
        fun slowo(p: List<Pt>, f: ((String) -> Float)?) =
            Swipe.decode(p, keys, 108f, dict, 3, fits = f).first()
        val ruch =
            (0..100)
                .map { q ->
                    val t = q / 100f
                    a.zip(b) { x, y -> Pt(x.x + t * (y.x - x.x), x.y + t * (y.y - x.y)) }
                }
                .first { slowo(it, null) == "teraz" && slowo(it, fits) == "też" }
        fun wynik(): String {
            field(zwykle)
            type("czasami ")
            s.onSwipe(ruch, keys, 108f, false)
            return t()
        }
        assertEquals("czasami też", wynik())
        ustawienie(Settings.CONTEXT, false)
        assertEquals("czasami teraz", wynik())
    }

    /** Stuknięte słowo, a następne gestem: spację wstawia klawiatura, więc poprawka też musi wejść. */
    @Test
    fun poprawkaPrzedGestem() {
        kontekst()
        ustawienie(Settings.MODEL, false)
        val keys = HashMap<Char, Pt>()
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (l, o) ->
            l.forEachIndexed { i, c -> keys[c] = Pt(108f * (i + o + 0.5f), 163f * (r + 0.5f)) }
        }
        field(zwykle)
        type("nie pisałem hestem")
        s.onSwipe(Swipe.resample(Swipe.idealPath("wiec", keys)!!, 60), keys, 108f, false)
        assertEquals("nie pisałem gestem więc", t())
    }

    /** Całe zdanie gestami, bez stukania spacji: przecinki, ogonki i cofanie działają jak przy stukaniu. */
    @Test
    fun zdanieGestami() {
        kontekst()
        fun gesty(slowa: String) = slowa.split(" ").forEach { gest(it) }
        gesty("wiem ze jest dobrze")
        assertEquals("wiem, że jest dobrze", t())
        s.onText(".")
        assertEquals("wiem, że jest dobrze.", t())
        field(zwykle)
        gesty("dom w ktorym mieszkam")
        assertEquals("dom, w którym mieszkam", t())
        field(zwykle)
        gesty("wyszedl ze sklepu")
        assertEquals("wyszedł ze sklepu", t())
        // Pierwszy backspace kasuje słowo z gestu, drugi przecinek, a raz cofnięty już nie wraca.
        field(zwykle)
        gesty("wiem ze jest")
        s.onBackspace(false)
        assertEquals("wiem, że ", t())
        s.onBackspace(false)
        assertEquals("wiem że", t())
        gest("jest")
        assertEquals("wiem że jest", t())
        ustawienie(Settings.COMMAS, false)
        field(zwykle)
        gesty("wiem ze jest dobrze")
        assertEquals("wiem że jest dobrze", t())
        ustawienie(Settings.COMMAS, true)
        field(haslo)
        gesty("wiem ze jest dobrze")
        assertTrue(t(), ',' !in t())
    }

    /** Klawiatura uczy się na błędach: od trzeciego razu sama robi to, co ktoś dwa razy poprawił ręcznie. */
    @Test
    fun poprawkaPrzedNawiasem() {
        fun pisz(x: String) { field(zwykle); type(x) }
        pisz("płynne szkło (zamiast szklo)")
        assertEquals("płynne szkło (zamiast szkło)", t())
        // Backspace cofa poprawkę tak samo jak po spacji.
        s.onBackspace(false)
        assertEquals("płynne szkło (zamiast szklo", t())
        pisz("napisał \"zdjecie\"")
        assertEquals("napisał „zdjęcie”", t())
        // Buźki i nazwy plików zostają.
        pisz("super :) xd) ")
        assertEquals("super :) xd) ", t())
        for (x in listOf("zajrzyj do CHANGELOG.md w repo ", "podbij build.yml teraz ")) { pisz(x); assertEquals(x, t()) }
    }

    @Test
    fun naukaNaBledach() {
        fun raz(wpisane: String) { field(zwykle); type("$wpisane ") }
        raz("hestem")
        assertEquals("jestem ", t())
        // Skasowane i napisane inaczej w tym samym miejscu.
        repeat(2) {
            raz("hestem")
            while (t().isNotEmpty()) { s.ustaw("lastFix", null); s.onBackspace(false); ShadowLooper.idleMainLooper() ; if (t().isNotEmpty()) et.text.delete(t().length - 1, t().length) }
            type("gestem ")
        }
        raz("hestem")
        assertEquals("gestem ", t())
        // Ta nauka przetrwa zmianę pola, a wyłączona nie działa.
        ustawienie(Settings.LEARNING, false)
        raz("hestem")
        assertEquals("jestem ", t())
        ustawienie(Settings.LEARNING, true)
        // Cofnięcie poprawki liczy się raz, nie dwa.
        val m = s.pole("mistakes") as Mistakes
        raz("zrobikem")
        val bylo = t().trim()
        s.onBackspace(false)
        assertEquals("zrobikem", t())
        type(" ")
        assertEquals(bylo, emptySet<String>(), m.refused("zrobikem"))
        // Zmiana zdania to nie błąd klawiatury, a dopisanie końcówki to nie sprzeciw.
        repeat(2) {
            raz("hestwm")
            et.text.clear()
            type("byłem ")
            raz("uzywa")
            s.onBackspace(false)
            et.text.clear()
            type("używają ")
        }
        assertEquals(emptySet<String>(), m.refused("hestwm") + m.refused("uzywa") + m.wanted("uzywa").keys + m.wanted("hestwm").keys)
        // W haśle nic.
        val ile = m.all().size
        field(haslo)
        type("mojw ")
        assertEquals(ile, m.all().size)
    }

    /** Kto stale trafia w lewą część klawisza, dostaje literę, o którą mu chodziło. W haśle liczy się to, co widać. */
    @Test
    fun palecSieUczy() {
        kontekst()
        view.uloz()
        fun klawisz(c: Char) = (view.pole("keys") as List<*>).map { it as Key }.first { if (c == ' ') it.type == KeyType.SPACE else it.label.equals(c.toString(), true) }
        fun stuk(c: Char, dx: Float = -0.25f) = klawisz(c).let { view.stuknij(it.cx + (if (c == ' ') 0f else dx) * (it.cellR - it.cellL), it.cy); ms(80) }
        field(zwykle)
        stuk('r', -0.45f)
        assertEquals("r", t().lowercase())
        repeat(25) { field(zwykle, text = "no "); "jutro mamy dobre wino ".forEach { stuk(it) } }
        field(zwykle, text = "no ")
        stuk('r', 0.45f)
        assertEquals("prawa krawędź „r” to u niego „t”", "no t", t())
        field(haslo)
        stuk('r', 0.45f)
        assertEquals("r", t())
        ustawienie(Settings.FINGER, false)
        field(zwykle, text = "no ")
        stuk('r', 0.45f)
        assertEquals("no r", t())
        ustawienie(Settings.FINGER, true)
        Settings.prefs(s).edit().putLong(Settings.CLEAR_AIM, 5).apply()
        field(zwykle, text = "no ")
        stuk('r', 0.45f)
        assertEquals("zapomniane", "no r", t())
    }

    /** Model języka uczy się w trakcie pisania, ale nie w hasłach, nie ze słów skasowanych i nie po wyłączeniu. */
    @Test
    fun modelUczySieWPisaniu() {
        kontekst()
        ustawienie(Settings.MODEL, true)
        czekajAz("model") { pack.pole("model") != null }
        val m = pack.pole("model") as WordModel
        fun po(ile: Int) = czekajAz("kroki $ile, jest ${m.lesson.steps}") { m.lesson.steps == ile }
        m.lesson.clear()
        field(zwykle)
        type("mam to na pulpicie ")
        s.onFinishInput()
        po(3)
        field(zwykle)
        type("mam dom ")
        et.text.delete(4, 8)
        type("kota ")
        s.onFinishInput()
        po(4)
        // Zdanie poprawione po napisaniu uczy poprawionej wersji, i dopiero gdy jest skończone.
        field(zwykle)
        type("mam to na ")
        assertEquals(2, (s.pole("heard") as Any).pole("fresh"))
        assertEquals(4, m.lesson.steps)
        type("stole. no dobra ")
        po(7)
        field(haslo)
        type("mam to na pulpicie ")
        ustawienie(Settings.LEARN_PAIRS, false)
        field(zwykle)
        type("mam to na pulpicie ")
        s.onFinishInput()
        ustawienie(Settings.LEARN_PAIRS, true)
        field(zwykle)
        type("to jest ")
        s.onFinishInput()
        po(9)
        val plik = java.io.File(s.noBackupFilesDir, "nauka_modelu.txt")
        czekajAz("plik") { plik.exists() && ModelLesson.parse(plik.readText())?.steps == 9 }
        Settings.prefs(s).edit().putLong(Settings.CLEAR_PAIRS, 7).apply()
        po(0)
        czekajAz("usunięty") { !plik.exists() }
        ustawienie(Settings.MODEL, false)
    }

    /** „hestem” po „pisałem” model woli zmienić na „jestem”. Kto dwa razy to cofnie albo poprawi, ma spokój. */
    @Test
    fun modelSluchaPoprawek() {
        kontekst()
        ustawienie(Settings.MODEL, true)
        czekajAz("model") { pack.pole("model") != null }
        field(zwykle)
        type("nie pisałem hestem więc ")
        assertEquals("nie pisałem jestem więc ", t())
        val m = s.pole("mistakes") as Mistakes
        repeat(2) { m.learn("hestem", "gestem") }
        field(zwykle)
        type("nie pisałem hestem więc ")
        assertEquals("nie pisałem gestem więc ", t())
    }

    /** Ktoś zwykle pisze „na pulpicie”: po dwóch literach ma to w pasku, a po „na” od razu. */
    @Test
    fun nawykiWPasku() {
        kontekst()
        fun wpisz(s: String) { type(s); kursor(t().length); ms(200) }
        field(zwykle)
        wpisz("mam to na pu")
        assertTrue(pasek().first.toString(), pasek().first.first() != "pulpicie")
        val p = pack.pole("pairs") as UserPairs
        repeat(30) { p.learn("na", "pulpicie"); p.learn("mam", "to") }
        field(zwykle)
        wpisz("mam to na pu")
        assertTrue(pasek().first.toString(), pasek().first.first() == "pulpicie")
        field(zwykle)
        wpisz("mam to na ")
        assertEquals("pulpicie", pasek().first.first())
        ustawienie(Settings.LEARN_PAIRS, false)
        field(zwykle)
        wpisz("mam to na pu")
        assertTrue("wyłączone", pasek().first.first() != "pulpicie")
        ustawienie(Settings.LEARN_PAIRS, true)
    }

    /** Słowo dopisane przez użytkownika da się też przeciągnąć, a po jego wyłączeniu już nie. */
    @Test
    fun nauczoneSlowoGestem() {
        kontekst()
        repeat(3) { (s.pole("user") as UserWords).learn("grzdylek") }
        field(zwykle)
        gest("grzdylek")
        assertEquals("grzdylek", t())
        gest("jest")
        assertEquals("grzdylek jest", t())
        ustawienie(Settings.LEARNING, false)
        field(zwykle)
        gest("grzdylek")
        assertTrue(t(), t() != "grzdylek")
        ustawienie(Settings.LEARNING, true)
    }

    private fun gest(slowo: String) {
        val keys = HashMap<Char, Pt>()
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (l, o) ->
            l.forEachIndexed { i, c -> keys[c] = Pt(108f * (i + o + 0.5f), 163f * (r + 0.5f)) }
        }
        if (slowo.length > 1) return s.onSwipe(Swipe.resample(Swipe.idealPath(slowo, keys)!!, 60), keys, 108f, false)
        type(" $slowo ")
    }

    /** Ekran „Dlaczego nie poprawiło?” pokazuje prawdziwy powód, a haseł nie zapisuje. */
    @Test
    fun powodBrakuPoprawki() {
        kontekst()
        ustawienie(Settings.MODEL, false)
        Reasons.clear()
        fun powod() = Reasons.last.firstOrNull()?.reason
        field(zwykle)
        type("Nie pisnąłem hestem więc nie poprawiło ")
        assertEquals("Nie pisnąłem gestem więc nie poprawiło ", t())
        type("pisałem hestem ")
        assertEquals(Reason.FIXED, powod())
        repeat(2) { s.onBackspace(false); s.onSpace() }
        assertEquals(Reason.KEPT, powod())
        ustawienie(Settings.AUTO_CORRECT, false)
        field(zwykle)
        type("pisałem hestem ")
        assertEquals(Reason.OFF, powod())
        ustawienie(Settings.AUTO_CORRECT, true)
        Reasons.clear()
        field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        type("hestem ")
        assertEquals(emptyList<Any>(), Reasons.last)
    }

    /** Zgłoszone z telefonu: „hestem” stuknięte raz w pasku nie poprawiało się już nigdzie. */
    @Test
    fun razStuknietaLiterowka() {
        kontekst()
        val u = s.pole("user") as UserWords
        ustawienie(Settings.LEARNING, true)
        repeat(21) { u.learn("hestem") }   // tak zapisywały wersje do 1.2.2
        field(zwykle)
        type("Nie wpisałem hestem wpisałem gestem więc nie poprawiło ")
        assertEquals("Nie wpisałem gestem wpisałem gestem więc nie poprawiło ", t())
        // Zapamiętane na stałe: poprawka czeka w pasku, a jej wybranie oducza literówki.
        repeat(20) { u.learn("hestem") }
        field(zwykle)
        type("nie pisałem hestem ")
        assertEquals("nie pisałem hestem ", t())
        field(zwykle, text = "nie pisałem hestem")
        assertEquals(listOf("hestem", "gestem"), pasek().first.take(2))
        s.onSuggestion("gestem")
        assertEquals("nie pisałem gestem ", t())
        assertEquals(0, u.count("hestem"))
    }

    /** Zgłoszone z telefonu: miało być „gestem”, a zostawało „hestem”. O słowie decyduje zdanie. */
    @Test
    fun poCofnieciuNastepneSlowo() {
        kontekst()
        field(zwykle)
        type("nie pisałem hestem ")
        assertEquals("nie pisałem gestem ", t())
        s.onBackspace(false)
        assertEquals("nie pisałem hestem", t())
        s.onSpace()
        assertEquals("nie pisałem jestem ", t())
        // Drugie cofnięcie: to słowo naprawdę ma tak zostać.
        s.onBackspace(false)
        s.onSpace()
        assertEquals("nie pisałem hestem ", t())
        // W pasku obie możliwości od razu.
        field(zwykle, text = "nie pisałem hestem")
        assertEquals(listOf("gestem", "jestem") to "hestem", pasek())
        for ((a, b) in listOf("już nie hestem" to "już nie jestem", "jednym hestem" to "jednym gestem")) { field(zwykle); type("$a "); assertEquals("$b ", t()) }
        // Cudze nazwy po jednym cofnięciu zostają, jak dotąd.
        assertEquals(false, dict.isClearSlip("nivertype"))
    }

    @Test
    fun gramatykaWCalejKlawiaturze() {
        kontekst()
        for ((typed, good) in listOf(
            "idę do szkoła " to "idę do szkoły ",
            "tak na prawdę " to "tak naprawdę ",
            "mam np jakiś " to "mam np. jakiś ",
            "mam np. jakiś " to "mam np. jakiś ",
            "to jest jest dobre " to "to jest dobre ",
            "po za tym " to "poza tym ",
            "widać ze nie działa " to "widać, że nie działa ",
        )) {
            field(zwykle)
            type(typed)
            assertEquals(good, t().replaceFirstChar { it.lowercase() })
        }
        field(zwykle)
        type("idę do szkoła ")
        s.onBackspace(false)
        assertEquals("backspace cofa poprawkę", "idę do szkoła", t().replaceFirstChar { it.lowercase() })
    }

    @Test
    fun sklejoneSlowoTrzymaWielkaLitere() {
        kontekst()
        type("Po za tym ")
        assertEquals("Poza tym ", t())
    }

    @Test
    fun zgloszenieMaPoczatekZdania() {
        kontekst()
        Reasons.clear()
        field(zwykle)
        type("Było dobrze. Dziś bez skrajnycj ")
        val r = Reasons.last.first()
        assertEquals("Dziś bez skrajnycj, skrajnych", "${r.before}${r.word}, ${r.now}")
        type("i idę do szkoła ")
        val p = Reasons.last.first()
        assertEquals("Dziś bez skrajnych i idę do szkoła, do szkoły", "${p.before}${p.word}, ${p.now}")
        Reasons.clear()
    }

    /** Model języka: poprawia dopiero po następnym słowie, a backspace go cofa. */
    @Test
    fun modelJezyka() {
        kontekst()
        ustawienie(Settings.MODEL, false)
        field(zwykle)
        type("brakuje seny poprawić ")
        assertEquals("brakuje seny poprawić ", t())
        ustawienie(Settings.MODEL, true)
        czekajAz("model") { pack.pole("model") != null }
        field(zwykle)
        type("nie kige ")
        assertEquals("nie kige ", t())
        type("tego ")
        assertEquals("nie mogę tego ", t())
        s.onBackspace(false)
        assertEquals("nie kige tego", t())
        type(" zmienić ")
        assertEquals("nie kige tego zmienić ", t())
        // Reguły odmiany mają pierwszeństwo, a pojedyncze litery i hasła zostają.
        for ((wpisane, jest) in listOf("angielskim i polskim jest " to "angielskim i polskim jest ", "polecenie v przekaże " to "polecenie v przekaże ")) {
            field(zwykle)
            type(wpisane)
            assertEquals(jest, t())
        }
        field(haslo)
        type("nie kige tego ")
        assertEquals("nie kige tego ", t())
        ustawienie(Settings.MODEL, false)
        field(zwykle)
        type("nie kige tego ")
        assertEquals("nie kige tego ", t())
    }

    /** Podpowiedź do wcześniejszego słowa: sama nic nie zmienia, stuknięcie poprawia, backspace cofa. */
    @Test
    fun podpowiedzDoZdania() {
        kontekst()
        fun hint() = s.pole("hint") as app.nivert.keyboard.SentenceHint?
        ustawienie(Settings.MODEL, true)
        czekajAz("model") { pack.pole("model") != null }
        field(zwykle)
        type("a nie chce żeby ")
        kursor(t().length)
        czekajAz("podpowiedź") { hint() != null }
        assertEquals("chce → chcę", hint()!!.let { "${it.word} → ${it.better}" })
        assertEquals("a nie chce, żeby ", t())
        assertEquals("chce" to "chcę", view.pole("hint"))
        s.onSentenceHint()
        assertEquals(null, view.pole("hint"))
        assertEquals("a nie chcę, żeby ", t())
        s.onBackspace(false)
        assertEquals("a nie chce, żeby ", t())
        // Cofnięta już nie wraca.
        type("to ")
        kursor(t().length)
        ms(300)
        Thread.sleep(300)
        ms(300)
        assertEquals(null, hint())
        ustawienie(Settings.MODEL, false)
    }

    /** Zlepione słowa, z których drugie jest rzadsze. „Nie” i przyimki mogą być początkiem jednego słowa. */
    @Test
    fun zlepioneSlowa() {
        for ((wpisane, jest) in listOf("takwkladaj" to "tak wkładaj", "alenfo" to "ale to", "niezachodzący" to "niezachodzący", "przedpremierowa" to "przedpremierowa")) {
            field(zwykle)
            type("$wpisane ")
            assertEquals("$jest ", t())
        }
    }

    /** Pasek adresu i wyszukiwarka: słowa tylko do stuknięcia. */
    @Test
    fun pasekAdresu() {
        kontekst()
        val T = InputType.TYPE_CLASS_TEXT
        val N = InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val u = s.pole("user") as UserWords
        for (typ in listOf(
            T or InputType.TYPE_TEXT_VARIATION_URI,
            T or N or InputType.TYPE_TEXT_VARIATION_URI,
            T or N or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
        )) {
            field(typ, text = "pogoda zrobikem")
            assertTrue("${pasek().first}", "zrobiłem" in pasek().first)
            type(" ")
            assertEquals("pogoda zrobikem ", t())
            field(typ)
            type("sprawdz")
            s.onSuggestion("sprawdź")
            assertEquals("sprawdź ", t())
            type(".")
            assertEquals("sprawdź.", t())
            type("pl")
            assertEquals("sprawdź.pl", t())
            field(typ, text = "pogoda www.zrobikem")
            assertTrue("adres: ${pasek().first}", pasek().first.isEmpty())
            field(typ)
            type("wiem ze ")
            assertEquals("wiem ze ", t())
        }
        ustawienie(Settings.LEARNING, true)
        repeat(3) {
            field(T or InputType.TYPE_TEXT_VARIATION_URI)
            type("nivertomat ")
        }
        assertEquals(0, u.count("nivertomat"))
        for (typ in listOf(haslo, hasloWww, T or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, T or N)) {
            field(typ, text = "zrobikem")
            assertTrue("bez podpowiedzi", pasek().first.isEmpty())
        }
    }

    /** Ten sam napis, a o poprawce decyduje, z której strony klawisza trafił palec. */
    @Test
    fun miejsceDotyku() {
        kontekst()
        view.uloz()
        fun klawisz(c: Char) = (view.pole("keys") as List<*>).map { it as Key }.first { if (c == ' ') it.type == KeyType.SPACE else it.label.equals(c.toString(), true) }
        fun stuk(c: Char, dx: Float = 0f, dy: Float = 0f) = klawisz(c).let { view.stuknij(it.cx + dx * (it.cellR - it.cellL), it.cy + dy * (it.cellB - it.cellT)); ms(80) }
        fun wynik(dx: Float, dy: Float): String {
            field(zwykle, text = "widzę ")
            stuk('o'); stuk('n', dx, dy); stuk('u')
            assertEquals("widzę onu", t())
            stuk(' ')
            return t()
        }
        assertEquals("widzę obu ", wynik(-0.45f, 0f))
        assertTrue("prawa strona to nie „b”", wynik(0.45f, 0f) != "widzę obu ")
        val d = view.touches
        field(haslo)
        assertEquals("po zmianie pola nic nie zostaje", null, d.of("onu"))
    }

    /** Z modelem na pasku są słowa pasujące do zdania, a następne tylko z listy bez wulgaryzmów. */
    @Test
    fun modelNaPasku() {
        kontekst()
        ustawienie(Settings.MODEL, true)
        czekajAz("model") { pack.pole("model") != null }
        for ((z, w) in listOf("muszę jutro iść do le" to "lekarza", "poproszę szklankę wo" to "wody", "zadzwonię do ciebie wie" to "wieczorem")) {
            field(zwykle, text = z)
            assertTrue("$z ${pasek().first}", w in pasek().first)
        }
        val wolno = (pack.pole("next") as NextWords).all()
        assertTrue(wolno.size > 3000)
        for (z in listOf("nie wiem czy ", "jutro pojedziemy nad ", "co ty ")) {
            field(zwykle, text = z)
            assertEquals(3, pasek().first.size)
            assertTrue("$z ${pasek().first}", pasek().first.drop(1).all { (it as String).lowercase() in wolno })
        }
    }
}
