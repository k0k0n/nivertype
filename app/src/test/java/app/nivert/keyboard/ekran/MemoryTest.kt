package app.nivert.keyboard.ekran

import android.content.ComponentCallbacks2
import android.view.inputmethod.InputMethodSubtype
import app.nivert.keyboard.DataFiles
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.Lang
import app.nivert.keyboard.RecentEmoji
import app.nivert.keyboard.Settings
import app.nivert.keyboard.UserPairs
import app.nivert.keyboard.UserWords
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** Start, zwalnianie pamięci i język z systemowej listy klawiatur. */
@RunWith(RobolectricTestRunner::class)
class MemoryTest : ServiceCase() {
    private fun plik(n: String) = File(app.noBackupFilesDir, n)
    private fun KeyboardService.wczytuje() = (pole("loading") as Set<*>).isNotEmpty()

    @Test
    fun plikNieKasujePierwszychSlow() {
        plik("slowa_uzytkownika.txt").writeText("krzemulec\t3\nzbedne\t4")
        plik(Settings.PINS_FILE).writeText("stary tekst")
        val c = Robolectric.buildService(KeyboardService::class.java)
        val k = c.get()
        // Bardzo wolny dysk: odczyt rusza dopiero po [dysk].
        val dysk = CountDownLatch(1)
        (k.pole("disk") as ExecutorService).execute { dysk.await() }
        c.create()
        val u = k.pole("user") as UserWords
        assertTrue("plik jeszcze nie doszedł", k.wczytuje())
        u.learn("krzemulec")
        u.learn("nowiutki")
        u.forget("zbedne")
        // Zapis przed wczytaniem nie może zostawić w pliku samych nowych słów.
        k.onFinishInput()
        dysk.countDown()
        czekajAz("pliki") { !k.wczytuje() && (k.pole("clips") as app.nivert.keyboard.Clips).items.isNotEmpty() }
        assertEquals(listOf(4, 1, 0), listOf("krzemulec", "nowiutki", "zbedne").map(u::count))
        assertEquals(listOf("stary tekst"), (k.pole("clips") as app.nivert.keyboard.Clips).items.map { it.text })
        k.onFinishInput()
        czekajAz("zapis") { plik("slowa_uzytkownika.txt").readText().lines().toSet() == setOf("krzemulec\t4", "nowiutki\t1") }
        k.onDestroy()
    }

    @Test
    fun kopiaTuzPoStarcie() {
        val slowa = plik("slowa_uzytkownika.txt")
        val pary = plik(Lang.PL.learnedPairs)
        slowa.writeText("krzemulec\t3")
        pary.writeText("idę\tspać\t2\n")
        val c = Robolectric.buildService(KeyboardService::class.java)
        val k = c.get()
        val dysk = CountDownLatch(1)
        (k.pole("disk") as ExecutorService).execute { dysk.await() }
        c.create()
        val u = k.pole("user") as UserWords
        val p = k.pole("pack")!!.pole("pairs") as UserPairs
        u.learn("nowiutki")
        p.learn("do", "jutra")
        // Kopia wchodzi, gdy startowy odczyt jeszcze czeka na dysk.
        slowa.writeText("krzemulec\t3\nklawisz\t5")
        pary.writeText("idę\tspać\t4\n")
        Settings.prefs(app).edit().putLong(Settings.RESTORED, 1).commit()
        ShadowLooper.idleMainLooper()
        dysk.countDown()
        czekajAz("kopia") { !k.wczytuje() && u.count("klawisz") == 5 && p.count("idę", "spać") == 4 }
        assertTrue("ta sama lista", u === k.pole("user") && p === k.pole("pack")!!.pole("pairs"))
        assertEquals(listOf(3, 1, 1), listOf(u.count("krzemulec"), u.count("nowiutki"), p.count("do", "jutra")))
        k.onFinishInput()
        czekajAz("zapis") { "nowiutki" in slowa.readText() && "klawisz\t5" in slowa.readText() && "jutra" in pary.readText() }
        k.onDestroy()
    }

    /** Kopia zapisana w tle, a klawiatura jeszcze o niej nie wie i właśnie coś zapisuje. */
    @Test
    fun zapisNieNadpisujeKopii() {
        val slowa = plik("slowa_uzytkownika.txt")
        val przypiete = plik(Settings.PINS_FILE)
        val u = s.pole("user") as UserWords
        val clips = s.pole("clips") as app.nivert.keyboard.Clips
        czekajAz("start") { !s.wczytuje() }
        u.learn("nowiutki")
        DataFiles.restore {
            DataFiles.write(slowa, "klawisz\t5")
            DataFiles.write(przypiete, "z kopii")
        }
        s.onFinishInput()
        clips.loadPins("świeżo przypięte")
        s.wywolaj("savePins")
        chwila()
        assertEquals("klawisz\t5", slowa.readText())
        assertEquals("z kopii", przypiete.readText())
        Settings.prefs(app).edit().putLong(Settings.RESTORED, 7).commit()
        czekajAz("kopia") { !s.wczytuje() && u.count("klawisz") == 5 && clips.items.size == 2 }
        assertEquals(1, u.count("nowiutki"))
        s.onFinishInput()
        czekajAz("zapis") { "nowiutki" in slowa.readText() && "klawisz\t5" in slowa.readText() && przypiete.readText() == "świeżo przypięte\nz kopii" }
    }

    /** Usługa i ustawienia piszą naraz: w pliku jest zawsze jedna cała wersja. */
    @Test
    fun dwaWatkiNiePsujaPliku() {
        val f = plik("wyscig.txt")
        val wersje = listOf("a", "b").map { it.repeat(20_000) }
        val bledy = java.util.concurrent.atomic.AtomicInteger()
        wersje.map { w ->
            kotlin.concurrent.thread {
                repeat(200) { if (runCatching { DataFiles.write(f, w) }.isFailure || f.readText() !in wersje) bledy.incrementAndGet() }
            }
        }.forEach { it.join() }
        assertEquals(0, bledy.get())
    }

    @Test
    fun wyczyszczoneNieWracaZKopii() {
        plik("slowa_uzytkownika.txt").writeText("klawisz\t5")
        val dysk = CountDownLatch(1)
        (s.pole("disk") as ExecutorService).execute { dysk.await() }
        Settings.prefs(app).edit().putLong(Settings.RESTORED, 2).commit()
        ShadowLooper.idleMainLooper()
        // erase() kasuje plik od razu, więc odtwarzamy go: tak wygląda odczyt, który zdążył tuż przed czyszczeniem.
        Settings.prefs(app).edit().putLong(Settings.CLEAR_WORDS, 3).commit()
        ShadowLooper.idleMainLooper()
        plik("slowa_uzytkownika.txt").writeText("klawisz\t5")
        dysk.countDown()
        chwila()
        assertEquals(0, (s.pole("user") as UserWords).count("klawisz"))
    }

    @Test
    fun wczytaneDokladaDoNowych() {
        val p = UserPairs()
        p.expect()
        p.learn("dzień", "dobry")
        p.forget("nie", "to")
        p.restore(UserPairs.parse("dzień\tdobry\t2\nnie\tto\t5\ndo\tjutra\t1"))
        assertEquals(listOf(3, 0, 1), listOf(p.count("dzień", "dobry"), p.count("nie", "to"), p.count("do", "jutra")))
        assertEquals(2, p.size)
        val e = RecentEmoji()
        e.use("🙂")
        e.restore(RecentEmoji.parse("🎉\n🙂\n❤️"))
        assertEquals(listOf("🙂", "🎉", "❤️"), e.items)
    }

    @Test
    fun emojiWracaPoZwolnieniuPamieci() {
        czekajAz("emoji") { ShadowLooper.idleMainLooper(); s.pole("emojiSearch") != null }
        s.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertNull(s.pole("emojiSearch"))
        assertNull(view.pole("finder"))
        view.wywolaj("openEmoji")
        czekajAz("emoji drugi raz") { ShadowLooper.idleMainLooper(); view.pole("finder") != null }
    }

    @Test
    fun jezykiZnikajaDopieroPrzyBrakuPamieci() {
        jezyki("pl,en")
        ustawienie(Settings.LANG, "en")
        czekajAz("angielski") { ShadowLooper.idleMainLooper(); pack.pole("fixer") != null && !s.wczytuje() }
        val packs = s.pole("packs") as Map<*, *>
        assertEquals(setOf(Lang.PL, Lang.EN), packs.keys)
        s.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals("oba włączone zostają", setOf(Lang.PL, Lang.EN), packs.keys)
        s.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(setOf(Lang.EN), packs.keys)
        ustawienie(Settings.LANG, "pl")
        czekajAz("polski wraca") { ShadowLooper.idleMainLooper(); pack.pole("fixer") != null }
    }

    @Test
    fun jezykZSystemu() {
        fun podtyp(t: String) = InputMethodSubtype.InputMethodSubtypeBuilder().setLanguageTag(t).setSubtypeMode("keyboard").build()
        fun wybierz(t: String) { s.wywolaj("onCurrentInputMethodSubtypeChanged", podtyp(t)); ShadowLooper.idleMainLooper() }
        wybierz("pl")
        wybierz("en")
        assertEquals("angielski jest wyłączony", Lang.PL, pack.pole("lang"))
        jezyki("pl,en")
        wybierz("pl")
        wybierz("en")
        assertEquals(Lang.EN, pack.pole("lang"))
        // Nakładki producentów podają tag z krajem albo tylko stary zapis.
        wybierz("pl-PL")
        assertEquals(Lang.PL, pack.pole("lang"))
        @Suppress("DEPRECATION")
        val stary = InputMethodSubtype.InputMethodSubtypeBuilder().setSubtypeLocale("en_US").setSubtypeMode("keyboard").build()
        assertEquals("", stary.languageTag)
        s.wywolaj("onCurrentInputMethodSubtypeChanged", stary)
        ShadowLooper.idleMainLooper()
        assertEquals(Lang.EN, pack.pole("lang"))
        // Spacja ma pierwszeństwo, a powtórzony sygnał niczego nie cofa.
        s.onLanguage(1)
        ShadowLooper.idleMainLooper()
        assertEquals(Lang.PL, pack.pole("lang"))
        s.wywolaj("onCurrentInputMethodSubtypeChanged", stary)
        ShadowLooper.idleMainLooper()
        assertEquals(Lang.PL, pack.pole("lang"))
        assertFalse(s.pole("base") == Lang.EN)
    }
}
