package app.nivert.keyboard.ekran

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.nivert.keyboard.Changes
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.ota.Asset
import app.nivert.keyboard.ota.Ota
import app.nivert.keyboard.ota.OtaActivity
import app.nivert.keyboard.ui.Tokens

/** Aktualizacje: ekran, harmonogram i bezpieczniki. */
@RunWith(RobolectricTestRunner::class)
class OtaScreenTest {
    /** Ekran, na którym właśnie znaleziono wersję 0.32, a zainstalowana jest [mam]. */
    private fun znaleziona(mam: Long): OtaActivity {
        val zmiany = Changes.parse("# 0.32 (32)\n- Lista zmian przed instalacją\n- Jeden przycisk na górze\n# 0.31 (31)\n- Nowe słowa\n# 0.30 (30)\n- Przejścia")
        return otworz<OtaActivity>().apply {
            val plik = Asset(1, "nivertype-32.apk", 32, 9_400_000)
            ustaw("found", Ota.Update(plik, Changes.between(zmiany, mam, 32)))
            wywolaj("build")
        }
    }

    @Test
    fun nowaWersja() {
        val a = znaleziona(30)
        assertTrue("TAKŻE Z WERSJI 0.31" in a.teksty())
        a.zapisz("ota_ciemny")
    }

    @Test
    @Config(qualifiers = JASNY)
    fun jasny() {
        val a = znaleziona(31)
        a.zapisz("ota_jasny")
        assertFalse(Tokens.dark)
        assertFalse(a.teksty().any { it.startsWith("TAKŻE") })
    }

    @Test
    fun czekaAktualizacja() {
        assertFalse(Ota.waiting(app))
        File(app.noBackupFilesDir, "nowa_wersja.txt").writeText("99")
        assertTrue(Ota.waiting(app))
        val a = otworz<SetupActivity>()
        assertTrue("Dostępna aktualizacja" in a.teksty() && "Aktualizuj" in a.teksty())
        a.zapisz("ota_czeka")
        File(app.noBackupFilesDir, "nowa_wersja.txt").delete()
        a.wywolaj("onResume")
        assertFalse("Aktualizuj" in a.teksty())
        val b = otworz<OtaActivity>()
        assertTrue("Sprawdź aktualizacje" in b.teksty())
        b.zapisz("ota_sprawdz")
    }

    @Test
    fun harmonogram() {
        val js = app.getSystemService(JobScheduler::class.java)
        val cn = ComponentName(app, "app.nivert.keyboard.ota.OtaJob")
        js.schedule(
            JobInfo.Builder(7001, cn).setPeriodic(6 * 3600_000L).setRequiresDeviceIdle(true).build()
        )
        Ota.schedule(app, true)
        val j = js.getPendingJob(7001)!!
        assertEquals(20 * 60_000L, j.intervalMillis)
        assertFalse(j.isRequireDeviceIdle)
        Ota.schedule(app, false)
        assertNull(js.getPendingJob(7001))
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
