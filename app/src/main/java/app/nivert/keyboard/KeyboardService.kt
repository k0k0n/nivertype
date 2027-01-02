package app.nivert.keyboard

import android.Manifest
import android.annotation.TargetApi
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import java.io.File
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/**
 * Prywatność: tekst idzie wyłącznie do aktywnego pola. Nic nie jest logowane ani wysyłane.
 * Jedyny zapis to lista nowych słów (UserWords), za zgodą i z wyłącznikiem w ustawieniach:
 * same słowa z licznikiem, nigdy w hasłach ani w polach, które proszą o brak uczenia.
 */
class KeyboardService : InputMethodService(), KeyboardView.Listener {

    private var view: KeyboardView? = null
    private var frame: KeyboardFrame? = null
    private var fieldId = 0
    private var inputType = 0
    private var lastSpace = 0L
    private var suggestOn = false
    /** Pasek adresu i wyszukiwarki: słowa tylko do stuknięcia, samo nic się nie zmienia. */
    private var hintOnly = false
    private var hasSelection = false
    private var learnOn = false
    // Spacja dodana razem z podpowiedzią: przecinek albo kropka wskoczą przed nią.
    private var autoSpace = false
    // Ostatnia autokorekta: backspace zaraz po niej przywraca wpisane słowo.
    private var lastFix: Fix? = null
        set(v) {
            field = v
            Lesson.fixed = v != null
        }
    // Słowa, które w tym polu cofnięto: autokorekta już ich nie rusza. Tylko w pamięci.
    private val kept = HashSet<String>()

    /** Cofnięte poprawki oczywistych literówek: wpisane -> odrzucone. Następna spacja próbuje innego słowa. */
    private val rejected = HashMap<String, MutableSet<String>>()

    /** [words]: słowa zmienione przez kontekst, po cofnięciu zostają w spokoju. */
    private class Fix(val typed: String, val fixed: String, val sep: String, val words: List<String> = emptyList()) {
        fun before(sep: String) = Fix(typed, fixed, sep, words)
    }

    // Słowa z paska: ktoś je wybrał, więc kontekst ich nie zmienia.
    private val chosen = ArrayList<String>()

    // Ostatnie słowo z gestu i jego alternatywy (w pasku). Backspace zaraz potem kasuje całe słowo.
    private var swiped: Swiped? = null
    // Co naprawdę wpisano, zanim zmieniła to autokorekta: poprawione (małymi literami) -> wpisane.
    // Dwa ostatnie słowa, tylko w pamięci: po następnym słowie kontekst wybiera jeszcze raz.
    private val originals = ArrayList<Pair<String, String>>()
    /** Słowa zmienione przez reguły: model ich nie cofa. */
    private val settled = ArrayList<String>()
    /** [before]: co klawiatura zmieniła tuż przed gestem (przecinek). Cofnie to drugi backspace, pierwszy kasuje słowo. */
    private class Swiped(val word: String, val alternatives: List<String>, val before: Fix? = null)
    /** Ostatnie słowa z gestu i inne, do których ten sam ruch też pasuje: tylko na takie wolno je zmienić. */
    private val traces = ArrayList<Pair<String, List<Swipe.Hit>>>()
    // Słowo z gestu jest ze słownika: autokorekta go nie rusza (także rzadkiego).
    private var swipedWord: String? = null
    // Powrót kursorem na gotowe słowo: jego kawałki przed kursorem i za nim. Stuknięcie w pasku zmienia całe.
    private var target: Pair<String, String>? = null
    private var typedAt = 0L
    private var returned = false
    private val showTarget = Runnable { suggestForTarget() }

    /** Wszystko, co potrzebne do pisania w jednym języku. Ładuje się w tle; do tego czasu po prostu nie ma podpowiedzi. */
    private class Pack(val lang: Lang) {
        @Volatile var dict: Dictionary? = null
        @Volatile var fixer: ContextFixer? = null
        /** Model języka, tylko gdy włączony (kilkanaście MB pamięci). */
        @Volatile var model: WordModel? = null
        var modelAsked = false
        val nextReady = java.util.concurrent.CountDownLatch(1)
        /** Następne słowo: pary z korpusu napisów i pary nauczone (za zgodą, samo „słowo -> słowo”). */
        @Volatile var next: NextWords? = null
        var pairs = UserPairs()
        private var habits: Pair<UserPairs, Habits>? = null
        /** Jak pisze właściciel telefonu. Lista par bywa podmieniana na nową, więc pilnujemy, że to ta sama. */
        fun habits(): Habits? {
            val d = dict ?: return null
            return habits?.takeIf { it.first === pairs }?.second ?: Habits(pairs, d).also { habits = pairs to it }
        }
    }

    // Raz wczytany język zostaje w pamięci, żeby powrót do niego był natychmiastowy.
    private val packs = EnumMap<Lang, Pack>(Lang::class.java)
    private var pack = Pack(Lang.PL)
    private val lang get() = pack.lang
    /** Język wybrany na spacji. Przy dwóch językach naraz [pack] zmienia się ze słowa na słowo, a ten zostaje. */
    private var base = Lang.PL
    /** Drugi język, gdy piszemy w obu naraz. */
    private var second: Pack? = null
    private val dict get() = pack.dict
    private val fixer get() = pack.fixer
    private val next get() = pack.next
    private val pairs get() = pack.pairs
    private var user = UserWords()
    private var mistakes = Mistakes()
    private var aim = Aim()
    private val aimFile get() = File(noBackupFilesDir, Settings.AIM_FILE)
    private val mistakesFile get() = File(noBackupFilesDir, Settings.MISTAKES_FILE)
    private val userFile get() = File(noBackupFilesDir, Settings.WORDS_FILE)
    private fun pairsFile(l: Lang) = File(noBackupFilesDir, l.learnedPairs)
    // Emoji: szukanie (dane z CLDR) i ostatnio użyte (za zgodą, same emoji).
    @Volatile private var emojiSearch: EmojiSearch? = null
    private var emojiLoading = false
    private var emojiLanguage = ""
    private var recent = RecentEmoji()
    private val recentFile get() = File(noBackupFilesDir, Settings.RECENT_FILE)
    // Zamiana tekstu: skróty wpisane przez użytkownika w ustawieniach.
    @Volatile private var shortcuts = Shortcuts()
    private val shortcutsFile get() = File(noBackupFilesDir, Settings.SHORTCUTS_FILE)

    // Schowek: teksty tylko w pamięci, obrazy w pamięci podręcznej aplikacji. Znika po godzinie.
    private val thumbs = HashMap<String, Bitmap>()
    private val clips = Clips(dropped = { f ->
        // Razem z kopią w innym formacie, jeśli powstała przy wklejaniu.
        for (e in listOf("png", "jpg")) File(f.parentFile, "${f.nameWithoutExtension}.$e").delete()
        f.delete()
        thumbs.remove(f.name)
    })
    private var clipProblem: String? = null
    private val pinsFile get() = File(noBackupFilesDir, Settings.PINS_FILE)
    private var clipManager: ClipboardManager? = null
    private var lastClipTime = 0L
    private var lastImage = 0L
    // Po kolei, żeby najnowszy obraz był pierwszy.
    private val images = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val onClipChanged = ClipboardManager.OnPrimaryClipChangedListener { checkClip(); readClip(); refreshSuggestions() }
    private val expireClips = Runnable { showClips() }

    private lateinit var sp: SharedPreferences
    private var prefs = Prefs()

    // Zmiana w ustawieniach działa od razu, także w otwartej klawiaturze.
    private val onPrefs = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Settings.CLEAR_WORDS) {
            user = UserWords()
            erase(userFile)
            mistakes = Mistakes()
            erase(mistakesFile)
        }
        if (key == Settings.CLEAR_PAIRS) {
            for (p in packs.values) p.pairs = UserPairs()
            for (l in Lang.values()) erase(pairsFile(l))
            forgetLessons()
        }
        if (key == Settings.CLEAR_AIM) {
            aim = Aim()
            erase(aimFile)
        }
        if (key == Settings.CLEAR_PINS) {
            pinsRound++
            clips.clearPins()
            erase(pinsFile)
            showClips()
        }
        if (key == Settings.SHOTS) {
            shotFolder = null
            shotsSeen.clear()
        }
        if (key == Settings.SHORTCUTS_CHANGED) loadShortcuts()
        if (key == Settings.RESTORED) {
            // Ustawienia już połączyły kopię z plikami. Dokładamy to, czego klawiatura nauczyła się od ostatniego zapisu.
            // Do tych samych list, a nie do nowych: wyczyszczone w tym czasie nie wrócą, a dopisane nie przepadną.
            known = DataFiles.round
            val words = user
            bring(words, userFile, { t -> UserWords.parse(t) }) { words.merge(it); refreshSuggestions() }
            val own = mistakes
            bring(own, mistakesFile, { t -> Mistakes.parse(t) }) { own.merge(it) }
            for (p in packs.values) {
                val pairs = p.pairs
                bring(pairs, pairsFile(p.lang), { t -> UserPairs.parse(t) }) { pairs.merge(it) }
                p.model?.let { bringLesson(p.lang, it) }
            }
            loadPins(instead = true)
            loadShortcuts()
        }
        if (key == Settings.CLEAR_EMOJI) {
            recent = RecentEmoji()
            erase(recentFile)
            view?.setRecentEmoji(emptyList())
        }
        prefs = Settings.load(sp)
        aimView()
        if (prefs.lang != base || prefs.bilingual != (second != null)) switchTo(prefs.lang)
        packs.values.forEach(::loadModel)
        if (prefs.langs != emojiLangs) loadEmoji()
        if (!prefs.clipboard) clips.clear()
        if (!prefs.clipboard || key == Settings.SHOTS || key == Settings.SHOTS_HINT) showClips()
        frame?.applySettings(prefs)
        view?.setRecentEmoji(if (prefs.recentEmoji) recent.items else emptyList())
        refreshShift()
        refreshSuggestions()
    }

    override fun onCreate() {
        super.onCreate()
        sp = Settings.prefs(this)
        prefs = Settings.load(sp)
        sp.registerOnSharedPreferenceChangeListener(onPrefs)
        // Dopiero teraz: o każdej późniejszej kopii powie już nasłuch.
        known = DataFiles.round
        Learned.onForgetWord = { user.forget(it); saveWords() }
        Learned.onForgetPair = { l, a, b -> packs[l]?.let { p ->
            p.pairs.forget(a, b)
            p.model?.let { m -> if (!disk.isShutdown) disk.execute { m.forget(b) } }
        }; saveWords() }
        Learned.onForgetFix = { a, b -> mistakes.forget(a, b); saveWords() }
        val own = mistakes
        bring(own, mistakesFile, { Mistakes.parse(it) }) { own.merge(it) }
        val spots = aim
        bring(spots, aimFile, { Aim.parse(it) }) { spots.merge(it) }
        val words = user
        words.expect()
        bring(words, userFile, { UserWords.parse(it) }) { words.restore(it); refreshSuggestions() }
        val emoji = recent
        bring(emoji, recentFile, { RecentEmoji.parse(it) }) {
            emoji.restore(it)
            view?.setRecentEmoji(if (prefs.recentEmoji) recent.items else emptyList())
        }
        switchTo(prefs.lang)
        loadShortcuts()
        // Obrazy z poprzedniego uruchomienia nie mają już wpisu w historii.
        images.execute { ClipProvider.dir(this).deleteRecursively() }
        loadPins(instead = false)
        clipManager = getSystemService(ClipboardManager::class.java)
        clipManager?.addPrimaryClipChangedListener(onClipChanged)
        subtypeTag = tagOf(getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype)
        loadEmoji()
    }

    // Magazyny, na których plik jeszcze czekamy. Zapis przed wczytaniem skasowałby to, co było w pliku.
    private val loading = HashSet<Any>()
    // Po jednym wpisie na odczyt: kopia wczytana tuż po starcie czeka na ten sam magazyn drugi raz.
    private val waiting = ArrayList<Any>()

    /** Ostatnia kopia, o której wiemy, patrz [DataFiles.round]. */
    private var known = 0

    /** Czyta plik poza głównym wątkiem, w kolejce z zapisami. [put] dostaje wynik w głównym wątku. */
    private fun <T> read(f: File, parse: (String) -> T, done: () -> Unit = {}, put: (T) -> Unit) {
        if (disk.isShutdown) return
        disk.execute {
            try {
                val got = if (f.exists()) parse(f.readText()) else null
                main.post { done(); got?.let(put) }
            } catch (e: java.io.IOException) {
                // Pliku nie da się przeczytać, więc go też nie nadpisujemy.
            }
        }
    }

    private fun <T> bring(store: Any, f: File, parse: (String) -> T, put: (T) -> Unit) {
        loading += store
        waiting += store
        read(f, parse, { waiting.remove(store); if (store !in waiting) loading -= store }, put)
    }

    // Rośnie przy kasowaniu przypiętych: spóźniony odczyt ich nie przywróci.
    private var pinsRound = 0

    /** Zapis przypiętych minął się z kopią: są tylko w pamięci i nie wolno ich zastąpić plikiem. */
    private var pinsUnsaved = false

    /** [instead]: przypięte z pliku zastępują te w pamięci (po wczytaniu kopii). */
    private fun loadPins(instead: Boolean) {
        val round = pinsRound
        read(pinsFile, { it }) {
            if (round != pinsRound) return@read
            if (instead && !pinsUnsaved) clips.clearPins()
            pinsUnsaved = false
            val before = clips.pins
            clips.loadPins(it)
            // Ktoś przypiął coś, zanim plik się wczytał, i zapisał samo to jedno.
            if (before > 0) savePins()
            showClips()
        }
    }

    // Podtyp z systemowej listy klawiatur, żeby reagować tylko na prawdziwą zmianę.
    private var subtypeTag: String? = null

    /** Starszy zapis („en_US”) tylko wtedy, gdy system nie podał nowego. */
    @Suppress("DEPRECATION")
    private fun tagOf(s: InputMethodSubtype?): String? = s?.languageTag?.ifBlank { null } ?: s?.locale?.ifBlank { null }

    /** Język wybrany w systemie. Wyłączonego w ustawieniach nie włączamy. */
    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val tag = tagOf(newSubtype) ?: return
        if (tag == subtypeTag) return
        subtypeTag = tag
        val l = Lang.of(tag) ?: return
        if (l in prefs.langs && l != prefs.lang) Settings.setLang(sp, l)
    }

    /** Miniatury zwolnione z pamięci wracają przy następnym otwarciu klawiatury. */
    private var asleep = false

    /**
     * System prosi o pamięć. Od Androida 14 przychodzą tylko dwa sygnały: klawiatura schowana i aplikacja w tle.
     * Włączone języki zostają do tego drugiego, bo inaczej każda zmiana języka spacją czekałaby na słownik.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < TRIM_MEMORY_RUNNING_LOW) return
        val hard = level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_CRITICAL
        if (view?.emojiOpen != true || !isInputViewShown) {
            emojiSearch = null
            view?.setEmojiSearch(null)
        }
        saveWords()
        packs.values.removeAll { it !== pack && it !== second && it.lang != base && it.pairs !in loading && (hard || it.lang !in prefs.langs) }
        if (level >= TRIM_MEMORY_BACKGROUND && !isInputViewShown) {
            asleep = true
            thumbs.clear()
            view?.setClips(emptyList())
        }
    }

    /** Rozpoczyna wczytywanie języka, jeśli jeszcze go nie ma. */
    private fun load(l: Lang): Pack = packs.getOrPut(l) {
        val p = Pack(l)
        fun open(name: String) = assets.open(name)
        // Słownik jest potrzebny najszybciej, więc nic na niego nie czeka i on na nic nie czeka.
        val near = FutureTask { Neighbors(open(l.context).use { it.readBytes() }) }
        Thread(near).start()
        Thread {
            p.next = NextWords.parse(open(l.next).use { it.readBytes() })
            p.nextReady.countDown()
        }.start()
        // W kolejce z zapisami, bo pary zwolnione przed chwilą z pamięci mogą się jeszcze zapisywać.
        val learned = p.pairs
        learned.expect()
        bring(learned, pairsFile(l), { UserPairs.parse(it) }) { learned.restore(it) }
        Thread {
            val d = Dictionary.parse(open(l.words).bufferedReader().use { it.readText() }, l)
            p.dict = d
            main.post { loadModel(p) }
            // Klawiatura mogła już być otwarta: gesty i podpowiedzi włączają się bez czekania na klawisz.
            main.post { if (isInputViewShown) refreshSuggestions() }
            val read = { name: String -> open(name).use { it.readBytes() } }
            val agreement = if (l == Lang.PL) Agreement.load(d, near.get(), read) else EnglishGrammar.load(read)
            p.fixer = ContextFixer(d, near.get(), agreement, l.shape?.let { s -> SentenceShape(open(s).use { it.readBytes() }) })
        }.start()
        p
    }

    /** Wczytuje albo zwalnia model języka, zależnie od przełącznika. */
    private fun loadModel(p: Pack) {
        val file = p.lang.model ?: return
        if (!prefs.model || !prefs.context) {
            p.model?.let { saveLesson(p.lang, it) }
            p.model = null
            p.modelAsked = false
            return
        }
        val d = p.dict ?: return
        if (p.modelAsked) return
        p.modelAsked = true
        Thread {
            val m = WordModel(assets.open(file).use { it.readBytes() }, d)
            p.nextReady.await()
            p.next?.let { m.offer(it.all()) }
            bringLesson(p.lang, m)
            // W tym czasie ktoś mógł go wyłączyć.
            main.post { if (p.modelAsked) p.model = m }
        }.start()
    }

    /** Zmiana języka pisania: to, co pamiętamy o bieżącym słowie, dotyczyło poprzedniego. */
    private fun switchTo(l: Lang) {
        endVoice()
        base = l
        pack = load(l)
        second = if (prefs.bilingual) prefs.langs.firstOrNull { it != l }?.let(::load) else null
        lastFix = null
        swiped = null
        swipedWord = null
        originals.clear()
        settled.clear()
    }

    override fun onLanguage(step: Int) {
        val on = prefs.langs
        if (on.size < 2) return
        // Zapis w ustawieniach wraca do nas jako onPrefs, więc tam jest cała zmiana.
        Settings.setLang(sp, on[(on.indexOf(prefs.lang) + step).mod(on.size)])
    }

    private var emojiLangs = emptyList<Lang>()

    private fun loadEmoji() {
        val lang = uiLanguage
        emojiLanguage = lang
        emojiLangs = prefs.langs
        fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
        // Szukać można w języku aplikacji i w każdym, w którym się pisze.
        val files = (listOf(lang) + prefs.langs.map { it.code }).distinct()
        emojiLoading = true
        Thread {
            val s = EmojiSearch.parse(files.joinToString("\n") { read("emoji_$it.txt") }, files.joinToString("\n") { read("emoji_hasla_$it.txt") })
            main.post {
                // Język mógł się zmienić w trakcie: wtedy czekamy na nowsze wczytanie.
                if (files != (listOf(emojiLanguage) + emojiLangs.map { it.code }).distinct()) return@post
                emojiLoading = false
                emojiSearch = s
                view?.setEmojiSearch(s)
            }
        }.start()
    }

    override fun onEmojiOpen() { if (emojiSearch == null && !emojiLoading) loadEmoji() }

    override fun onCreateInputView(): View {
        // Zmiana języka telefonu buduje widok od nowa.
        if (emojiLanguage != uiLanguage) loadEmoji()
        val v = KeyboardView(this, this)
        val f = KeyboardFrame(this, v) { Settings.setHand(sp, it) }
        f.applySettings(prefs)
        frame = f
        emojiSearch?.let(v::setEmojiSearch)
        v.setRecentEmoji(if (prefs.recentEmoji) recent.items else emptyList())
        view = v
        aimView()
        window?.window?.let { w ->
            w.navigationBarColor = v.backgroundColorInt
            // Bez tego Android 15+ kładzie na trzech przyciskach nawigacji półprzezroczysty pas w innym kolorze.
            w.isNavigationBarContrastEnforced = false
            val flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val old = w.decorView.systemUiVisibility
            w.decorView.systemUiVisibility = if (v.isDark) old and flag.inv() else old or flag
        }
        return f
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        field?.forget()
        // Przeglądarki i niektóre aplikacje przechodzą między polami „restartem”: poznajemy to po typie pola.
        val newField = !restarting || info.inputType != inputType || info.fieldId != fieldId
        // Dyktowanie z poprzedniego pola nie może pisać w nowym, a już na pewno nie w haśle.
        if (newField) endVoice()
        inputType = info.inputType
        fieldId = info.fieldId
        lastSpace = 0
        hasSelection = info.initialSelStart != info.initialSelEnd
        // Hasła, adresy i e-maile bez podpowiedzi. Prośbę pola o ich brak szanujemy, chyba że to zwykły tekst.
        val full = isPlainText() &&
            (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0 || prefs.everywhere && isProse())
        hintOnly = !full && isSearch(info)
        suggestOn = full || hintOnly
        learnOn = isPlainText() &&
            info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
        autoSpace = false
        lastFix = null
        swiped = null
        swipedWord = null
        if (newField) {
            kept.clear()
            rejected.clear()
            chosen.clear()
            originals.clear()
            traces.clear()
            done.clear()
            settled.clear()
            undone = null
            asked.clear()
            returned = true
        }
        // Skopiowane, gdy klawiatura nie działała (system mógł ją zamknąć).
        checkClip()
        readClip()
        readShots(force = false)
        asleep = false
        showClips()
        if (newField) {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            val digits = cls == InputType.TYPE_CLASS_NUMBER ||
                cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
            view?.startField(
                if (digits) Page.NUMBERS else Page.LETTERS,
                enterLabel(info),
                showPreview = !isPassword(),
                emojiRow = isPlainText(),
            )
            aimView()
        } else view?.updateField(enterLabel(info), showPreview = !isPassword(), emojiRow = isPlainText())
        refreshShift()
        refreshSuggestions()
    }

    override fun onDestroy() {
        sp.unregisterOnSharedPreferenceChangeListener(onPrefs)
        Learned.onForgetWord = null
        Learned.onForgetPair = null
        endVoice()
        clipManager?.removePrimaryClipChangedListener(onClipChanged)
        main.removeCallbacksAndMessages(null)
        fading?.destroy()
        fading = null
        images.shutdown()
        clips.clear()
        saveWords()
        doubts.shutdownNow()
        disk.shutdown()   // zlecone zapisy jeszcze się wykonają
        super.onDestroy()
    }

    override fun onFinishInput() {
        hearOut()
        saveWords()
        super.onFinishInput()
    }

    // ---------- Menedżer haseł (Android 11+) ----------

    // Numer pola: przyciski przychodzą osobno i z opóźnieniem, spóźnione odrzucamy.
    private var loginsFor = 0

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting || attribute?.inputType != inputType) clearLogins()
    }

    private fun clearLogins() {
        loginsFor++
        frame?.setLogins(emptyList())
    }

    @TargetApi(30)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        // System pyta czasem, zanim powstanie widok klawiatury, więc motyw bierzemy z telefonu.
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        return if (prefs.autofill) Logins.request(this, dark) else null
    }

    /** Lista od menedżera haseł. Nie znamy jej treści: dostajemy gotowe widoki rysowane przez system. */
    @TargetApi(30)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        clearLogins()
        if (!prefs.autofill) return false
        val field = loginsFor
        Logins.inflate(this, response) { if (field == loginsFor) frame?.setLogins(it) }
        return true
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        clearLogins()
        endVoice()
        view?.cancelAll()
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd,
        )
        field?.forget()
        hasSelection = newSelStart != newSelEnd
        // Kursor ruszył się sam z siebie, nie od pisania: ktoś wrócił do wcześniejszego miejsca.
        returned = SystemClock.uptimeMillis() - typedAt > 400
        // Spacja przed kursorem nie jest już tą, którą przed chwilą dodała klawiatura.
        if (returned || hasSelection) autoSpace = false
        refreshShift()
        refreshSuggestions()
    }

    // Bez pełnoekranowego edytora w poziomie.
    override fun onEvaluateFullscreenMode() = false

    // ---------- Zdarzenia z klawiatury ----------

    override fun onText(text: String) {
        endVoice()
        typing()
        lastSpace = 0
        swiped = null
        lastFix = null
        val ic = currentInputConnection ?: return
        val closing = if (autoSpace) TextLogic.closingAfterSpace(text, ic.getTextBeforeCursor(128, 0), prefs.smartPunctuation && isPlainText(), lang) else null
        if (closing != null) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(closing.delete, 0)
            ic.commitText(closing.text, 1)
            ic.endBatchEdit()
            return   // spacja za znakiem dalej jest nasza
        }
        // „(zamiast szklo)”: nawias i cudzysłów też kończą słowo.
        val shut = text.length == 1 && text[0] in CLOSING && ic.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetter() == true
        val shutFix = if (shut) {
            val typed = Words.currentWord(ic.getTextBeforeCursor(48, 0))
            val fix = autoCorrect()
            learnWord()
            finished(typed)
            contextFix(fix, "") ?: fix?.let { Fix(it.first, it.second, "") }
        } else null
        val smart = if (prefs.smartPunctuation && isPlainText())
            TextLogic.smartPunctuation(text, ic.getTextBeforeCursor(1, 0), if (second != null && text == "'") Lang.EN else lang) else null
        if (smart != null) {
            ic.beginBatchEdit()
            if (smart.delete > 0) ic.deleteSurroundingText(smart.delete, 0)
            ic.commitText(smart.text, 1)
            ic.endBatchEdit()
            autoSpace = false
            if (shutFix != null && smart.delete == 0) lastFix = shutFix.before(smart.text)
            return
        }
        val punct = text.length == 1 && text[0] in PUNCTUATION
        if (punct) {
            val typed = Words.currentWord(ic.getTextBeforeCursor(48, 0))
            val fix = autoCorrect()
            learnWord()
            finished(typed)
            if (text[0] in ".!?") {
                learnPair(" ")   // ostatnie słowo zdania nie doczeka się spacji
                sentenceOver = true
            }
            val dot = autoDot(fix, text)
            val near = contextFix(fix, text) ?: dot
            if (fix != null || near != null) {
                ic.commitText(text, 1)
                lastFix = near ?: Fix(fix!!.first, fix.second, text)
                autoSpace = false
                return
            }
        }
        // Spacja przed znakiem: nasza (po podpowiedzi) albo ręczna, gdy włączona inteligentna interpunkcja.
        val fixed = if (hintOnly && autoSpace && text.length == 1 && text[0] in "./:") TextLogic.Smart(1, text)   // „allegro ” + „.” to początek adresu
        else if (autoSpace || (prefs.smartPunctuation && isPlainText()))
            TextLogic.punctuationAfterSpace(text, ic.getTextBeforeCursor(2, 0), autoSpace) else null
        if (fixed != null) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(fixed.delete, 0)
            ic.commitText(fixed.text, 1)
            ic.endBatchEdit()
            // Dalej nasza spacja: "?!" i spacja z przyzwyczajenia nie zrobią podwójnej.
            autoSpace = fixed.text.endsWith(" ")
            return
        }
        ic.commitText(text, 1)
        autoSpace = false
        if (shutFix != null) lastFix = shutFix.before(text)
    }

    override fun onSpace() {
        endVoice()
        typing()
        val ours = autoSpace
        autoSpace = false
        swiped = null
        // Spację dodała już klawiatura (po podpowiedzi albo znaku): druga byłaby podwójna.
        if (ours && currentInputConnection?.getTextBeforeCursor(1, 0)?.toString() == " ") {
            lastSpace = SystemClock.uptimeMillis()
            return
        }
        if (isPlainText() && !hasSelection && TextLogic.spaceIsExtra(currentInputConnection?.getTextBeforeCursor(12, 0), lang)) return
        lastFix = null
        val typed = Words.currentWord(currentInputConnection?.getTextBeforeCursor(48, 0))
        val fix = autoCorrect()
        learnWord()
        finished(typed)
        val ic = currentInputConnection ?: return
        if (fix == null) restoreAddress()
        val dot = autoDot(fix, " ")
        val comma = autoComma() ?: autoZe() ?: contextFix(fix, " ") ?: dot
        if (fix != null || comma != null) {
            ic.commitText(" ", 1)
            // Backspace cofa najpierw przecinek, jeśli był.
            lastFix = comma ?: Fix(fix!!.first, fix.second, " ")
            lastSpace = SystemClock.uptimeMillis()
            learnPair()
            refreshShift()
            return
        }
        val now = SystemClock.uptimeMillis()
        val quick = now - lastSpace < 500
        lastSpace = now
        if (quick && prefs.doubleSpacePeriod && isPlainText() && TextLogic.doubleSpaceMakesPeriod(ic.getTextBeforeCursor(2, 0))) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            lastSpace = 0
        } else {
            ic.commitText(" ", 1)
            learnPair()
        }
        refreshShift()
    }

    override fun onBackspace(wholeWord: Boolean) {
        endVoice()
        typing()
        lastSpace = 0
        autoSpace = false
        val ic = currentInputConnection ?: return
        val sw = swiped
        val fix = lastFix
        // Zaraz po geście backspace kasuje słowo z gestu, a nie poprawkę słowa przed nim.
        val word = sw != null && (fix == null || fix.fixed.endsWith(" ${sw.word}") && fix.typed.endsWith(" ${sw.word}"))
        if (!wholeWord && !word && undoFix()) return
        lastFix = null
        swiped = null
        if (sw != null && Words.currentWord(ic.getTextBeforeCursor(48, 0)) == sw.word &&
            ic.getSelectedText(0).isNullOrEmpty()
        ) {
            ic.deleteSurroundingText(sw.word.length, 0)
            // Zmiana wcześniejszego słowa nie znika z pamięci: cofa ją następny backspace.
            lastFix = fix?.takeIf { it.typed.endsWith(" ${sw.word}") && it.fixed.endsWith(" ${sw.word}") }
                ?.let { Fix(it.typed.dropLast(sw.word.length), it.fixed.dropLast(sw.word.length), "", it.words - sw.word) } ?: sw.before
            return
        }
        if (wholeWord && ic.getSelectedText(0).isNullOrEmpty()) {
            val n = TextLogic.lastWordLength(ic.getTextBeforeCursor(64, 0) ?: "")
            if (n > 0) {
                ic.deleteSurroundingText(n, 0)
                return
            }
        }
        // Zdarzenie DEL obsługuje też zaznaczenie i emoji złożone z kilku znaków.
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun onEnter() {
        endVoice()
        typing()
        lastSpace = 0
        swiped = null
        autoSpace = false
        lastFix = null
        val fix = autoCorrect()
        learnWord()
        if (fix == null) restoreAddress()
        autoDot(fix, "")
        contextFix(fix, "")
        val action = enterAction(currentInputEditorInfo)
        if (action != null) currentInputConnection?.performEditorAction(action)
        else sendKeyChar('\n')
        refreshShift()
    }

    override fun onCursor(direction: Int) {
        endVoice()
        autoSpace = false
        swiped = null
        lastFix = null
        val ic = currentInputConnection ?: return
        // Na krańcu tekstu strzałka przeniosłaby fokus do innego pola.
        val side = if (direction < 0) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
        if (side.isNullOrEmpty()) return
        sendDownUpKeyEvents(
            if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT,
        )
        Lesson.saw(LessonMove.CURSOR)
    }

    // ---------- Ikony w pasku i schowek ----------

    override fun onTool(tool: Tool) {
        if (tool == Tool.ONE_HAND) return Settings.toggleHand(sp)   // nie dotyka tekstu
        endVoice()
        lastSpace = 0
        lastFix = null
        swiped = null
        autoSpace = false
        val ic = currentInputConnection ?: return
        when (tool) {
            Tool.CLIPBOARD -> {
                readShots(force = true)
                showClips()
                view?.openClips()
                clipProblem?.let { view?.showNote(it) }
                clipProblem = null
            }
            Tool.PASTE -> paste(ic)
            Tool.SELECT_ALL -> selectAll(ic)
            Tool.COPY -> ic.performContextMenuAction(android.R.id.copy)
            Tool.CUT -> ic.performContextMenuAction(android.R.id.cut)
            Tool.UNDO -> {
                // Ctrl+Z rozumie więcej aplikacji niż systemowe „cofnij” z menu.
                val before = around(ic)
                ctrl(ic, KeyEvent.KEYCODE_Z)
                later(ic) {
                    if (before != null && around(ic) == before) view?.showNote(t(R.string.nothing_to_undo_or_the))
                }
            }
            Tool.ONE_HAND -> Unit
            Tool.SETTINGS -> startActivity(
                Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun ctrl(ic: InputConnection, key: Int) {
        val t = SystemClock.uptimeMillis()
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0, ctrl))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0, ctrl))
    }

    /** Aplikacja robi swoje osobno, więc skutek sprawdzamy po chwili (o ile to dalej to samo pole). */
    private fun later(ic: InputConnection, check: () -> Unit) {
        main.postDelayed({ if (currentInputConnection === ic) check() }, 250)
    }

    /** Tekst wokół kursora, tylko do porównania „zmieniło się czy nie”. Nigdzie nie zostaje. */
    private fun around(ic: InputConnection): String? {
        val b = ic.getTextBeforeCursor(500, 0) ?: return null
        return "$b\u0000${ic.getTextAfterCursor(500, 0) ?: return null}"
    }

    /** Pewne „puste” tylko, gdy aplikacja odpowiada na oba pytania. */
    private fun isEmptyField(ic: InputConnection) =
        ic.getTextBeforeCursor(1, 0)?.isEmpty() == true && ic.getTextAfterCursor(1, 0)?.isEmpty() == true && !hasSelection

    /** Prośba do aplikacji, a gdy ją zignoruje: ustawienie zaznaczenia wprost i na końcu Ctrl+A. */
    private fun selectAll(ic: InputConnection) {
        if (isEmptyField(ic)) { view?.showNote(t(R.string.the_field_is_empty)); return }
        fun selected() = hasSelection || !ic.getSelectedText(0).isNullOrEmpty()
        ic.performContextMenuAction(android.R.id.selectAll)
        later(ic) {
            if (selected()) return@later
            val all = ic.getExtractedText(ExtractedTextRequest(), 0)
            val n = all?.text?.length ?: 0
            if (n > 0) ic.setSelection(0, all.startOffset + n)
            later(ic) second@{
                if (selected()) return@second
                ctrl(ic, KeyEvent.KEYCODE_A)
                later(ic) { if (!selected()) view?.showNote(t(R.string.this_app_doesnt_let_you)) }
            }
        }
    }

    private fun paste(ic: InputConnection) {
        val cm = clipManager
        if (cm?.hasPrimaryClip() != true) { view?.showNote(t(R.string.the_clipboard_is_empty)); return }
        val isText = cm.primaryClipDescription?.hasMimeType("text/*") == true
        if (!isText) {
            // Obraz: najpierw wprost do pola, a gdy się nie da, zwykłe wklejenie.
            val time = cm.primaryClipDescription?.timestamp
            val clip = clips.items.firstOrNull { it.image != null && it.time == time }
            if (clip != null) sendImage(ic, clip) else pasteImage(ic)
            return
        }
        // Wklejenie w miejsce zaznaczenia może dać ten sam tekst, wtedy nie ma czego porównywać.
        val before = if (!hasSelection) around(ic) else null
        ic.performContextMenuAction(android.R.id.paste)
        if (before != null) later(ic) { if (around(ic) == before) view?.showNote(t(R.string.cant_paste_here)) }
    }

    // Do przygaszania „Wklej”: pytanie do systemu tylko po zmianie schowka, nie przy każdej literze.
    private var hasClip = false

    private fun checkClip() { hasClip = clipManager?.hasPrimaryClip() == true }

    /** Nowa rzecz w systemowym schowku. Poufnych (np. z menedżera haseł) nie czytamy. */
    private fun readClip() {
        if (!prefs.clipboard) return
        val cm = clipManager ?: return
        val about = cm.primaryClipDescription ?: return
        if (about.timestamp == lastClipTime) return
        lastClipTime = about.timestamp
        val now = System.currentTimeMillis()
        if (now - about.timestamp > 60 * 60 * 1000L) return
        if (about.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val clip = cm.primaryClip?.takeIf { it.itemCount > 0 } ?: return
        clipProblem = null
        val text = clip.getItemAt(0).text?.toString()
        // Aplikacje różnie opisują obrazy (czasem tylko jako adres), więc rozstrzyga zawartość.
        val uri = (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri }
        val image = about.hasMimeType("image/*")
        if (uri != null && (image || text == null)) { readImage(uri, image, about.timestamp); return }
        if (text == null) return
        if (clips.addText(text, about.timestamp)) showClips()
    }

    // Zrzuty ekranu: jeden folder wskazany przez użytkownika, tylko odczyt.
    private val shotsSeen = HashSet<String>()
    private var shotFolder: ShotFolder? = null
    private var shotsBusy = false

    /** Nowe zrzuty z ostatniej godziny. Bez [force] zagląda do środka tylko, gdy folder się zmienił. */
    private fun readShots(force: Boolean) {
        if (!prefs.clipboard || shotsBusy || images.isShutdown) return
        val tree = prefs.shots?.let(Uri::parse) ?: return
        val folder = shotFolder?.takeIf { it.tree == tree } ?: ShotFolder(contentResolver, tree).also { shotFolder = it }
        shotsBusy = true
        images.execute {
            var found: List<Shot>? = null
            var problem: String? = null
            try {
                found = folder.read(force)
                if (!folder.sure && found?.none(Shots::isImage) == true) problem = t(R.string.no_screenshots_in_the_chosen)
            } catch (e: SecurityException) {
                problem = t(R.string.no_access_to_the_screenshots)
            } catch (e: Exception) {
                problem = t(R.string.couldnt_look_into_the_screenshots)
            }
            main.post {
                shotsBusy = false
                if (!prefs.clipboard || prefs.shots != tree.toString()) return@post
                if (problem != null) clipTrouble(problem)
                for (s in Shots.pick(found.orEmpty(), System.currentTimeMillis(), shotsSeen)) {
                    shotsSeen += s.id
                    readImage(folder.uri(s), true, s.time)
                }
            }
        }
    }

    /** Od razu, gdy schowek jest otwarty, a inaczej przy najbliższym otwarciu. */
    private fun clipTrouble(text: String) {
        if (view?.clipsOpen == true) view?.showNote(text) else clipProblem = text
    }

    /** Okno wyboru folderu może otworzyć tylko aktywność. */
    private fun askShots() = startActivity(
        // Własna akcja: bez niej system tylko pokazałby już otwarte ustawienia, bez tej prośby.
        Intent(this, SetupActivity::class.java).setAction(SetupActivity.EXTRA_SHOTS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(SetupActivity.EXTRA_SHOTS, true),
    )

    /** Kopia obrazu: system zabiera dostęp do oryginału, gdy skopiujemy coś następnego. */
    private fun readImage(uri: Uri, sure: Boolean, time: Long) {
        if (uri.scheme != "content" || uri.authority == ClipProvider.AUTHORITY || images.isShutdown) return
        lastImage = maxOf(lastImage + 1, time)
        val id = lastImage
        images.execute {
            val dir = ClipProvider.dir(this).apply { mkdirs() }
            val tmp = File(dir, "$id.tmp")
            var problem: String? = null
            try {
                // Inne pliki (np. PDF) nas nie interesują.
                if (!sure && contentResolver.getType(uri)?.startsWith("image/") != true) return@execute
                val whole = contentResolver.openInputStream(uri)?.use { copyLimited(it, tmp) }
                val thumb = if (whole == true) thumbnail(tmp) else null
                if (whole == false) problem = t(R.string.the_image_is_too_big)
                else if (thumb == null) problem = t(R.string.couldnt_read_the_copied_image)
                else {
                    // Format z samego pliku: opis bywa ogólny („image/*”) albo błędny. Inne niż nasze -> JPEG.
                    val real = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        .also { BitmapFactory.decodeFile(tmp.path, it) }.outMimeType
                    val mime = real?.takeIf { Clips.extension(it) != null } ?: "image/jpeg"
                    val file = File(dir, "$id.${Clips.extension(mime)}")
                    val saved = if (mime == real) tmp.renameTo(file) else convert(tmp, file, mime)
                    if (saved) main.post {
                        if (!prefs.clipboard) { file.delete(); return@post }
                        thumbs[file.name] = thumb
                        clips.addImage(file, mime, time)
                        showClips()
                    } else problem = t(R.string.couldnt_read_the_copied_image)
                }
            } catch (e: SecurityException) {
                problem = t(R.string.the_app_didnt_give_access)
            } catch (e: Exception) {
                problem = t(R.string.couldnt_read_the_copied_image)
            } catch (e: OutOfMemoryError) {
                problem = t(R.string.the_image_is_too_big_2)
            } finally {
                tmp.delete()
            }
            if (problem != null && sure) main.post { clipTrouble(problem) }
        }
    }

    /** Ten sam obraz w innym formacie (najwyżej ok. 16 mln pikseli, żeby starczyło pamięci). */
    private fun convert(from: File, to: File, mime: String): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(from.path, o)
        var sample = 1
        while (o.outWidth.toLong() * o.outHeight / (sample.toLong() * sample) > 16_000_000) sample *= 2
        val b = BitmapFactory.decodeFile(from.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return false
        val format = if (mime == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val ok = to.outputStream().use { b.compress(format, 95, it) }
        b.recycle()
        if (!ok) to.delete()
        return ok
    }

    /** False, gdy obraz jest większy niż limit. */
    private fun copyLimited(from: java.io.InputStream, to: File): Boolean {
        val buf = ByteArray(64 * 1024)
        var total = 0
        to.outputStream().use { o ->
            while (true) {
                val n = from.read(buf)
                if (n < 0) return total > 0
                total += n
                if (total > Clips.MAX_IMAGE) return false
                o.write(buf, 0, n)
            }
        }
    }

    private fun thumbnail(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= 400) sample *= 2
        // Bardzo wysokie zrzuty (przewijane) też mają być małe w pamięci.
        while (o.outWidth.toLong() * o.outHeight / (sample.toLong() * sample) > 2_000_000) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Miniatury zwolnione z pamięci czytamy jeszcze raz z kopii obrazów. */
    private fun wakeThumbs() {
        for (f in clips.items.mapNotNull { it.image }) {
            if (f.name in thumbs || images.isShutdown || !waking.add(f.name)) continue
            images.execute {
                val b = try { thumbnail(f) } catch (e: OutOfMemoryError) { null }
                main.post {
                    // Nieczytelny plik zostaje na liście, żeby nie próbować w kółko.
                    if (b == null || clips.items.none { it.image == f }) return@post
                    waking -= f.name
                    thumbs[f.name] = b
                    showClips()
                }
            }
        }
    }

    private val waking = HashSet<String>()

    /** Odświeża karty w widoku i pilnuje, żeby stare znikały także bez pisania. */
    private fun showClips() {
        val now = System.currentTimeMillis()
        clips.expire(now)
        val hint = if (prefs.clipboard && prefs.shots == null && prefs.shotsHint) {
            listOf(KeyboardView.ClipCard(SHOTS_CARD, t(R.string.screenshots_in_the_clipboard_tap), null, action = true))
        } else emptyList()
        if (!asleep) {
            wakeThumbs()
            view?.setClips(hint + clips.items.map { KeyboardView.ClipCard(it.id, it.text, it.image?.let { f -> thumbs[f.name] }, it.pinned, clips.canPin(it)) })
        }
        main.removeCallbacks(expireClips)
        clips.items.filter { !it.pinned }.minOfOrNull { it.time }?.let {
            main.postDelayed(expireClips, (it + 60 * 60 * 1000L - now).coerceAtLeast(1000))
        }
    }

    override fun onClipDelete(id: Long) {
        if (id == SHOTS_CARD) {
            sp.edit().putBoolean(Settings.SHOTS_HINT, false).apply()
            view?.showNote(t(R.string.turn_on_screenshots_in_settings))
            return
        }
        val pinned = clips.find(id)?.pinned == true
        clips.remove(id)
        if (pinned) savePins()
        showClips()
    }

    override fun onClipPin(id: Long) {
        val changed = if (clips.find(id)?.pinned == true) clips.unpin(id, System.currentTimeMillis()) else clips.pin(id)
        if (changed) savePins()
        showClips()
    }

    /** Od razu na dysk: przypięcie to świadoma decyzja, a system może zamknąć klawiaturę. */
    private fun savePins() {
        if (clips.pins == 0) { erase(pinsFile); return }
        // Brak miejsca: tekst zostaje przypięty do zamknięcia klawiatury.
        save(pinsFile, clips.serializePins()) { pinsUnsaved = true }
    }

    override fun onClipClear() { clips.clear(); showClips() }

    override fun onClip(id: Long) {
        if (id == SHOTS_CARD) return askShots()
        val clip = clips.find(id) ?: return
        val ic = currentInputConnection ?: return
        view?.closeClips()
        lastFix = null
        autoSpace = false
        if (clip.text != null) { ic.commitText(clip.text, 1); return }
        sendImage(ic, clip)
    }

    /** Obraz wprost do pola, w formacie, który ono przyjmuje. Inaczej próbujemy zwykłego wklejenia. */
    private fun sendImage(ic: InputConnection, clip: Clip) {
        val file = clip.image ?: return
        val mime = clip.mime ?: return
        val to = Clips.sendAs(mime, currentInputEditorInfo?.contentMimeTypes?.toList().orEmpty())
        if (to == null) { pasteImage(ic, clip); return }
        fun send(f: File) {
            val info = InputContentInfo(ClipProvider.uri(f), ClipDescription(t(R.string.image), arrayOf(to)), null)
            if (!ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) pasteImage(ic, clip)
        }
        if (to == mime) { send(file); return }
        val other = File(file.parentFile, "${file.nameWithoutExtension}.${Clips.extension(to)}")
        Thread {
            val ok = try { other.isFile || convert(file, other, to) } catch (e: Exception) { false } catch (e: OutOfMemoryError) { false }
            main.post {
                if (currentInputConnection !== ic) return@post
                if (ok) send(other) else view?.showNote(t(R.string.couldnt_prepare_the_image))
            }
        }.start()
    }

    /**
     * Zwykłe „wklej”: działa np. na stronach w przeglądarce, które nie mówią, że przyjmują obrazy.
     * [clip] z historii trafia najpierw z powrotem do schowka systemu.
     */
    private fun pasteImage(ic: InputConnection, clip: Clip? = null) {
        val cm = clipManager ?: return
        var uri = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        if (clip != null && cm.primaryClipDescription?.timestamp != clip.time) {
            val mine = ClipProvider.uri(clip.image ?: return)
            uri = mine
            cm.setPrimaryClip(ClipData(ClipDescription(t(R.string.image), arrayOf(clip.mime ?: return)), ClipData.Item(mine)))
        }
        ic.performContextMenuAction(android.R.id.paste)
        later(ic) {
            // Niektóre pola wpisują sam adres obrazu: sprzątamy go.
            val s = uri?.toString().orEmpty()
            if (s.isNotEmpty() && ic.getTextBeforeCursor(s.length, 0)?.toString() == s) ic.deleteSurroundingText(s.length, 0)
            // Pole nie zdradza, czy obraz wszedł, więc nie udajemy, że wiemy.
            view?.showNote(t(R.string.no_image_this_app_doesnt))
        }
    }

    // ---------- Pisanie głosem ----------

    // Rozpoznawaniem zajmuje się systemowa usługa (domyślnie na telefonie). Tekst idzie tylko do pola.
    private var recognizer: SpeechRecognizer? = null
    private var voicePrefix = ""
    private var voiceCaps = false
    private var voiceShown = ""

    override fun onMic() {
        if (recognizer != null) { recognizer?.stopListening(); return }
        if (!isText() || isPassword()) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(
                // Własna akcja z tego samego powodu co w askShots.
                Intent(this, SetupActivity::class.java).setAction(SetupActivity.EXTRA_MIC)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(SetupActivity.EXTRA_MIC, true),
            )
            return
        }
        startVoice(network = false)
    }

    /**
     * Najpierw zawsze rozpoznawanie na telefonie. [network]: na telefonie nie ma modelu tego języka, a użytkownik
     * wyłączył „Tylko offline”, więc słucha zwykła usługa systemu.
     */
    private fun startVoice(network: Boolean) {
        val r = when {
            network -> SpeechRecognizer.createSpeechRecognizer(this)
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this) -> SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            prefs.voiceOffline -> return voiceMessage(t(R.string.no_speech_recognition_on_this))
            SpeechRecognizer.isRecognitionAvailable(this) -> SpeechRecognizer.createSpeechRecognizer(this)
            else -> return voiceMessage(t(R.string.no_speech_recognition_service))
        }
        val ic = currentInputConnection ?: return
        lastFix = null
        swiped = null
        autoSpace = false
        val prev = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
        voicePrefix = if (prev != null && (prev.isLetterOrDigit() || prev in PUNCTUATION)) " " else ""
        voiceCaps = prefs.autoCaps && ic.getCursorCapsMode(inputType) != 0
        voiceShown = ""
        recognizer = r
        val listener = VoiceListener(network)
        voice = listener
        r.setRecognitionListener(listener)
        view?.setVoice(t(R.string.listening))
        r.startListening(voiceIntent(offline = !network))
    }

    /** Mówimy w tym języku, w którym się pisze. Odmiana angielskiego z listy języków telefonu, a bez niej amerykańska. */
    private fun voiceLanguage(): String {
        if (base == Lang.PL) return "pl-PL"
        val mine = resources.configuration.locales
        return (0 until mine.size()).map { mine[it] }.firstOrNull { it.language == base.code && it.country.isNotEmpty() }?.toLanguageTag() ?: "en-US"
    }

    private fun voiceIntent(offline: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguage())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)

    /** Rozpoznany tekst: wielka litera na początku zdania, spacja przed nim, jeśli trzeba. */
    private fun voiceText(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return voicePrefix + if (voiceCaps) t.replaceFirstChar(Char::uppercaseChar) else t
    }

    private fun firstResult(b: Bundle?) =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private var voice: VoiceListener? = null
    // Rozpoznawanie, które jeszcze tylko prosi system o pobranie modelu języka.
    private var fading: SpeechRecognizer? = null

    /** Osobny dla każdego dyktowania: spóźnione wyniki zakończonego niczego już nie wpiszą. */
    private inner class VoiceListener(private val network: Boolean) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val t = voiceText(firstResult(partialResults))
            if (t.isEmpty() || voice !== this) return
            voiceShown = t
            currentInputConnection?.setComposingText(t, 1)
            view?.setVoice(t.trim())
        }

        override fun onResults(results: Bundle?) {
            if (voice !== this) return
            val t = voiceText(firstResult(results)).ifEmpty { voiceShown }
            val ic = currentInputConnection
            if (t.isNotEmpty()) ic?.commitText(t, 1) else ic?.finishComposingText()
            closeVoice(null)
        }

        override fun onError(error: Int) {
            if (voice !== this) return
            currentInputConnection?.finishComposingText()
            if ((error == 12 || error == 13) && !network && !prefs.voiceOffline &&
                SpeechRecognizer.isRecognitionAvailable(this@KeyboardService)
            ) {
                recognizer?.destroy()
                recognizer = null
                voice = null
                startVoice(network = true)
                return
            }
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> t(R.string.microphone_not_allowed)
                12, 13 -> {
                    // Brak modelu języka na telefonie: Android 13+ może go pobrać.
                    if (Build.VERSION.SDK_INT >= 33) downloadModel()
                    t(R.string.no_speech_model_on_this_phone, base.title)
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> t(R.string.no_network_for_speech_recognition)
                else -> t(R.string.couldnt_recognize_the_speech)
            }
            closeVoice(msg)
        }
    }

    /** Prośba idzie do systemu w tle, a destroy() od razu po niej by ją skasowało. */
    @TargetApi(33)
    private fun downloadModel() {
        val r = recognizer ?: return
        recognizer = null
        fading?.destroy()
        fading = r
        r.triggerModelDownload(voiceIntent(offline = true))
        main.postDelayed({ if (fading === r) { r.destroy(); fading = null } }, 10_000)
    }

    private fun closeVoice(message: String?) {
        recognizer?.destroy()
        recognizer = null
        voice = null
        voiceShown = ""
        if (message != null) voiceMessage(message) else view?.setVoice(null)
        refreshShift()
        refreshSuggestions()
    }

    /** Krótki komunikat w pasku, znika sam. */
    private fun voiceMessage(text: String) {
        val v = view ?: return
        v.setVoice(text)
        v.postDelayed({ if (recognizer == null) v.setVoice(null) }, 2500)
    }

    /** Pisanie czegokolwiek innego kończy dyktowanie; to, co już rozpoznane, zostaje. */
    private fun endVoice() {
        val r = recognizer ?: return
        recognizer = null
        voice = null
        r.cancel()
        r.destroy()
        currentInputConnection?.finishComposingText()
        voiceShown = ""
        view?.setVoice(null)
    }

    override fun onGlobe(longPress: Boolean) {
        if (longPress || !switchToNextInputMethod(false)) {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }
    }

    override fun onSuggestion(word: String) {
        Lesson.saw(LessonMove.SUGGEST)
        endVoice()
        choose(word)
        lastSpace = 0
        swiped = null
        val ic = currentInputConnection ?: return
        if (target != null) {
            // Poprawka wcześniejszego słowa: bez dodatkowej spacji i przecinka.
            lastFix = null
            autoSpace = false
            typing()
            val old = target?.let { it.first + it.second }.orEmpty()
            if (!replaceTarget(ic, word)) refreshSuggestions()
            else {
                val first = originals.lastOrNull { it.first == old.lowercase() }?.second ?: old
                ownFix(first, word, instead = old)
                heardWrong(old, word)
            }
            return
        }
        typing()
        val typed = Words.currentWord(ic.getTextBeforeCursor(48, 0))
        // Spacja tylko wtedy, gdy za kursorem już jej nie ma.
        val after = ic.getTextAfterCursor(1, 0)
        val space = if (after?.firstOrNull()?.isWhitespace() == true) "" else " "
        ic.beginBatchEdit()
        if (typed.isNotEmpty()) ic.deleteSurroundingText(typed.length, 0)
        ic.commitText(word, 1)
        val near = if (space.isEmpty()) null else contextFix(null, space)
        if (space.isNotEmpty()) ic.commitText(space, 1)
        ic.endBatchEdit()
        lastFix = near
        // Stuknięte „wpisane słowo” zamiast poprawki: zostaje i już go nie poprawiamy.
        if (word == typed && word.isNotEmpty() &&
            (dict?.correct(word, sentenceStart = true, pair = follows) != null || shortcuts.expand(word) != null)
        ) keep(word, sure = true)
        autoSpace = space.isNotEmpty()
        if (space.isNotEmpty()) autoComma()?.let { lastFix = it }
        if (space.isNotEmpty()) learnPair()
        if (typed.isNotEmpty()) ownFix(typed, word)
        // Wybrana poprawka: wpisana literówka nie jest jednak czyimś słowem.
        if (word != typed && canLearn() && slipOnly(typed)) user.forget(typed)
        // Wybrane nauczone słowo awansuje. O literówkach decydują same stuknięcia ([keep]).
        if (canLearn() && user.count(word) > 0 && !slipOnly(word)) user.learn(word)
        refreshShift()
    }

    // ---------- Pomocnicze ----------

    private var field: FieldText? = null

    /** To samo pole, ale z pamięcią na czas jednego klawisza (patrz [FieldText]). */
    override fun getCurrentInputConnection(): InputConnection? {
        val ic = super.getCurrentInputConnection() ?: return null.also { field = null }
        return field?.takeIf { it.target === ic } ?: FieldText(ic).also { field = it }
    }

    /** Zaraz ruszy się kursor, ale od pisania. */
    private fun typing() {
        field?.forget()
        typedAt = SystemClock.uptimeMillis()
        returned = false
    }

    private fun canLearn() = learnOn && prefs.learning

    // Koniec tekstu po cofnięciu przecinka albo „że”: w tym miejscu nie wstawiamy ich drugi raz.
    private var undone: String? = null

    private fun ending(text: CharSequence) = text.trimEnd().takeLast(40).toString()

    private fun justUndone(before: CharSequence) = undone == ending(before)

    // Przecinki przed spójnikami i „ze” zamiast „że” to polskie reguły.
    private fun commaOn() = lang == Lang.PL && prefs.commas && isPlainText() && !hintOnly && !hasSelection

    /** Przecinek przed spójnikiem: "wiem że" -> "wiem, że". Zwraca wpis do cofnięcia backspace'em. */
    private fun autoComma(): Fix? {
        if (!commaOn()) return null
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return null
        if (justUndone(before)) return null
        val at = TextLogic.commaAt(before) ?: return null
        val tail = before.substring(at)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(",$tail", 1)
        ic.endBatchEdit()
        // Spacja, która przyjdzie zaraz po tym, jest częścią cofanego kawałka.
        return if (tail.endsWith(" ")) Fix(tail, ",$tail", "") else Fix(tail, ",$tail", " ")
    }

    /** "wiem ze jest" -> "wiem, że jest" (po słowie za "ze" widać, że to nie przyimek). */
    private fun autoZe(): Fix? {
        if (lang != Lang.PL || !correctOn()) return null
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return null
        if (justUndone(before)) return null
        val (at, text) = TextLogic.zeFix(before, prefs.commas) ?: return null
        val tail = before.substring(at)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(text, 1)
        ic.endBatchEdit()
        return Fix(tail, text, " ")
    }

    /** "onet.pl": przy kropce autokorekta mogła zmienić „onet”, a dopiero końcówka mówi, że to adres. */
    private fun restoreAddress() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0) ?: return
        val end = Words.currentWord(before)
        if (end !in Words.DOMAINS || !before.endsWith(".$end")) return
        val name = Words.currentWord(before.dropLast(end.length + 1))
        val typed = originals.lastOrNull { it.first == name.lowercase() }?.second ?: return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(name.length + 1 + end.length, 0)
        ic.commitText("$typed.$end", 1)
        ic.endBatchEdit()
    }

    /**
     * Kropka trafiona zamiast spacji: "czy.sie" -> "czy się". Gdy słowa nie stoją zwykle obok siebie, to raczej
     * koniec zdania bez spacji: "dom.potem" -> "dom. Potem". [last]: co właśnie zmieniła autokorekta.
     */
    private fun autoDot(last: Pair<String, String>?, sep: String): Fix? {
        if (!correctOn() || !isPlainText()) return null
        val d = dict ?: return null
        val f = fixer ?: return null
        val ic = currentInputConnection ?: return null
        if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true) return null
        val before = ic.getTextBeforeCursor(96, 0) ?: return null
        val b = Words.currentWord(before)
        val a = Words.missedSpace(before, b) ?: return null
        if (".${b.lowercase()}" in kept || !d.contains(b)) return null
        val text = when {
            f.together(a, b) || !d.contains(a) && d.rankOf(b) in 0 until COMMON -> " $b"
            d.contains(a) -> ". " + b.replaceFirstChar(Char::uppercaseChar)
            else -> return null
        }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(b.length + 1, 0)
        ic.commitText(text, 1)
        ic.endBatchEdit()
        return Fix("." + if (last?.second == b) last.first else b, text, sep)
    }

    /** Czy słowa często stoją obok siebie (dla sklejonych: „takjest”). */
    private val follows: (String, String) -> Boolean = { a, b ->
        next?.follows(a, b) == true || prefs.context && fixer?.joins(a, b) == true
    }

    /** Oba słowniki, gdy piszemy w dwóch językach naraz i oba już są wczytane. */
    private fun both(): TwoLanguages? {
        val m = packs[base]?.dict ?: return null
        val o = second?.dict ?: return null
        return two?.takeIf { it.first === m && it.second === o }?.third ?: TwoLanguages(m, o).also { two = Triple(m, o, it) }
    }
    private var two: Triple<Dictionary, Dictionary, TwoLanguages>? = null

    /** Wybiera język dla słowa [word], którym kończy się [before]. Przy jednym języku nic nie robi. */
    private fun follow(before: CharSequence?, word: String) {
        val t = both() ?: return
        val m = packs[base] ?: return
        pack = if (t.isMain(TwoLanguages.lastWords(before?.dropLast(word.length) ?: ""), word)) m else second ?: m
    }

    /** Najlepsze słowo o jedną pomyłkę od [typed], poza odrzuconymi. */
    private fun secondChoice(d: Dictionary, typed: String, before: CharSequence?, not: Set<String>): String? {
        val prev = Words.previousWord(before?.dropLast(typed.length))
        val expected = if (prev.isEmpty()) emptyList() else next?.suggest(prev, null, Swipe.EXPECTED).orEmpty()
        return d.similar(typed, expected, limit = 6, fits = touched(typed, withHabits(before, typed, fits(before, typed)))).firstOrNull { it.lowercase() !in not }
    }

    private fun otherPack(): Pack? = if (second == null) null else if (pack === second) packs[base] else second

    /** Autokorekta w języku słowa. Gdy tam nic nie pasuje, próbujemy drugiego: „idę na meetnig”. */
    private fun correctWord(typed: String, before: CharSequence?, deep: Boolean): String? {
        val d = dict ?: return null
        val learned = if (prefs.learning) user else null
        val start = sentenceStart(before, typed)
        val not = rejected[typed.lowercase()]
        if (not != null) return if (typed.lowercase() in kept) null else secondChoice(d, typed, before, not)
        if (learned != null) {
            val low = typed.lowercase()
            if (low !in kept && !d.contains(low) && user.count(low) < UserWords.SURE_USES) {
                // Ktoś już sam tak to poprawiał. Przy kilku możliwościach wybiera zdanie.
                val own = mistakes.wanted(low)
                val fits = if (own.size > 1) withHabits(before, typed, fits(before, typed)) else null
                own.maxByOrNull { (w, n) -> n + (fits?.invoke(w) ?: 0f) }?.let { return Words.matchCase(d.display(it.key), typed) }
            }
            val refused = mistakes.refused(low)
            if (refused.isNotEmpty()) {
                val fix = d.correct(typed, learned, kept, start, deep, follows, touched(typed, withHabits(before, typed, fits(before, typed)))) ?: return null
                return if (fix.lowercase() !in refused) fix else if (d.isClearSlip(low)) secondChoice(d, typed, before, refused) else null
            }
        }
        d.correct(typed, learned, kept, start, deep, follows, touched(typed, withHabits(before, typed, fits(before, typed))))?.let { return it }
        val o = otherPack() ?: return null
        val e = o.dict ?: return null
        if (typed.length < 4 || d.contains(typed) || d.isFoldTwin(typed) || e.contains(typed)) return null
        val was = pack
        pack = o
        val fixed = e.correct(typed, learned, kept, start, deep, follows, touched(typed, withHabits(before, typed, fits(before, typed))))
        if (fixed == null) pack = was
        return fixed
    }

    private fun correctOn() = suggestOn && !hintOnly && prefs.autoCorrect && !hasSelection

    /** Jak słowa pasują do dwóch poprzednich: [before] kończy się słowem [word]. */
    private fun fits(before: CharSequence?, word: String, f: ContextFixer? = fixer): ((String) -> Float)? {
        if (!prefs.context) return null
        val left = before?.dropLast(word.length)
        return f?.fits(Words.previousWord(left), Words.pairBefore(left)?.first.orEmpty())
    }

    /** Do [fits] dochodzi to, jak ktoś zwykle pisze ([Habits]). */
    private fun withHabits(before: CharSequence?, word: String, fits: ((String) -> Float)?, p: Pack = pack): ((String) -> Float)? {
        val gain = habit(p, Words.previousWord(before?.dropLast(word.length))) ?: return fits
        return { w -> (fits?.invoke(w) ?: 0f).let { it + gain(w, it) } }
    }

    private fun habit(p: Pack, prev: String, top: Float = Habits.MOST): ((String, Float) -> Float)? = if (prefs.learnPairs) p.habits()?.gain(prev, top) else null

    /** Do pasowania w zdaniu dochodzi miejsce, w które trafiał palec. */
    private fun touched(typed: String, fits: ((String) -> Float)?): ((String) -> Float)? {
        val t = view?.touches?.of(typed) ?: return fits
        return if (fits == null) t::fits else { w -> fits(w) + t.fits(w) }
    }

    // Ostatnio policzone zdanie: przy kolejnych literach tego samego słowa model już nie liczy.
    private var modelFor: WordModel? = null
    private val modelFits = LinkedHashMap<List<String>, (String) -> Float>()

    /** Model języka: jak słowa pasują do zdania [left]. Null, gdy wyłączony. */
    private fun modelFits(m: WordModel, left: CharSequence): ((String) -> Float)? {
        val before = lastWords(left)
        return modelAfter(m, before)
    }

    // Przy geście wraca pytanie o poprzednie miejsce w zdaniu, więc pamiętamy więcej niż jedno.
    private fun modelAfter(m: WordModel, before: List<String>): ((String) -> Float)? {
        if (modelFor !== m) modelFits.clear()
        modelFor = m
        modelFits[before]?.let { return it }
        return m.fits(before)?.also {
            if (modelFits.size == 3) modelFits.remove(modelFits.keys.first())
            modelFits[before] = it
        }
    }

    private fun swipeFits(own: ((String) -> Float)?, model: ((String) -> Float)?, habit: ((String, Float) -> Float)?): ((String) -> Float)? {
        val fits = Swipe.fits(own, model)
        if (habit == null) return fits
        return { w -> (fits?.invoke(w) ?: 0f) + Swipe.HABIT * habit(w, (model ?: own)?.invoke(w) ?: 0f) }
    }

    /** Do pięciu ostatnich słów bieżącego zdania, małymi literami. */
    private fun lastWords(left: CharSequence, most: Int = 5): List<String> =
        Words.sentenceBefore("$left ", left.length >= LEFT).lowercase().split(' ').map { w -> w.trim { !it.isLetter() } }.filter { it.isNotEmpty() }.takeLast(most)

    /** [fits] do paska: z modelem języka właściwe słowo częściej trafia na pasek już po dwóch literach. */
    private fun barFits(before: CharSequence?, word: String): ((String) -> Float)? {
        val own = fits(before, word)
        val left = currentInputConnection?.getTextBeforeCursor(LEFT, 0)?.dropLast(word.length)
        val more = pack.model?.let { m -> if (left == null) null else modelFits(m, left) }
        return withHabits(before, word, if (more == null) own else { w -> 0.5f * (own?.invoke(w) ?: 0f) + 0.5f * more(w) })
    }

    /** Następne słowa: nauczone i najczęstsze zostają, resztę paska układa model. Gdy znamy już czyjeś nawyki, decydują wszystkie razem. */
    private fun nextWords(list: List<String>, prev: String): List<String> {
        val d = dict
        val habit = habit(pack, prev, NEXT_TOP)
        if (habit != null && d != null) {
            val before = currentInputConnection?.getTextBeforeCursor(LEFT, 0)?.let(::lastWords).orEmpty()
            val m = pack.model?.takeIf { before.isNotEmpty() }
            val fits = m?.let { modelAfter(it, before) } ?: if (prefs.context) fixer?.fits(prev, before.getOrNull(before.size - 2).orEmpty()) else null
            val all = list + next?.suggest(prev, pairs, NEXT_POOL).orEmpty() + m?.next(before, 3).orEmpty()
            return all.distinctBy { it.lowercase() }.sortedByDescending { w ->
                val f = fits?.invoke(w) ?: 0f
                f + habit(w, f) - Math.log(d.rankOf(w).let { if (it < 0) NEW_RANK else it } + 10.0).toFloat() / 0.6931472f
            }.take(3)
        }
        val m = pack.model ?: return list
        val left = currentInputConnection?.getTextBeforeCursor(LEFT, 0) ?: return list
        val before = lastWords(left)
        if (before.isEmpty()) return list
        val sure = maxOf(1, if (prefs.learnPairs) list.count { it in pairs.next(prev) } else 0)
        return (list.take(sure) + m.next(before, 3)).distinctBy { it.lowercase() }.take(3)
    }

    /** Poprawka dla słowa przed kursorem, jeśli trzeba. Zwraca (wpisane, poprawione). */
    private fun correction(): Pair<String, String>? {
        if (!suggestOn || hintOnly || hasSelection) return null
        val ic = currentInputConnection ?: return null
        // Kursor w środku słowa: nie ruszamy.
        if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true) return null
        val before = ic.getTextBeforeCursor(48, 0)
        val typed = Words.currentWord(before)
        follow(ic.getTextBeforeCursor(96, 0), typed)
        // Przed adresami: cyfra przed końcówką słowa wygląda jak kawałek nazwy.
        digitFix(before)?.let { return it }
        if (Words.inAddress(before, typed)) return null
        // Skrót ma pierwszeństwo i działa także przy wyłączonej autokorekcie.
        shortcut(typed)?.let { return typed to it }
        if (!correctOn() || typed == swipedWord) return null
        val fixed = correctWord(typed, before, deep = true) ?: return null
        return typed to fixed
    }

    /** „p9biera” -> „pobiera”. Tylko gdy z literą spod cyfry wychodzi prawdziwe słowo, czasem po dodaniu ogonków. */
    private fun digitFix(before: CharSequence?): Pair<String, String>? {
        if (!correctOn()) return null
        val (typed, meant) = Words.digitSlip(before) ?: return null
        if (typed.lowercase() in kept) return null
        val d = dict ?: return null
        val accented = correctWord(meant, before, deep = false)?.takeIf { Words.fold(Words.lower(it)) == Words.fold(Words.lower(meant)) }
        val fixed = accented ?: meant.takeIf { d.contains(it) || otherPack()?.dict?.contains(it) == true } ?: return null
        return typed to fixed
    }

    /**
     * Poprawka z sąsiednich słów: "u rób" -> "i rób". Patrzy na dwa ostatnie słowa i jedno przed nimi.
     * [last]: ostatnie słowo właśnie zmieniła autokorekta (wpisane, poprawione). [sep]: znak, który zaraz wejdzie.
     * [comma]: przed przedostatnim słowem właśnie stanął przecinek.
     */
    private fun contextFix(last: Pair<String, String>?, sep: String, comma: Boolean = false): Fix? {
        if (!prefs.context || !correctOn()) return null
        val f = fixer ?: return null
        val d = dict ?: return null
        val ic = currentInputConnection ?: return null
        if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true) return null
        val text = ic.getTextBeforeCursor(128, 0) ?: return null
        val (before, a, b) = Words.lastThree(text) ?: return null
        val tail = "$a $b"
        // Tekst czytany od środka słowa: nie wiadomo, co było przed nim.
        if (text.length == 128 && tail.length + before.length + 1 >= 128) return null
        both()?.let { two ->
            val inMain = pack !== second
            if (two.foreign(before, inMain)) return null
            if (a == "i" && lang == Lang.EN && !two.foreign(b, inMain) && two.foreign(b, !inMain) && a !in kept) {
                // „i” wpisane, zanim było wiadomo, że to angielski.
                ic.beginBatchEdit()
                ic.deleteSurroundingText(tail.length, 0)
                ic.commitText("I $b", 1)
                ic.endBatchEdit()
                return Fix(tail, "I $b", sep, listOf(a))
            }
            if (two.foreign(a, inMain) || two.foreign(b, inMain)) return null
        }
        val firstA = originals.lastOrNull { it.first == a.lowercase() }?.second
        val firstB = last?.takeIf { it.second == b }?.first
        fun keep(w: String, first: String?, start: Boolean): Boolean {
            val low = w.lowercase()
            // Słowo z rozdzielonych albo z zamiany tekstu: nie ma jednego „wpisanego”.
            return low in kept || first != null && first.lowercase() in kept || low in chosen || low in d.lang.shortForms || user.count(first ?: low) >= UserWords.MIN_USES ||
                first == null && (w.drop(1).any { it.isUpperCase() } || w[0].isUpperCase() && !start)
        }
        val keepA = keep(a, firstA, sentenceStart(text.dropLast(b.length + 1), a)) || Words.inAddress(text.dropLast(b.length + 1), a)
        val keepB = last != null && firstB == null || keep(b, firstB, false)
        val traceA = trace(a)
        val traceB = trace(b)
        if (!keepA && traceA != null) secondLook(text, before, a, b, traceA, sep, comma)?.let { return it }
        val joined = if (keepA || keepB) null else f.join(before.lowercase(), a.lowercase(), b.lowercase())
        if (joined != null) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(tail.length, 0)
            // „Po za tym” na początku zdania to „Poza tym”.
            val one = Words.matchCase(d.display(joined), firstA ?: a)
            ic.commitText(one, 1)
            ic.endBatchEdit()
            explainPair(text, b, tail, one)
            return Fix(tail, one, sep, listOf(a, b))
        }
        val (x, y) = f.fix(
            before.lowercase(), a.lowercase(), b.lowercase(),
            keepA = keepA, keepB = keepB,
            typedA = (firstA ?: a).lowercase(), typedB = (firstB ?: b).lowercase(),
        ) ?: return if (keepA || traceA != null) null else modelFix(text, a, firstA, b, last, sep)
        if (traceA != null && x != a.lowercase() && !drawn(a, x, traceA) || traceB != null && y != b.lowercase() && !drawn(b, y, traceB)) return null
        val na = if (x == a.lowercase()) a else Words.matchCase(d.display(x), firstA ?: a)
        val nb = if (y == b.lowercase()) b else Words.matchCase(d.display(y), firstB ?: b)
        ic.beginBatchEdit()
        val spare = comma && na != a && text.dropLast(tail.length).endsWith(", ") && !TextLogic.opensClause(na)
        ic.deleteSurroundingText(tail.length + if (spare) 2 else 0, 0)
        ic.commitText((if (spare) " " else "") + "$na $nb", 1)
        ic.endBatchEdit()
        val typedLast = if (last != null && last.second == b) last.first else b
        if (prefs.learning && "$na $nb".lowercase() in mistakes.refused("$a $b")) return null
        val changed = listOfNotNull(a.takeIf { na != a }, typedLast.takeIf { nb != typedLast })
        remember(typedLast, nb)
        if (na != a) settle(na)
        if (nb != b) settle(nb)
        // Literówka, którą chwilę temu uznaliśmy za nowe słowo.
        if (na != a && firstA == null && !d.contains(a) && canLearn()) user.unlearn(a)
        if (nb != b && firstB == null && !d.contains(b) && canLearn()) user.unlearn(b)
        explainPair(text, b, "$a $typedLast", "$na $nb")
        return if (spare) Fix(", $a $typedLast", " $na $nb", sep, changed) else Fix("$a $typedLast", "$na $nb", sep, changed)
    }

    /** Para pisana już tyle razy, że to nie pomyłka. */
    private fun usual(prev: String, word: String) = prefs.learnPairs && prev.isNotEmpty() && pairs.count(prev, word) >= USUAL

    private fun trace(w: String) = traces.lastOrNull { it.first == w.lowercase() }?.second

    /** Czy słowo z gestu [w] wolno zmienić na [to]: te same litery albo ten sam ruch. */
    private fun drawn(w: String, to: String, trace: List<Swipe.Hit>) =
        Words.fold(w.lowercase()) == Words.fold(to) || trace.any { it.word.lowercase() == to }

    /** Gest [a] jeszcze raz, gdy znamy już następne słowo: z podobnych ruchów wygrywa słowo pasujące do obu sąsiadów. */
    private fun secondLook(text: CharSequence, before: String, a: String, b: String, trace: List<Swipe.Hit>, sep: String, comma: Boolean): Fix? {
        val f = fixer ?: return null
        val d = dict ?: return null
        val ic = currentInputConnection ?: return null
        val low = b.lowercase()
        val left = lastWords(text.dropLast(a.length + b.length + 1))
        val both = pack.model?.fits(left, listOf(low))
        val one = pack.model?.let { modelAfter(it, left) }
        fun cost(h: Swipe.Hit): Float {
            val w = h.word.lowercase()
            var bits = f.fits(w, before)?.invoke(low)?.coerceIn(-LOOK_MAX, LOOK_MAX) ?: 0f
            bits *= if (both != null) LOOK else LOOK_ALONE
            if (both != null) bits += LOOK_MODEL * (both(w) - (one?.invoke(w) ?: 0f))
            return h.cost - bits
        }
        val now = trace.firstOrNull { it.word.equals(a, true) } ?: return null
        val better = trace.filter { it !== now && d.contains(it.word) }.minByOrNull(::cost) ?: return null
        if (cost(better) > cost(now) - if (both != null) LOOK_MARGIN else LOOK_MARGIN_ALONE) return null
        val word = Words.matchCase(better.word, a)
        val head = text.dropLast(a.length + b.length + 1)
        // „wiem ze” -> „wiem, że”: przecinek przeszedł już obok, więc wchodzi razem ze słowem.
        val at = if (commaOn() && !comma) TextLogic.commaAt("$head$word") else null
        // „wyszedł, że sklepu” -> „wyszedł ze sklepu”: a tutaj znika.
        val spare = comma && head.endsWith(", ") && !TextLogic.opensClause(word)
        val from = at ?: if (spare) head.length - 2 else head.length
        val typed = text.substring(from)
        val fixed = (if (at != null) "," else "") + (if (spare) " " else head.substring(from)) + "$word $b"
        ic.beginBatchEdit()
        ic.deleteSurroundingText(typed.length, 0)
        ic.commitText(fixed, 1)
        ic.endBatchEdit()
        traces += word.lowercase() to trace
        settle(word)
        heardWrong(a, word)
        explainPair(text, b, "$a $b", "$word $b")
        return Fix(typed, fixed, sep, listOf(a))
    }

    private fun settle(w: String) {
        settled += w.lowercase()
        while (settled.size > 4) settled.removeAt(0)
    }

    /** Model języka patrzy na [a], gdy reguły nic nie znalazły, a następne słowo [b] już jest: „nie kpge tego” -> „nie mogę tego”. */
    private fun modelFix(text: CharSequence, a: String, firstA: String?, b: String, last: Pair<String, String>?, sep: String): Fix? {
        val m = pack.model ?: return null
        val d = dict ?: return null
        val ic = currentInputConnection ?: return null
        val typed = firstA ?: a
        if (typed.length < 2 || a.lowercase() in settled) return null
        // Ktoś po prostu tak pisze.
        if (usual(Words.previousWord(text.dropLast(a.length + b.length + 1)), a)) return null
        val head = text.dropLast(a.length + b.length + 1)
        val before = Words.sentenceBefore(head, text.length >= 128).lowercase().split(' ').map { w -> w.trim { !it.isLetter() } }.filter { it.isNotEmpty() }
        val better = m.better(typed.lowercase(), a.lowercase(), before.takeLast(5), listOf(b.lowercase()), touch = view?.touches?.of(typed)) ?: return null
        // Ktoś już pokazał, o co mu tu chodzi.
        if (prefs.learning && (a.lowercase() in mistakes.wanted(typed) || better.joinToString(" ") in mistakes.refused(typed))) return null
        val now = better.mapIndexed { i, w -> if (i == 0) Words.matchCase(d.display(w), typed) else d.display(w) }.joinToString(" ")
        val tail = "$a $b"
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText("$now $b", 1)
        ic.endBatchEdit()
        val typedLast = if (last != null && last.second == b) last.first else b
        better.forEach(::settle)
        if (firstA == null && !d.contains(a) && canLearn()) user.unlearn(a)
        explainPair(text, b, "$a $typedLast", "$now $b")
        return Fix("$a $typedLast", "$now $b", sep, listOf(a))
    }

    /** Poprawka z sąsiednich słów też ma być na liście „Dlaczego nie poprawiło?”, żeby dało się ją zgłosić. */
    private fun explainPair(text: CharSequence, b: String, typed: String, now: String) {
        if (learnOn && typed != now) Reasons.add(typed, now, Reason.FIXED, Words.sentenceBefore(text.dropLast(b.length + 1), text.length >= 128))
    }

    private fun remember(typed: String, now: String) {
        if (typed != now) originals += now.lowercase() to typed
        while (originals.size > 2) originals.removeAt(0)
    }

    private fun choose(text: String) {
        chosen += Words.lower(text).split(' ').map { w -> w.trim { !it.isLetter() } }
        while (chosen.size > 8) chosen.removeAt(0)
    }

    /** Fraza dla skrótu, chyba że w tym polu ktoś go już cofnął. */
    private fun shortcut(typed: String): String? =
        if (typed.isEmpty() || typed.lowercase() in kept) null else shortcuts.expand(typed)

    private fun loadShortcuts() {
        Thread {
            val f = shortcutsFile
            shortcuts = if (f.exists()) Shortcuts.parse(f.readText()) else Shortcuts()
        }.start()
    }

    /** Powód do ekranu „Dlaczego nie poprawiło?”. Haseł i pól bez uczenia się nie zapisujemy nawet w pamięci. */
    private fun explain(fix: Pair<String, String>?) {
        if (!learnOn) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(SENTENCE, 0)
        val typed = fix?.first ?: Words.currentWord(before)
        if (typed.length < 2) return
        val low = typed.lowercase()
        val d = dict
        Reasons.add(typed, fix?.second, when {
            fix != null -> Reason.FIXED
            !suggestOn || hintOnly -> Reason.FIELD
            !prefs.autoCorrect -> Reason.OFF
            hasSelection -> Reason.SELECTION
            ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true -> Reason.MIDDLE
            Words.inAddress(before, typed) -> Reason.ADDRESS
            typed == swipedWord -> Reason.SWIPED
            d == null -> Reason.LOADING
            low in kept -> Reason.KEPT
            d.contains(typed) || otherPack()?.dict?.contains(typed) == true -> Reason.KNOWN
            prefs.learning && user.count(typed) >= UserWords.MIN_USES -> Reason.LEARNED
            else -> Reason.NOTHING
        }, before?.let { Words.sentenceBefore(it, it.length >= SENTENCE) }.orEmpty())
    }

    private fun autoCorrect(): Pair<String, String>? {
        val fix = correction()
        explain(fix)
        if (fix == null) return null
        val ic = currentInputConnection ?: return null
        // Fraza ze skrótu ma wejść dokładnie taka, jaką zapisał użytkownik: kontekst jej nie zmienia.
        if (shortcut(fix.first) == fix.second) choose(fix.second)
        else if (' ' !in fix.second) remember(fix.first, fix.second)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(fix.first.length, 0)
        ic.commitText(fix.second, 1)
        ic.endBatchEdit()
        return fix
    }

    /** Backspace zaraz po autokorekcie: "się " -> "sie", słowo zostaje zapamiętane jako chciane. */
    private fun undoFix(): Boolean {
        val f = lastFix ?: return false
        lastFix = null
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val tail = f.fixed + f.sep
        if (ic.getTextBeforeCursor(tail.length, 0)?.toString() != tail) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(f.typed, 1)
        ic.endBatchEdit()
        Lesson.saw(LessonMove.UNDO)
        if (f.typed.startsWith(" ")) {
            // Przecinek albo „że”, nie słowo.
            undone = ic.getTextBeforeCursor(64, 0)?.let(::ending)
            return true
        }
        if (f.typed.startsWith(".")) {
            // Kropka zostaje kropką, a słowo za nią takie, jak wpisano.
            kept += f.typed.lowercase()
            kept += f.typed.drop(1).lowercase()
            return true
        }
        // „uzywa” cofnięte po „używa” to zwykle dopisywanie końcówki, nie sprzeciw.
        if (canLearn() && dict?.isFoldTwin(f.typed) != true) mistakes.refuse(f.typed, f.fixed)
        // Policzone tutaj: następna spacja nie liczy tego drugi raz.
        done.lastOrNull()?.takeIf { it.word == f.fixed }?.let { done[done.lastIndex] = Done(it.head, f.typed, f.typed) }
        if (f.words.isNotEmpty()) {
            val (was, now) = lastWords(f.fixed, 9) to lastWords(f.typed, 9)
            if (was.size == now.size) for (i in was.indices) if (was[i] != now[i]) {
                heardWrong(was[i], now[i])
                if (canLearn() && dict?.isFoldTwin(now[i]) != true) mistakes.refuse(now[i], was[i])
            }
            for (w in f.words) if (dict?.contains(w) == true) kept += w.lowercase() else if (dict?.isFoldTwin(w) != true) keep(w)
            return true
        }
        // Słowa bez ogonków („uzywa”) nie chronimy: backspace po poprawce to zwykle chęć dopisania
        // końcówki. Zostawi je stuknięcie „wpisanego słowa” w pasku.
        val low = f.typed.lowercase()
        // „hestem” -> „jestem”, cofnięte: to dalej literówka, tylko od innego słowa. Drugie cofnięcie zostawia wpisane.
        if (dict?.isClearSlip(low) == true && low !in rejected && ' ' !in f.fixed) {
            rejected[low] = mutableSetOf(f.fixed.lowercase())
            return true
        }
        if (dict?.isFoldTwin(f.typed) != true) keep(f.typed)
        return true
    }

    /** Skończone słowo: [head] to tekst przed nim, [typed] co wpisano, [word] co zostało. */
    private class Done(val head: String, val typed: String, val word: String)
    private val done = ArrayList<Done>()

    /**
     * Ktoś skasował słowo i w tym samym miejscu napisał inne: poprzednie było pomyłką, jego albo klawiatury.
     * Tekst przed słowem pamiętamy tylko dla kilku ostatnich słów i tylko w tym polu.
     */
    private fun finished(typed: String) {
        if (!learnOn || hintOnly || typed.length < 2) return
        val before = currentInputConnection?.getTextBeforeCursor(64, 0) ?: return
        val word = Words.currentWord(before)
        if (word.isEmpty()) return
        if (prefs.finger && dict?.contains(word.lowercase()) == true) view?.touches?.of(typed)?.teach(aim, word)
        if (!prefs.learning) return
        val head = before.dropLast(word.length).takeLast(40).toString()
        val old = done.indexOfLast { it.head == head }
        if (old >= 0) {
            val was = done[old]
            while (done.size > old) done.removeAt(old)
            if (!was.word.equals(word, true)) ownFix(was.typed, word, instead = was.word)
        }
        done += Done(head, typed, word)
        while (done.size > 4) done.removeAt(0)
    }

    /** „hestem” zmienione własną ręką na „gestem”. Inne słowo w tym miejscu (zmiana zdania) to nie poprawka. */
    private fun ownFix(typed: String, word: String, instead: String = typed) {
        val a = typed.lowercase()
        val b = word.lowercase()
        val d = dict ?: return
        if (!canLearn() || a == b || a.length < 3 || d.contains(a) || !d.contains(b) && user.count(b) < UserWords.MIN_USES) return
        val (fa, fb) = Words.fold(a) to Words.fold(b)
        if (fa != fb && fb.startsWith(fa) || WordModel.slips(a, b) > OWN_FIX) return
        mistakes.learn(a, b)
        // Klawiatura zrobiła z tego co innego ([instead]).
        if (!instead.equals(typed, true)) mistakes.refuse(a, instead)
    }

    /** Zapamiętane słowo, które wygląda na oczywistą literówkę. */
    private fun slipOnly(word: String) = user.count(word) > 0 && dict?.isClearSlip(word) == true

    /**
     * Słowo, które użytkownik chce zostawić: w pamięci pola, a za zgodą też na liście słów. Backspace po poprawce oczywistej
     * literówki to często pomyłka, więc na stałe zostaje dopiero po dwóch stuknięciach w pasku ([sure]).
     */
    private fun keep(word: String, sure: Boolean = false) {
        kept += word.lowercase()
        // Od razu dwa użycia: autokorekta i podpowiedzi traktują je jak znane słowo.
        val slip = dict?.isClearSlip(word) == true
        val uses = if (!slip) UserWords.MIN_USES else if (!sure) 0 else if (user.count(word) >= UserWords.ONCE_USES) UserWords.SURE_USES else UserWords.ONCE_USES
        if (canLearn()) repeat(maxOf(0, uses - user.count(word))) { user.learn(word) }
    }

    /** Czy słowo zaczyna zdanie (wtedy wielka litera nie znaczy, że to imię). */
    /** Gest: słowo wchodzi od razu, ze spacją przed nim, jeśli trzeba. */
    override fun onSwipe(path: List<Pt>, keys: Map<Char, Pt>, keyW: Float, capital: Boolean) {
        endVoice()
        typing()
        val ic = currentInputConnection ?: return
        // Słowo tuż przed gestem kończy się tutaj: spację wstawiamy sami, więc to, co robi spacja, musi się stać teraz.
        var early: Fix? = null
        if (ic.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetter() == true) {
            if (swiped == null) {
                autoDot(autoCorrect(), " ")
                learnWord()
            }
            early = autoComma() ?: autoZe()
            learnPair(" ")
        }
        // Poprzednie słowo pomaga wybrać między podobnymi ruchami. Czytane na chwilę, nigdzie nie zapisywane.
        val text = ic.getTextBeforeCursor(48, 0)
        val before = Words.wordBeforeSwipe(text)
        val before2 = Words.pairBefore(if (text?.lastOrNull() == ' ') text else "$text ")?.first.orEmpty()
        fun hits(p: Pack): List<Swipe.Hit> {
            val d = p.dict ?: return emptyList()
            val expected = if (before.isEmpty()) emptyList()
            else p.next?.suggest(before, if (prefs.learnPairs) p.pairs else null, Swipe.EXPECTED).orEmpty()
            val own = if (prefs.context) p.fixer?.fits(before, before2) else null
            val more = p.model?.let { modelFits(it, ic.getTextBeforeCursor(LEFT, 0) ?: "") }
            return Swipe.hits(path, keys, keyW, d, limit = TRACES, expected = expected, fits = swipeFits(own, more, habit(p, before)), learned = if (prefs.learning) user else null).map { Swipe.Hit(d.display(it.word), it.cost) }
        }
        val two = both()
        val main = packs[base]
        val other = second
        val found = if (two == null || main == null || other == null) hits(pack) else {
            // O słowie decyduje ruch, w obu słownikach naraz. Język zdania tylko rozstrzyga między podobnymi.
            val lean = GESTURE_LEAN * two.context(TwoLanguages.lastWords(ic.getTextBeforeCursor(96, 0) ?: ""))
            val all = (hits(main).map { Triple(it.word, it.cost - lean, main) } + hits(other).map { Triple(it.word, it.cost + lean, other) }).sortedBy { it.second }
            all.firstOrNull()?.let { pack = it.third }
            all.map { Swipe.Hit(it.first, it.second) }.distinctBy { it.word.lowercase() }.take(TRACES)
        }
        if (found.isEmpty()) return
        lastSpace = 0
        lastFix = null
        autoSpace = false
        val cased = found.take(3).map { if (capital) it.word.replaceFirstChar(Char::uppercaseChar) else it.word }
        val prev = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
        val space = if (prev != null && (prev.isLetterOrDigit() || prev in PUNCTUATION)) " " else ""
        ic.commitText(space + cased[0], 1)
        Lesson.saw(LessonMove.SWIPE)
        // Spacja przed gestem jest już w tekście i kończy cofany kawałek.
        swiped = Swiped(cased[0], cased.drop(1), early)
        swipedWord = cased[0]
        traces += cased[0].lowercase() to found
        while (traces.size > 4) traces.removeAt(0)
        // Wcześniejsze słowo może nie pasować do słowa z gestu.
        lastFix = contextFix(null, "", early != null)
        val now = Words.currentWord(ic.getTextBeforeCursor(48, 0))
        if (now != cased[0]) {
            swiped = Swiped(now, (cased - now).take(2))
            swipedWord = now
        }
        refreshShift()
        refreshSuggestions()
    }

    private fun sentenceStart(before: CharSequence?, word: String): Boolean {
        val rest = before?.dropLast(word.length)?.trimEnd() ?: return true
        return rest.isEmpty() || rest.last() in ".!?…"
    }

    /** Słowo przed kursorem trafia na listę, jeśli nie ma go w słowniku. */
    private fun learnWord() {
        if (!canLearn()) return
        val d = dict ?: return
        val ic = currentInputConnection ?: return
        if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true) return
        val before = ic.getTextBeforeCursor(48, 0)
        val w = Words.currentWord(before)
        if (w.length >= 2 && !Words.inAddress(before, w) && !d.contains(w) && !d.isFoldTwin(w) && !d.isClearSlip(w) &&
            otherPack()?.dict?.let { it.contains(w) || it.isFoldTwin(w) || it.isClearSlip(w) } != true) user.learn(w)
    }

    /** Para „poprzednie słowo -> to słowo” po spacji. Tylko znane słowa, żeby nie uczyć się literówek. */
    private fun learnPair(end: String = "") {
        if (!learnOn || !prefs.learnPairs) return
        val d = dict ?: return
        val (a, b) = Words.pairBefore("${currentInputConnection?.getTextBeforeCursor(96, 0) ?: ""}$end") ?: return
        fun known(w: String) = d.contains(w.lowercase()) || user.count(w) >= UserWords.MIN_USES
        if (!known(a) || !known(b)) return
        pairs.learn(a, b)
        hear("${currentInputConnection?.getTextBeforeCursor(LEFT, 0) ?: ""}$end")
    }

    /** Zdanie dla modelu: [words] to jego słowa, ostatnie [fresh] napisane teraz. Tylko w pamięci. */
    private class Heard(val model: WordModel, val dict: Dictionary, val words: MutableList<String>, val fresh: Int)
    private var heard: Heard? = null
    private var sentenceOver = false

    /**
     * Model uczy się dopiero skończonego zdania. Do tego czasu ktoś może poprawić, skasować albo przyjąć podpowiedź,
     * a pomyłki nie wolno utrwalić.
     */
    private fun hear(text: CharSequence) {
        val m = pack.model ?: return
        val words = lastWords(text, Int.MAX_VALUE)
        if (words.size < 2) return
        var old = heard
        if (old != null && (sentenceOver || old.model !== m || words.size < old.words.size && words[0] != old.words[0])) {
            hearOut()
            old = null
        }
        sentenceOver = false
        // Dłuższe zdanie przesuwa się w oknie, więc liczba słów przestaje rosnąć.
        val more = if (old == null) 1 else old.fresh + if (text.length >= LEFT) 1 else words.size - old.words.size
        heard = Heard(m, dict ?: return, words.toMutableList(), more.coerceIn(1, words.size - 1))
    }

    /** Słowo w zdaniu zmienione już po napisaniu. */
    private fun heardWrong(was: String, now: String) {
        val w = heard?.words ?: return
        val i = w.lastIndexOf(was.lowercase())
        if (i >= 0) w[i] = now.lowercase()
    }

    private fun hearOut() {
        val h = heard ?: return
        heard = null
        if (disk.isShutdown) return
        disk.execute {
            for (i in h.words.size - h.fresh until h.words.size) if (h.dict.contains(h.words[i])) h.model.learn(h.words.subList(maxOf(0, i - 5), i), h.words[i])
        }
    }

    /** Nauka modelu z pliku. Gdy w pamięci jest jej więcej, zostaje ta z pamięci. */
    private fun bringLesson(l: Lang, m: WordModel) {
        val f = File(noBackupFilesDir, l.lesson ?: return)
        if (!disk.isShutdown) disk.execute { if (f.exists()) runCatching { f.readText() }.getOrNull()?.let(ModelLesson::parse)?.let(m.lesson::take) }
    }

    private fun saveLesson(l: Lang, m: WordModel) {
        val f = File(noBackupFilesDir, l.lesson ?: return)
        if (disk.isShutdown) return
        val seen = known
        // Zapis po nauce z tej samej kolejki, a liczenie poza głównym wątkiem.
        disk.execute {
            if (m.lesson.dirty && !(runCatching { DataFiles.write(f, m.lesson.serialize(), seen) }.getOrDefault(false))) m.lesson.dirty = true
        }
    }

    private fun forgetLessons() {
        heard = null
        for (l in Lang.values()) l.lesson?.let { erase(File(noBackupFilesDir, it)) }
        for (p in packs.values) p.model?.let { m -> if (!disk.isShutdown) disk.execute { m.lesson.clear() } }
    }

    /** W haśle klawisze są dokładnie tam, gdzie je widać. */
    private fun aimView() { view?.aim = if (prefs.finger && !isPassword()) aim else null }

    private fun recentOn() = learnOn && prefs.recentEmoji

    override fun onEmoji(emoji: String) {
        onText(emoji)
        Lesson.saw(LessonMove.EMOJI)
        if (!recentOn()) return
        recent.use(emoji)
        view?.setRecentEmoji(recent.items)
    }

    // Zapisy po kolei: późniejszy ma wygrać z wcześniejszym.
    private val disk = Executors.newSingleThreadExecutor()

    private fun save(f: File, text: String, failed: () -> Unit) {
        if (disk.isShutdown) return
        val seen = known
        disk.execute {
            try {
                if (!DataFiles.write(f, text, seen)) main.post(failed)
            } catch (e: java.io.IOException) {
                main.post(failed)   // np. brak miejsca: spróbujemy przy następnym polu
            }
        }
    }

    /** Kasowanie też w kolejce: wcześniej zlecony zapis nie może przywrócić wyczyszczonej listy. */
    private fun erase(f: File) {
        val seen = known
        DataFiles.delete(f, seen)
        if (!disk.isShutdown) disk.execute { DataFiles.delete(f, seen) }
    }

    private fun saveWords() {
        val r = recent
        if (r.dirty && r !in loading) save(recentFile, r.serialize(), r::notSaved)
        for (k in packs.values) k.pairs.let { if (it.dirty && it !in loading) save(pairsFile(k.lang), it.serialize(), it::notSaved) }
        val u = user
        if (u.dirty && u !in loading) save(userFile, u.serialize(), u::notSaved)
        val spots = aim
        if (spots.dirty && spots !in loading) save(aimFile, spots.serialize(), spots::notSaved)
        for (k in packs.values) k.model?.let { saveLesson(k.lang, it) }
        val m = mistakes
        if (m.dirty && m !in loading) save(mistakesFile, m.serialize(), m::notSaved)
    }

    /** Tekst jest czytany tylko na chwilę, żeby znaleźć bieżące słowo. Nic nie jest zapisywane. */
    private fun refreshSuggestions() {
        val v = view ?: return
        target = null
        main.removeCallbacks(showTarget)
        val ic = currentInputConnection
        if (second != null) ic?.getTextBeforeCursor(96, 0)?.let { follow(it, Words.currentWord(it)) }
        val d = dict
        v.setSwipeEnabled(suggestOn && prefs.swipe && d != null)
        // Ikony: w hasłach ich nie ma. Przy pustym pasku tylko między słowami, żeby nie migały.
        val tools = if (!prefs.tools || isPassword()) emptyList() else if (hasSelection) Tool.selection else Tool.idle
        v.setMic(prefs.mic && isText() && !isPassword())
        v.setTools(
            tools.filter {
                when (it) {
                    Tool.CLIPBOARD -> prefs.clipboard
                    Tool.ONE_HAND -> resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
                    else -> true
                }
            },
            idle = hasSelection || ic?.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetterOrDigit() != true,
            off = buildSet {
                if (tools.isEmpty()) return@buildSet
                if (!hasClip) add(Tool.PASTE)
                if (ic != null && isEmptyField(ic)) add(Tool.SELECT_ALL)   // „cofnij” zostaje: może przywrócić skasowany tekst
            },
        )
        if (!suggestOn || !prefs.suggestions || hasSelection || d == null || ic == null) {
            v.setSuggestions(emptyList())
            return
        }
        // Kursor w środku słowa: nie podpowiadamy, żeby nie rozciąć słowa na pół.
        val after = ic.getTextAfterCursor(1, 0)
        val before = ic.getTextBeforeCursor(48, 0)
        val word = Words.currentWord(before)
        // W środku słowa albo po powrocie na słowo w środku tekstu: poprawki dla całego słowa,
        // po chwili, żeby nic nie migało przy przesuwaniu kursora.
        val inside = after?.firstOrNull()?.isLetter() == true
        if (inside && word.isNotEmpty() || returned && (inside || word.isNotEmpty() && !after.isNullOrEmpty())) {
            main.postDelayed(showTarget, 150)
        }
        if (hintOnly && Words.looksLikeAddress(before)) {
            v.setSuggestions(emptyList())
            return
        }
        if (word.isEmpty() || after?.firstOrNull()?.isLetter() == true) {
            // Po spacji: następne słowo (nie w środku tekstu przed literą).
            val n = next
            val prev = Words.previousWord(before)
            val list = if (word.isEmpty() && prefs.nextWords && n != null && prev.isNotEmpty() &&
                after?.firstOrNull()?.isLetterOrDigit() != true
            ) n.suggest(prev, if (prefs.learnPairs) pairs else null, like = if (prefs.context) fixer?.like(prev, Words.pairBefore(before)?.first.orEmpty()) else null).let { nextWords(it, prev) }.map(d::display) else emptyList()
            v.setSuggestions(list)
            if (word.isEmpty() && after?.firstOrNull()?.isLetterOrDigit() != true) askSentence(ic)
            return
        }
        // Po geście: w pasku inne słowa pasujące do tego samego ruchu.
        swiped?.let { s ->
            if (s.word == word) { v.setSuggestions(s.alternatives); return }
        }
        val learned = if (prefs.learning) user else null
        val list = d.suggest(word, learned = learned, fits = barFits(before, word)).let { l ->
            val o = otherPack()?.dict ?: return@let l
            val f = otherPack()?.let { withHabits(before, word, fits(before, word, it.fixer), it) }
            // Trzecie miejsce dla drugiego języka, a gdy w tym nic nie pasuje, to całe.
            (l.take(2) + o.suggest(word, learned = learned, fits = f).map(o::display).filter { x -> l.none { it.equals(x, true) } } + l.drop(2)).distinct().take(3)
        }
        // Autokorekta czeka na spację: poprawka na środku, wpisane słowo po lewej.
        if (hintOnly) {
            // Bez wyróżniania poprawki, bo spacja jej nie wstawi.
            v.setSuggestions((listOfNotNull(correctWord(word, before, deep = false)) + list).distinct().take(3))
            return
        }
        val fix = if (Words.inAddress(before, word)) null else shortcut(word)
            ?: if (correctOn()) correctWord(word, before, deep = false) else null
        if (fix != null) {
            // Obok poprawki druga możliwość: „hestem” to „jestem” albo „gestem”.
            val rest = list.filter { it != fix }.ifEmpty { listOfNotNull(secondChoice(d, word, before, rejected[word.lowercase()].orEmpty() + fix.lowercase())) }
            v.setSuggestions((listOf(fix) + rest).take(2), word)
        } else if (user.count(word) >= UserWords.SURE_USES && slipOnly(word)) {
            // Zapamiętana literówka: poprawka zostaje pod ręką, a wybranie jej cofa zapamiętanie.
            v.setSuggestions((listOf(word) + listOfNotNull(secondChoice(d, word, before, emptySet())) + list).distinct().take(3))
        } else v.setSuggestions(list)
    }

    // Podpowiedzi do całego zdania liczymy obok, żeby pisanie nie czekało.
    private val doubts = Executors.newSingleThreadExecutor()
    private var hints: Pair<WordModel, SentenceHints>? = null
    private var hintText = ""
    private var hint: SentenceHint? = null
    /** Ile razy pokazaliśmy daną podpowiedź w tym polu. Kto ją pomija, nie chce jej widzieć po każdym słowie. */
    private val asked = HashMap<String, Int>()

    /** Czy któreś wcześniejsze słowo nie pasuje do zdania: „jak ja napisze to” -> na pasku „napisze → napiszę”. */
    private fun askSentence(ic: InputConnection) {
        val m = pack.model ?: return
        val d = dict ?: return
        if (hintOnly || !isPlainText() || doubts.isShutdown) return
        val text = ic.getTextBeforeCursor(LEFT, 0)?.toString() ?: return
        if (text.isEmpty() || text.last().isLetterOrDigit()) return
        if (text == hintText) {   // odświeżenie bez pisania: bez migania
            hint?.let { view?.setSentenceHint(it.word, it.better) }
            return
        }
        hintText = text
        hint = null
        val finder = hints?.takeIf { it.first === m }?.second ?: SentenceHints(m, d).also { hints = m to it }
        val leave = kept + chosen + d.lang.shortForms
        val tired = asked.filterValues { it >= ASK_TIMES }.keys.toSet()
        val two = both()
        val inMain = pack === packs[base]
        doubts.execute {
            val h = finder.find(text, text.length >= LEFT, { it in leave || two?.foreign(it, inMain) == true }) { a, b -> "$a $b" in tired } ?: return@execute
            main.post {
                if (hintText != text || currentInputConnection?.getTextBeforeCursor(LEFT, 0)?.toString() != text) return@post
                hint = h
                asked.merge("${h.word.lowercase()} ${h.better.lowercase()}", 1, Int::plus)
                view?.setSentenceHint(h.word, h.better)
            }
        }
    }

    override fun onSentenceHint() {
        val h = hint ?: return
        val ic = currentInputConnection ?: return
        typing()
        val text = ic.getTextBeforeCursor(LEFT, 0)?.toString()
        if (text != hintText) { refreshSuggestions(); return }   // tekst zdążył się zmienić
        val tail = text.substring(h.at)
        val now = h.better + tail.drop(h.word.length)
        choose(h.better)
        settle(h.better)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(now, 1)
        ic.endBatchEdit()
        hint = null
        lastFix = Fix(tail, now, "", listOf(h.word))
        heardWrong(h.word, h.better)
        refreshSuggestions()
    }

    /** Propozycje dla słowa, na którym stoi kursor. Samo nic się nie zmienia, dopiero po stuknięciu. */
    private fun suggestForTarget() {
        val v = view ?: return
        val d = dict ?: return
        val ic = currentInputConnection ?: return
        if (!suggestOn || !prefs.suggestions || hasSelection) return
        val before = ic.getTextBeforeCursor(96, 0)
        val left = Words.currentWord(before)
        val after = ic.getTextAfterCursor(96, 0)
        val right = Words.wordAfter(after)
        val word = left + right
        if (word.length !in 2..40 || hintOnly && Words.looksLikeAddress(before)) return
        val prev = Words.previousWord(before?.dropLast(left.length))
        val expected = if (prev.isEmpty()) emptyList()
        else next?.suggest(prev, if (prefs.learnPairs) pairs else null, Swipe.EXPECTED).orEmpty()
        // Ktoś sam wrócił do słowa, więc pokazujemy poprawkę także dla nauczonych i raz cofniętych.
        val fix = shortcut(word) ?: d.correct(word, sentenceStart = sentenceStart(before, left), pair = follows, fits = fits(before, left))
            ?: contextHint(prev, word, Words.wordAfter(after?.drop(right.length)?.takeIf { it.startsWith(" ") }?.drop(1)))
        val list = (listOfNotNull(fix) + d.similar(word, expected)).distinct().filter { it != word }
        if (list.isEmpty()) return
        target = left to right
        if (fix != null) v.setSuggestions(list.take(2), word) else v.setSuggestions(list.take(3))
    }

    /** Słowo lepiej pasujące do sąsiadów: tu wystarczy mniejsza pewność, bo decyduje stuknięcie. */
    private fun contextHint(prev: String, word: String, next: String): String? {
        val f = fixer ?: return null
        val d = dict ?: return null
        val low = word.lowercase()
        if (!d.contains(low)) return null
        val better = when {
            next.isNotEmpty() -> f.fix(prev.lowercase(), low, next.lowercase(), keepB = true, margin = ContextFixer.HINT)?.first
            prev.isNotEmpty() -> f.fix("", prev.lowercase(), low, keepA = true, margin = ContextFixer.HINT)?.second
            else -> null
        } ?: return null
        return Words.matchCase(d.display(better), word)
    }

    /** Podmienia całe słowo pod kursorem. False: tekst zdążył się zmienić. */
    private fun replaceTarget(ic: InputConnection, word: String): Boolean {
        val (left, right) = target ?: return false
        target = null
        if (Words.currentWord(ic.getTextBeforeCursor(96, 0)) != left || Words.wordAfter(ic.getTextAfterCursor(48, 0)) != right) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(left.length, right.length)
        ic.commitText(word, 1)
        ic.endBatchEdit()
        return true
    }

    private fun refreshShift() {
        val caps = if (inputType == InputType.TYPE_NULL || !prefs.autoCaps) 0
        else currentInputConnection?.getCursorCapsMode(inputType) ?: 0
        view?.setAutoShift(caps != 0)
    }

    private fun variation() = inputType and InputType.TYPE_MASK_VARIATION
    private fun isText() =
        inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT

    private fun isPassword(): Boolean {
        val v = variation()
        if (isText()) return v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        return inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER &&
            v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun isPlainText(): Boolean {
        val v = variation()
        return isText() && !isPassword() &&
            v != InputType.TYPE_TEXT_VARIATION_URI &&
            v != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS &&
            v != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }

    /** Pasek adresu, pole na stronie albo wyszukiwarka, która prosi o brak podpowiedzi. */
    private fun isSearch(info: EditorInfo): Boolean = isText() && when (variation()) {
        InputType.TYPE_TEXT_VARIATION_URI -> true
        InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT -> prefs.everywhere
        else -> prefs.everywhere && isPlainText() && info.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEARCH
    }

    /**
     * Czy pole wygląda na zwykły tekst, choć prosi o brak podpowiedzi: kilka linii albo wielka litera na początku
     * zdania (notatki). Loginy i kody mają jedną linię, a w przeglądarce prośba dotyczy zwykle kodu, więc tam zostaje.
     */
    private fun isProse(): Boolean {
        val prose = InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        return variation() != InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT && inputType and prose != 0
    }

    /** null = zwykły enter (nowa linia). */
    private fun enterAction(info: EditorInfo?): Int? {
        val o = info?.imeOptions ?: return null
        if (o and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        val a = o and EditorInfo.IME_MASK_ACTION
        return if (a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) null else a
    }

    private fun enterLabel(info: EditorInfo): String? = when (enterAction(info)) {
        null -> null
        EditorInfo.IME_ACTION_GO -> t(R.string.go)
        EditorInfo.IME_ACTION_SEARCH -> t(R.string.search)
        EditorInfo.IME_ACTION_SEND -> t(R.string.send)
        EditorInfo.IME_ACTION_NEXT -> t(R.string.next)
        EditorInfo.IME_ACTION_PREVIOUS -> t(R.string.back)
        else -> t(R.string.done)
    }

    companion object {
        private const val PUNCTUATION = ".,?!:;"
        private const val CLOSING = ")]\"”"
        /** Tyle znaków przed kursorem czytamy, żeby zgłoszona poprawka miała swoje zdanie. */
        /** Tyle tekstu przed kursorem wystarcza modelowi na pięć słów. */
        private const val LEFT = 128
        private const val USUAL = 3
        /** Tyle pomyłek ([WordModel.slips]) może mieć własna poprawka. */
        private const val OWN_FIX = 2.4f
        private const val NEXT_POOL = 12
        /** Przy następnym słowie niczego jeszcze nie wpisano, więc nawyk może ważyć dużo więcej niż przy poprawkach. */
        private const val NEXT_TOP = 16f
        /** Nauczone słowo spoza słownika wśród następnych słów: jak średnio częste. */
        private const val NEW_RANK = 5000
        /** Tyle słów pamiętamy dla jednego gestu: trzy do paska, reszta na drugie spojrzenie. */
        private const val TRACES = 6
        /** Drugie spojrzenie na gest: ile (w kosztach gestu) znaczy bit za pasowanie do następnego słowa i o ile trzeba wygrać. */
        private const val LOOK = 0.35f
        private const val LOOK_ALONE = 0.45f
        private const val LOOK_MAX = 6f
        private const val LOOK_MODEL = 0.45f
        private const val LOOK_MARGIN = 1f
        private const val LOOK_MARGIN_ALONE = 0.5f
        private const val ASK_TIMES = 3
        private const val SENTENCE = 160
        /** Słowo tak częste, że zaraz po kropce i nieznanym słowie to raczej ciąg dalszy zdania. */
        private const val COMMON = 3000
        /** Ile (w kosztach gestu) znaczy jeden bit za językiem zdania. Dobrane na zdaniach polskich, angielskich i mieszanych. */
        private const val GESTURE_LEAN = 0.4f
        /** Numer karty „włącz zrzuty” (rzeczy w schowku mają numery od 1). */
        private const val SHOTS_CARD = -1L
    }
}
