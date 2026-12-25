package app.nivert.keyboard

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import app.nivert.keyboard.ota.Ota
import app.nivert.keyboard.ota.OtaActivity
import app.nivert.keyboard.ota.Stage
import app.nivert.keyboard.ota.UpdatePopup
import app.nivert.keyboard.ota.UpdateState
import app.nivert.keyboard.ui.Glyph
import app.nivert.keyboard.ui.Rows
import app.nivert.keyboard.ui.Screen
import java.io.File
import java.io.IOException
import java.time.LocalDate

/**
 * Ustawienia: na głównej liście szukajka, karta wersji i strony ([SetupPage])
 * z ikoną i wartością, a wszystkie przełączniki na podstronach.
 */
class SetupActivity : Activity() {

    private lateinit var sp: SharedPreferences
    private lateinit var screen: Screen
    private var enabledValue: TextView? = null
    private var selectedValue: TextView? = null
    // null = strona główna; nazwa z SetupPage = podstrona; LEFT/RIGHT = wybór klawisza obok spacji;
    // EDIT + skrót = edycja (pusty skrót = nowy); RESTORE + adres pliku = wczytywanie kopii.
    private var page: String? = null
    private var query = ""
    private var ready = false        // klawiatura włączona i wybrana
    private var updateShown = false
    private var popup: UpdatePopup? = null
    private var direct = false       // otwarte od razu na podstronie (np. z ekranu aktualizacji)
    private var shownPage: String? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = Settings.prefs(this)
        screen = Screen(this)
        page = savedInstanceState?.getString("strona")
        query = savedInstanceState?.getString("szukaj").orEmpty()
        direct = intent.getBooleanExtra(EXTRA_NEWS, false)
        if (savedInstanceState == null) when {
            direct -> page = SetupPage.NEWS.name
            intent.getBooleanExtra(EXTRA_MIC, false) -> page = SetupPage.VOICE.name
            intent.getBooleanExtra(EXTRA_SHOTS, false) -> page = SetupPage.CLIPBOARD.name
        }
        ready = systemState().let { it.first && it.second }
        // Tylko ustawia zadanie. Sprawdza już osobny proces.
        Ota.schedule(this)
        show()
        if (savedInstanceState == null && page == null && Ota.waiting(this)) offerUpdate()
        // Klawiatura nie może sama zapytać o mikrofon: otwiera ten ekran z prośbą.
        if (intent.getBooleanExtra(EXTRA_MIC, false) && savedInstanceState == null) askMic()
        if (intent.getBooleanExtra(EXTRA_SHOTS, false) && savedInstanceState == null) askShots()
    }

    /** Raz na otwarcie ustawień. Resztą zajmuje się ekran aktualizacji, bo internet ma tylko jego proces. */
    private fun offerUpdate() {
        fun go(run: Boolean) {
            startActivity(Intent(this, OtaActivity::class.java).putExtra(OtaActivity.EXTRA_CHECK, true).putExtra(OtaActivity.EXTRA_RUN, run))
            popup?.close()
        }
        val w = UpdatePopup(this, versionName(), onTap = { go(run = false) }, onButton = { go(run = true) }, onClosed = { popup = null })
        popup = w
        screen.root.addView(w, android.widget.FrameLayout.LayoutParams(-1, -2))
        w.show(UpdateState(Stage.AVAILABLE))
        w.open(calm = false)
    }

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Raz: po odpowiedzi wiersz znika, a zgodę zmienia się na ekranie aktualizacji. */
    private fun canAskNotify() = android.os.Build.VERSION.SDK_INT >= 33 && !sp.getBoolean(NOTIFY_ASKED, false) &&
        checkSelfPermission(NOTIFY) != PackageManager.PERMISSION_GRANTED

    private fun askMic() {
        if (!micAllowed()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("strona", page)
        out.putString("szukaj", query)
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
        // Ekran aktualizacji mógł w międzyczasie coś znaleźć albo zainstalować.
        if (page == null && query.isEmpty() && updateShown != Ota.waiting(this)) fill()
        if (!Ota.waiting(this)) popup?.close()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            page != null -> back()
            query.isNotEmpty() -> { query = ""; fill() }
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun parent(p: String): String? = when {
        p.startsWith(EDIT) -> SetupPage.SHORTCUTS.name
        p.startsWith(RESTORE) -> SetupPage.BACKUP.name
        p in Settings.EXTRAS -> SetupPage.KEYS.name
        else -> null
    }

    private fun back() {
        if (direct && page == SetupPage.NEWS.name) return finish()
        page = parent(page ?: return)
        show()
    }

    private fun open(p: String) { page = p; show() }

    private fun open(p: SetupPage) {
        if (p == SetupPage.UPDATES) startActivity(Intent(this, OtaActivity::class.java)) else open(p.name)
    }

    private fun depth(p: String?): Int = if (p == null) 0 else 1 + depth(parent(p))

    private fun show() {
        val from = shownPage
        val to = page
        shownPage = to
        if (from == to) fill()
        else screen.go(back = depth(to) < depth(from), ::fill)
    }

    private fun fill() {
        screen.clear()
        enabledValue = null
        selectedValue = null
        val p = page
        when {
            p == null -> main()
            p.startsWith(RESTORE) -> restorePage(Uri.parse(p.removePrefix(RESTORE)))
            p.startsWith(EDIT) -> editShortcut(p.removePrefix(EDIT))
            p in Settings.EXTRAS -> extraPage(p)
            else -> subPage(SetupPage.valueOf(p))
        }
    }

    private fun subPage(p: SetupPage) {
        screen.backBar(p.title) { back() }
        when (p) {
            SetupPage.SUGGEST -> suggestPage()
            SetupPage.TYPING -> typingPage()
            SetupPage.SHORTCUTS -> shortcutsPage()
            SetupPage.LOOK -> lookPage()
            SetupPage.KEYS -> keysPage()
            SetupPage.EMOJI -> emojiPage()
            SetupPage.CLIPBOARD -> clipboardPage()
            SetupPage.VOICE -> voicePage()
            SetupPage.LEARNED -> learnedPage()
            SetupPage.BACKUP -> backupPage()
            SetupPage.SETUP -> setupPage()
            SetupPage.ABOUT -> aboutPage()
            SetupPage.NEWS -> newsPage()
            SetupPage.UPDATES -> Unit   // osobny ekran, patrz open()
        }
    }

    // ---------- Strona główna ----------

    private fun main() {
        screen.title("Ustawienia")
        lateinit var list: android.widget.LinearLayout
        screen.search(query) {
            query = it
            screen.into(list) { rootList() }
        }
        list = screen.container()
        screen.into(list) { rootList() }
    }

    private fun Rows.pageRow(p: SetupPage, value: String? = null) = nav(p.title, value, icon = icon(p)) { open(p) }

    private fun rootList() {
        if (SetupPage.fold(query).isNotEmpty()) {
            val found = SetupPage.search(query)
            if (found.isEmpty()) screen.note("Brak wyników dla „${query.trim()}”")
            else screen.group("Wyniki", icons = true) { found.forEach { pageRow(it) } }
            return
        }
        val p = Settings.load(sp)
        val update = Ota.waiting(this).also { updateShown = it }
        screen.card(
            Glyph.KEYBOARD, "Nivertype", "Wersja ${versionName()}",
            if (update) "Dostępna aktualizacja" else "Aktualizacje i co nowego", update,
        ) { open(SetupPage.UPDATES) }
        if (canAskNotify()) screen.group(footer = "Klawiatura powie, kiedy wyjdzie nowa wersja.") {
            action("Włącz powiadomienia o aktualizacjach") {
                sp.edit().putBoolean(NOTIFY_ASKED, true).apply()
                requestPermissions(arrayOf(NOTIFY), 2)
            }
        }
        if (!ready) screen.group("Pierwsze kroki", "Zrób obie rzeczy, żeby pisać Nivertype.") { setupRows() }

        screen.group(icons = true) {
            pageRow(SetupPage.SUGGEST, if (p.autoCorrect) "Włączone" else if (p.suggestions) "Bez poprawek" else "Wyłączone")
            pageRow(SetupPage.TYPING)
            pageRow(SetupPage.SHORTCUTS, loadShortcuts().size.let { if (it == 0) "Brak" else it.toString() })
        }
        screen.group(icons = true) {
            pageRow(SetupPage.LOOK, "${p.heightPct}%")
            pageRow(SetupPage.KEYS, keysValue(p.bottom))
            pageRow(SetupPage.EMOJI)
        }
        screen.group(icons = true) {
            pageRow(SetupPage.CLIPBOARD, if (p.clipboard) "Włączony" else "Wyłączony")
            pageRow(SetupPage.VOICE, if (micAllowed()) null else "Bez zgody")
        }
        screen.group(icons = true) {
            pageRow(SetupPage.LEARNED, learnedCount().toString())
            pageRow(SetupPage.BACKUP)
        }
        screen.group(icons = true) {
            if (ready) pageRow(SetupPage.SETUP, "Wybrana")
            pageRow(SetupPage.ABOUT)
        }
        screen.note("Nivertype · prywatna klawiatura\nnie wysyła tego, co piszesz")
    }

    private fun icon(p: SetupPage) = when (p) {
        SetupPage.SUGGEST -> Glyph.SPARK
        SetupPage.TYPING -> Glyph.TYPE
        SetupPage.SHORTCUTS -> Glyph.SWAP
        SetupPage.LOOK -> Glyph.SLIDERS
        SetupPage.KEYS -> Glyph.KEYS
        SetupPage.EMOJI -> Glyph.SMILE
        SetupPage.CLIPBOARD -> Glyph.CLIPBOARD
        SetupPage.VOICE -> Glyph.MIC
        SetupPage.LEARNED -> Glyph.BOOK
        SetupPage.BACKUP -> Glyph.BACKUP
        SetupPage.SETUP -> Glyph.KEYBOARD
        SetupPage.ABOUT -> Glyph.INFO
        SetupPage.NEWS -> Glyph.SPARK
        SetupPage.UPDATES -> Glyph.UPDATE
    }

    // ---------- Podstrony z przełącznikami ----------

    /** Pole testowe na dole stron, na których widać efekt od razu. */
    private fun tryIt() = screen.group("Wypróbuj", "Zmiany w ustawieniach widać od razu.") { field("Napisz coś…", multiLine = true) }

    private fun suggestPage() {
        val p = Settings.load(sp)
        screen.group(footer = "Backspace zaraz po poprawce przywraca to, co było wpisane.") {
            toggle("Podpowiedzi słów", p.suggestions) { put(Settings.SUGGESTIONS, it) }
            toggle("Podpowiedzi następnego słowa", p.nextWords, "po spacji, np. „dzień” → „dobry”") { put(Settings.NEXT_WORDS, it) }
            toggle("Autokorekta", p.autoCorrect) { put(Settings.AUTO_CORRECT, it) }
            toggle("Poprawki z sąsiednich słów", p.context, "np. „u rób” → „i rób”; wymaga autokorekty") { put(Settings.CONTEXT, it) }
            toggle("Także w opornych aplikacjach", p.everywhere, "gdy aplikacja wyłącza podpowiedzi w zwykłym tekście, np. w notatkach") { put(Settings.EVERYWHERE, it) }
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) screen.group(
            "Logowanie",
            "Menedżer haseł z telefonu (np. Google) pokazuje konto nad klawiszami, a stuknięcie wpisuje login i hasło. " +
                "Klawiatura ich nie widzi: pasek rysuje system. Menedżera wybierasz w ustawieniach Androida.",
        ) {
            toggle("Hasła z menedżera", p.autofill) { put(Settings.AUTOFILL, it) }
        }
        tryIt()
    }

    private fun typingPage() {
        val p = Settings.load(sp)
        screen.group {
            toggle("Pisanie gestem", p.swipe, "przeciągnij palcem po literach słowa") { put(Settings.SWIPE, it) }
        }
        screen.group("Interpunkcja i wielkie litery") {
            toggle("Przecinki przed spójnikami", p.commas, "np. „wiem, że”, „dom, w którym”") { put(Settings.COMMAS, it) }
            toggle("Wielka litera na początku zdania", p.autoCaps) { put(Settings.AUTO_CAPS, it) }
            toggle("Kropka po dwóch spacjach", p.doubleSpacePeriod) { put(Settings.DOUBLE_SPACE, it) }
            toggle("Inteligentna interpunkcja", p.smartPunctuation, "np. „cudzysłów” i — zamiast --") { put(Settings.SMART, it) }
        }
        tryIt()
    }

    private fun lookPage() {
        val p = Settings.load(sp)
        screen.group {
            slider("Wysokość", Settings.MIN_HEIGHT, Settings.MAX_HEIGHT, 5, p.heightPct, { "$it%" }) {
                sp.edit().putInt(Settings.HEIGHT, it).apply()
            }
        }
        screen.group(footer = "Bez niego cyfry są pod przytrzymaniem liter z górnego rzędu. Działa, gdy telefon jest pionowo.") {
            toggle("Rząd cyfr nad literami", p.numberRow, "1 2 3 4 5 6 7 8 9 0") { put(Settings.NUMBER_ROW, it) }
        }
        screen.group(footer = "Na próbę. Jeśli w którejś aplikacji w rogach widać obcy kolor, wyłącz.") {
            toggle("Zaokrąglone rogi klawiatury", p.roundTop) { put(Settings.ROUND_TOP, it) }
        }
        screen.group(
            "Tryb jednej ręki",
            "Węższa klawiatura przy boku, żeby kciuk sięgał wszędzie. Szybciej: ikona w pasku nad " +
                "klawiszami, a potem przyciski obok klawiatury. Działa, gdy telefon jest pionowo.",
        ) {
            for (h in Hand.values()) check(h.title, h == p.hand) { Settings.setHand(sp, h); fill() }
        }
        screen.group("Naciśnięcie klawisza") {
            toggle("Dymek z literą", p.previews) { put(Settings.PREVIEWS, it) }
            toggle("Wibracja", p.vibrate) { put(Settings.VIBRATE, it) }
            toggle("Dźwięk klawiszy", p.sound) { put(Settings.SOUND, it) }
        }
        tryIt()
    }

    private fun keysPage() {
        val p = Settings.load(sp)
        screen.group(footer = "Spacja zajmie miejsce, którego nie potrzebują inne klawisze.") {
            nav("Po lewej", short(p.bottom.left)) { open(Settings.LEFT) }
            nav("Po lewej, przy spacji", short(p.bottom.left2)) { open(Settings.LEFT2) }
            nav("Po prawej", short(p.bottom.right)) { open(Settings.RIGHT) }
        }
        tryIt()
    }

    private fun emojiPage() {
        val p = Settings.load(sp)
        screen.group(footer = "Ostatnio używane i najpopularniejsze. Rząd przewija się w bok. Nie ma go w hasłach, adresach i polach na liczby, a nad klawiszami także wtedy, gdy telefon leży poziomo.") {
            toggle("Pasek emoji nad klawiszami", p.emojiBar, "klawiatura będzie trochę wyższa") { put(Settings.EMOJI_BAR, it) }
            toggle("Emoji przy znakach", p.emojiInSymbols, "na stronach „?123” i „=\\<”, zamiast podpowiedzi") { put(Settings.EMOJI_SYMBOLS, it) }
        }
        screen.group("Panel emoji") {
            // Suwak w prawo to większe emoji, czyli mniej w rzędzie.
            val sum = Settings.MIN_EMOJI_COLS + Settings.MAX_EMOJI_COLS
            slider("Wielkość emoji", Settings.MIN_EMOJI_COLS, Settings.MAX_EMOJI_COLS, 1, sum - p.emojiCols, { "${sum - it} w rzędzie" }) {
                sp.edit().putInt(Settings.EMOJI_COLS, sum - it).apply()
            }
        }
        screen.group(
            footer = "Ostatnio użyte emoji są tylko na tym telefonie: same emoji, bez tekstu. " +
                "Szukanie emoji: polskie opisy z Unicode CLDR.",
        ) {
            toggle("Zapamiętuj ostatnie emoji", p.recentEmoji) { put(Settings.RECENT_EMOJI, it) }
            action("Wyczyść ostatnie emoji", danger = true) {
                screen.confirm("Wyczyścić ostatnie emoji?", null, "Wyczyść") {
                    File(noBackupFilesDir, Settings.RECENT_FILE).delete()
                    sp.edit().putLong(Settings.CLEAR_EMOJI, System.currentTimeMillis()).apply()
                }
            }
        }
        tryIt()
    }

    private fun clipboardPage() {
        val p = Settings.load(sp)
        screen.group("Pasek") {
            toggle("Ikony nad klawiszami", p.tools, "schowek, wklej, zaznacz, cofnij, jedna ręka, ustawienia") { put(Settings.TOOLS, it) }
        }
        screen.group(
            "Schowek",
            "Skopiowane teksty są tylko w pamięci, obrazy w prywatnym katalogu klawiatury. Wszystko " +
                "znika po godzinie. Haseł oznaczonych jako poufne nie zapamiętujemy.",
        ) {
            toggle("Historia schowka", p.clipboard) { put(Settings.CLIPBOARD, it) }
        }
        screen.group(
            "Zrzuty ekranu",
            "Zrzuty z ostatniej godziny pojawią się w schowku same. Klawiatura widzi tylko folder, który wskażesz, " +
                "nie całą galerię, i nic w nim nie zmienia.",
        ) {
            val folder = p.shots?.let(Uri::parse)
            if (folder == null) action("Pokazuj zrzuty w schowku") { askShots() }
            else {
                val ok = contentResolver.persistedUriPermissions.any { it.uri == folder && it.isReadPermission }
                nav("Folder", if (ok) folderName(folder) else "Brak dostępu, wskaż ponownie") { pickShots() }
                if (ok) countShots(folder, info("Obrazy w folderze", "…"))
                action("Nie pokazuj zrzutów", danger = true) { setShots(null); fill() }
            }
        }
        lateinit var pins: TextView
        screen.group(
            "Przypięte",
            "Przytrzymaj tekst w schowku, żeby go przypiąć (do 30). Przypięte zostają zapisane na tym " +
                "telefonie, dopóki ich nie usuniesz.",
        ) {
            pins = info("Przypięte teksty", pinnedCount().toString())
            action("Usuń przypięte teksty", danger = true) {
                screen.confirm("Usunąć wszystkie przypięte teksty?", "Tej operacji nie da się cofnąć.", "Usuń teksty") {
                    File(noBackupFilesDir, Settings.PINS_FILE).delete()
                    sp.edit().putLong(Settings.CLEAR_PINS, System.currentTimeMillis()).apply()
                    pins.text = "0"
                }
            }
        }
    }

    private fun askShots() = screen.confirm(
        "Wskaż folder ze zrzutami",
        "Zaraz otworzy się systemowe okno z folderem „Screenshots”. Stuknij na dole „Użyj tego folderu”, a potem „Zezwól”. " +
            "Jeśli otworzy się inny folder, poszukaj „Screenshots” w „DCIM” albo „Pictures”.",
        "Otwórz", destructive = false,
    ) { pickShots() }

    private fun pickShots() {
        // Samsung trzyma zrzuty w DCIM, większość telefonów w Pictures.
        val dir = listOf("DCIM/Screenshots", "Pictures/Screenshots")
            .firstOrNull { File(Environment.getExternalStorageDirectory(), it).isDirectory }
            ?: if (Build.MANUFACTURER.lowercase() in listOf("samsung", "xiaomi")) "DCIM/Screenshots" else "Pictures/Screenshots"
        val start = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$dir")
        pick(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, start), SHOTS_FOLDER)
    }

    /** Dostęp tylko do odczytu jednego folderu. Stary oddajemy od razu. */
    private fun setShots(uri: Uri?) {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (uri != null) contentResolver.takePersistableUriPermission(uri, read)
        for (old in contentResolver.persistedUriPermissions) if (old.uri != uri) contentResolver.releasePersistableUriPermission(old.uri, read)
        sp.edit().putString(Settings.SHOTS, uri?.toString()).apply()
    }

    private class ShotCount(val all: Int, val fresh: Int)

    private fun readShots(tree: Uri): ShotCount {
        val files = ShotFolder(contentResolver, tree).read(force = true).orEmpty().filter(Shots::isImage)
        return ShotCount(files.size, Shots.pick(files, System.currentTimeMillis(), emptySet(), Int.MAX_VALUE).size)
    }

    private fun countShots(tree: Uri, view: TextView) = Thread {
        val r = runCatching { readShots(tree) }
        runOnUiThread { view.text = r.getOrNull()?.let { "${it.all} (nowe: ${it.fresh})" } ?: "Nie da się odczytać" }
    }.start()

    /** Od razu po wskazaniu: czy to na pewno folder ze zrzutami. */
    private fun checkShots(tree: Uri) = work("Sprawdzam folder…", { readShots(tree) }) { r ->
        val n = r.getOrNull()
        if (n != null && n.all > 0) message(
            "Zrzuty włączone",
            if (n.fresh > 0) "Zrzuty z ostatniej godziny (${n.fresh}) zobaczysz w schowku klawiatury."
            else "Zrób teraz zrzut ekranu i otwórz schowek w klawiaturze.",
        ) else screen.confirm(
            "Nie widzę tu zrzutów",
            "W folderze „${folderName(tree)}” nie ma obrazów. Zrzuty są zwykle w „Screenshots”, w „DCIM” albo „Pictures”.",
            "Wskaż inny folder", destructive = false,
        ) { pickShots() }
    }

    private fun folderName(tree: Uri) =
        DocumentsContract.getTreeDocumentId(tree).substringAfter(':').substringAfterLast('/').ifEmpty { "Cała pamięć" }

    private fun voicePage() {
        screen.group(
            footer = "Dodaj klawisz mikrofonu w „Klawisze obok spacji”. Mowę rozpoznaje systemowa usługa " +
                "(np. Google). Offline dźwięk nie wychodzi z telefonu; bez tej opcji, gdy brak modelu " +
                "na telefonie, usługa może wysłać dźwięk do swojego serwera. Klawiatura nic nie zapisuje.",
        ) {
            if (micAllowed()) info("Mikrofon", "Dozwolony")
            else action("Zezwól na mikrofon") { askMic() }
            toggle("Tylko na telefonie (offline)", Settings.load(sp).voiceOffline) { put(Settings.VOICE_OFFLINE, it) }
        }
    }

    private fun learnedPage() {
        val p = Settings.load(sp)
        lateinit var count: TextView
        screen.group(
            "Słowa",
            "Tylko słowa spoza słownika (np. imiona), bez zdań i kontekstu. Tylko na tym telefonie, " +
                "nigdy w hasłach. Słowo pojawia się w podpowiedziach od drugiego użycia.",
        ) {
            toggle("Ucz się nowych słów", p.learning) { put(Settings.LEARNING, it) }
            count = info("Zapamiętane słowa", learnedCount().toString())
            action("Usuń nauczone słowa", danger = true) {
                screen.confirm("Usunąć wszystkie nauczone słowa?", "Tej operacji nie da się cofnąć.", "Usuń słowa") {
                    File(noBackupFilesDir, Settings.WORDS_FILE).delete()
                    sp.edit().putLong(Settings.CLEAR_WORDS, System.currentTimeMillis()).apply()
                    count.text = "0"
                }
            }
        }
        lateinit var pairs: TextView
        screen.group(
            "Pary słów",
            "Które słowo zwykle piszesz po którym, z licznikiem. Bez zdań i kontekstu, tylko na tym " +
                "telefonie, nigdy w hasłach. Para pojawia się w podpowiedziach od drugiego użycia.",
        ) {
            toggle("Ucz się par słów", p.learnPairs) { put(Settings.LEARN_PAIRS, it) }
            pairs = info("Zapamiętane pary", learnedPairs().toString())
            action("Usuń nauczone pary", danger = true) {
                screen.confirm("Usunąć wszystkie nauczone pary?", "Tej operacji nie da się cofnąć.", "Usuń pary") {
                    File(noBackupFilesDir, Settings.PAIRS_FILE).delete()
                    sp.edit().putLong(Settings.CLEAR_PAIRS, System.currentTimeMillis()).apply()
                    pairs.text = "0"
                }
            }
        }
    }

    private fun Rows.setupRows() {
        enabledValue = nav("Włącz klawiaturę") { startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS)) }
        selectedValue = nav("Wybierz klawiaturę") {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
        refreshSetup()
    }

    private fun setupPage() {
        screen.group { setupRows() }
        tryIt()
    }

    private fun aboutPage() {
        screen.group("Prywatność") {
            bullet("Nie wysyła tego, co piszesz. Podpowiedzi i słowniki działają na telefonie.")
            bullet("Internet służy tylko do aktualizacji, w osobnym procesie.")
            bullet("W polach haseł nie ma podpowiedzi, dymków ani uczenia się.")
        }
        screen.group("Otwarty kod", "Licencja GPL-3.0. Pełne teksty licencji są przy kodzie.") {
            bullet("github.com/k0k0n/nivertype")
        }
        screen.group("Słowniki") {
            bullet("Słowa: FrequencyWords (Hermit Dave), na podstawie OpenSubtitles 2018, licencja CC BY-SA 4.0. Lista jest przefiltrowana i uzupełniona, także z wordfreq (Robyn Speer, CC BY-SA 4.0).")
            bullet("Następne słowa: policzone z korpusów OPUS (OpenSubtitles v2024 i NLLB v1).")
            bullet("Odmiana i pisownia: Morfeusz ze słownikiem SGJP, licencja BSD.")
            bullet("Szukanie emoji: Unicode CLDR, licencja Unicode.")
        }
        screen.group {
            action("Przywróć domyślne ustawienia", danger = true) {
                screen.confirm(
                    "Przywrócić domyślne ustawienia?",
                    "Nauczone słowa i aktualizacje zostaną bez zmian.",
                    "Przywróć",
                ) {
                    // Samo clear() nie powiadamia klawiatury na Androidzie 10, dopiero zapis klucza.
                    sp.edit().clear().putLong(Settings.RESET, System.currentTimeMillis()).apply()
                    show()
                }
            }
        }
    }

    // ---------- Podstrona: co nowego ----------

    private fun newsPage() {
        val all = Changes.parse(assets.open(Changes.FILE).bufferedReader().use { it.readText() })
        for ((i, c) in all.withIndex()) screen.group(if (i == 0) "Wersja ${c.version} · zainstalowana" else "Wersja ${c.version}") {
            c.items.forEach { bullet(it) }
        }
    }

    // ---------- Podstrona: klawisz obok spacji ----------

    private fun extraPage(key: String) {
        val row = Settings.load(sp).bottom
        val i = Settings.EXTRAS.indexOf(key)
        val current = row.all()[i]
        screen.backBar(if (key == Settings.RIGHT) "Klawisz po prawej" else "Klawisz po lewej") { back() }
        screen.group(footer = "Spacja zajmie miejsce, którego nie potrzebują inne klawisze.") {
            for (e in Extra.values()) {
                check(e.title, e == current) {
                    Settings.setBottom(sp, row.with(i, e))
                    back()
                }
            }
        }
    }

    // ---------- Podstrona: zamiana tekstu ----------

    private fun shortcutsPage() {
        val list = loadShortcuts().entries
        screen.group(
            footer = "Wpisz skrót i spację, a klawiatura wstawi frazę. Backspace zaraz potem cofa. " +
                "Skróty są tylko na tym telefonie.",
        ) {
            for ((k, v) in list) nav(k, subtitle = v) { open(EDIT + k) }
            action("Dodaj skrót") { open(EDIT) }
        }
    }

    private fun editShortcut(key: String) {
        val all = loadShortcuts()
        val isNew = key.isEmpty()
        screen.backBar(if (isNew) "Nowy skrót" else "Edytuj skrót") { back() }
        lateinit var phrase: android.widget.EditText
        lateinit var short: android.widget.EditText
        screen.group("Fraza") {
            phrase = field("np. zaraz wracam", multiLine = true).apply { setText(all[key] ?: "") }
        }
        screen.group("Skrót", "Same litery, bez spacji, np. „zw”.") {
            short = field("np. zw").apply {
                // Bez podpowiedzi i autokorekty: skrót ma zostać, jak go wpiszesz.
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setText(key)
            }
        }
        screen.group {
            action("Zapisz") {
                val k = short.text.toString().trim()
                val v = phrase.text.toString()
                when {
                    !Shortcuts.validShortcut(k) ->
                        screen.confirm("Niepoprawny skrót", "Skrót to same litery, bez spacji i cyfr, do 20 znaków.", "OK", destructive = false) {}
                    Shortcuts.cleanPhrase(v).isEmpty() ->
                        screen.confirm("Pusta fraza", "Wpisz tekst, który ma się pojawić zamiast skrótu.", "OK", destructive = false) {}
                    else -> {
                        if (!isNew && k.lowercase() != key) all.remove(key)
                        all.put(k, v)
                        if (saveShortcuts(all)) back()
                    }
                }
            }
            if (!isNew) action("Usuń skrót", danger = true) {
                screen.confirm("Usunąć skrót „$key”?", null, "Usuń") {
                    all.remove(key)
                    if (saveShortcuts(all)) back()
                }
            }
        }
    }

    private fun loadShortcuts(): Shortcuts {
        val f = File(noBackupFilesDir, Settings.SHORTCUTS_FILE)
        return if (f.exists()) Shortcuts.parse(f.readText()) else Shortcuts()
    }

    private fun saveShortcuts(s: Shortcuts): Boolean {
        try {
            write(Settings.SHORTCUTS_FILE, s.serialize())
        } catch (e: IOException) {
            message("Nie udało się zapisać", "Prawdopodobnie brakuje miejsca w telefonie.")
            return false
        }
        // Klawiatura słucha tej zmiany i wczytuje skróty od nowa.
        sp.edit().putLong(Settings.SHORTCUTS_CHANGED, System.currentTimeMillis()).apply()
        return true
    }

    // ---------- Podstrona: kopia danych ----------

    private fun read(name: String) = File(noBackupFilesDir, name).let { if (it.exists()) it.readText() else "" }

    private fun write(name: String, text: String) {
        val f = File(noBackupFilesDir, name)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) throw IOException()
    }

    private fun currentData() = BackupData(
        read(Settings.WORDS_FILE), read(Settings.PAIRS_FILE), read(Settings.SHORTCUTS_FILE), read(Settings.PINS_FILE),
    )

    // Już zaszyfrowana kopia czeka tu, aż użytkownik wybierze miejsce zapisu.
    private val readyFile get() = File(cacheDir, "kopia.nivertype")

    private fun message(title: String, text: String) = screen.confirm(title, text, "OK", destructive = false, cancel = false) {}

    private fun backupPage() {
        val (words, pairs, shortcuts, pins) = currentData().counts()
        screen.group("W kopii będą", "Bez ustawień, historii schowka i ostatnich emoji.") {
            info("Nauczone słowa", words.toString())
            info("Nauczone pary", pairs.toString())
            info("Skróty", shortcuts.toString())
            info("Przypięte teksty", pins.toString())
        }
        lateinit var first: android.widget.EditText
        lateinit var second: android.widget.EditText
        screen.group(
            "Zapisz kopię",
            "Co najmniej ${Backup.MIN_PASSWORD} znaków, najlepiej kilka słów. Hasła nigdzie nie zapisujemy: " +
                "bez niego kopii nie da się odczytać. Miejsce na plik wybierasz przy zapisie.",
        ) {
            first = field("Hasło do kopii", password = true)
            second = field("Powtórz hasło", password = true)
            action("Zapisz do pliku") {
                val p = first.text.toString()
                when {
                    p.length < Backup.MIN_PASSWORD -> message("Za krótkie hasło", "Wpisz co najmniej ${Backup.MIN_PASSWORD} znaków.")
                    p != second.text.toString() -> message("Hasła są różne", "Wpisz to samo hasło dwa razy.")
                    else -> prepareBackup(p)
                }
            }
        }
        screen.group("Wczytaj kopię", "Dokłada dane z kopii do tych na telefonie, niczego nie kasuje.") {
            action("Wybierz plik") {
                pick(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN_FILE)
            }
        }
    }

    private fun pick(i: Intent, code: Int) {
        try {
            @Suppress("DEPRECATION") startActivityForResult(i, code)
        } catch (e: ActivityNotFoundException) {
            message("Brak aplikacji do plików", "Telefon nie ma systemowego okna wyboru pliku.")
        }
    }

    /** Praca w tle (wyprowadzenie klucza z hasła trwa chwilę), wynik na głównym wątku. */
    private fun <T> work(info: String, job: () -> T, done: (Result<T>) -> Unit) {
        if (busy) return
        busy = true
        Toast.makeText(this, info, Toast.LENGTH_SHORT).show()
        Thread {
            val r = runCatching(job)
            runOnUiThread {
                busy = false
                if (!isDestroyed) done(r)
            }
        }.start()
    }

    private fun prepareBackup(password: String) = work("Szyfruję…", {
        readyFile.writeBytes(Backup.encrypt(currentData(), password))
    }) { r ->
        if (r.isFailure) message("Nie udało się przygotować kopii", "Sprawdź, czy telefon ma wolne miejsce.")
        else pick(
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, "kopia-${LocalDate.now()}.nivertype"),
            SAVE_FILE,
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data.takeIf { resultCode == RESULT_OK }
        when (requestCode) {
            SAVE_FILE -> if (uri == null) readyFile.delete() else saveBackup(uri)
            SHOTS_FOLDER -> if (uri != null) { setShots(uri); show(); checkShots(uri) }
            OPEN_FILE -> if (uri != null) { page = RESTORE + uri; show() }
        }
    }

    private fun saveBackup(uri: Uri) = work("Zapisuję…", {
        val bytes = readyFile.readBytes()
        (contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes) }
        // Odczyt kontrolny: kopia, której nie da się przeczytać, jest gorsza niż jej brak.
        if (!readLimited(uri).contentEquals(bytes)) throw IOException()
    }) { r ->
        readyFile.delete()
        if (r.isSuccess) { show(); message("Kopia zapisana", "Zapamiętaj hasło. Bez niego nie wczytasz tej kopii.") }
        else message("Nie udało się zapisać kopii", "Wybierz inne miejsce i spróbuj jeszcze raz.")
    }

    private fun readLimited(uri: Uri): ByteArray =
        (contentResolver.openInputStream(uri) ?: throw IOException()).use { s ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > Backup.MAX_FILE) throw Backup.BadFile()
            }
            out.toByteArray()
        }

    private fun restorePage(uri: Uri) {
        screen.backBar("Wczytaj kopię") { back() }
        lateinit var pass: android.widget.EditText
        screen.group(footer = "Dane z kopii dołączą do tych na telefonie. Niczego nie kasujemy, a przy takim samym skrócie zostaje fraza z telefonu.") {
            pass = field("Hasło do kopii", password = true)
            action("Wczytaj") { restore(uri, pass.text.toString()) }
        }
    }

    private fun restore(uri: Uri, password: String) = work("Odszyfrowuję…", {
        Backup.decrypt(readLimited(uri), password)
    }) { r ->
        val saved = r.mapCatching { from ->
            val before = currentData()
            val after = before.merge(from)
            write(Settings.WORDS_FILE, after.words)
            write(Settings.PAIRS_FILE, after.pairs)
            write(Settings.SHORTCUTS_FILE, after.shortcuts)
            write(Settings.PINS_FILE, after.pins)
            sp.edit().putLong(Settings.RESTORED, System.currentTimeMillis()).apply()
            after.counts().zip(before.counts()) { a, b -> maxOf(0, a - b) }
        }
        saved.onSuccess { (words, pairs, shortcuts, pins) ->
            page = SetupPage.BACKUP.name
            show()
            message("Kopia wczytana", "Doszło: słowa $words, pary $pairs, skróty $shortcuts, przypięte teksty $pins.")
        }.onFailure {
            when (it) {
                is Backup.BadPassword -> message("Nie da się odczytać kopii", "Hasło jest inne albo plik jest uszkodzony.")
                is Backup.BadFile -> message("To nie jest kopia Nivertype", "Wybierz plik z końcówką „.nivertype” albo starszą „.vertokey”.")
                else -> message("Nie udało się wczytać kopii", "Nie można odczytać pliku albo zapisać danych.")
            }
        }
    }

    // ---------- Pomocnicze ----------

    private fun put(key: String, on: Boolean) = sp.edit().putBoolean(key, on).apply()

    private fun keysValue(b: BottomRow) = b.all().filter { it != Extra.NONE }
        .joinToString(", ") { short(it).lowercase() }.ifEmpty { "brak" }.replaceFirstChar { it.uppercase() }

    private fun short(e: Extra) = when (e) {
        Extra.NONE -> "Brak"
        Extra.GLOBE -> "Globus"
        Extra.EMOJI -> "Emoji"
        Extra.PERIOD -> "Kropka"
        Extra.COMMA -> "Przecinek"
        Extra.MIC -> "Mikrofon"
    }

    private fun versionName() = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

    /** Czy klawiatura jest włączona i czy jest wybrana. */
    private fun systemState(): Pair<Boolean, Boolean> {
        val id = ComponentName(this, KeyboardService::class.java).flattenToShortString()
        val full = ComponentName(this, KeyboardService::class.java).flattenToString()
        val imm = getSystemService(InputMethodManager::class.java)
        val current = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD)
        return Pair(imm?.enabledInputMethodList?.any { it.id == id || it.id == full } == true, current == id || current == full)
    }

    private fun refreshSetup() {
        val (enabled, selected) = systemState()
        enabledValue?.text = if (enabled) "Włączona" else "Wyłączona"
        selectedValue?.text = if (selected) "Wybrana" else "Inna"
        // „Pierwsze kroki” na głównej liście są tylko, dopóki coś zostało do zrobienia.
        if (ready != (enabled && selected)) {
            ready = !ready
            if (page == null && query.isEmpty()) fill()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Po zamknięciu systemowego wyboru klawiatury okno wraca do fokusu.
        if (hasFocus) refreshSetup()
    }

    private fun learnedCount(): Int {
        val f = File(noBackupFilesDir, Settings.WORDS_FILE)
        return if (f.exists()) f.readLines().count { it.contains('\t') } else 0
    }

    private fun learnedPairs(): Int {
        val f = File(noBackupFilesDir, Settings.PAIRS_FILE)
        return if (f.exists()) f.readLines().count { it.contains('\t') } else 0
    }

    private fun pinnedCount(): Int {
        val f = File(noBackupFilesDir, Settings.PINS_FILE)
        return if (f.exists()) f.readLines().count { it.isNotEmpty() } else 0
    }

    companion object {
        private const val NOTIFY = "android.permission.POST_NOTIFICATIONS"
        private const val NOTIFY_ASKED = "pytano_o_powiadomienia"
        const val EXTRA_MIC = "mikrofon"
        /** Prośba o folder ze zrzutami (z karty w schowku). */
        const val EXTRA_SHOTS = "zrzuty"
        private const val EDIT = "skrot:"
        /** Otwiera od razu „Co nowego” (z powiadomienia po aktualizacji). */
        const val EXTRA_NEWS = "nowosci"
        private const val RESTORE = "wczytaj:"
        private const val SAVE_FILE = 2
        private const val OPEN_FILE = 3
        private const val SHOTS_FOLDER = 4
    }
}
