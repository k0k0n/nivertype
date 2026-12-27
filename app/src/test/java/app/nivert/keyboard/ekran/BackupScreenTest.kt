package app.nivert.keyboard.ekran

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.EditText
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.Clips
import app.nivert.keyboard.Guide
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.UserWords

/** Kopia danych od zapisu do wczytania na „nowym telefonie”. */
@RunWith(RobolectricTestRunner::class)
class BackupScreenTest {
    private lateinit var a: SetupActivity
    private val uri = Uri.parse("content://pliki/kopia")
    private val zapisane = ByteArrayOutputStream()

    private fun plik(n: String) = File(app.noBackupFilesDir, n)

    private fun gotowa() = File(app.cacheDir, "kopia.nivertype")

    private fun hasla(vararg h: String) =
        a.widoki().filterIsInstance<EditText>().zip(h).forEach { (pole, x) -> pole.setText(x) }

    /** Szyfrowanie trwa w tle, więc na odpowiedź trzeba poczekać. */
    private fun napis(n: String) = czekajAz(n) { n in a.teksty() }

    private fun zamknij() {
        a.kliknij("OK")
        ms(1000)
    }

    /** O co ekran poprosił system (gdzie zapisać albo skąd wczytać plik). */
    private fun prosba(): Intent {
        czekajAz("okno wyboru pliku") {
            Shadows.shadowOf(a).peekNextStartedActivityForResult() != null
        }
        return Shadows.shadowOf(a).nextStartedActivityForResult.intent
    }

    private fun odpowiedz(i: Intent, wynik: Int) {
        val dane = if (wynik == Activity.RESULT_OK) Intent().setData(uri) else null
        Shadows.shadowOf(a).receiveResult(i, wynik, dane)
        ShadowLooper.idleMainLooper()
    }

    private fun wczytaj(haslo: String) {
        hasla(haslo)
        a.kliknij("Wczytaj")
    }

    @Test
    fun kopia() {
        val dane =
            mapOf(
                "slowa_uzytkownika.txt" to "klawisz\t5",
                "skroty.txt" to "zw\tzaraz wracam",
                "przypiete.txt" to "Długa 5\\nKraków",
                "pary_uzytkownika.txt" to "idę\tspać\t4\n",
            )
        dane.forEach { (n, t) -> plik(n).writeText(t) }
        val r = Shadows.shadowOf(app.contentResolver)
        r.registerOutputStream(uri, zapisane)
        r.registerInputStreamSupplier(uri) { zapisane.toByteArray().inputStream() }
        val usluga = Robolectric.buildService(KeyboardService::class.java).create().get()
        Guide.done(app)   // inaczej pierwszym otwartym ekranem byłby przewodnik
        a = otworz()
        a.kliknij("Kopia danych")

        // Złe hasła
        hasla("krótkie", "krótkie")
        a.kliknij("Zapisz do pliku")
        napis("Za krótkie hasło")
        zamknij()
        hasla("dobre hasło", "dobre haslo")
        a.kliknij("Zapisz do pliku")
        napis("Hasła są różne")
        zamknij()

        // Zapis
        hasla("dobre hasło", "dobre hasło")
        a.kliknij("Zapisz do pliku")
        val zapis = prosba()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, zapis.action)
        val nazwa = zapis.getStringExtra(Intent.EXTRA_TITLE)!!
        assertTrue(nazwa, Regex("kopia-\\d{4}-\\d\\d-\\d\\d\\.nivertype").matches(nazwa))
        odpowiedz(zapis, Activity.RESULT_OK)
        napis("Kopia zapisana")
        assertFalse(gotowa().exists())
        a.zapisz("kopia_zapisana")
        zamknij()

        // „Nowy telefon”: złe hasło niczego nie zmienia, dobre dołącza dane do tych, które są
        dane.keys.forEach { plik(it).delete() }
        plik("przypiete.txt").writeText("inny")
        a.kliknij("Wybierz plik")
        val odczyt = prosba()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, odczyt.action)
        odpowiedz(odczyt, Activity.RESULT_OK)
        wczytaj("złe hasło")
        napis("Nie da się odczytać kopii")
        assertFalse(plik("skroty.txt").exists())
        zamknij()
        wczytaj("dobre hasło")
        napis("Doszło: słowa 1, pary 1, skróty 1, przypięte teksty 1.")
        a.zapisz("kopia_wczytana")
        assertEquals("inny\nDługa 5\\nKraków", plik("przypiete.txt").readText())
        assertEquals("zw\tzaraz wracam", plik("skroty.txt").readText())
        // Działająca klawiatura wczytuje je sama, bez restartu.
        czekajAz("kopia w klawiaturze") {
            (usluga.pole("clips") as Clips).items.size == 2 && (usluga.pole("user") as UserWords).count("klawisz") == 5
        }
        assertEquals(
            listOf("inny", "Długa 5\nKraków"),
            (usluga.pole("clips") as Clips).items.map { it.text },
        )
        assertEquals(5, (usluga.pole("user") as UserWords).count("klawisz"))
        zamknij()

        // Anulowany zapis nie zostawia pliku
        hasla("dobre hasło", "dobre hasło")
        a.kliknij("Zapisz do pliku")
        val anulowany = prosba()
        assertTrue(gotowa().exists())
        odpowiedz(anulowany, Activity.RESULT_CANCELED)
        assertFalse(gotowa().exists())

        // Obcy plik
        zapisane.reset()
        zapisane.write(ByteArray(300))
        a.kliknij("Wybierz plik")
        odpowiedz(prosba(), Activity.RESULT_OK)
        wczytaj("cokolwiek")
        napis("To nie jest kopia Nivertype")
        a.onBackPressed()
        assertTrue("Wybierz plik" in a.teksty())
        a.onBackPressed()
        assertTrue("Kopia danych" in a.teksty())
    }
}
