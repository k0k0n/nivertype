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
import android.view.HapticFeedbackConstants
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import app.nivert.keyboard.ota.Ota
import app.nivert.keyboard.ota.OtaActivity
import app.nivert.keyboard.ota.UpdatePopup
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
        set(value) { field = value; watchBack() }
    private var query = ""
        set(value) { field = value; watchBack() }
    private val backGate = BackGate(this) { stepBack() }
    private var learnedQuery = ""    // szukajka na liście nauczonych słów albo par
    private var ready = false        // klawiatura włączona i wybrana
    private var updateShown = false
    private var popup: UpdatePopup? = null
    private var direct: String? = null   // podstrona otwarta od razu (z aktualizacji albo przewodnika): Wstecz zamyka
    private var shownPage: String? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = Settings.prefs(this)
        screen = Screen(this)
        page = savedInstanceState?.getString("strona")
        query = savedInstanceState?.getString("szukaj").orEmpty()
        direct = if (intent.getBooleanExtra(EXTRA_NEWS, false)) SetupPage.NEWS.name
        else intent.getStringExtra(EXTRA_PAGE)?.takeIf { name -> SetupPage.values().any { it.name == name } }
        if (savedInstanceState == null) when {
            direct != null -> page = direct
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
        // Po świeżej instalacji na wierzch idzie przewodnik; lista ustawień czeka pod nim.
        if (savedInstanceState == null && page == null) Guide.pending(this)?.let { openGuide(it) }
    }

    private fun openGuide(from: GuideStep) =
        startActivity(Intent(this, GuideActivity::class.java).putExtra(GuideActivity.EXTRA_STEP, from.name))

    /** Raz na otwarcie ustawień. Resztą zajmuje się ekran aktualizacji, bo internet ma tylko jego proces. */
    private fun offerUpdate() {
        val w = UpdatePopup(this, onOpen = {
            startActivity(Intent(this, OtaActivity::class.java).putExtra(OtaActivity.EXTRA_CHECK, true))
            popup?.close()
        }, onClosed = { popup = null })
        popup = w
        screen.root.addView(w, android.widget.FrameLayout.LayoutParams(-1, -2))
        w.requestApplyInsets()
        w.open()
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

    private fun watchBack() = backGate.set(page != null || query.isNotEmpty())

    private fun stepBack() = if (page != null) back() else { query = ""; fill() }

    /** Tylko do Androida 15, dalej działa [backGate]. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page != null || query.isNotEmpty()) stepBack() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun parent(p: String): String? = when {
        p.startsWith(EDIT) -> SetupPage.SHORTCUTS.name
        p.startsWith(RESTORE) -> SetupPage.BACKUP.name
        p == WORDS || p == PAIRS -> SetupPage.LEARNED.name
        p == REPORTS || p == REPORT -> SetupPage.SUGGEST.name
        p in Settings.EXTRAS -> SetupPage.KEYS.name
        else -> null
    }

    private fun back() {
        if (page != null && page == direct) return finish()
        page = parent(page ?: return)
        show()
    }

    /** Słowo stuknięte na liście „Dlaczego nie poprawiło?”. */
    private var reported: Reasons.Item? = null

    private fun open(p: String) { page = p; show() }

    private fun open(p: SetupPage) = when (p) {
        SetupPage.UPDATES -> startActivity(Intent(this, OtaActivity::class.java))
        SetupPage.GUIDE -> openGuide(GuideStep.WELCOME)
        SetupPage.LESSON -> startActivity(Intent(this, LessonActivity::class.java))
        else -> open(p.name)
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
            p == WORDS -> wordsPage()
            p == PAIRS -> pairsPage()
            p == REPORTS -> reportsPage()
            p == REPORT -> reportPage()
            else -> subPage(SetupPage.valueOf(p))
        }
    }

    private fun subPage(p: SetupPage) {
        screen.backBar(p.title) { back() }
        when (p) {
            SetupPage.SUGGEST -> suggestPage()
            SetupPage.TYPING -> typingPage()
            SetupPage.LANGUAGES -> languagesPage()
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
            SetupPage.GUIDE, SetupPage.LESSON, SetupPage.UPDATES -> Unit   // osobne ekrany, patrz open()
        }
    }

    // ---------- Strona główna ----------

    private fun main() {
        screen.title(t(R.string.settings))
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
            if (found.isEmpty()) screen.note(t(R.string.no_results_for, query.trim()))
            else screen.group(t(R.string.results), icons = true) { found.forEach { pageRow(it) } }
            return
        }
        val p = Settings.load(sp)
        val update = Ota.waiting(this).also { updateShown = it }
        screen.card(
            Glyph.KEYBOARD, "Nivertype", t(R.string.version, versionName()),
            if (update) t(R.string.update_available) else t(R.string.updates_and_whats_new), update,
        ) { open(SetupPage.UPDATES) }
        if (canAskNotify()) screen.group(footer = t(R.string.the_keyboard_will_tell_you)) {
            action(t(R.string.turn_on_update_notifications)) {
                sp.edit().putBoolean(NOTIFY_ASKED, true).apply()
                requestPermissions(arrayOf(NOTIFY), 2)
            }
        }
        if (!ready) screen.group(t(R.string.getting_started), t(R.string.do_both_to_start_typing)) { setupRows() }

        screen.group(icons = true) {
            pageRow(SetupPage.SUGGEST, if (p.autoCorrect) t(R.string.on) else if (p.suggestions) t(R.string.no_corrections) else t(R.string.off))
            pageRow(SetupPage.TYPING)
            pageRow(SetupPage.LANGUAGES, p.langs.joinToString { it.title })
            pageRow(SetupPage.SHORTCUTS, loadShortcuts().size.let { if (it == 0) t(R.string.none) else it.toString() })
        }
        screen.group(icons = true) {
            pageRow(SetupPage.LOOK, "${p.heightPct}%")
            pageRow(SetupPage.KEYS, keysValue(p.bottom))
            pageRow(SetupPage.EMOJI)
        }
        screen.group(icons = true) {
            pageRow(SetupPage.CLIPBOARD, if (p.clipboard) t(R.string.on_2) else t(R.string.off_2))
            pageRow(SetupPage.VOICE, if (micAllowed()) null else t(R.string.not_allowed))
        }
        screen.group(icons = true) {
            pageRow(SetupPage.LEARNED, learnedCount().toString())
            pageRow(SetupPage.BACKUP)
        }
        screen.group(icons = true) {
            if (ready) pageRow(SetupPage.SETUP, t(R.string.selected))
            pageRow(SetupPage.GUIDE)
            pageRow(SetupPage.LESSON)
            pageRow(SetupPage.ABOUT)
        }
        screen.note(t(R.string.nivertype_private_keyboard_never_sends))
    }

    private fun icon(p: SetupPage) = when (p) {
        SetupPage.SUGGEST -> Glyph.SPARK
        SetupPage.TYPING -> Glyph.TYPE
        SetupPage.LANGUAGES -> Glyph.GLOBE
        SetupPage.SHORTCUTS -> Glyph.SWAP
        SetupPage.LOOK -> Glyph.SLIDERS
        SetupPage.KEYS -> Glyph.KEYS
        SetupPage.EMOJI -> Glyph.SMILE
        SetupPage.CLIPBOARD -> Glyph.CLIPBOARD
        SetupPage.VOICE -> Glyph.MIC
        SetupPage.LEARNED -> Glyph.BOOK
        SetupPage.BACKUP -> Glyph.BACKUP
        SetupPage.SETUP -> Glyph.KEYBOARD
        SetupPage.GUIDE -> Glyph.FLAG
        SetupPage.LESSON -> Glyph.TYPE
        SetupPage.ABOUT -> Glyph.INFO
        SetupPage.NEWS -> Glyph.SPARK
        SetupPage.UPDATES -> Glyph.UPDATE
    }

    // ---------- Podstrony z przełącznikami ----------

    /** Pole testowe na dole stron, na których widać efekt od razu. */
    private fun tryIt() = screen.group(t(R.string.try_it), t(R.string.changes_show_up_right_away)) { field(t(R.string.type_something), multiLine = true) }

    private fun suggestPage() {
        val p = Settings.load(sp)
        screen.group(footer = t(R.string.backspace_right_after_a_correction)) {
            toggle(t(R.string.word_suggestions), p.suggestions) { put(Settings.SUGGESTIONS, it) }
            toggle(t(R.string.next_word_suggestions), p.nextWords, t(R.string.after_a_space_in_polish)) { put(Settings.NEXT_WORDS, it) }
            toggle(t(R.string.autocorrect), p.autoCorrect) { put(Settings.AUTO_CORRECT, it) }
            toggle(t(R.string.corrections_from_nearby_words), p.context, t(R.string.eg_polish_u_rb_i)) { put(Settings.CONTEXT, it) }
            toggle(t(R.string.language_model), p.model, t(R.string.language_model_why)) { put(Settings.MODEL, it) }
            toggle(t(R.string.also_in_stubborn_apps), p.everywhere, t(R.string.when_an_app_turns_off)) { put(Settings.EVERYWHERE, it) }
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) screen.group(
            t(R.string.signin),
            t(R.string.your_phones_password_manager_eg),
        ) {
            toggle(t(R.string.passwords_from_the_manager), p.autofill) { put(Settings.AUTOFILL, it) }
        }
        tryIt()
        whyNot()
    }

    /** Ostatnie słowa z powodem, dla którego autokorekta je zmieniła albo zostawiła. */
    private fun whyNot() = screen.group(t(R.string.why_title), t(R.string.why_footer, versionName())) {
        val last = Reasons.last
        if (last.isEmpty()) info(t(R.string.why_empty), "")
        for (r in last) nav(if (r.now == null) r.word else "${r.word} → ${r.now}", subtitle = t(r.reason.text)) {
            reported = r
            open(REPORT)
        }
        action(t(R.string.why_refresh)) { fill() }
        nav(t(R.string.reports_title), loadReports().size.let { if (it == 0) null else it.toString() }) { open(REPORTS) }
    }

    private fun loadReports() = Reports.parse(read(Settings.REPORTS_FILE))

    private fun changeReports(edit: (List<Report>) -> List<Report>): Boolean = try {
        DataFiles.change(File(noBackupFilesDir, Settings.REPORTS_FILE)) { Reports.serialize(edit(Reports.parse(it))) }
        true
    } catch (e: IOException) {
        message(t(R.string.couldnt_save), t(R.string.your_phone_is_probably_out))
        false
    }

    private fun reportsPage() {
        screen.backBar(t(R.string.reports_title)) { back() }
        val list = loadReports()
        screen.group(footer = t(R.string.reports_footer)) {
            if (list.isEmpty()) info(t(R.string.reports_empty), "")
            for (r in list.asReversed()) removable(r.got.ifEmpty { r.typed }, t(R.string.reports_should, r.wanted)) {
                screen.confirm(t(R.string.reports_delete_one), r.typed, t(R.string.delete)) {
                    if (changeReports { all -> all.filterNot { it.typed == r.typed && it.got == r.got && it.wanted == r.wanted } }) fill()
                }
            }
            action(t(R.string.reports_add)) {
                reported = null
                open(REPORT)
            }
        }
        if (list.isNotEmpty()) screen.group {
            action(t(R.string.reports_share)) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Reports.share(list, versionName()))
                startActivity(Intent.createChooser(send, null))
            }
            action(t(R.string.reports_clear), danger = true) {
                screen.confirm(t(R.string.reports_clear_ask), null, t(R.string.delete)) { if (changeReports { emptyList() }) fill() }
            }
        }
    }

    /** Zdanie z błędem i to samo zdanie dobrze. */
    private fun reportPage() {
        screen.backBar(t(R.string.reports_new)) { back() }
        val r = reported
        val typed = r?.let { it.before + it.word }.orEmpty()
        val got = r?.now?.let { r.before + it }.orEmpty()
        // Własna autokorekta zepsułaby przykład, a słowa z błędem nie mają trafić do nauczonych.
        fun Rows.raw(text: String) = field(t(R.string.reports_hint), multiLine = true).apply {
            inputType = inputType or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setText(text)
        }
        lateinit var bad: android.widget.EditText
        lateinit var good: android.widget.EditText
        screen.group(t(R.string.reports_typed), if (got.isEmpty()) null else t(R.string.reports_got, got)) { bad = raw(typed) }
        screen.group(t(R.string.reports_wanted), t(R.string.reports_private)) { good = raw(typed) }
        screen.group {
            action(t(R.string.save)) {
                val now = Reports.make(bad.text.toString(), got, good.text.toString())
                if (now == null) screen.confirm(t(R.string.reports_same), t(R.string.reports_same_why), "OK", destructive = false) {}
                else if (changeReports { Reports.add(it, now) }) {
                    page = REPORTS
                    show()
                }
            }
        }
    }

    private fun typingPage() {
        val p = Settings.load(sp)
        screen.group {
            toggle(t(R.string.swipe_typing), p.swipe, t(R.string.slide_your_finger_across_the)) { put(Settings.SWIPE, it) }
        }
        screen.group(t(R.string.punctuation_and_capitals)) {
            toggle(t(R.string.commas_before_conjunctions), p.commas, t(R.string.polish_rules_eg_wiem_e)) { put(Settings.COMMAS, it) }
            toggle(t(R.string.capitalize_the_start_of_a), p.autoCaps) { put(Settings.AUTO_CAPS, it) }
            toggle(t(R.string.period_after_two_spaces), p.doubleSpacePeriod) { put(Settings.DOUBLE_SPACE, it) }
            toggle(t(R.string.smart_punctuation), p.smartPunctuation, t(R.string.eg_quotes_and_instead_of)) { put(Settings.SMART, it) }
        }
        tryIt()
    }

    private fun languagesPage() {
        val on = Settings.langs(sp)
        screen.group(footer = t(if (on.size > 1) R.string.swipe_the_space_bar_to else R.string.with_two_languages_swipe_the)) {
            for (l in Lang.values()) toggle(l.title, l in on, if (on == listOf(l)) t(R.string.at_least_one_stays_on) else null) {
                Settings.toggleLang(sp, l, it)
                fill()
            }
        }
        if (on.size > 1) screen.group(footer = t(R.string.both_languages_footer)) {
            toggle(t(R.string.both_languages_at_once), Settings.load(sp).bilingual) { put(Settings.BILINGUAL, it) }
        }
        tryIt()
    }

    private fun lookPage() {
        val p = Settings.load(sp)
        screen.group {
            slider(t(R.string.height), Settings.MIN_HEIGHT, Settings.MAX_HEIGHT, 5, p.heightPct, { "$it%" }) {
                sp.edit().putInt(Settings.HEIGHT, it).apply()
            }
        }
        screen.group(footer = t(R.string.without_it_hold_the_letters)) {
            toggle(t(R.string.number_row_above_the_letters), p.numberRow, "1 2 3 4 5 6 7 8 9 0") { put(Settings.NUMBER_ROW, it) }
        }
        screen.group(footer = t(R.string.experimental_turn_it_off_if)) {
            toggle(t(R.string.rounded_keyboard_corners), p.roundTop) { put(Settings.ROUND_TOP, it) }
        }
        screen.group(
            t(R.string.onehanded_mode),
            t(R.string.a_narrower_keyboard_at_the),
        ) {
            for (h in Hand.values()) check(h.title, h == p.hand) { Settings.setHand(sp, h); fill() }
        }
        screen.group(t(R.string.key_press)) {
            toggle(t(R.string.letter_bubble), p.previews) { put(Settings.PREVIEWS, it) }
            toggle(t(R.string.vibration), p.vibrate) {
                put(Settings.VIBRATE, it)
                fill()
            }
            if (p.vibrate) {
                slider(t(R.string.vibration_strength), 0, Haptics.MAX, 1, p.vibratePower, { if (it == 0) t(R.string.as_in_the_system) else "$it" }) {
                    sp.edit().putInt(Settings.VIBRATE_POWER, it).apply()
                    // Próbka, żeby od razu było czuć wybraną siłę.
                    window.decorView.let { v -> Haptics.buzz(v, HapticFeedbackConstants.KEYBOARD_TAP, it) }
                }
            }
            toggle(t(R.string.key_sound), p.sound) { put(Settings.SOUND, it) }
        }
        tryIt()
    }

    private fun keysPage() {
        val p = Settings.load(sp)
        screen.group(footer = t(R.string.the_space_bar_takes_the)) {
            nav(t(R.string.left), short(p.bottom.left)) { open(Settings.LEFT) }
            nav(t(R.string.left_next_to_space), short(p.bottom.left2)) { open(Settings.LEFT2) }
            nav(t(R.string.right), short(p.bottom.right)) { open(Settings.RIGHT) }
        }
        tryIt()
    }

    private fun emojiPage() {
        val p = Settings.load(sp)
        screen.group(footer = t(R.string.recently_used_and_most_popular)) {
            toggle(t(R.string.emoji_bar_above_the_keys), p.emojiBar, t(R.string.the_keyboard_gets_a_bit)) { put(Settings.EMOJI_BAR, it) }
            toggle(t(R.string.emoji_next_to_symbols), p.emojiInSymbols, t(R.string.on_the_123_and_pages)) { put(Settings.EMOJI_SYMBOLS, it) }
        }
        screen.group(t(R.string.emoji_panel)) {
            // Suwak w prawo to większe emoji, czyli mniej w rzędzie.
            val sum = Settings.MIN_EMOJI_COLS + Settings.MAX_EMOJI_COLS
            slider(t(R.string.emoji_size), Settings.MIN_EMOJI_COLS, Settings.MAX_EMOJI_COLS, 1, sum - p.emojiCols, { t(R.string.per_row, sum - it) }) {
                sp.edit().putInt(Settings.EMOJI_COLS, sum - it).apply()
            }
        }
        screen.group(
            footer = t(R.string.recently_used_emoji_stay_on),
        ) {
            toggle(t(R.string.remember_recent_emoji), p.recentEmoji) { put(Settings.RECENT_EMOJI, it) }
            action(t(R.string.clear_recent_emoji), danger = true) {
                screen.confirm(t(R.string.clear_recent_emoji_2), null, t(R.string.clear)) {
                    DataFiles.delete(File(noBackupFilesDir, Settings.RECENT_FILE))
                    sp.edit().putLong(Settings.CLEAR_EMOJI, System.currentTimeMillis()).apply()
                }
            }
        }
        tryIt()
    }

    private fun clipboardPage() {
        val p = Settings.load(sp)
        screen.group(t(R.string.bar)) {
            toggle(t(R.string.icons_above_the_keys), p.tools, t(R.string.clipboard_paste_select_undo_one)) { put(Settings.TOOLS, it) }
        }
        screen.group(
            t(R.string.clipboard),
            t(R.string.copied_text_is_kept_in),
        ) {
            toggle(t(R.string.clipboard_history), p.clipboard) { put(Settings.CLIPBOARD, it) }
        }
        screen.group(
            t(R.string.screenshots),
            t(R.string.screenshots_from_the_last_hour),
        ) {
            val folder = p.shots?.let(Uri::parse)
            if (folder == null) action(t(R.string.show_screenshots_in_the_clipboard)) { askShots() }
            else {
                val ok = contentResolver.persistedUriPermissions.any { it.uri == folder && it.isReadPermission }
                nav(t(R.string.folder), if (ok) folderName(folder) else t(R.string.no_access_pick_again)) { pickShots() }
                if (ok) countShots(folder, info(t(R.string.images_in_the_folder), "…"))
                action(t(R.string.dont_show_screenshots), danger = true) { setShots(null); fill() }
            }
        }
        lateinit var pins: TextView
        screen.group(
            t(R.string.pinned),
            t(R.string.hold_a_text_in_the),
        ) {
            pins = info(t(R.string.pinned_texts), pinnedCount().toString())
            action(t(R.string.delete_pinned_texts), danger = true) {
                screen.confirm(t(R.string.delete_all_pinned_texts), t(R.string.this_cant_be_undone), t(R.string.delete_texts)) {
                    DataFiles.delete(File(noBackupFilesDir, Settings.PINS_FILE))
                    sp.edit().putLong(Settings.CLEAR_PINS, System.currentTimeMillis()).apply()
                    pins.text = "0"
                }
            }
        }
    }

    private fun askShots() = screen.confirm(
        t(R.string.pick_the_screenshots_folder),
        t(R.string.a_system_window_will_open),
        t(R.string.open), destructive = false,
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
        runOnUiThread { view.text = r.getOrNull()?.let { t(R.string.shots_count, it.all, it.fresh) } ?: t(R.string.cant_be_read) }
    }.start()

    /** Od razu po wskazaniu: czy to na pewno folder ze zrzutami. */
    private fun checkShots(tree: Uri) = work(t(R.string.checking_the_folder), { readShots(tree) }) { r ->
        val n = r.getOrNull()
        if (n != null && n.all > 0) message(
            t(R.string.screenshots_are_on),
            if (n.fresh > 0) t(R.string.screenshots_from_the_last_hour_2, n.fresh)
            else t(R.string.take_a_screenshot_now_and),
        ) else screen.confirm(
            t(R.string.no_screenshots_here),
            t(R.string.there_are_no_images_in, folderName(tree)),
            t(R.string.pick_another_folder), destructive = false,
        ) { pickShots() }
    }

    private fun folderName(tree: Uri) =
        DocumentsContract.getTreeDocumentId(tree).substringAfter(':').substringAfterLast('/').ifEmpty { t(R.string.whole_storage) }

    private fun voicePage() {
        screen.group(
            footer = t(R.string.add_a_microphone_key_in),
        ) {
            if (micAllowed()) info(t(R.string.microphone), t(R.string.allowed))
            else action(t(R.string.allow_the_microphone)) { askMic() }
            toggle(t(R.string.microphone_above_the_keys), Settings.load(sp).mic) { put(Settings.MIC, it) }
            toggle(t(R.string.on_this_phone_only_offline), Settings.load(sp).voiceOffline) { put(Settings.VOICE_OFFLINE, it) }
        }
    }

    private fun learnedPage() {
        val p = Settings.load(sp)
        learnedQuery = ""
        lateinit var count: TextView
        screen.group(
            t(R.string.words),
            t(R.string.only_words_missing_from_the),
        ) {
            toggle(t(R.string.learn_new_words), p.learning) { put(Settings.LEARNING, it) }
            count = nav(t(R.string.learned_words), learnedCount().toString()) { open(WORDS) }
            action(t(R.string.delete_learned_words), danger = true) {
                screen.confirm(t(R.string.delete_all_learned_words), t(R.string.this_cant_be_undone), t(R.string.delete_words)) {
                    DataFiles.delete(File(noBackupFilesDir, Settings.WORDS_FILE))
                    DataFiles.delete(File(noBackupFilesDir, Settings.MISTAKES_FILE))
                    sp.edit().putLong(Settings.CLEAR_WORDS, System.currentTimeMillis()).apply()
                    count.text = "0"
                }
            }
        }
        lateinit var pairs: TextView
        screen.group(
            t(R.string.word_pairs),
            t(R.string.which_word_you_usually_type),
        ) {
            toggle(t(R.string.learn_word_pairs), p.learnPairs) { put(Settings.LEARN_PAIRS, it) }
            pairs = nav(t(R.string.learned_pairs), learnedPairs().toString()) { open(PAIRS) }
            action(t(R.string.delete_learned_pairs), danger = true) {
                screen.confirm(t(R.string.delete_all_learned_pairs), t(R.string.this_cant_be_undone), t(R.string.delete_pairs)) {
                    for (l in Lang.values()) for (f in listOfNotNull(l.learnedPairs, l.lesson)) DataFiles.delete(File(noBackupFilesDir, f))
                    sp.edit().putLong(Settings.CLEAR_PAIRS, System.currentTimeMillis()).apply()
                    pairs.text = "0"
                }
            }
        }
        screen.group(t(R.string.finger), t(R.string.finger_why)) {
            toggle(t(R.string.learn_finger), p.finger) { put(Settings.FINGER, it) }
            action(t(R.string.forget_finger), danger = true) {
                screen.confirm(t(R.string.forget_finger_q), t(R.string.this_cant_be_undone), t(R.string.forget_finger)) {
                    DataFiles.delete(File(noBackupFilesDir, Settings.AIM_FILE))
                    sp.edit().putLong(Settings.CLEAR_AIM, System.currentTimeMillis()).apply()
                }
            }
        }
    }

    /** Nauczone słowo albo para na liście. */
    private class Item(val text: String, val subtitle: String?, val forget: () -> Unit)

    private fun wordsPage() = learnedList(t(R.string.learned_words), t(R.string.word_will_be_forgotten)) {
        UserWords.parse(read(Settings.WORDS_FILE)).all().map { (w, n) ->
            Item(w, if (n < UserWords.MIN_USES) t(R.string.used_once_not_suggested) else null) {
                DataFiles.change(File(noBackupFilesDir, Settings.WORDS_FILE)) { UserWords.parse(it).apply { forget(w) }.serialize() }
                Learned.onForgetWord?.invoke(w)
            }
        } + Mistakes.parse(read(Settings.MISTAKES_FILE)).all().map { (a, b, n) ->
            Item("$a → $b", if (n < Mistakes.MIN_USES) t(R.string.fixed_once) else null) {
                DataFiles.change(File(noBackupFilesDir, Settings.MISTAKES_FILE)) { Mistakes.parse(it).apply { forget(a, b) }.serialize() }
                Learned.onForgetFix?.invoke(a, b)
            }
        }
    }

    private fun pairsPage() = learnedList(t(R.string.learned_pairs), t(R.string.pair_will_be_forgotten)) {
        Lang.values().flatMap { l ->
            UserPairs.parse(read(l.learnedPairs)).all().map { (a, b, n) ->
                Item("$a $b", if (n < UserPairs.MIN_USES) t(R.string.used_once_not_suggested) else null) {
                    DataFiles.change(File(noBackupFilesDir, l.learnedPairs)) { UserPairs.parse(it).apply { forget(a, b) }.serialize() }
                    Learned.onForgetPair?.invoke(l, a, b)
                }
            }
        }
    }

    /** Lista od A do Z z szukajką. Stuknięcie pyta o usunięcie. */
    private fun learnedList(title: String, warning: String, load: () -> List<Item>) {
        screen.backBar(title) { back() }
        val order = java.text.Collator.getInstance(java.util.Locale("pl"))
        fun sorted() = load().sortedWith { x, y -> order.compare(x.text, y.text) }
        var items = sorted()
        if (items.isEmpty()) return screen.note(t(R.string.nothing_learned_yet))
        var limit = LIST_STEP
        lateinit var list: android.widget.LinearLayout
        fun rows() {
            val q = SetupPage.fold(learnedQuery)
            val found = if (q.isEmpty()) items else items.filter { q in SetupPage.fold(it.text) }
            if (found.isEmpty()) {
                screen.note(if (items.isEmpty()) t(R.string.nothing_learned_yet) else t(R.string.no_results_for, learnedQuery.trim()))
                return
            }
            screen.group(footer = t(R.string.tap_to_delete)) {
                for (i in found.take(limit)) removable(i.text, i.subtitle) {
                    screen.confirm(t(R.string.delete_the_item, i.text), warning, t(R.string.delete)) {
                        try {
                            i.forget()
                        } catch (e: IOException) {
                            message(t(R.string.couldnt_save), t(R.string.your_phone_is_probably_out))
                        }
                        items = sorted()
                        screen.into(list) { rows() }
                    }
                }
                if (found.size > limit) action(t(R.string.show_more, found.size - limit)) {
                    limit += LIST_STEP
                    screen.into(list) { rows() }
                }
            }
        }
        screen.search(learnedQuery) {
            learnedQuery = it
            limit = LIST_STEP
            screen.into(list) { rows() }
        }.apply {
            // Szukane słowo ma zostać, jak je wpiszesz, i nie może się tu na nowo nauczyć.
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        list = screen.container()
        screen.into(list) { rows() }
    }

    private fun Rows.setupRows() {
        enabledValue = nav(t(R.string.turn_on_the_keyboard)) { openScreen(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS)) }
        selectedValue = nav(t(R.string.select_the_keyboard)) {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
        refreshSetup()
    }

    private fun setupPage() {
        screen.group { setupRows() }
        tryIt()
    }

    private fun aboutPage() {
        screen.group(t(R.string.privacy)) {
            bullet(t(R.string.never_sends_what_you_type))
            bullet(t(R.string.the_internet_is_used_only))
            bullet(t(R.string.password_fields_have_no_suggestions))
        }
        screen.group(t(R.string.open_source), t(R.string.gpl30_license_full_license_texts)) {
            bullet("github.com/k0k0n/nivertype")
        }
        screen.group(t(R.string.dictionaries)) {
            bullet(t(R.string.words_frequencywords_hermit_dave_based))
            bullet(t(R.string.next_words_counted_from_opus))
            bullet(t(R.string.polish_inflection_and_spelling_morfeusz))
            bullet(t(R.string.polish_phrases_languagetool))
            bullet(t(R.string.english_words_and_spelling_scowl))
            bullet(t(R.string.emoji_search_unicode_cldr_unicode))
        }
        screen.group {
            action(t(R.string.restore_default_settings), danger = true) {
                screen.confirm(
                    t(R.string.restore_default_settings_2),
                    t(R.string.learned_words_and_updates_stay),
                    t(R.string.restore),
                ) {
                    // Samo clear() nie powiadamia klawiatury na Androidzie 10, dopiero zapis klucza.
                    // Języki pisania zostają: to wybór, w czym się pisze, a nie jak działa klawiatura.
                    val langs = sp.getString(Settings.LANGS, null)
                    sp.edit().clear().putString(Settings.LANGS, langs).putLong(Settings.RESET, System.currentTimeMillis()).apply()
                    show()
                }
            }
        }
    }

    // ---------- Podstrona: co nowego ----------

    private fun newsPage() {
        val all = Changes.parse(assets.open(Changes.FILE).bufferedReader().use { it.readText() }, english = uiLanguage == "en")
        for ((i, c) in all.withIndex()) screen.group(if (i == 0) t(R.string.version_installed, c.version) else t(R.string.version, c.version)) {
            c.items.forEach { bullet(it) }
        }
    }

    // ---------- Podstrona: klawisz obok spacji ----------

    private fun extraPage(key: String) {
        val row = Settings.load(sp).bottom
        val i = Settings.EXTRAS.indexOf(key)
        val current = row.all()[i]
        screen.backBar(if (key == Settings.RIGHT) t(R.string.key_on_the_right) else t(R.string.key_on_the_left)) { back() }
        screen.group(footer = t(R.string.the_space_bar_takes_the)) {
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
            footer = t(R.string.type_a_shortcut_and_a),
        ) {
            for ((k, v) in list) nav(k, subtitle = v) { open(EDIT + k) }
            action(t(R.string.add_a_shortcut)) { open(EDIT) }
        }
    }

    private fun editShortcut(key: String) {
        val all = loadShortcuts()
        val isNew = key.isEmpty()
        screen.backBar(if (isNew) t(R.string.new_shortcut) else t(R.string.edit_shortcut)) { back() }
        lateinit var phrase: android.widget.EditText
        lateinit var short: android.widget.EditText
        screen.group(t(R.string.phrase)) {
            phrase = field(t(R.string.eg_be_right_back), multiLine = true).apply { setText(all[key] ?: "") }
        }
        screen.group(t(R.string.shortcut), t(R.string.letters_only_no_spaces_eg)) {
            short = field(t(R.string.eg_brb)).apply {
                // Bez podpowiedzi i autokorekty: skrót ma zostać, jak go wpiszesz.
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setText(key)
            }
        }
        screen.group {
            action(t(R.string.save)) {
                val k = short.text.toString().trim()
                val v = phrase.text.toString()
                when {
                    !Shortcuts.validShortcut(k) ->
                        screen.confirm(t(R.string.invalid_shortcut), t(R.string.a_shortcut_is_letters_only), "OK", destructive = false) {}
                    Shortcuts.cleanPhrase(v).isEmpty() ->
                        screen.confirm(t(R.string.empty_phrase), t(R.string.type_the_text_that_should), "OK", destructive = false) {}
                    else -> {
                        if (!isNew && k.lowercase() != key) all.remove(key)
                        all.put(k, v)
                        if (saveShortcuts(all)) back()
                    }
                }
            }
            if (!isNew) action(t(R.string.delete_shortcut), danger = true) {
                screen.confirm(t(R.string.delete_the_shortcut, key), null, t(R.string.delete)) {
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
            message(t(R.string.couldnt_save), t(R.string.your_phone_is_probably_out))
            return false
        }
        // Klawiatura słucha tej zmiany i wczytuje skróty od nowa.
        sp.edit().putLong(Settings.SHORTCUTS_CHANGED, System.currentTimeMillis()).apply()
        return true
    }

    // ---------- Podstrona: kopia danych ----------

    private fun read(name: String) = File(noBackupFilesDir, name).let { if (it.exists()) it.readText() else "" }

    private fun write(name: String, text: String) {
        DataFiles.write(File(noBackupFilesDir, name), text)
    }

    private fun currentData() = BackupData(
        read(Settings.WORDS_FILE), read(Lang.PL.learnedPairs), read(Settings.SHORTCUTS_FILE), read(Settings.PINS_FILE), read(Lang.EN.learnedPairs), read(Settings.MISTAKES_FILE),
        read(Lang.PL.lesson!!),
    )

    // Już zaszyfrowana kopia czeka tu, aż użytkownik wybierze miejsce zapisu.
    private val readyFile get() = File(cacheDir, "kopia.nivertype")

    private fun message(title: String, text: String) = screen.confirm(title, text, "OK", destructive = false, cancel = false) {}

    private fun backupPage() {
        val (words, pairs, shortcuts, pins) = currentData().counts()
        screen.group(t(R.string.the_backup_includes), t(R.string.without_settings_clipboard_history_and)) {
            info(t(R.string.learned_words_2), words.toString())
            info(t(R.string.learned_pairs_2), pairs.toString())
            info(t(R.string.shortcuts), shortcuts.toString())
            info(t(R.string.pinned_texts), pins.toString())
        }
        lateinit var first: android.widget.EditText
        lateinit var second: android.widget.EditText
        screen.group(
            t(R.string.save_a_backup),
            t(R.string.at_least_characters_ideally_a, Backup.MIN_PASSWORD),
        ) {
            first = field(t(R.string.backup_password), password = true)
            second = field(t(R.string.repeat_the_password), password = true)
            action(t(R.string.save_to_a_file)) {
                val p = first.text.toString()
                when {
                    p.length < Backup.MIN_PASSWORD -> message(t(R.string.password_too_short), t(R.string.enter_at_least_characters, Backup.MIN_PASSWORD))
                    p != second.text.toString() -> message(t(R.string.passwords_dont_match), t(R.string.enter_the_same_password_twice))
                    else -> prepareBackup(p)
                }
            }
        }
        screen.group(t(R.string.load_a_backup), t(R.string.adds_the_backup_data_to)) {
            action(t(R.string.choose_a_file)) {
                pick(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN_FILE)
            }
        }
    }

    private fun pick(i: Intent, code: Int) {
        try {
            @Suppress("DEPRECATION") startActivityForResult(i, code)
        } catch (e: ActivityNotFoundException) {
            message(t(R.string.no_files_app), t(R.string.this_phone_has_no_system))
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

    private fun prepareBackup(password: String) = work(t(R.string.encrypting), {
        readyFile.writeBytes(Backup.encrypt(currentData(), password))
    }) { r ->
        if (r.isFailure) message(t(R.string.couldnt_prepare_the_backup), t(R.string.check_that_your_phone_has))
        else pick(
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, t(R.string.backup_nivertype, LocalDate.now())),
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

    private fun saveBackup(uri: Uri) = work(t(R.string.saving), {
        val bytes = readyFile.readBytes()
        (contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes) }
        // Odczyt kontrolny: kopia, której nie da się przeczytać, jest gorsza niż jej brak.
        if (!readLimited(uri).contentEquals(bytes)) throw IOException()
    }) { r ->
        readyFile.delete()
        if (r.isSuccess) { show(); message(t(R.string.backup_saved), t(R.string.remember_the_password_you_cant)) }
        else message(t(R.string.couldnt_save_the_backup), t(R.string.choose_another_place_and_try))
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
        screen.backBar(t(R.string.load_a_backup)) { back() }
        lateinit var pass: android.widget.EditText
        screen.group(footer = t(R.string.the_backup_data_will_be)) {
            pass = field(t(R.string.backup_password), password = true)
            action(t(R.string.load)) { restore(uri, pass.text.toString()) }
        }
    }

    /** Dokłada kopię do plików i mówi klawiaturze, żeby je przeczytała. Zwraca, ile czego doszło. */
    private fun mergeIn(from: BackupData): List<Int> = DataFiles.restore {
        try {
            val before = currentData()
            val after = before.merge(from)
            write(Settings.WORDS_FILE, after.words)
            write(Lang.PL.learnedPairs, after.pairs)
            write(Lang.EN.learnedPairs, after.pairsEn)
            write(Settings.MISTAKES_FILE, after.mistakes)
            write(Lang.PL.lesson!!, after.lesson)
            write(Settings.SHORTCUTS_FILE, after.shortcuts)
            write(Settings.PINS_FILE, after.pins)
            after.counts().zip(before.counts()) { a, b -> maxOf(0, a - b) }
        } finally {
            // Także po błędzie: bez tego klawiatura czekałaby z zapisem na wieść o kopii.
            sp.edit().putLong(Settings.RESTORED, System.currentTimeMillis()).apply()
        }
    }

    private fun restore(uri: Uri, password: String) = work(t(R.string.decrypting), {
        mergeIn(Backup.decrypt(readLimited(uri), password))
    }) { saved ->
        saved.onSuccess { (words, pairs, shortcuts, pins) ->
            page = SetupPage.BACKUP.name
            show()
            message(t(R.string.backup_loaded), t(R.string.added_words_pairs_shortcuts_pinned, words, pairs, shortcuts, pins))
        }.onFailure {
            when (it) {
                is Backup.BadPassword -> message(t(R.string.cant_read_the_backup), t(R.string.the_password_is_different_or))
                is Backup.BadFile -> message(t(R.string.this_isnt_a_nivertype_backup), t(R.string.choose_a_file_ending_in))
                else -> message(t(R.string.couldnt_load_the_backup), t(R.string.the_file_cant_be_read))
            }
        }
    }

    // ---------- Pomocnicze ----------

    private fun put(key: String, on: Boolean) = sp.edit().putBoolean(key, on).apply()

    private fun keysValue(b: BottomRow) = b.all().filter { it != Extra.NONE }
        .joinToString(", ") { short(it).lowercase() }.ifEmpty { t(R.string.none_2) }.replaceFirstChar { it.uppercase() }

    private fun short(e: Extra) = when (e) {
        Extra.NONE -> t(R.string.none)
        Extra.GLOBE -> t(R.string.globe)
        Extra.EMOJI -> t(R.string.emoji)
        Extra.PERIOD -> t(R.string.period)
        Extra.COMMA -> t(R.string.comma)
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
        enabledValue?.text = if (enabled) t(R.string.on_3) else t(R.string.off_3)
        selectedValue?.text = if (selected) t(R.string.selected) else t(R.string.another_one)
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
        // Lista pokazuje też własne poprawki.
        return (if (f.exists()) f.readLines().count { it.contains('\t') } else 0) + Mistakes.parse(read(Settings.MISTAKES_FILE)).all().size
    }

    private fun learnedPairs(): Int = Lang.values().sumOf { l ->
        val f = File(noBackupFilesDir, l.learnedPairs)
        if (f.exists()) f.readLines().count { it.contains('\t') } else 0
    }

    private fun pinnedCount(): Int {
        val f = File(noBackupFilesDir, Settings.PINS_FILE)
        return if (f.exists()) f.readLines().count { it.isNotEmpty() } else 0
    }

    companion object {
        const val NOTIFY = "android.permission.POST_NOTIFICATIONS"
        const val NOTIFY_ASKED = "pytano_o_powiadomienia"
        /** Nazwa [SetupPage], którą otworzyć od razu (z przewodnika). */
        const val EXTRA_PAGE = "strona_start"
        const val EXTRA_MIC = "mikrofon"
        /** Prośba o folder ze zrzutami (z karty w schowku). */
        const val EXTRA_SHOTS = "zrzuty"
        private const val EDIT = "skrot:"
        private const val WORDS = "slowa"
        private const val PAIRS = "pary"
        private const val REPORTS = "zgloszenia"
        private const val REPORT = "zgloszenie"
        private const val LIST_STEP = 100
        /** Otwiera od razu „Co nowego” (z powiadomienia po aktualizacji). */
        const val EXTRA_NEWS = "nowosci"
        private const val RESTORE = "wczytaj:"
        private const val SAVE_FILE = 2
        private const val OPEN_FILE = 3
        private const val SHOTS_FOLDER = 4
    }
}
