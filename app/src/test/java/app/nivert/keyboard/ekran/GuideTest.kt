package app.nivert.keyboard.ekran

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.view.View
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import app.nivert.keyboard.Guide
import app.nivert.keyboard.GuideActivity
import app.nivert.keyboard.GuideStep
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.LessonActivity
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.SetupPage
import app.nivert.keyboard.t

/** Przewodnik: kiedy się pokazuje, jak się po nim chodzi i czy mówi prawdę o telefonie. */
@RunWith(RobolectricTestRunner::class)
class GuideTest {
    private fun guide(from: GuideStep? = null) =
        otworz<GuideActivity>(Intent().apply { if (from != null) putExtra(GuideActivity.EXTRA_STEP, from.name) })

    private fun GuideActivity.widac() = widoki().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }

    private fun GuideActivity.stoi(vararg napisy: String) {
        ms(1000)
        uloz()
        val w = widac()
        for (n in napisy) assertTrue("Brakuje „$n” w $w", n in w)
    }

    private fun installedAt(first: Long, last: Long) {
        Shadows.shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            firstInstallTime = first
            lastUpdateTime = last
        }
    }

    private fun next() = Shadows.shadowOf(app).nextStartedActivity

    @Test
    fun poSwiezejInstalacjiPrzewodnikOtwieraSieSam() {
        installedAt(1000, 1000)
        otworz<SetupActivity>()
        val i = next()
        assertEquals(GuideActivity::class.java.name, i.component!!.className)
        assertEquals(GuideStep.WELCOME.name, i.getStringExtra(GuideActivity.EXTRA_STEP))
    }

    @Test
    fun poAktualizacjiNicNieWyskakuje() {
        installedAt(1000, 2000)
        otworz<SetupActivity>()
        assertNull(next())
        assertNull(Guide.pending(app))
    }

    @Test
    fun przerwanyPrzewodnikWracaNaTenSamKrok() {
        installedAt(1000, 1000)
        val a = guide(GuideStep.WELCOME)
        a.kliknij(t(R.string.guide_start))
        a.kliknij(t(R.string.guide_later))
        assertEquals(GuideStep.SELECT, Guide.pending(app))
        installedAt(1000, 2000)   // nawet po aktualizacji w połowie drogi
        assertEquals(GuideStep.SELECT, Guide.pending(app))
        installedAt(1000, 1000)
        otworz<SetupActivity>()
        assertEquals(GuideStep.SELECT.name, next().getStringExtra(GuideActivity.EXTRA_STEP))
    }

    @Test
    fun calaDrogaDoKonca() {
        installedAt(1000, 1000)
        val a = guide()
        val obrazy = mutableListOf<android.graphics.Bitmap>()
        fun zdjecie() {
            ms(1500)
            a.uloz()
            obrazy += a.window.decorView.obraz()
        }
        a.stoi(t(R.string.guide_welcome_title), t(R.string.guide_start), t(R.string.guide_skip_all))
        zdjecie()
        a.kliknij(t(R.string.guide_start))
        a.stoi("Krok 1 z 3", t(R.string.off_3), t(R.string.turn_on_the_keyboard), t(R.string.guide_later))
        zdjecie()
        a.kliknij(t(R.string.guide_later))
        a.stoi("Krok 2 z 3", t(R.string.guide_enable_first), t(R.string.turn_on_the_keyboard))
        zdjecie()
        a.kliknij(t(R.string.guide_later))
        a.stoi("Krok 3 z 3", t(R.string.guide_custom_title), SetupPage.VOICE.title)
        zdjecie()
        a.kliknij(t(R.string.guide_next))
        a.stoi(t(R.string.guide_done_title), t(R.string.guide_nivert), t(R.string.guide_practice), t(R.string.done))
        zdjecie()
        obrazy.plansza("przewodnik", 3)
        assertFalse(a.isFinishing)
        a.kliknij(t(R.string.done))
        assertTrue(a.isFinishing)
        assertNull(Guide.pending(app))
    }

    @Test
    fun wsteczCofaOKrokAZPowitaniaZamyka() {
        val a = guide(GuideStep.CUSTOMIZE)
        a.wstecz()
        a.stoi(t(R.string.guide_select_title))
        a.wstecz()
        a.wstecz()
        a.stoi(t(R.string.guide_welcome_title))
        assertFalse(a.isFinishing)
        a.wstecz()
        assertTrue(a.isFinishing)
    }

    @Test
    fun pominKonczy() {
        installedAt(1000, 1000)
        val a = guide(GuideStep.ENABLE)
        a.kliknij(t(R.string.guide_skip))
        assertTrue(a.isFinishing)
        assertNull(Guide.pending(app))
    }

    @Test
    fun wlaczonaIWybranaMajaPtaszki() {
        val id = ComponentName(app, KeyboardService::class.java).flattenToShortString()
        val a = guide(GuideStep.ENABLE)
        a.stoi(t(R.string.off_3))
        Shadows.shadowOf(app.getSystemService(InputMethodManager::class.java)).setEnabledInputMethodInfoList(
            listOf(InputMethodInfo(app.packageName, KeyboardService::class.java.name, "Nivertype", null)),
        )
        a.onWindowFocusChanged(true)
        a.stoi(t(R.string.on_3), t(R.string.guide_next))
        a.kliknij(t(R.string.guide_next))
        a.stoi(t(R.string.select_the_keyboard), t(R.string.guide_later))
        AndroidSettings.Secure.putString(app.contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD, id)
        a.onWindowFocusChanged(true)
        a.stoi(t(R.string.selected), t(R.string.guide_next))
        a.kliknij(t(R.string.guide_next))
        a.stoi(t(R.string.guide_custom_title))
    }

    @Test
    fun koniecPrzewodnikaProwadziDoNauki() {
        installedAt(1000, 1000)
        val a = guide(GuideStep.DONE)
        a.kliknij(t(R.string.guide_practice))
        assertEquals(LessonActivity::class.java.name, next().component!!.className)
        assertTrue(a.isFinishing)
        assertNull(Guide.pending(app))
    }

    @Test
    fun zUstawienIzPowrotem() {
        Guide.done(app)
        val a = otworz<SetupActivity>()
        assertNull("skończony przewodnik nie wraca sam", next())
        a.kliknij(SetupPage.GUIDE.title)
        val i = next()
        assertEquals(GuideActivity::class.java.name, i.component!!.className)
        assertEquals(GuideStep.WELCOME.name, i.getStringExtra(GuideActivity.EXTRA_STEP))
        // Przewodnik otwarty z Ustawień, porzucony w połowie, sam już nie wraca.
        val b = guide(GuideStep.WELCOME)
        b.kliknij(t(R.string.guide_start))
        assertNull(Guide.pending(app))
    }

    @Test
    fun kartaOtwieraUstawienieAWsteczWracaDoPrzewodnika() {
        val g = guide(GuideStep.CUSTOMIZE)
        g.kliknij(SetupPage.LOOK.title)
        val i = next()
        assertEquals(SetupPage.LOOK.name, i.getStringExtra(SetupActivity.EXTRA_PAGE))
        val a = otworz<SetupActivity>(i)
        assertTrue(SetupPage.LOOK.title in a.teksty())
        a.wstecz()
        assertTrue(a.isFinishing)
        // Zła nazwa z zewnątrz otwiera zwykłe Ustawienia.
        val zle = Robolectric.buildActivity(SetupActivity::class.java, Intent().putExtra(SetupActivity.EXTRA_PAGE, "NIC")).setup().get()
        zle.uloz()
        assertTrue(t(R.string.settings) in zle.teksty())
    }
}
