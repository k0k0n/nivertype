package app.nivert.keyboard.ekran

import android.content.ClipboardManager
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputContentInfo
import android.widget.EditText
import java.io.File
import org.junit.Before
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.Agreement
import app.nivert.keyboard.Clips
import app.nivert.keyboard.ContextFixer
import app.nivert.keyboard.Dictionary
import app.nivert.keyboard.KeyboardFrame
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Neighbors
import app.nivert.keyboard.NextWords
import app.nivert.keyboard.SentenceShape
import app.nivert.keyboard.Settings

/** Cała usługa klawiatury połączona z prawdziwym polem tekstowym. */
abstract class ServiceCase {
    lateinit var s: KeyboardService
    lateinit var et: EditText
    val view
        get() = s.pole("view") as KeyboardView

    /** Słownik i reszta dla języka, w którym się teraz pisze. */
    val pack
        get() = s.pole("pack")!!

    val cm
        get() = app.getSystemService(ClipboardManager::class.java)!!

    /** Obraz wysłany wprost do pola. */
    var sent: InputContentInfo? = null

    /** Ile razy klawiatura pytała aplikację o tekst. */
    var pytan = 0

    val zwykle = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    val haslo = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    val hasloWww = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD

    companion object {
        private const val ASSETS = "src/main/assets"
        val dict by lazy { Dictionary.parse(File("$ASSETS/slowa.txt").readText()) }
        private val next by lazy { NextWords.parse(File("$ASSETS/pary.txt").readBytes()) }
        private val fixer by lazy {
            Neighbors(File("$ASSETS/kontekst.bin").readBytes()).let { ContextFixer(dict, it, Agreement.load(dict, it) { File("$ASSETS/$it").readBytes() }, SentenceShape(File("$ASSETS/zdanie.bin").readBytes())) }
        }
    }

    /** Model języka wczytuje się w tle, więc w testach reguł jest wyłączony, a [TypingModelTest] puszcza je drugi raz z nim. */
    open val zModelem = false

    @Before
    fun start() {
        Settings.prefs(app).edit().putBoolean(Settings.MODEL, zModelem).commit()
        SystemClock.setCurrentTimeMillis(System.currentTimeMillis())
        jezyki("pl")
        s = Robolectric.buildService(KeyboardService::class.java).create().get()
        // Usługa wczytuje słowniki w tle. Czekamy, żeby jej wątek nie podmienił ich w środku testu.
        czekajAz("słowniki") { pack.pole("fixer") != null && pack.pole("next") != null }
        czekajAz("nauczone słowa") { (s.pole("loading") as Set<*>).isEmpty() }
        pack.ustaw("next", null)
        pack.ustaw("fixer", null)
        pack.ustaw("dict", dict)
        s.ustaw("view", (s.onCreateInputView() as KeyboardFrame).keyboard)
        field(zwykle)
    }

    /** Następne słowa i poprawki z kontekstu. Bez tego działa sam słownik. */
    fun kontekst(p: Any = pack) {
        p.ustaw("next", next)
        p.ustaw("fixer", fixer)
        if (zModelem && p === pack) czekajAz("model") { pack.pole("model") != null }
    }

    /** Nowe pole tekstowe z kursorem na końcu [text]. */
    fun field(
        type: Int,
        mimes: Array<String>? = null,
        text: String = "",
        restart: Boolean = false,
    ) {
        et = EditText(app)
        et.inputType = type
        et.setText(text)
        et.setSelection(text.length)
        val info = EditorInfo()
        val ic = et.onCreateInputConnection(info)!!
        info.inputType = type
        info.contentMimeTypes = mimes
        val w =
            object : InputConnectionWrapper(ic, true) {
                override fun commitContent(i: InputContentInfo, fl: Int, o: Bundle?): Boolean {
                    sent = i
                    return true
                }

                override fun getTextBeforeCursor(n: Int, f: Int): CharSequence? {
                    pytan++
                    return super.getTextBeforeCursor(n, f)
                }

                override fun getTextAfterCursor(n: Int, f: Int): CharSequence? {
                    pytan++
                    return super.getTextAfterCursor(n, f)
                }

                override fun getCursorCapsMode(m: Int): Int {
                    pytan++
                    return super.getCursorCapsMode(m)
                }
            }
        s.ustaw("mStartedInputConnection", w)
        s.ustaw("mInputEditorInfo", info)
        s.onStartInputView(info, restart)
    }

    /** Włączone języki pisania, po przecinku. Bieżący jest pierwszy. */
    fun jezyki(kody: String) {
        Settings.prefs(app).edit().putString(Settings.LANGS, kody).putString(Settings.LANG, kody.substringBefore(',')).commit()
        ShadowLooper.idleMainLooper()
    }

    fun type(t: String) = t.forEach { if (it == ' ') s.onSpace() else s.onText(it.toString()) }

    fun t() = et.text.toString()

    fun zaznaczenie() = "${et.selectionStart}-${et.selectionEnd}"

    fun kursor(at: Int) {
        val o = et.selectionStart
        et.setSelection(at)
        s.onUpdateSelection(o, o, at, at, -1, -1)
    }

    fun clips() = (s.pole("clips") as Clips).items

    /** Napis na pasku klawiatury. */
    fun note() = view.pole("note") as String?

    /** Podpowiedzi i słowo, które poprawka zastąpi. */
    fun pasek() = view.pole("suggestions") as List<*> to view.pole("keepWord") as String?

    fun ustawienie(klucz: String, v: Boolean) {
        Settings.prefs(app).edit().putBoolean(klucz, v).commit()
        ShadowLooper.idleMainLooper()
    }

    fun ustawienie(klucz: String, v: String) {
        Settings.prefs(app).edit().putString(klucz, v).commit()
        ShadowLooper.idleMainLooper()
    }
}
