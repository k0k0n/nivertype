package app.nivert.keyboard.ekran

import android.content.Intent
import android.widget.TextView
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.SetupPage
import app.nivert.keyboard.ota.OtaActivity
import app.nivert.keyboard.t
import app.nivert.keyboard.uiLanguage
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val EN = "en-w411dp-h891dp-notnight-420dpi"

/** Aplikacja po angielsku: pełne tłumaczenie i brak polskich resztek na ekranach. */
@RunWith(RobolectricTestRunner::class)
class LanguageTest {
    private fun strings(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        val l = doc.getElementsByTagName("string")
        return (0 until l.length).map { l.item(it) }
            .filter { it.attributes.getNamedItem("translatable")?.nodeValue != "false" }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    private val polish = Regex("[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]")

    /** Polskie słowa w angielskim tekście są tylko przykładami w cudzysłowie i nazwiskiem w licencji. */
    private fun bare(s: String) = s.replace(Regex("[“„][^”]*”"), "")

    @Test
    fun oboTlumaczeniaSaPelne() {
        val en = strings("values")
        val pl = strings("values-pl")
        assertEquals(pl.keys, en.keys)
        val slot = Regex("%\\d\\\$s")
        for ((k, v) in en) {
            assertEquals(k, slot.findAll(pl.getValue(k)).map { it.value }.sorted().toList(), slot.findAll(v).map { it.value }.sorted().toList())
            assertTrue("$k: $v", !polish.containsMatchIn(bare(v)))
        }
    }

    private fun check(name: String, texts: List<String>) {
        for (s in texts) assertTrue("$name: $s", !polish.containsMatchIn(bare(s)))
    }

    @Test
    @Config(qualifiers = EN)
    fun ustawieniaPoAngielsku() {
        val a = otworz<SetupActivity>()
        assertTrue("Settings" in a.teksty())
        a.zapisz("en_lista")
        check("lista", a.teksty())
        for (p in SetupPage.values()) {
            if (p == SetupPage.UPDATES || p == SetupPage.NEWS || p == SetupPage.SETUP) continue
            a.kliknij(p.title)
            ms(600)
            a.uloz()
            a.zapisz("en_${p.name.lowercase()}")
            check(p.name, a.teksty())
            a.onBackPressed()
            ms(600)
            a.uloz()
        }
        assertEquals(listOf(SetupPage.LOOK), SetupPage.search("height"))
        assertEquals(SetupPage.CLIPBOARD, SetupPage.search("clipb").first())
    }

    @Test
    @Config(qualifiers = EN)
    fun aktualizacjeIZmianyPoAngielsku() {
        val o = otworz<OtaActivity>()
        o.zapisz("en_aktualizacje")
        check("aktualizacje", o.teksty())
        val a = otworz<SetupActivity>(Intent().putExtra(SetupActivity.EXTRA_NEWS, true))
        a.zapisz("en_co_nowego")
        assertTrue(a.widoki().filterIsInstance<TextView>().any { it.text.startsWith("Nivertype now speaks English") })
    }

    /** Dla innych języków też angielski, a zmiana języka działa bez restartu aplikacji. */
    @Test
    fun jezykIdzieZaTelefonem() {
        assertEquals("Schowek", t(R.string.clipboard))
        RuntimeEnvironment.setQualifiers("+de")
        assertEquals("Clipboard", t(R.string.clipboard))
        assertEquals("en", uiLanguage)
        RuntimeEnvironment.setQualifiers("+pl")
        assertEquals("Schowek", t(R.string.clipboard))
    }
}

/** Klawiatura na angielskim telefonie: spacja, enter i szukanie emoji w obu językach. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = EN)
class EnglishKeyboardTest : ServiceCase() {
    @Test
    fun klawiatura() {
        czekajAz("emoji") { s.pole("emojiSearch") != null }
        val e = s.pole("emojiSearch") as app.nivert.keyboard.EmojiSearch
        assertEquals("❤️", e.search("heart").first())
        assertEquals("❤️", e.search("serce").first())
        assertTrue("🎂" in e.search("birthday") && "🇵🇱" in e.search("poland"))
        view.uloz()
        view.zapisz("en_klawiatura")
        s.onStartInputView(s.pole("mInputEditorInfo") as android.view.inputmethod.EditorInfo, false)
        view.showNote(t(R.string.nothing_to_undo_or_the))
        view.uloz()
        view.zapisz("en_dopisek")
    }
}
