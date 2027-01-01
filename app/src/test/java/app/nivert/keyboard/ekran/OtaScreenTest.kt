package app.nivert.keyboard.ekran

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInstaller
import android.view.View
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.Changes
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.ota.Asset
import app.nivert.keyboard.R
import app.nivert.keyboard.ota.InstallReceiver
import app.nivert.keyboard.ota.Ota
import app.nivert.keyboard.ota.OtaActivity
import app.nivert.keyboard.ota.Stage
import app.nivert.keyboard.ota.UpdateState
import app.nivert.keyboard.ota.Updates
import app.nivert.keyboard.ui.Tokens

/** Aktualizacje: ekran, harmonogram i bezpieczniki. */
@RunWith(RobolectricTestRunner::class)
class OtaScreenTest {
    private val plik = Asset(1, "nivertype-32.apk", 32, 9_400_000)

    private fun wydanie(mam: Long): Ota.Update {
        val zmiany = Changes.parse("# 0.32 (32)\n- Lista zmian przed instalacją\n- Jeden przycisk na górze\n# 0.31 (31)\n- Nowe słowa\n# 0.30 (30)\n- Przejścia")
        return Ota.Update(plik, Changes.between(zmiany, mam, 32))
    }

    private fun stan(s: UpdateState) {
        Updates.set(s)
        ShadowLooper.idleMainLooper()
    }

    /** Ekran aktualizacji z kartą na podanym etapie, a zainstalowana jest wersja [mam]. */
    private fun karta(etap: Stage, mam: Long = 30, postep: Float = 0f, dopisek: String = ""): OtaActivity {
        stan(UpdateState(Stage.AVAILABLE, wydanie(mam)))
        val a = otworz<OtaActivity>(Intent().putExtra(OtaActivity.EXTRA_CHECK, true))
        stan(Updates.state.to(etap, postep, dopisek))
        klatki(900)
        a.uloz()
        return a
    }

    @After
    fun posprzataj() = stan(UpdateState(Stage.IDLE))

    @Test
    fun nowaWersja() {
        val a = karta(Stage.AVAILABLE)
        val t = a.teksty()
        assertTrue("$t", "Nivertype 0.32" in t && "Nowa wersja • 9,0 MB" in t)
        // Jeden przycisk, a pod kartą zmiany ze wszystkich pominiętych wersji.
        assertEquals("$t", 1, t.count { it == "Aktualizuj" || it.startsWith("Zaktualizuj") })
        assertTrue("$t", "Lista zmian przed instalacją" in t && "Nowe słowa" in t && "Przejścia" !in t)
        assertTrue("$t", "CO NOWEGO W 0.32" in t)
        assertTrue("$t", "Sprawdzaj w tle" in t && "Co nowego" in t && "Zgłoś błąd" in t && "Kod źródłowy i licencja" in t)
        a.zapisz("ota_ciemny")
    }

    @Test
    fun zgodyWidacTylkoGdyBrakuje() {
        val a = karta(Stage.AVAILABLE)
        assertTrue("Zezwól na instalowanie aktualizacji" in a.teksty())
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        a.wywolaj("onResume")
        assertFalse("Zezwól na instalowanie aktualizacji" in a.teksty())
        assertTrue("Aktualizuj" in a.teksty())
    }

    @Test
    @Config(qualifiers = JASNY)
    fun jasny() {
        val a = karta(Stage.AVAILABLE, mam = 31)
        a.zapisz("ota_jasny")
        assertFalse(Tokens.dark)
        stan(Updates.state.to(Stage.DOWNLOADING, 0.62f))
        klatki(1000)
        a.zapisz("ota_jasny_pobieranie")
    }

    @Test
    fun pobieranie() {
        val a = karta(Stage.DOWNLOADING, postep = 0.42f)
        val t = a.teksty()
        assertTrue("$t", "Pobieram 42%" in t && "3,8 MB z 9,0 MB" in t)
        a.zapisz("ota_pobieranie")
        a.kliknij("Anuluj")
        ShadowLooper.idleMainLooper()
        assertEquals(Stage.AVAILABLE, Updates.state.stage)
        assertTrue("Aktualizuj" in a.teksty())
    }

    /** Połączenie zerwane tuż po „Anuluj” nie zmienia już ekranu na „Nie udało się”. */
    @Test
    fun bladPoAnulowaniuMilczy() {
        stan(UpdateState(Stage.AVAILABLE, wydanie(30)))
        Updates.load(Ota(app) { Updates.cancel(); throw java.io.IOException("zerwane") })
        assertEquals(Stage.AVAILABLE, Updates.state.stage)
        Updates.load(Ota(app) { throw java.io.IOException("zerwane") })
        assertEquals("bez anulowania błąd ma być widać", Stage.ERROR, Updates.state.stage)
    }

    @Test
    fun instalacja() {
        val a = karta(Stage.INSTALLING)
        a.zapisz("ota_instalacja")
        Updates.notInstalled("Instalacja przerwana. Możesz spróbować jeszcze raz.")
        klatki(600)
        assertTrue("Zainstaluj" in a.teksty() && a.teksty().any { it.startsWith("Instalacja przerwana") })
        a.zapisz("ota_przerwana")
        val b = karta(Stage.ERROR, dopisek = "Brak połączenia z internetem")
        assertTrue("${b.teksty()}", "Ponów" in b.teksty() && "Brak połączenia z internetem" in b.teksty())
        b.zapisz("ota_blad")
        stan(UpdateState(Stage.LATEST))
        assertTrue("Masz najnowszą wersję" in b.teksty() && "Sprawdź aktualizacje" in b.teksty())
    }

    /** Światło rysuje się tylko w ruchu: nie między błyskami, nie w tle i nie po przerwaniu. */
    @Test
    fun swiatloStoiGdyNicSieNieDzieje() {
        // Bez tego Robolectric kończy każdą animację w jednej klatce.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val a = karta(Stage.DOWNLOADING, postep = 0.42f)
        val s = a.pole("card")!!.pole("light") as View
        fun blyska(n: Long): Boolean { var ruch = false; repeat((n / 16).toInt()) { ms(16); val x = s.pole("sweep") as Float; if (x > 0f && x < 1f) ruch = true }; return ruch }
        assertEquals(0.42f, s.pole("level") as Float, 0.001f)
        assertTrue(blyska(2100))
        while (s.pole("sweep") as Float != 1f) ms(16)
        ms(32)
        assertFalse("przerwa", blyska(700))
        assertTrue("wraca co 2 sekundy", blyska(400))
        s.onVisibilityAggregated(false)
        assertFalse("w tle", blyska(4000))
        s.onVisibilityAggregated(true)
        assertTrue(blyska(100))
        stan(Updates.state.to(Stage.INSTALLING))
        klatki(900)
        assertEquals(1f, s.pole("level") as Float, 0.001f)
        Updates.notInstalled("Przerwane")
        klatki(400)
        assertEquals(0f, s.pole("level") as Float, 0f)
        assertFalse("po przerwaniu", blyska(3000))
    }

    /** Zaproszenie w Ustawieniach samo odjeżdża, a palcem w górę od razu. */
    @Test
    fun samsungPodpowiadaBlokade() {
        val hint = app.getString(R.string.samsung_auto_blocker)
        fun wynik(status: Int): List<String> {
            val a = karta(Stage.INSTALLING)
            InstallReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, status))
            klatki(600)
            if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) a.zapisz("ota_samsung")
            return a.teksty()
        }
        assertTrue("inny telefon", wynik(PackageInstaller.STATUS_FAILURE_ABORTED).none { hint in it })
        org.robolectric.shadows.ShadowBuild.setManufacturer("samsung")
        assertTrue(wynik(PackageInstaller.STATUS_FAILURE_ABORTED).any { hint in it })
        assertTrue(wynik(PackageInstaller.STATUS_FAILURE_BLOCKED).any { hint in it })
        assertTrue("brak miejsca", wynik(PackageInstaller.STATUS_FAILURE_STORAGE).none { hint in it })
    }

    @Test
    fun zaproszenieZnika() {
        File(app.noBackupFilesDir, "nowa_wersja.txt").writeText("999")
        val a = otworz<SetupActivity>()
        klatki(1800)
        a.uloz()
        val w = a.pole("popup") as View
        // Pod pigułką ekran dalej reaguje.
        assertFalse(w.dispatchTouchEvent(android.view.MotionEvent.obtain(0, 0, DOWN, 540f, w.height + 200f, 0)))
        klatki(11_000)
        assertNull(a.pole("popup"))
        val b = otworz<SetupActivity>()
        klatki(1800)
        b.uloz()
        val p = b.pole("popup") as View
        p.dotyk(DOWN, 400f, 90f)
        for (i in 1..6) { p.dotyk(MOVE, 400f, 90f - 160f * i / 6); ms(10) }
        p.dotyk(UP, 400f, -70f)
        klatki(500)
        assertNull(b.pole("popup"))
    }

    /** Po aktualizacji jest cicho: ani powiadomienia, ani listy zmian zamiast ustawień. */
    @Test
    fun poAktualizacjiCisza() {
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        InstallReceiver.newVersion(app, "0.32", ready = true, size = 100)
        InstallReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS))
        assertEquals(0, nm.size())
        @Suppress("DEPRECATION")
        val info = shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName)
        info.firstInstallTime = 1000
        info.lastUpdateTime = 2000
        val t = otworz<SetupActivity>().teksty()
        assertFalse("$t", t.any { it.contains("ZAINSTALOWAN", ignoreCase = true) })
        assertTrue("$t", "Nivertype" in t)
    }

    /** Stuknięcie w powiadomienie od razu aktualizuje, a „Co nowego?” tylko pokazuje listę. */
    @Test
    fun powiadomienieAktualizujeAlboPokazujeZmiany() {
        stan(UpdateState(Stage.AVAILABLE, wydanie(30)))
        val a = otworz<OtaActivity>(Intent().putExtra(OtaActivity.EXTRA_CHECK, true))
        assertEquals("samo patrzenie nic nie pobiera", Stage.AVAILABLE, Updates.state.stage)
        assertTrue("Lista zmian przed instalacją" in a.teksty())
        Updates.start(app)
        assertEquals(Stage.DOWNLOADING, Updates.state.stage)
        Updates.cancel()
    }

    @Test
    fun plikCzekaTylkoCaly() {
        val o = Ota(app)
        val f = File(app.noBackupFilesDir, "ota/nivertype-7.apk").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(10)) }
        assertNull(o.downloaded(Asset(1, f.name, 7, 11)))
        assertEquals(f, o.downloaded(Asset(1, f.name, 7, 10)))
        // Coś, co nie jest naszą klawiaturą, nie dojdzie do instalacji i znika.
        assertTrue(runCatching { o.checked(Asset(1, f.name, 7, 10)) }.isFailure)
        assertFalse(f.exists())
    }

    @Test
    fun powiadomienie() {
        InstallReceiver.newVersion(app, "0.32", ready = false, size = 9_400_000)
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        assertEquals("Dotknij, żeby pobrać i zainstalować (9,0 MB)", nm.allNotifications[0].extras.getString("android.text"))
        InstallReceiver.newVersion(app, "0.32", ready = true, size = 9_400_000)
        assertEquals(1, nm.allNotifications.size)
        val n = nm.allNotifications[0]
        assertEquals("Pobrana. Dotknij, żeby zainstalować", n.extras.getString("android.text"))
        assertTrue(shadowOf(n.contentIntent).savedIntent.getBooleanExtra(OtaActivity.EXTRA_RUN, false))
        assertEquals(listOf("Co nowego?"), n.actions.map { it.title.toString() })
        val co = shadowOf(n.actions[0].actionIntent).savedIntent
        assertTrue(co.getBooleanExtra(OtaActivity.EXTRA_CHECK, false) && !co.getBooleanExtra(OtaActivity.EXTRA_RUN, false))
        assertEquals(NotificationManager.IMPORTANCE_HIGH, app.getSystemService(NotificationManager::class.java).getNotificationChannel("aktualizacje_2").importance)
    }

    @Test
    fun czekaAktualizacja() {
        assertFalse(Ota.waiting(app))
        File(app.noBackupFilesDir, "nowa_wersja.txt").writeText("999")
        assertTrue(Ota.waiting(app))
        val a = otworz<SetupActivity>()
        klatki(1800)
        assertTrue("Dostępna aktualizacja" in a.teksty() && "Zobacz" in a.teksty())
        a.zapisz("ota_czeka")
        a.kliknij("Zobacz")
        val dalej = shadowOf(a).nextStartedActivity
        assertTrue(dalej.getBooleanExtra(OtaActivity.EXTRA_CHECK, false))
        klatki(500)
        File(app.noBackupFilesDir, "nowa_wersja.txt").delete()
        a.wywolaj("onResume")
        assertFalse("Zobacz" in a.teksty())
        val b = otworz<OtaActivity>()
        assertTrue("Sprawdź aktualizacje" in b.teksty())
        b.zapisz("ota_sprawdz")
    }

    @Test
    fun harmonogram() {
        val js = app.getSystemService(JobScheduler::class.java)
        val cn = ComponentName(app, "app.nivert.keyboard.ota.OtaJob")
        js.schedule(
            JobInfo.Builder(7001, cn).setPeriodic(15 * 60_000L).build()
        )
        Ota.schedule(app)
        val j = js.getPendingJob(7001)!!
        assertEquals("zadanie ze starej wersji zastąpione", 6 * 3600_000L, j.intervalMillis)
        assertFalse(j.isRequireDeviceIdle)
        assertEquals("po błędzie szybciej", 30 * 60_000L, j.initialBackoffMillis)
        Ota.lookAgain(app, wifi = true)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, js.getPendingJob(Ota.FOUND_JOB)!!.networkType)
        Ota.lookAgain(app, wifi = false)
        assertEquals("zgaszony ekran nie wymaga sieci", JobInfo.NETWORK_TYPE_NONE, js.getPendingJob(Ota.FOUND_JOB)!!.networkType)
        Ota.setChecksAlone(app, false)
        assertNull(js.getPendingJob(7001))
        assertNull(js.getPendingJob(Ota.FOUND_JOB))
        // Otwarcie ustawień nie włącza tego z powrotem.
        otworz<SetupActivity>()
        assertNull(js.getPendingJob(7001))
        Ota.setChecksAlone(app, true)
        assertTrue(js.getPendingJob(7001) != null)
    }

    /** GitHub na niby: zna znacznik „jeden” i liczy, ile razy wysłał całość. */
    private inner class GitHub {
        val pytania = ArrayList<String?>()
        var kod = 0
        var wersja = 999
        var rozlaczone = 0
        val ota = Ota(app) { adres ->
            object : java.net.HttpURLConnection(java.net.URL(adres)) {
                private val znak get() = getRequestProperty("If-None-Match")
                private var zapytano = false
                private var zamkniete = false
                override fun getResponseCode(): Int {
                    if (!zapytano) { zapytano = true; pytania += znak }
                    return if (kod != 0) kod else if (znak == "\"$wersja\"") 304 else 200
                }
                // Jak na telefonie: po rozłączeniu nagłówków już nie ma.
                override fun getHeaderField(n: String?) = if (n == "ETag" && !zamkniete) "\"$wersja\"" else null
                override fun getInputStream() =
                    """{"tag_name":"v9.0-b$wersja","body":"# 9.0 ($wersja)\n- Nowe","assets":[{"id":5,"name":"Nivertype.apk","size":100}]}""".byteInputStream()
                override fun connect() {}
                override fun disconnect() { if (!zamkniete) rozlaczone++; zamkniete = true }
                override fun usingProxy() = false
            }
        }
    }

    @Test
    fun bezZmianNiePobieraDrugiRaz() {
        val g = GitHub()
        assertNull("nic jeszcze nie wiemy", g.ota.known())
        assertEquals(999L, g.ota.check()!!.asset.code)
        val drugi = g.ota.check()!!
        assertEquals(listOf(null, "\"999\""), g.pytania)
        assertEquals("9.0", drugi.version)
        assertEquals("nivertype-999.apk", g.ota.known()!!.asset.name)
        assertEquals("bez pytania", 2, g.pytania.size)
        g.wersja = 1000
        assertEquals("nowe wydanie", 1000L, g.ota.check()!!.asset.code)
        // Błąd nie psuje tego, co już wiemy.
        g.kod = 403
        assertTrue(runCatching { g.ota.check() }.isFailure)
        assertEquals(1000L, g.ota.known()!!.asset.code)
        assertEquals("każde połączenie zamknięte, też po błędzie", g.pytania.size, g.rozlaczone)
        g.kod = 0
        // Po aktualizacji ta sama odpowiedź 304 znaczy już „masz najnowszą”.
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).longVersionCode = 1000
        assertNull(g.ota.check())
        assertFalse(Ota.waiting(app))
    }

    /** Pobieranie zamyka każde połączenie, jakkolwiek by się skończyło. */
    @Test
    fun pobieranieZamykaPolaczenia() {
        val plik = Asset(5, "nivertype-999.apk", 999, 100)
        val serwer = "https://release-assets.githubusercontent.com/plik"
        fun pobierz(pierwsza: Int, cel: String? = null, bajty: Int = 100, zerwane: Boolean = false, druga: Int = 200): Triple<Result<File>, Int, Int> {
            var otwarte = 0
            var zamkniete = 0
            val ota = Ota(app) { adres ->
                otwarte++
                val pierwsze = otwarte == 1
                object : java.net.HttpURLConnection(java.net.URL(adres)) {
                    private var koniec = false
                    override fun getResponseCode() = if (pierwsze) pierwsza else druga
                    override fun getHeaderField(n: String?) = if (n == "Location" && !koniec) cel else null
                    override fun getInputStream(): java.io.InputStream =
                        if (zerwane) object : java.io.InputStream() { override fun read(): Int = throw java.io.IOException("zerwane") }
                        else ByteArray(bajty).inputStream()
                    override fun connect() {}
                    override fun disconnect() { if (!koniec) zamkniete++; koniec = true }
                    override fun usingProxy() = false
                }
            }
            return Triple(runCatching { ota.download(plik) }, otwarte, zamkniete)
        }
        fun sprawdz(opis: String, w: Triple<Result<File>, Int, Int>, udane: Boolean, polaczen: Int) {
            assertEquals(opis, udane, w.first.isSuccess)
            assertEquals(opis, polaczen to polaczen, w.second to w.third)
        }
        sprawdz("wprost", pobierz(200), true, 1)
        sprawdz("przekierowanie", pobierz(302, serwer), true, 2)
        sprawdz("bez adresu", pobierz(302), false, 1)
        sprawdz("obcy adres", pobierz(302, "https://example.com/plik"), false, 1)
        sprawdz("błąd", pobierz(500), false, 1)
        sprawdz("błąd serwera plików", pobierz(302, serwer, druga = 403), false, 2)
        sprawdz("za krótki", pobierz(200, bajty = 60), false, 1)
        sprawdz("zerwane", pobierz(302, serwer, zerwane = true), false, 2)
    }

    /** Kilka przekierowań po kolei, także względnych, i każdy adres sprawdzony. */
    @Test
    fun lancuchPrzekierowan() {
        val a = "https://objects.githubusercontent.com/jeden"
        val koniec = "https://release-assets.githubusercontent.com/plik"
        fun idz(vararg cele: String): Pair<Boolean, List<String>> {
            val adresy = ArrayList<String>()
            val ota = Ota(app) { adres ->
                val cel = cele.getOrNull(adresy.size)
                adresy += adres
                object : java.net.HttpURLConnection(java.net.URL(adres)) {
                    override fun getResponseCode() = if (cel != null) 302 else 200
                    override fun getHeaderField(n: String?) = if (n == "Location") cel else null
                    override fun getInputStream() = ByteArray(100).inputStream()
                    override fun connect() {}
                    override fun disconnect() {}
                    override fun usingProxy() = false
                }
            }
            val udane = runCatching { ota.download(Asset(5, "nivertype-999.apk", 999, 100)) }.isSuccess
            return udane to adresy.drop(1)
        }
        assertEquals(true to listOf(a, "https://objects.githubusercontent.com/dwa", koniec), idz(a, "/dwa", koniec))
        assertEquals("obcy adres w środku", false to listOf(a), idz(a, "https://example.com/plik", koniec))
        assertEquals("bez szyfrowania", false to listOf(a), idz(a, "http://objects.githubusercontent.com/plik"))
        val (udane, adresy) = idz(*Array(20) { a })
        assertFalse(udane)
        assertEquals("bez końca", 5, adresy.size)
    }

    /** Okno instalacji się nie otworzyło: zostaje powiadomienie. */
    @Test
    fun zablokowaneOknoZostawiaPowiadomienie() {
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        val pytanie = Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            .putExtra(InstallReceiver.EXTRA_VERSION, 999L).putExtra(Intent.EXTRA_INTENT, Intent("potwierdz"))
        karta(Stage.INSTALLING)
        assertTrue(OtaActivity.visible)
        InstallReceiver().onReceive(app, pytanie)
        assertEquals("okno wystarcza", 0, nm.size())
        InstallReceiver().onReceive(object : android.content.ContextWrapper(app) {
            override fun startActivity(i: Intent) = throw SecurityException()
        }, pytanie)
        assertEquals(1, nm.size())
        assertEquals("potwierdz", shadowOf(nm.allNotifications[0].contentIntent).savedIntent.action)
    }

    @Test
    fun brakEkranuSystemuNieZamykaAplikacji() {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        val a = karta(Stage.AVAILABLE)
        shadowOf(app).checkActivities(true)
        a.kliknij("Zezwól na instalowanie aktualizacji")
        assertEquals(app.getString(R.string.could_not_open_this_screen), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    /** W poziomie aparat jest z boku: treść i przyciski zostają obok niego. */
    @Test
    @Config(qualifiers = POZIOMO)
    fun wPoziomieObokAparatu() {
        val a = karta(Stage.AVAILABLE)
        val okno = a.window.decorView
        okno.uloz(2340, 1080)
        fun zAparatem(lewo: Int): Int {
            okno.dispatchApplyWindowInsets(
                android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.displayCutout(), android.graphics.Insets.of(lewo, 0, 0, 0)).build(),
            )
            okno.uloz(2340, 1080)
            val gdzie = IntArray(2)
            okno.wszystkie().first { it.contentDescription == app.getString(R.string.back) }.getLocationInWindow(gdzie)
            return gdzie[0]
        }
        val bez = zAparatem(0)
        assertEquals(bez + 120, zAparatem(120))
    }

    @Test
    fun uszkodzonaOdpowiedzPytaOCalosc() {
        File(app.noBackupFilesDir, "ostatnie_wydanie.txt").writeText("\"999\"\n{")
        val g = GitHub()
        assertEquals(999L, g.ota.check()!!.asset.code)
        assertEquals(listOf<String?>(null), g.pytania)
    }

    @Test
    fun bezpieczniki() {
        val o = Ota(app)
        val t = 1_800_000_000_000L
        assertTrue(o.mayReportError(t))
        assertFalse(o.mayReportError(t + 20 * 60_000))
        assertTrue(o.mayReportError(t + 25 * 3600_000L))
        o.attempted = 5
        assertEquals(5L, Ota(app).attempted)
    }
}
