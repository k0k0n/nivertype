package app.nivert.keyboard.ekran

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.graphics.Insets
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import app.nivert.keyboard.Learned
import app.nivert.keyboard.Hand
import app.nivert.keyboard.KeyboardFrame
import app.nivert.keyboard.Page
import app.nivert.keyboard.Prefs
import app.nivert.keyboard.Settings
import app.nivert.keyboard.Tool
import app.nivert.keyboard.UserWords

/** Usługa: ikony w pasku, hasła, dyktowanie, zapis plików i pasek nawigacji. */
@RunWith(RobolectricTestRunner::class)
class ServiceTest : ServiceCase() {
    @Test
    fun bezIkonWHasle() {
        val v = view
        field(haslo)
        assertEquals(emptyList<Tool>(), v.pole("tools"))
        field(zwykle)
        assertEquals(Tool.idle, v.pole("tools"))
    }

    /** Aplikacja, która ignoruje wybrane prośby: menu, setSelection, Ctrl. */
    private fun oporna(text: String, menu: Boolean, sel: Boolean, keys: Boolean) {
        field(zwykle, text = text)
        val ic = s.pole("mStartedInputConnection") as InputConnection
        s.ustaw(
            "mStartedInputConnection",
            object : InputConnectionWrapper(ic, true) {
                override fun performContextMenuAction(id: Int) =
                    if (menu) super.performContextMenuAction(id) else true

                override fun setSelection(a: Int, b: Int) =
                    if (sel) super.setSelection(a, b) else true

                override fun sendKeyEvent(e: KeyEvent): Boolean {
                    if (keys && e.action == 0 && e.keyCode == KeyEvent.KEYCODE_A && e.isCtrlPressed)
                        et.selectAll()
                    return true
                }
            },
        )
    }

    private fun off() = view.pole("toolsOff") as Set<*>

    @Test
    fun zaznacz() {
        for (k in 0..2) {
            oporna("ala ma kota", k == 0, k == 1, k == 2)
            s.onTool(Tool.SELECT_ALL)
            ms(1000)
            assertEquals("sposób $k", "0-11", zaznaczenie())
            assertNull(note())
        }
        oporna("ala", false, false, false)
        s.onTool(Tool.SELECT_ALL)
        ms(900)
        assertEquals("Ta aplikacja nie pozwala zaznaczyć tekstu", note())
        assertEquals("ala", t())
        ms(3000)
        assertNull(note())
        field(zwykle)
        assertTrue(Tool.SELECT_ALL in off())
        assertFalse(Tool.UNDO in off())
        s.onTool(Tool.SELECT_ALL)
        assertEquals("Pole jest puste", note())
        field(zwykle, text = "a")
        assertFalse(Tool.SELECT_ALL in off())
        assertNull(note())
    }

    @Test
    fun wklejanie() {
        cm.clearPrimaryClip()
        field(zwykle)
        assertTrue(Tool.PASTE in off())
        s.onTool(Tool.PASTE)
        assertEquals("Schowek jest pusty", note())
        cm.setPrimaryClip(ClipData.newPlainText("", "kot"))
        ms(3000)
        assertFalse(Tool.PASTE in off())
        s.onTool(Tool.PASTE)
        ms(500)
        assertEquals("kot", t())
        assertNull(note())
        oporna("x ", false, true, false)
        s.onTool(Tool.PASTE)
        ms(500)
        assertEquals("Tutaj nie da się wkleić", note())
        cm.setPrimaryClip(
            ClipData(
                ClipDescription("", arrayOf("image/png")),
                ClipData.Item(Uri.parse("content://a/b")),
            )
        )
        field(zwykle)
        s.onTool(Tool.PASTE)
        ms(300)
        assertEquals("Nie ma obrazu? Ta aplikacja go nie przyjmuje", note())
        assertEquals("", t())
    }

    @Test
    fun cofnijMowi() {
        oporna("ala", false, false, false)
        s.onTool(Tool.UNDO)
        ms(500)
        assertEquals("Nie ma czego cofnąć albo aplikacja tego nie umie", note())
    }

    @Test
    fun narzedzia() {
        field(zwykle, text = "ala ma")
        s.onTool(Tool.SELECT_ALL)
        assertEquals("0-6", zaznaczenie())
        s.onTool(Tool.CUT)
        assertEquals("", t())
        s.onTool(Tool.PASTE)
        assertEquals("ala ma", t())
    }

    @Test
    fun hasloWTymSamymPolu() {
        assertEquals(true, view.pole("showPreview"))
        field(hasloWww, restart = true)
        assertEquals("bez dymków w haśle", false, view.pole("showPreview"))
        field(InputType.TYPE_CLASS_NUMBER, restart = true)
        assertEquals(Page.NUMBERS, view.pole("page"))
        field(zwykle, restart = true)
        assertEquals(Page.LETTERS, view.pole("page"))
        assertEquals(true, view.pole("showPreview"))
    }

    @Test
    fun spoznionaMowaNicNieWpisuje() {
        val c = s.javaClass.declaredClasses.first { it.simpleName == "VoiceListener" }
        val k = c.declaredConstructors.first().apply { isAccessible = true }
        val l = k.newInstance(s, false) as RecognitionListener
        val b =
            Bundle().apply {
                putStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION,
                    arrayListOf("tajne zdanie"),
                )
            }
        s.ustaw("voice", l)
        l.onResults(b)
        assertEquals("tajne zdanie", t())
        field(hasloWww, restart = true)
        l.onPartialResults(b)
        l.onResults(b)
        l.onError(7)
        assertEquals("", t())
    }

    @Test
    fun mikrofonBezZgodyOtwieraUstawienia() {
        s.onMic()
        val i = Shadows.shadowOf(app).nextStartedActivity
        assertEquals("mikrofon", i.action)
        assertTrue(i.getBooleanExtra("mikrofon", false))
    }

    @Test
    fun glosBezPolskiegoModelu() {
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val ri =
            ResolveInfo().apply {
                serviceInfo =
                    ServiceInfo().apply {
                        packageName = "x"
                        name = "x.R"
                    }
            }
        Shadows.shadowOf(app.packageManager)
            .addResolveInfoForIntent(Intent(RecognitionService.SERVICE_INTERFACE), ri)
        ustawienie(Settings.VOICE_OFFLINE, false)
        fun v() = s.pole("voice") as? RecognitionListener
        s.onMic()
        val a = v()!!
        assertEquals(false, a.pole("network"))
        a.onError(13)
        val b = v()!!
        assertNotSame(a, b)
        assertEquals("dopiero teraz sieć", true, b.pole("network"))
        b.onError(13)
        assertNull(v())
        assertNotNull("czeka na pobranie", s.pole("fading"))
        ms(11000)
        assertNull(s.pole("fading"))
        s.onMic()
        val c = v()!!
        ustawienie(Settings.VOICE_OFFLINE, true)
        c.onError(13)
        assertNull("tylko offline: nigdy sieć", v())
    }

    @Test
    fun brakMiejscaNieGubiSlow() {
        val d = File(app.noBackupFilesDir, "slowa_uzytkownika.txt.tmp")
        d.deleteRecursively()
        d.mkdirs()
        var padl: Throwable? = null
        val dawny = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> padl = e }
        val u = s.pole("user") as UserWords
        u.learn("krzemulec")
        s.onFinishInput()
        czekajAz("spróbuje znowu") { u.dirty || padl != null }
        Thread.setDefaultUncaughtExceptionHandler(dawny)
        assertNull(padl)
        d.deleteRecursively()
        s.onFinishInput()
        val plik = File(app.noBackupFilesDir, "slowa_uzytkownika.txt")
        czekajAz("zapis nauczonych słów") { plik.exists() }
        assertTrue(plik.readText().contains("krzemulec"))
    }

    /** Klawiatura trzyma słowa w pamięci: usunięte w ustawieniach nie może wrócić na dysk. */
    @Test
    fun usunieteSlowoNieWraca() {
        val plik = File(app.noBackupFilesDir, "slowa_uzytkownika.txt")
        plik.delete()
        val u = s.pole("user") as UserWords
        u.learn("krzemulec")
        u.learn("bramulec")
        s.onFinishInput()
        czekajAz("zapis") { plik.exists() && "krzemulec" in plik.readText() }
        Learned.onForgetWord!!("krzemulec")
        czekajAz("usunięcie") { "krzemulec" !in plik.readText() }
        u.learn("bramulec")
        s.onFinishInput()
        czekajAz("drugi zapis") { "bramulec\t2" in plik.readText() }
        assertFalse("krzemulec" in plik.readText())
    }

    @Test
    fun obrazPoZamknieciuUslugi() {
        s.onDestroy()
        s.javaClass
            .getDeclaredMethod("readImage", Uri::class.java, Boolean::class.java, Long::class.java)
            .apply { isAccessible = true }
            .invoke(s, Uri.parse("content://a/b"), true, 5L)
    }

    @Test
    fun pasekNawigacji() {
        fun ins(l: Int, b: Int, r: Int = 0) =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(l, 0, r, b))
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 60, 0, 0))
                .build()
        val fr = s.onCreateInputView() as KeyboardFrame
        val k = fr.keyboard
        fr.uloz()
        val h = fr.height
        assertEquals(h, k.height)
        fr.dispatchApplyWindowInsets(ins(0, 126))
        fr.uloz()
        assertEquals(h + 126, fr.height)
        assertEquals(h, k.height)
        assertEquals(0, k.top)
        assertEquals(1080, k.width)
        fr.dispatchApplyWindowInsets(ins(50, 0, 70))
        fr.uloz()
        assertEquals(h, fr.height)
        assertEquals(50, k.left)
        assertEquals(960, k.width)
        fr.dispatchApplyWindowInsets(ins(0, 126))
        fr.applySettings(Prefs(hand = Hand.RIGHT))
        fr.uloz()
        assertEquals(1080, k.right)
        assertTrue(k.width < 1000)
        fr.applySettings(Prefs())
        fr.dispatchApplyWindowInsets(ins(0, 0))
        fr.uloz()
        assertEquals(h, fr.height)
        assertEquals(1080, k.width)
    }

    @Test
    fun mikrofonNieWHaslach() {
        fun jest() = view.pole("mic") as Boolean
        field(zwykle)
        assertTrue(jest())
        field(haslo)
        assertFalse(jest())
        ustawienie(Settings.MIC, false)
        field(zwykle)
        assertFalse(jest())
    }
}
