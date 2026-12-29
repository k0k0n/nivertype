package app.nivert.keyboard.ekran

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import app.nivert.keyboard.Reason
import app.nivert.keyboard.Reasons
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.Lang
import app.nivert.keyboard.Learned
import app.nivert.keyboard.SetupPage
import app.nivert.keyboard.ui.SwitchRow
import app.nivert.keyboard.ui.Tokens

/** Ustawienia: podstrony, szukajka, przejścia, motywy i zgoda na zrzuty. */
@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    private fun start() = otworz<SetupActivity>()

    /** Przewijana część strony. */
    private fun sc(a: Activity) = a.widoki().filterIsInstance<ScrollView>().first()

    @Test
    fun coNowego() {
        val wersja = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        val a = otworz<SetupActivity>(Intent().putExtra(SetupActivity.EXTRA_NEWS, true))
        assertTrue(a.teksty().toString(), "WERSJA $wersja · ZAINSTALOWANA" in a.teksty())
        a.zapisz("ustawienia_co_nowego")
        a.wstecz()
        ms(1000)
        assertTrue(a.isFinishing)
    }

    @Test
    fun wszystkiePodstrony() {
        val a = start()
        a.zapisz("ustawienia_lista")
        val root = a.teksty()
        for (p in SetupPage.values()) {
            // Aktualizacje, przewodnik i nauka to osobne ekrany.
            if (p in setOf(SetupPage.UPDATES, SetupPage.NEWS, SetupPage.SETUP, SetupPage.GUIDE, SetupPage.LESSON)) continue
            a.kliknij(p.title)
            ms(600)
            a.uloz()
            a.zapisz("ustawienia_${p.name.lowercase()}")
            assertTrue(
                p.title,
                p.title in a.teksty() &&
                    "Gotowe" !in
                        a.widoki()
                            .filter { it.isShown }
                            .filterIsInstance<TextView>()
                            .map { it.text.toString() },
            )
            val labels =
                sc(a)
                    .wszystkie()
                    .filterIsInstance<SwitchRow>()
                    .map {
                        ((it.parent as ViewGroup).getChildAt(0) as ViewGroup).getChildAt(0)
                            as TextView
                    }
                    .map { it.text.toString() }
            for (l in labels) assertTrue(
                "szukanie: $l -> ${SetupPage.search(l)}",
                SetupPage.search(l).contains(p),
            )
            a.wstecz()
            ms(600)
            a.uloz()
            assertEquals(root, a.teksty())
        }
    }

    /** Zgłoszone z telefonu: widać liczbę nauczonych słów, ale nie da się w nią wejść. */
    @Test
    fun nauczoneSlowa() {
        val plik = java.io.File(app.noBackupFilesDir, "slowa_uzytkownika.txt")
        val pary = java.io.File(app.noBackupFilesDir, Lang.PL.learnedPairs)
        plik.writeText((listOf("hestem\t20", "żabka\t1", "nivert\t9") + (1..150).map { "x" + "abcdefghij"[it / 100] + "abcdefghij"[it / 10 % 10] + "abcdefghij"[it % 10] + "\t2" }).joinToString("\n"))
        pary.writeText("dzień\tdobry\t3\n")
        val zapomniane = mutableListOf<String>()
        Learned.onForgetWord = { zapomniane += it }
        val a = start()
        a.kliknij("Nauczone słowa"); ms(600); a.uloz()
        assertTrue("153" in a.teksty())
        a.kliknij("Zapamiętane słowa"); ms(600); a.uloz()
        a.zapisz("ustawienia_nauczone_slowa")
        assertTrue("hestem" in a.teksty() && "żabka" !in a.teksty())
        a.kliknij("Pokaż więcej (53)"); a.uloz()
        assertTrue("żabka" in a.teksty() && "Użyte raz, jeszcze się nie podpowiada" in a.teksty())
        a.pierwszePole().setText("hes"); a.uloz()
        assertTrue("hestem" in a.teksty() && "nivert" !in a.teksty())
        a.kliknij("hestem"); ms(600); a.uloz()
        assertTrue("Usunąć „hestem”?" in a.teksty())
        a.kliknij("Usuń"); ms(600); a.uloz()
        assertTrue("Brak wyników dla „hes”" in a.teksty())
        assertEquals(listOf("hestem"), zapomniane)
        assertTrue(plik.readText().let { "hestem" !in it && "nivert\t9" in it })
        a.wstecz(); ms(600); a.uloz()
        assertTrue("152" in a.teksty())
        a.kliknij("Zapamiętane pary"); ms(600); a.uloz()
        a.kliknij("dzień dobry"); ms(600); a.uloz()
        a.kliknij("Usuń"); ms(600); a.uloz()
        assertTrue("Na razie nic tu nie ma." in a.teksty())
        assertEquals("", pary.readText())
        Learned.onForgetWord = null
        plik.delete(); pary.delete()
    }

    /** Zła poprawka: stuknięcie słowa, poprawienie zdania, lista i udostępnienie. */
    @Test
    fun zgloszenia() {
        val plik = java.io.File(app.noBackupFilesDir, "zgloszenia.txt")
        plik.delete()
        Reasons.clear()
        Reasons.add("coli", "woli", Reason.FIXED, "zostawił mnie bez ")
        val a = start()
        a.kliknij(SetupPage.SUGGEST.title); ms(600); a.uloz()
        a.kliknij("coli → woli"); ms(600); a.uloz()
        a.zapisz("ustawienia_zgloszenie")
        val pola = a.widoki().filterIsInstance<android.widget.EditText>()
        assertEquals(listOf("zostawił mnie bez coli", "zostawił mnie bez coli"), pola.map { it.text.toString() })
        a.kliknij("Zapisz"); ms(600); a.uloz()
        assertEquals("zostawił mnie bez coli\tzostawił mnie bez woli\tzostawił mnie bez coli\n", plik.readText())
        assertTrue("zostawił mnie bez woli" in a.teksty() && "Powinno być: zostawił mnie bez coli" in a.teksty())
        a.zapisz("ustawienia_zgloszenia")
        a.kliknij("Udostępnij listę")
        val send = Shadows.shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertTrue(send.getStringExtra(Intent.EXTRA_TEXT)!!.endsWith("zostawił mnie bez coli | zostawił mnie bez woli | zostawił mnie bez coli"))
        a.kliknij("Dodaj zgłoszenie"); ms(600); a.uloz()
        assertEquals("", a.pierwszePole().text.toString())
        a.kliknij("Zapisz"); ms(600); a.uloz()
        assertTrue("Nie ma czego zgłosić" in a.teksty())
        a.kliknij("OK"); ms(600)
        a.wstecz(); ms(600); a.uloz()
        assertTrue("Reasons.clear nie kasuje zgłoszeń", plik.exists())
        plik.delete()
        Reasons.clear()
    }

    @Test
    fun szukajka() {
        val a = start()
        val e = a.pierwszePole()
        e.setText("wysok")
        a.uloz()
        assertTrue("Wygląd, dźwięk i wibracje" in a.teksty() && "Emoji" !in a.teksty())
        a.zapisz("ustawienia_szukajka")
        assertTrue(e.isAttachedToWindow)
        a.kliknij("Wygląd, dźwięk i wibracje")
        ms(600)
        a.wstecz()
        ms(600)
        assertEquals("wysok", a.pierwszePole().text.toString())
        a.wstecz()
        a.uloz()
        assertTrue("Emoji" in a.teksty())
        assertFalse(a.isFinishing)
        a.pierwszePole().setText("zzz")
        assertTrue("Brak wyników dla „zzz”" in a.teksty())
    }

    @Test
    fun ruch() {
        val a = start()
        animacje(true)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        assertFalse(a.pierwszePole().isFocused)
        val s = sc(a)
        val pager = s.parent as ViewGroup
        s.scrollTo(0, 700)
        val y = s.scrollY
        assertTrue(y > 0)
        a.zapisz("ustawienia_ruch_0")
        a.kliknij("Kopia danych")
        klatki(80)
        a.zapisz("ustawienia_ruch_1")
        assertTrue(s.translationX > 0)
        klatki(500)
        a.uloz()
        assertEquals(0f, s.translationX, 0.01f)
        assertEquals(1, pager.childCount)
        assertEquals(0, s.scrollY)
        fun ev(t: Long, act: Int, x: Float, yy: Float) =
            MotionEvent.obtain(0, t, act, x, yy, 0).let {
                pager.dispatchTouchEvent(it)
                it.recycle()
            }
        // krótki ruch: strona wraca na miejsce
        ev(0, MotionEvent.ACTION_DOWN, 100f, 900f)
        for (i in 1..10) ev(i * 40L, MotionEvent.ACTION_MOVE, 100f + i * 20, 900f)
        assertTrue(s.translationX > 0)
        ev(900, MotionEvent.ACTION_MOVE, 300f, 900f)
        ev(1000, MotionEvent.ACTION_UP, 300f, 900f)
        klatki(400)
        assertEquals(0f, s.translationX, 0.01f)
        assertTrue("Wybierz plik" in a.teksty())
        assertEquals(1, pager.childCount)
        // pionowy ruch przewija, nie cofa
        ev(0, MotionEvent.ACTION_DOWN, 100f, 900f)
        for (i in 1..10) ev(i * 16L, MotionEvent.ACTION_MOVE, 100f + i * 10, 900f - i * 40)
        ev(200, MotionEvent.ACTION_UP, 200f, 500f)
        klatki(300)
        assertTrue("Wybierz plik" in a.teksty())
        s.scrollTo(0, 0)
        ev(0, MotionEvent.ACTION_DOWN, 100f, 900f)
        for (i in 1..10) ev(i * 16L, MotionEvent.ACTION_MOVE, 100f + i * 60, 900f)
        a.zapisz("ustawienia_ruch_2")
        ev(170, MotionEvent.ACTION_UP, 700f, 900f)
        klatki(400)
        a.uloz()
        assertTrue("Nauczone słowa" in a.teksty() && "Wybierz plik" !in a.teksty())
        assertEquals(0f, s.translationX, 0.01f)
        assertEquals(1, pager.childCount)
        assertEquals(y, s.scrollY)
        a.zapisz("ustawienia_ruch_3")
        // szybkie podwójne przejście nie zostawia obrazów
        a.kliknij("Klawisze obok spacji")
        klatki(30)
        a.kliknij("Po lewej")
        klatki(30)
        a.wstecz()
        klatki(30)
        a.wstecz()
        klatki(600)
        a.uloz()
        assertEquals(1, pager.childCount)
        assertEquals(0f, s.translationX, 0.01f)
        assertTrue("Emoji" in a.teksty() && !a.isFinishing)
        assertEquals(y, s.scrollY)
    }

    @Test
    @Config(qualifiers = JASNY)
    fun jasny() {
        val a = start()
        assertFalse(Tokens.dark)
        a.zapisz("ustawienia_jasny_lista")
        for (p in listOf(SetupPage.SUGGEST, SetupPage.LOOK, SetupPage.CLIPBOARD)) {
            a.kliknij(p.title)
            ms(600)
            a.uloz()
            a.zapisz("ustawienia_jasny_${p.name.lowercase()}")
            if (p == SetupPage.CLIPBOARD) {
                a.kliknij("Pokazuj zrzuty w schowku")
                ms(600)
                a.zapisz("ustawienia_jasny_arkusz")
                break
            }
            a.wstecz()
            ms(600)
            a.uloz()
        }
    }

    /** Zmiana motywu przy otwartych ustawieniach: ta sama strona, nowe kolory. */
    @Test
    fun zmianaMotywu() {
        val k = Robolectric.buildActivity(SetupActivity::class.java).setup()
        val a = k.get()
        a.uloz()
        assertTrue(Tokens.dark)
        a.kliknij(SetupPage.LOOK.title)
        ms(600)
        val b = Bundle()
        k.saveInstanceState(b).pause().stop().destroy()
        RuntimeEnvironment.setQualifiers("+notnight")
        val n =
            Robolectric.buildActivity(SetupActivity::class.java)
                .create(b)
                .start()
                .resume()
                .visible()
                .get()
        n.uloz()
        assertFalse(Tokens.dark)
        assertTrue(SetupPage.LOOK.title in n.teksty())
    }

    /** Kolory, które leżą na sobie, muszą być czytelne w obu motywach. */
    @Test
    fun kontrast() {
        fun lum(c: Int): Double {
            fun f(x: Int) =
                (x / 255.0).let {
                    if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4)
                }
            return 0.2126 * f(Color.red(c)) + 0.7152 * f(Color.green(c)) + 0.0722 * f(Color.blue(c))
        }
        fun na(c: Int, t: Int): Int {
            val a = Color.alpha(c) / 255.0
            fun m(x: Int, y: Int) = (x * a + y * (1 - a)).toInt()
            return Color.rgb(
                m(Color.red(c), Color.red(t)),
                m(Color.green(c), Color.green(t)),
                m(Color.blue(c), Color.blue(t)),
            )
        }
        fun k(c: Int, t: Int): Double {
            val x = lum(na(c, t))
            val y = lum(t)
            return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        }
        for (d in listOf(true, false)) {
            Tokens.use(d)
            val r =
                mapOf(
                    "tekst" to k(Tokens.TEXT, Tokens.GROUP_FILL),
                    "drugi" to k(Tokens.SECONDARY, Tokens.GROUP_FILL),
                    "stopka" to k(Tokens.HEADER, Tokens.BACKGROUND),
                    "akcent" to k(Tokens.ACCENT, Tokens.GROUP_FILL),
                    "usun" to k(Tokens.DANGER, Tokens.GROUP_FILL),
                    "przycisk" to k(Tokens.TEXT, Tokens.FILL),
                    "niebieski" to k(Tokens.ON_ACCENT, Tokens.ACCENT),
                )
            assertTrue(r.toString(), r.values.all { it > 3 })
        }
    }

    /** Karta ze schowka: ustawienia od razu proszą o folder, a potem mówią, co w nim jest. */
    @Test
    fun prosbaOZrzuty() {
        val a =
            otworz<SetupActivity>(
                Intent(app, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_SHOTS, true)
            )
        a.uloz()
        assertTrue("Wskaż folder ze zrzutami" in a.teksty() && "Pasek i schowek" in a.teksty())
        a.kliknij("Otwórz")
        val i = Shadows.shadowOf(a).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, i.intent.action)
        Robolectric.buildContentProvider(FakeFolder::class.java).create(FakeFolder.AUTHORITY)
        val folder = "primary:Pictures/Screenshots"
        val tree = DocumentsContract.buildTreeDocumentUri(FakeFolder.AUTHORITY, folder)
        fun wybrano() {
            Shadows.shadowOf(a).receiveResult(i.intent, Activity.RESULT_OK, Intent().setData(tree))
            chwila()
            ms(600)
            a.uloz()
        }
        FakeFolder.czysty()
        wybrano()
        assertTrue(a.teksty().toString(), "Nie widzę tu zrzutów" in a.teksty())
        a.zapisz("ustawienia_zrzuty_pusto")
        a.kliknij("Anuluj")
        ms(600)
        val t = System.currentTimeMillis()
        FakeFolder.pliki =
            mapOf(
                folder to
                    listOf(
                        listOf("primary:a", "a.png", "image/png", t - 1000, 9L),
                        listOf("primary:b", "b.png", "image/png", t - 9_000_000, 9L),
                    )
            )
        wybrano()
        a.zapisz("ustawienia_zrzuty_sa")
        assertTrue(
            a.teksty().toString(),
            "Zrzuty włączone" in a.teksty() &&
                "2 (nowe: 1)" in a.teksty() &&
                "Screenshots" in a.teksty(),
        )
    }
}
