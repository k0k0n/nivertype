package app.nivert.keyboard

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Cała klawiatura to jeden widok rysowany na Canvasie: minimum opóźnień i pełna kontrola nad dotykiem. */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val out: Listener) : View(context) {

    interface Listener {
        fun onText(text: String)
        fun onSpace()
        /** wholeWord = true, gdy backspace jest trzymany na tyle długo, że kasujemy słowami. */
        fun onBackspace(wholeWord: Boolean)
        fun onEnter()
        fun onCursor(direction: Int)
        fun onGlobe(longPress: Boolean)
        /** Mikrofon: start albo stop pisania głosem. */
        fun onMic()
        fun onSuggestion(word: String)
        /** Stuknięta podpowiedź do wcześniejszego słowa („pisze → piszę”). */
        fun onSentenceHint()
        /** Wybrane emoji (z siatki albo z wyników szukania). */
        fun onEmoji(emoji: String)
        /** Otwarto panel emoji: szukanie mogło być zwolnione z pamięci. */
        fun onEmojiOpen() {}
        /** Gest po literach: ślad palca, środki klawiszy liter, szerokość klawisza, wielka litera. */
        fun onSwipe(path: List<Pt>, keys: Map<Char, Pt>, keyW: Float, capital: Boolean)
        /** Przesunięcie po spacji: następny (1) albo poprzedni (-1) z włączonych języków. */
        fun onLanguage(step: Int)
        /** Przycisk z paska nad klawiszami. */
        fun onTool(tool: Tool)
        /** Schowek: wklejenie, usunięcie jednej rzeczy, wyczyszczenie. */
        fun onClip(id: Long)
        fun onClipDelete(id: Long)
        /** Przypina albo odpina tekst. */
        fun onClipPin(id: Long)
        fun onClipClear()
    }

    /** Karta w schowku: tekst albo miniatura. */
    class ClipCard(
        val id: Long, val text: String?, val image: Bitmap?,
        val pinned: Boolean = false, val canPin: Boolean = false,
        /** Nie rzecz ze schowka, tylko przycisk na karcie. */
        val action: Boolean = false,
    )

    enum class Shift { OFF, ON, LOCK }

    companion object {
        /** Ikona kategorii „Ostatnie” w pasku emoji (systemowe emoji, nie obrazek). */
        const val RECENT_ICON = "🕘"
        /** Wysokość paska nad klawiszami w dp. */
        const val STRIP = 46
        /** Miejsce w pasku szukania: pole z zapytaniem (wyniki mają numery od 0). */
        private const val SEARCH_CLEAR = -2
        private const val RESULTS = 48f
        /** Numery miejsc w pasku: przycisk otwierający ikony i kolejne ikony. */
        private const val SLOT_MIC = 98
        private const val SLOT_TOGGLE = 99
        private const val SLOT_TOOL = 100

        // Czasy animacji w ms. Krótkie: mają wygładzać, nie spowalniać. Litera wchodzi niezależnie od nich.
        private const val DROP = 30f            // promień kropli z literą (dp)
        private const val BUBBLE_IN = 90f
        private const val BUBBLE_MIN = 70L      // dymek widać co najmniej tyle, nawet przy szybkim stuknięciu
        private const val BUBBLE_OUT = 110f
        private const val TRAIL_OUT = 200f
        private const val KEY_OUT = 160f
        private const val MENU_IN = 110f
        private const val MENU_MOVE = 80f
        private const val LABELS = 140f
        private const val LANG_CHANGE = 190f
        private const val PANEL_CHANGE = 200f   // emoji, schowek, szukanie
        private const val PAGE_CHANGE = 150f    // litery i „123”: krótko, bo tu się pisze
        private const val STRIP_CHANGE = 150f
        private const val WORD_CHANGE = 100f
        private const val TINT = 120f
        private const val EMOJI_POP = 110f
        private const val SCROLL_TO = 280f
        private const val CARDS = 200f
        private const val LANG_SWIPE = 44       // dp po spacji: tyle zmienia język
        private const val SLIP = 200L           // szybki ruch bez gestu: poślizg palca
        private const val NOTE = 2000L          // jak długo wisi napis w pasku
    }

    private class Theme(
        val bg: Int, val key: Int, val special: Int, val text: Int,
        val shadow: Int, val accent: Int, val bubble: Int,
    )

    private class Press(val id: Int, var key: Key) {
        var variants: List<String>? = null   // otwarte menu znaków
        var selected = 0
        var popup = RectF()
        var cellW = 0f
        var reversed = false
        var cursorMode = false
        var lastX = 0f
        // Przesunięcie po spacji do innego języka: skąd ruszył palec i jak daleko jest.
        var downX = 0f
        /** Gdzie palec trafił w literę (dla [Touches]). */
        var at = Pt(0f, 0f)
        var slide = 0f
        var repeats = 0
        var consumed = false
        // Przesunięcie z „123” albo shiftu na znak: po puszczeniu wracamy na tę stronę.
        var slideFrom: Page? = null
        var slid = false
        // Pisanie gestem: ślad palca od dotknięcia litery; gest zaczyna się po dłuższym ruchu.
        var trail: ArrayList<Pt>? = null
        var swiping = false
        val firstKey = key
        val downAt = SystemClock.uptimeMillis()
        var sinceLetter = Long.MAX_VALUE   // ile ms wcześniej weszła poprzednia litera tego słowa
        var timer: Runnable? = null
        // Animacje: kiedy pojawił się dymek albo menu, skąd jedzie podświetlenie w menu.
        var since = SystemClock.uptimeMillis()
        var selectedFrom = 0f
        var selectedSince = 0L
    }

    /** To, co po puszczeniu palca jeszcze gaśnie: dymek, menu znaków albo ślad gestu. */
    private class Fade(val press: Press, val label: String, val since: Long)

    private val dark = resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val landscape =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Kolory do dowolnej podmiany.
    private val theme = if (dark) Theme(
        bg = 0xFF1F1F21.toInt(), key = 0xFF58585C.toInt(), special = 0xFF3C3C40.toInt(),
        text = 0xFFFFFFFF.toInt(), shadow = 0x30000000, accent = 0xFF2F7BF6.toInt(),
        bubble = 0xFF6C6C70.toInt(),
    ) else Theme(
        bg = 0xFFDDDFE4.toInt(), key = 0xFFFFFFFF.toInt(), special = 0xFFC6CAD2.toInt(),
        text = 0xFF0A0A0A.toInt(), shadow = 0x1C000000, accent = 0xFF2F7BF6.toInt(),
        bubble = 0xFFFFFFFF.toInt(),
    )
    val backgroundColorInt get() = theme.bg
    val specialColorInt get() = theme.special
    val keyColorInt get() = theme.key
    val textColorInt get() = theme.text
    val isDark get() = dark

    private val dp = resources.displayMetrics.density
    private val stripH = STRIP * dp            // miejsce na dymki, a później na podpowiedzi
    /** Pasek emoji nad klawiszami. W panelach jego miejsce zajmuje siatka, a przy szukaniu wyniki: wysokość się nie zmienia. */
    private val barH get() = if (prefs.emojiBar && emojiRow && !landscape) RESULTS * dp else 0f
    /** Gdzie zaczynają się klawisze. Przy szukaniu emoji nad nimi jest jeszcze rząd wyników (poziomo brak na niego miejsca). */
    private val strip get() = stripH + if (panel()) 0f else if (searchMode) (if (landscape) 0f else RESULTS * dp) else barH
    // Wysokość rzędu i odstępy rosną razem z ustawieniem wysokości (100% = rozmiar wyjściowy).
    private val baseRowH = (if (landscape) 40 else 54) * dp
    private val baseGapY = (if (landscape) 7 else 11) * dp
    private var rowH = baseRowH
    // Rząd cyfr nad literami: trochę niższy. Poziomo go nie ma, bo zabrałby pole do pisania.
    private val digitsH get() = if (prefs.numberRow && !landscape) rowH * 0.82f else 0f
    private val gapX = 6 * dp
    private var gapY = baseGapY
    private val bottomPad = 4 * dp
    // Okrąglejsze klawisze.
    private val radius = 10.5f * dp

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.7f * dp
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val rect = RectF()
    private val path = Path()

    private val timers = Handler(Looper.getMainLooper())
    private val presses = ArrayList<Press>()
    private var keys: List<Key> = emptyList()

    // Animacje liczone z zegara przy rysowaniu; [moving] = trzeba narysować następną klatkę.
    private var animate = ValueAnimator.areAnimatorsEnabled()
    private var now = 0L
    private var moving = false
    private val fades = ArrayList<Fade>()
    private val released = java.util.IdentityHashMap<Key, Long>()
    private var labelsHidden = false
    private var labelsSince = 0L

    // Przejście między widokami: nagrany poprzedni obraz, na którym pojawia się nowy (albo odwrotnie).
    private var before: Picture? = null
    private var beforeH = 0
    private var beforePanel = false
    private var beforeSince = 0L

    // Litery i „123”: klawisze przesuwają się na nowe miejsca, a napisy zmieniają się po kolei.
    private var pageFrom: List<Key>? = null
    private var pageFromLabels: List<String> = emptyList()
    private var pageSince = 0L

    /** Kolor, który przechodzi płynnie do nowej wartości. */
    private class Tint { var from = 0; var to = 0; var since = 0L }
    private val shiftBack = Tint()
    private val shiftInk = Tint()

    // Pasek: co w nim jest i od kiedy, osobno dla każdej podpowiedzi.
    private var stripKind = ""
    private var stripSince = 0L
    private val stripWords = arrayOfNulls<String>(3)
    private val wordSince = LongArray(3)
    private var pillOn = false
    private var pillSince = 0L

    // Emoji: powiększenie pod palcem, podświetlenie kategorii i płynne przewijanie do niej.
    private var popRow = -1
    private var popCol = 0
    private var popSince = 0L
    private var tabFrom = 0f
    private var tabTo = -1f
    private var tabSince = 0L
    private var goalIcon: String? = null
    private var goalFrom = 0f
    private var goalTo = 0f
    private var goalSince = 0L

    // Schowek: skąd jadą karty po zmianie listy (kolumna i wiersz) i które właśnie znikają.
    private val cardFrom = HashMap<Long, Pt>()
    private val cardsGone = ArrayList<Pair<ClipCard, Pt>>()
    private var cardsSince = 0L
    private var armedSince = 0L

    private var page = Page.LETTERS
    private var typedOnPage = false
    private var shift = Shift.OFF
    private var shiftIsManual = false
    private var lastShiftTap = 0L
    private var typedWhileShiftHeld = false
    private var enterLabel: String? = null
    private var showPreview = true   // false w polach haseł
    private var prefs = Prefs()

    // Podpowiedzi w pasku: [0] to najlepsza, idzie na środek.
    private var suggestions: List<String> = emptyList()
    // Autokorekta czeka: suggestions[0] to poprawka, a to jest wpisane słowo („po lewej”).
    private var keepWord: String? = null
    private var stripPointer = -1
    private var stripSlot = -1

    // Panel emoji: siatka przewijana palcem nad dolnym paskiem.
    private var emojiMode = false
    private var emojiGrid: EmojiGrid? = null
    private var emojiScroll = 0f
    private var gridPointer = -1
    private var gridDownX = 0f
    private var gridDownY = 0f
    private var gridLastY = 0f
    private var gridDragging = false
    private var tracker: VelocityTracker? = null
    // Kategorie w panelu: "Ostatnie" (jeśli są) + stałe. Ustalane przy otwarciu panelu,
    // żeby emoji nie przeskakiwały pod palcem.
    private var recent: List<String> = emptyList()
    private var emojiCats: List<Category> = Emoji.categories

    // Ikony w pasku: [tools] puste = wyłączone (hasła). [toolsIdle]: usługa mówi, że nic nie piszemy.
    private var tools: List<Tool> = emptyList()
    private var toolsIdle = false
    private var toolsOpen = false
    // Ikony, które teraz nie mają co zrobić: przygaszone, ale stuknięcie mówi dlaczego.
    private var toolsOff: Set<Tool> = emptySet()
    // Krótki napis zamiast paska: nazwa przytrzymanej ikony albo powód, czemu nic się nie stało.
    private var note: String? = null
    private var toolHeld = false
    private val hideNote = Runnable { note = null; invalidate() }
    private val toolHold = Runnable {
        toolHeld = true
        buzz(HapticFeedbackConstants.LONG_PRESS)
        showNote(if (stripSlot == SLOT_MIC) t(R.string.voice_typing) else if (stripSlot == SLOT_TOGGLE) t(R.string.show_or_hide_the_icons) else tools.getOrNull(stripSlot - SLOT_TOOL)?.about ?: return@Runnable)
    }

    // Schowek: karty przewijane jak siatka emoji. [clipArmed]: przytrzymana karta pokazuje „Przypnij” i „Usuń”.
    private var clipMode = false
    private var clips: List<ClipCard> = emptyList()
    private var clipScroll = 0f
    private var clipArmed = 0L
    private val clipLayouts = HashMap<Long, StaticLayout>()
    private val clipPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val clipSrc = Rect()

    // Szukanie emoji: litery idą do zapytania, nie do aplikacji. Zapytanie nie jest nigdzie zapisywane.
    private var finder: EmojiSearch? = null
    private var searchMode = false
    private val query = StringBuilder()
    private var results: List<String> = emptyList()
    // Rząd emoji do przewijania w bok: wyniki szukania, pasek nad klawiszami albo emoji przy znakach.
    private var emojiRow = true          // czy pole w ogóle przyjmuje emoji (nie hasło, nie liczby)
    private var quick: List<String> = EmojiSearch.POPULAR
    private var rowTap = false
    private var rowPointer = -1
    private var rowSlot = -1
    private var resultScroll = 0f
    private var resultDownX = 0f
    private var resultLastX = 0f
    private var resultsHeld = false      // palec zaczął na wynikach, nie na polu
    private var resultDragging = false

    // Na pasku leżą przyciski menedżera haseł: nic pod nimi nie rysujemy ani nie naciskamy.
    private var stripTaken = false
    /** Czy pasek jest wolny na przyciski menedżera haseł (nie ma panelu, szukania, dyktowania ani menu znaków). */
    val stripFree get() = !emojiMode && !clipMode && !searchMode && voiceText == null && presses.none { it.variants != null }
    var onStripFree: (() -> Unit)? = null
    private var stripWasFree = true

    fun setStripTaken(on: Boolean) {
        if (on == stripTaken) return
        stripTaken = on
        invalidate()
    }

    private fun checkStrip() {
        if (stripFree == stripWasFree) return
        stripWasFree = stripFree
        onStripFree?.invoke()
    }

    // Pisanie głosem: napis w pasku (stan albo rozpoznany tekst); null = zwykły pasek.
    private var voiceText: String? = null

    // Pisanie gestem: włącza usługa (zwykłe pola tekstowe, gdy słownik gotowy i ustawienie włączone).
    private var swipeOn = false
    // Kiedy weszła ostatnia stuknięta litera; 0, gdy następna zaczyna nowe słowo.
    private var lastLetter = 0L
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var flingV = 0f
    private var flingLast = 0L

    // ---------- API dla usługi ----------

    fun startField(startPage: Page, enterLabel: String?, showPreview: Boolean, emojiRow: Boolean = true) {
        cancelAll()
        touches.clear()
        this.emojiRow = emojiRow
        refreshQuick()
        // Szanujemy systemowe „Usuń animacje”.
        animate = ValueAnimator.areAnimatorsEnabled()
        this.enterLabel = enterLabel
        this.showPreview = showPreview
        suggestions = emptyList()
        toolsOpen = false
        clearNote()
        searchMode = false
        shift = Shift.OFF
        shiftIsManual = false
        capsKept = false
        setPage(startPage)
        // Nowe pole: klawiatura dopiero wjeżdża, więc bez przejścia ze starego widoku.
        before = null
        pageFrom = null
        lastLetter = 0
        stripKind = ""
    }

    /** To samo pole poprosiło o coś innego (np. „Wyślij” zamiast „Dalej”): strona i shift zostają. */
    fun updateField(enterLabel: String?, showPreview: Boolean, emojiRow: Boolean = true) {
        this.enterLabel = enterLabel
        this.showPreview = showPreview
        if (emojiRow != this.emojiRow) {
            cancelAll()
            this.emojiRow = emojiRow
            rebuild()
        }
        invalidate()
    }

    fun applySettings(p: Prefs) {
        if (p.emojiCols != prefs.emojiCols) { emojiGrid = null; emojiScroll = 0f }
        prefs = p
        val scale = p.heightPct / 100f
        rowH = baseRowH * scale
        gapY = baseGapY * scale
        cancelAll()
        pageFrom = null
        rebuild()
    }

    private fun buzz(type: Int) {
        if (prefs.vibrate) Haptics.buzz(this, type, prefs.vibratePower)
    }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Systemowy dźwięk klawisza (własnych dźwięków nie mamy), domyślnie wyłączony. */
    private fun click(type: KeyType) {
        if (!prefs.sound) return
        audio.playSoundEffect(when (type) {
            KeyType.BACKSPACE -> AudioManager.FX_KEYPRESS_DELETE
            KeyType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
            KeyType.ENTER -> AudioManager.FX_KEYPRESS_RETURN
            else -> AudioManager.FX_KEYPRESS_STANDARD
        }, -1f)
    }

    fun setSuggestions(list: List<String>) {
        setSuggestions(list, null)
    }

    /** [keep]: wpisane słowo, które autokorekta zmieni; pokazujemy je w cudzysłowie po lewej. */
    fun setSuggestions(list: List<String>, keep: String?) {
        if (list == suggestions && keep == keepWord && hint == null) return
        suggestions = list
        hint = null
        keepWord = keep
        stripSlot = -1
        invalidate()
    }

    /** Podpowiedź do wcześniejszego słowa: zajmuje dwa miejsca z trzech, obok zostaje najlepsze następne słowo. */
    fun setSentenceHint(word: String, better: String) {
        if (hint == word to better || stripSlot >= 0) return
        hint = word to better
        hintSince = SystemClock.uptimeMillis()
        invalidate()
    }
    private var hint: Pair<String, String>? = null
    private var hintSince = 0L

    fun setRecentEmoji(list: List<String>) {
        recent = list
        // Stuknięte przed chwilą emoji nie przeskakuje na początek pod palcem.
        if (!rowTap) refreshQuick()
    }

    fun setVoice(text: String?) {
        if (text == voiceText) return
        voiceText = text
        checkStrip()
        invalidate()
    }

    /** [idle]: nie ma zaczętego słowa, więc przy pustym pasku można pokazać ikony. */
    fun setTools(list: List<Tool>, idle: Boolean, off: Set<Tool> = emptySet()) {
        if (list == tools && idle == toolsIdle && off == toolsOff) return
        toolsOff = off
        tools = list
        toolsIdle = idle
        if (list.isEmpty()) toolsOpen = false
        invalidate()
    }

    /** Krótki napis w pasku. Znika sam albo przy pierwszym dotknięciu. */
    fun showNote(text: String) {
        note = text
        timers.removeCallbacks(hideNote)
        timers.postDelayed(hideNote, NOTE)
        invalidate()
    }

    private fun clearNote(): Boolean {
        if (note == null) return false
        timers.removeCallbacks(hideNote)
        hideNote.run()
        return true
    }

    fun setClips(list: List<ClipCard>) {
        if (clipMode && animate && list.map { it.id } != clips.map { it.id }) {
            now = SystemClock.uptimeMillis()
            val shown = clips.mapIndexed { i, card -> card to cardPos(card, i) }
            cardFrom.clear()
            cardsGone.clear()
            for ((card, at) in shown) {
                cardFrom[card.id] = at
                if (list.none { it.id == card.id }) cardsGone += card to at
            }
            cardsSince = now
        }
        clips = list
        clipLayouts.keys.retainAll(list.map { it.id }.toSet())
        clipScroll = clipScroll.coerceIn(0f, if (clipMode) maxScroll() else 0f)
        invalidate()
    }

    val clipsOpen get() = clipMode
    val emojiOpen get() = emojiMode || searchMode

    fun openClips() {
        cancelAll()
        remember()
        cardFrom.clear()
        cardsGone.clear()
        cardsSince = 0
        searchMode = false
        emojiMode = false
        hideShift()
        clipMode = true
        clipScroll = 0f
        clipArmed = 0
        rebuild()
    }

    fun closeClips() {
        if (clipMode) setPage(Page.LETTERS)
    }

    fun setSwipeEnabled(on: Boolean) {
        swipeOn = on
    }

    /** Null zwalnia pamięć. Gdy ktoś już szuka, wyniki pojawiają się same. */
    fun setEmojiSearch(s: EmojiSearch?) {
        finder = s
        if (s != null && searchMode) updateResults()
    }

    fun setAutoShift(on: Boolean) {
        autoShiftOn = on
        if (searchMode) return
        if (shift == Shift.LOCK || shiftIsManual) return
        val next = if (on) Shift.ON else Shift.OFF
        if (next != shift) { shift = next; invalidate() }
    }

    fun cancelAll() {
        presses.forEach(::stopTimer)
        presses.clear()
        stripPointer = -1
        stripSlot = -1
        rowPointer = -1
        rowSlot = -1
        resultDragging = false
        gridPointer = -1
        timers.removeCallbacks(clipHold)
        timers.removeCallbacks(toolHold)
        toolHeld = false
        flingV = 0f
        tracker?.recycle()
        tracker = null
        typedWhileShiftHeld = false
        checkStrip()
        invalidate()
    }

    // Shift sprzed otwarcia emoji albo schowka: po powrocie na litery ma być taki sam.
    private var capsKept = false
    private var autoShiftOn = false

    private fun hideShift(fromSearch: Boolean = false) {
        if (shift == Shift.LOCK && !fromSearch) capsKept = true
        shift = Shift.OFF
        shiftIsManual = false
    }

    private fun shiftBackToText() {
        shift = if (capsKept) Shift.LOCK else if (autoShiftOn) Shift.ON else Shift.OFF
        shiftIsManual = false
        capsKept = false
    }

    private fun setPage(p: Page) {
        if ((emojiMode || clipMode) && p == Page.LETTERS) shiftBackToText()
        flingV = 0f
        if (!searchMode) refreshQuick()
        if (emojiMode || clipMode) remember()
        else if (p != page && animate) {
            pageFrom = keys
            pageFromLabels = keys.map { if (it.type == KeyType.CHAR) shown(it.label) else it.label }
            pageSince = SystemClock.uptimeMillis()
        }
        page = p
        emojiMode = false
        clipMode = false
        typedOnPage = false
        rebuild()
    }

    private fun rebuild() {
        Lesson.letters = page == Page.LETTERS && !emojiMode && !clipMode
        fades.clear()
        released.clear()
        if (width > 0) keys = if (emojiMode) {
            Layouts.emojiBar(emojiCats.map { it.icon }, width.toFloat(), gridBottom, rowH, gapX, gapY)
        } else if (clipMode) {
            Layouts.clipBar(width.toFloat(), gridBottom, rowH, gapX, gapY)
        } else {
            Layouts.build(page, width.toFloat(), strip, rowH, gapX, gapY,
                prefs.bottom, digitsH, keysLang)
        }
        checkStrip()
        if (height > 0 && height != wantedHeight()) requestLayout()
        invalidate()
    }

    // ---------- Wymiary ----------

    private fun wantedHeight() = (stripH + (if (searchMode && !landscape) RESULTS * dp else barH) + digitsH + rowH * 4 + bottomPad).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            wantedHeight(),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cancelAll()
        if (w != oldw) before = null   // stary obraz ma inną szerokość
        pageFrom = null
        rebuild()
    }

    override fun onDetachedFromWindow() {
        cancelAll()
        super.onDetachedFromWindow()
    }

    // ---------- Dotyk ----------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelAll()
                down(e, 0)
            }
            MotionEvent.ACTION_POINTER_DOWN -> down(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> {
                if (gridPointer >= 0 || rowPointer >= 0) tracker?.addMovement(e)
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    if (id == gridPointer) gridMove(e.getY(i))
                    else if (id == rowPointer) resultsMove(e.getX(i))
                    else presses.firstOrNull { it.id == id }?.let { p ->
                        // Szybki ruch: system skleja kilka położeń palca w jedno zdarzenie. Bez nich
                        // ślad gestu ma ścięte rogi, czyli gubi litery.
                        if (p.variants == null) p.trail?.let { t ->
                            for (h in 0 until e.historySize) t += Pt(e.getHistoricalX(i, h), e.getHistoricalY(i, h))
                        }
                        move(p, e.getX(i), e.getY(i))
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                when (id) {
                    gridPointer -> { tracker?.addMovement(e); gridUp() }
                    rowPointer -> resultsUp(e)
                    stripPointer -> upOnStrip(e.getX(e.actionIndex), e.getY(e.actionIndex))
                    else -> presses.firstOrNull { it.id == id }?.let { p ->
                        val x = e.getX(e.actionIndex)
                        val y = e.getY(e.actionIndex)
                        checkSwipe(p, x, y)
                        if (p.swiping) p.trail?.add(Pt(x, y))
                        else slipBack(p, x, y)
                        up(p)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun down(e: MotionEvent, index: Int) {
        val x = e.getX(index)
        val y = e.getY(index)
        if (clipMode && y < gridTop) {
            if (clearNote()) return
            if (clips.any { !it.pinned && !it.action } && x > width - 110 * dp) {
                buzz(HapticFeedbackConstants.KEYBOARD_TAP)
                out.onClipClear()
            }
            return
        }
        if (emojiMode && y < gridTop) {
            buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            startSearch()
            return
        }
        if ((emojiMode || clipMode) && y < gridBottom) {
            if (gridPointer < 0) gridDown(e, index)
            return
        }
        if (micW > 0f && x >= stripR && y < stripH - 4 * dp && voiceText == null && !stripTaken) {
            clearNote()
            finishTyping()
            pressStrip(e.getPointerId(index), SLOT_MIC)
            return
        }
        if ((searchMode || rowShown()) && y >= rowT && y < strip - 4 * dp) {
            if (!searchMode) { if (note != null && barH == 0f) { clearNote(); return }; finishTyping() }
            // „?123” po spacji wraca na litery, a tam rzędu może już nie być.
            if (rowPointer < 0 && (searchMode || rowShown())) resultsDown(e, index)
            return
        }
        if (!emojiMode && y < stripH - 4 * dp && voiceText != null) {
            // Stuknięcie w pasek z napisem „Słucham…” kończy dyktowanie.
            out.onMic()
            return
        }
        if (!emojiMode && y < stripH - 4 * dp) {
            if (stripTaken) return
            if (clearNote()) return   // pod napisem nie widać, co się naciska
            val slot = slotAt(x)
            if (slot < 0 || (slot < SLOT_TOGGLE && wordInSlot(slot) == null)) return
            finishTyping()
            pressStrip(e.getPointerId(index), slot)
            return
        }
        clearNote()
        if (Layouts.hit(keys, x, y) == null) return
        // Najpierw kończymy poprzedni klawisz: spacja może wrócić z „123” na litery, a wtedy pod palcem jest już co innego.
        finishTyping()
        val key = hit(x, y) ?: return
        toolsOpen = false

        val p = Press(e.getPointerId(index), key)
        p.lastX = x
        p.downX = x
        p.at = Pt(x, y)
        presses += p
        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        click(key.type)

        when (key.type) {
            KeyType.CHAR -> {
                armVariants(p)
                if (swipeOn && !searchMode && page == Page.LETTERS && presses.size == 1 && !key.label[0].isDigit()) {
                    p.trail = arrayListOf(Pt(x, y))
                    if (lastLetter > 0) p.sinceLetter = p.downAt - lastLetter
                }
            }
            KeyType.SPACE -> if (!searchMode) after(p, 350) {
                p.cursorMode = true
                buzz(HapticFeedbackConstants.LONG_PRESS)
                invalidate()
            }
            KeyType.BACKSPACE -> {
                backspace(false)
                repeatBackspace(p, 400)
            }
            KeyType.SHIFT -> tapShift()
            KeyType.PAGE -> key.target?.let { p.slideFrom = page; setPage(it) }
            KeyType.GLOBE -> after(p, 450) {
                p.consumed = true
                out.onGlobe(true)
            }
            // Stuknięcie otwiera emoji, przytrzymanie: wybór klawiatury .
            KeyType.EMOJI -> after(p, 450) {
                p.consumed = true
                out.onGlobe(true)
            }
            KeyType.EMOJI_TAB -> scrollToCategory(key.label)
            // Stuknięcie: dyktowanie, przytrzymanie: najczęstsze znaki.
            KeyType.ENTER -> Unit
        }
        invalidate()
    }

    private fun move(p: Press, x: Float, y: Float) {
        if (p.variants != null) {
            val i = selectedAt(p, x)
            if (i != p.selected) {
                now = SystemClock.uptimeMillis()
                p.selectedFrom = selectedPos(p)
                p.selectedSince = now
                p.selected = i
                buzz(HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
            }
            return
        }
        when (p.key.type) {
            KeyType.CHAR -> {
                p.trail?.let { t ->
                    t += Pt(x, y)
                    checkSwipe(p, x, y)
                    if (p.swiping) { invalidate(); return }
                }
                val k = hit(x, y) ?: return
                if (k !== p.key && k.type == KeyType.CHAR) {
                    p.key = k
                    p.at = Pt(x, y)
                    p.since = SystemClock.uptimeMillis()
                    armVariants(p)
                    invalidate()
                }
            }
            // Z „123” albo shiftu przesuń palec na znak i puść.
            KeyType.PAGE, KeyType.SHIFT -> {
                val k = Layouts.hit(keys, x, y) ?: return
                if (k.type != KeyType.CHAR) return
                if (p.key.type == KeyType.SHIFT) p.slideFrom = null
                p.key = k
                p.since = SystemClock.uptimeMillis()
                p.slid = true
                buzz(HapticFeedbackConstants.CLOCK_TICK)
                armVariants(p)
                invalidate()
            }
            KeyType.SPACE -> if (p.cursorMode) {
                val step = 9 * dp
                while (x - p.lastX >= step) { p.lastX += step; out.onCursor(1) }
                while (p.lastX - x >= step) { p.lastX -= step; out.onCursor(-1) }
            } else if (canChangeLang()) {
                val far = x - p.downX
                val before = langStep(p)
                // Palec wyraźnie jedzie w bok, więc to już nie przytrzymanie do przesuwania kursora.
                if (Math.abs(far) > 14 * dp) stopTimer(p)
                p.slide = far
                if (langStep(p) != before) buzz(HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
            } else if (Math.abs(x - p.lastX) > 24 * dp) {
                p.lastX = x   // przesunięcie palca nie anuluje spacji
            }
            else -> Unit
        }
    }

    /** Przy obu językach naraz polskie litery pod przytrzymaniem zostają także wtedy, gdy główny jest angielski. */
    private val keysLang get() = if (prefs.bilingual) Lang.PL else prefs.lang

    /** Obok nazwy głównego języka skrót drugiego: „Polski + EN”. */
    private fun spaceName(l: Lang) =
        if (!prefs.bilingual) l.title else l.title + prefs.langs.filter { it != l }.joinToString("") { " + " + it.code.uppercase() }

    private fun canChangeLang() = prefs.langs.size > 1 && !searchMode && !clipMode

    /** W lewo: następny język (1), w prawo: poprzedni (-1), za krótki ruch: zwykła spacja (0). */
    private fun langStep(p: Press) = if (Math.abs(p.slide) < LANG_SWIPE * dp) 0 else if (p.slide < 0) 1 else -1

    // Nazwa języka po puszczeniu palca dojeżdża na środek: z [langFrom], stary język w [langOld].
    private var langOld: Lang? = null
    private var langFrom = 0f
    private var langSince = 0L

    private fun changeLang(p: Press) {
        val step = langStep(p)
        val old = prefs.lang
        val half = (p.key.r - p.key.l) / 2
        langFrom = p.slide.coerceIn(-half, half) / half + step
        langOld = old
        langSince = SystemClock.uptimeMillis()
        lastLetter = 0
        out.onLanguage(step)
    }

    /** Dłuższy ruch od litery to gest, nie poprawka klawisza. */
    private fun checkSwipe(p: Press, x: Float, y: Float) {
        val t = p.trail ?: return
        if (p.swiping || p.variants != null || presses.size != 1) return
        val far = Swipe.dist(t[0], Pt(x, y)) / keyW()
        if (!Swipe.starts(far, SystemClock.uptimeMillis() - p.downAt, p.sinceLetter)) return
        p.swiping = true
        stopTimer(p)
    }

    /** Palec szybko ześlizgnął się z litery: liczy się ta, którą dotknął. */
    private fun slipBack(p: Press, x: Float, y: Float) {
        val t = p.trail ?: return
        if (p.variants != null || SystemClock.uptimeMillis() - p.downAt > SLIP) return
        if (Swipe.dist(t[0], Pt(x, y)) > keyW() * Swipe.MOVE) p.key = p.firstKey
    }

    private fun up(p: Press) = finish(p)

    /** Szybkie pisanie dwoma kciukami: poprzednia litera wchodzi, zanim ruszy następna. */
    private fun finishTyping() {
        presses.toList().forEach {
            if (it.key.type == KeyType.CHAR || it.key.type == KeyType.SPACE) finish(it)
        }
    }

    private fun pressStrip(pointer: Int, slot: Int) {
        stripPointer = pointer
        stripSlot = slot
        toolHeld = false
        if (slot >= SLOT_MIC) timers.postDelayed(toolHold, 400)
        invalidate()
    }

    private fun upOnStrip(x: Float, y: Float) {
        val slot = stripSlot
        stripPointer = -1
        stripSlot = -1
        timers.removeCallbacks(toolHold)
        invalidate()
        // Przytrzymanie tylko pokazuje nazwę.
        if (toolHeld) { toolHeld = false; return }
        // Palec zjechał z podpowiedzi: nic nie wstawiamy.
        if (y > stripH || slotAt(x) != slot) return
        if (slot == SLOT_MIC) {
            buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            lastLetter = 0
            out.onMic()
            return
        }
        if (slot >= SLOT_TOGGLE) {
            buzz(HapticFeedbackConstants.KEYBOARD_TAP)
            if (slot == SLOT_TOGGLE) { toolsOpen = !toolsOpen; return }
            val tool = tools.getOrNull(slot - SLOT_TOOL) ?: return
            toolsOpen = false
            out.onTool(tool)
            return
        }
        lastLetter = 0
        if (slot == 0 && hint != null) { out.onSentenceHint(); return }
        wordInSlot(slot)?.let(out::onSuggestion)
    }

    // ---------- Podpowiedzi ----------

    /** Miejsce na przycisk ikon po lewej; stałe, żeby podpowiedzi nie skakały. */
    // Mikrofon stoi zawsze po prawej, także gdy na pasku są podpowiedzi, ikony albo emoji.
    private var mic = false
    private val micW get() = if (mic && !searchMode && !panel()) 44 * dp else 0f
    private val stripR get() = width - micW

    fun setMic(on: Boolean) {
        if (on == mic) return
        mic = on
        invalidate()
    }

    private val stripL get() = if (tools.isEmpty()) 0f else 34 * dp

    private fun toolsShown() = tools.isNotEmpty() && (toolsOpen || (toolsIdle && suggestions.isEmpty() && hint == null))

    private fun slotAt(x: Float): Int {
        if (width <= 0) return -1
        if (micW > 0f && x >= stripR) return SLOT_MIC
        if (toolsShown()) {
            // Otwarte ręcznie: pierwsze miejsce zamyka i wraca do podpowiedzi.
            val first = if (toolsOpen) 1 else 0
            val i = (x * (tools.size + first) / stripR).toInt().coerceIn(0, tools.size + first - 1)
            return if (i < first) SLOT_TOGGLE else SLOT_TOOL + i - first
        }
        if (x < stripL) return SLOT_TOGGLE
        val slot = ((x - stripL) * 3 / (stripR - stripL)).toInt().coerceIn(0, 2)
        return if (hint != null && slot == 1) 0 else slot
    }

    /** Najlepsza na środku, druga po lewej, trzecia po prawej. */
    private fun wordInSlot(slot: Int): String? {
        hint?.let { return if (slot == 0) it.second else if (slot == 2) suggestions.firstOrNull() else null }
        keepWord?.let { return if (slot == 0) it else suggestions.getOrNull(slot - 1) }
        return suggestions.getOrNull(intArrayOf(1, 0, 2)[slot])
    }

    /** Kończy naciśnięcie i wpisuje to, co z niego wynika. */
    private fun finish(p: Press) {
        stopTimer(p)
        presses.remove(p)
        checkStrip()
        fadeOut(p)
        when (p.key.type) {
            KeyType.CHAR -> if (p.swiping) {
                val caps = shift != Shift.OFF
                lastLetter = 0
                afterTyping()
                p.trail?.let { out.onSwipe(it, letterCenters(), keyW(), caps) }
            } else {
                mark(p)
                type(p.variants?.get(p.selected) ?: shown(p.key.label))
                if (p.variants != null) Lesson.saw(LessonMove.HOLD)
                p.slideFrom?.let { if (p.slid && it != page) setPage(it) }
            }
            KeyType.SPACE -> if (searchMode) {
                typeQuery(" ")
            } else if (langStep(p) != 0) {
                changeLang(p)
            } else if (!p.cursorMode) {
                if (p.slide != 0f) {   // za krótko na zmianę języka: nazwa wraca na środek
                    langFrom = (p.slide / ((p.key.r - p.key.l) / 2)).coerceIn(-1f, 1f)
                    langSince = SystemClock.uptimeMillis()
                }
                val back = page != Page.LETTERS && typedOnPage
                lastLetter = 0
                afterTyping()
                touches.add(" ")
                out.onSpace()
                if (back) setPage(Page.LETTERS)
            }
            KeyType.ENTER -> if (searchMode) closeSearch() else { lastLetter = 0; afterTyping(); out.onEnter() }
            KeyType.GLOBE -> if (!p.consumed) out.onGlobe(false)
            KeyType.SHIFT -> {
                if (typedWhileShiftHeld && shift == Shift.ON) {
                    shift = Shift.OFF
                    shiftIsManual = false
                }
                typedWhileShiftHeld = false
            }
            KeyType.EMOJI -> if (!p.consumed) openEmoji()
            KeyType.BACKSPACE, KeyType.PAGE, KeyType.EMOJI_TAB -> Unit
        }
        invalidate()
    }

    /** Gdzie palec trafiał w ostatnie litery. */
    val touches = Touches()

    /** Gdzie ten ktoś zwykle chybia. Null: nauka wyłączona. */
    var aim: Aim? = null

    /** Klawisz pod palcem, a przy krawędzi litery ten, w który ktoś raczej celował ([Aim]). */
    private fun hit(x: Float, y: Float): Key? {
        val k = Layouts.hit(keys, x, y) ?: return null
        val a = aim ?: return k
        val c = k.label.singleOrNull() ?: return k
        if (page != Page.LETTERS || searchMode || k.type != KeyType.CHAR || c !in 'a'..'z') return k
        val centers = letterCenters()
        val q = centers['q'] ?: return k
        val z = centers['a'] ?: return k
        val to = a.pick(Touches.sizeOf(keyW(), z.y - q.y), c, Pt(x, y), centers, keyW(), z.y - q.y)
        return if (to == c) k else letterKeys().firstOrNull { it.label[0] == to } ?: k
    }

    private fun mark(p: Press) {
        if (searchMode) return
        val c = p.key.label.singleOrNull()
        val keys = if (page == Page.LETTERS && p.variants == null && c != null && c in 'a'..'z') letterCenters() else null
        val a = keys?.get('q')
        val z = keys?.get('a')
        if (c != null && keys != null && a != null && z != null) touches.add(c, p.at, keys, keyW(), z.y - a.y, aim)
        else touches.add(p.variants?.get(p.selected) ?: p.key.label)
    }

    private fun type(text: String) {
        typedOnPage = true
        lastLetter = if (text.all(Char::isLetter)) SystemClock.uptimeMillis() else 0
        afterTyping()
        if (searchMode) typeQuery(text) else out.onText(text)
    }

    private fun backspace(words: Boolean) {
        if (!searchMode) {
            if (words) touches.clear() else touches.back()
            out.onBackspace(words)
            return
        }
        // Puste pole szukania: backspace wraca do siatki emoji.
        if (query.isEmpty()) { openEmoji(); return }
        query.setLength(query.length - 1)
        updateResults()
    }

    private fun afterTyping() {
        if (presses.any { it.key.type == KeyType.SHIFT }) {
            typedWhileShiftHeld = true
        } else {
            shiftIsManual = false
            if (shift == Shift.ON) shift = Shift.OFF
        }
    }

    private fun tapShift() {
        val now = SystemClock.uptimeMillis()
        val double = now - lastShiftTap < 300
        lastShiftTap = if (double) 0 else now
        shift = when {
            double -> Shift.LOCK
            shift == Shift.OFF -> Shift.ON
            else -> Shift.OFF
        }
        shiftIsManual = true
    }

    private fun shown(label: String) =
        TextLogic.cased(label, page == Page.LETTERS && shift != Shift.OFF)

    // ---------- Przytrzymanie ----------

    private fun after(p: Press, ms: Long, block: () -> Unit) {
        stopTimer(p)
        val r = Runnable { if (p in presses) block() }
        p.timer = r
        timers.postDelayed(r, ms)
    }

    private fun stopTimer(p: Press) {
        p.timer?.let(timers::removeCallbacks)
        p.timer = null
    }

    private fun repeatBackspace(p: Press, delay: Long) {
        after(p, delay) {
            p.repeats++
            val words = p.repeats > 20
            val searching = searchMode
            backspace(words)
            // Skończyło się zapytanie w szukaniu emoji: dalej kasowałby się tekst w aplikacji.
            if (searchMode != searching) return@after
            repeatBackspace(p, if (words) 180 else 65)
        }
    }

    private fun armVariants(p: Press) {
        stopTimer(p)
        val list = TextLogic.variantsOf(p.key.label, digits = digitsH == 0f, keysLang)
        if (list.isEmpty()) return
        after(p, 320) { openVariants(p, list) }
    }

    private fun openVariants(p: Press, list: List<String>) {
        val upper = page == Page.LETTERS && shift != Shift.OFF
        val k = p.key
        p.cellW = minOf(38 * dp, (width - 8 * dp) / list.size)
        val w = p.cellW * list.size
        p.reversed = k.cx > width / 2f   // z prawej strony menu rośnie w lewo
        val left = (if (p.reversed) k.cx + p.cellW / 2 - w else k.cx - p.cellW / 2)
            .coerceIn(4 * dp, width - 4 * dp - w)
        val h = 46 * dp
        val top = (k.t - h - 4 * dp).coerceAtLeast(1 * dp)
        p.popup = RectF(left, top, left + w, top + h)
        p.selected = 0
        p.variants = list.map { TextLogic.cased(it, upper) }
        p.since = SystemClock.uptimeMillis()
        p.selectedFrom = slotOf(p).toFloat()
        checkStrip()
        buzz(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private fun selectedAt(p: Press, x: Float): Int {
        val n = p.variants!!.size
        val slot = ((x - p.popup.left) / p.cellW).toInt().coerceIn(0, n - 1)
        return if (p.reversed) n - 1 - slot else slot
    }

    // ---------- Emoji ----------

    private val gridBottom get() = stripH + barH + digitsH + rowH * 3
    // Nad siatką pasek „Szukaj emoji”; siatka zaczyna się pod nim.
    private val gridTop get() = stripH
    private val emojiCols get() = if (landscape) prefs.emojiCols * 3 / 2 else prefs.emojiCols
    private val cell get() = width / emojiCols.toFloat()

    private fun grid(): EmojiGrid {
        val g = emojiGrid
        if (g != null && g.cols == emojiCols) return g
        return EmojiGrid(emojiCols, emojiCats).also { emojiGrid = it }
    }

    private fun maxScroll(): Float {
        if (!panel()) return maxOf(0f, rowItems.size * resultCell - (rowR() - resultsL))
        val content = if (clipMode) ((clips.size + clipCols - 1) / clipCols) * clipH + 4 * dp else grid().rows * cell
        return maxOf(0f, content - (gridBottom - gridTop))
    }

    /** Przewinięcie otwartego panelu: emoji, schowka albo wyników szukania (te w bok). */
    private var scroll: Float
        get() = if (!panel()) resultScroll else if (clipMode) clipScroll else emojiScroll
        set(v) { if (!panel()) resultScroll = v else if (clipMode) clipScroll = v else emojiScroll = v }

    private fun openEmoji() {
        val cats = if (recent.isEmpty()) Emoji.categories
            else listOf(Category(RECENT_ICON, R.string.recent, recent.joinToString(" "))) + Emoji.categories
        if (cats.map { it.items } != emojiCats.map { it.items }) {
            emojiCats = cats
            emojiGrid = null
            emojiScroll = 0f
        }
        remember()
        tabTo = -1f
        hideShift(fromSearch = searchMode)
        searchMode = false
        flingV = 0f
        emojiMode = true
        emojiScroll = emojiScroll.coerceIn(0f, maxScroll())
        rebuild()
        if (finder == null) out.onEmojiOpen()
    }

    private fun currentCategoryIcon(): String =
        emojiCats[grid().categoryAt(((emojiScroll + cell / 2) / cell).toInt())].icon

    private fun scrollToCategory(icon: String) {
        val i = emojiCats.indexOfFirst { it.icon == icon }
        if (i < 0) return
        flingV = 0f
        goalIcon = icon
        goalFrom = emojiScroll
        goalTo = (grid().startRow[i] * cell).coerceIn(0f, maxScroll())
        goalSince = SystemClock.uptimeMillis()
        if (!animate) { emojiScroll = goalTo; goalIcon = null }
        invalidate()
    }

    private fun gridDown(e: MotionEvent, index: Int) {
        gridPointer = e.getPointerId(index)
        gridDownX = e.getX(index)
        gridDownY = e.getY(index)
        gridLastY = gridDownY
        gridDragging = false
        flingV = 0f
        goalIcon = null
        if (emojiMode && emojiAt(gridDownX, gridDownY) != null) {
            popRow = ((gridDownY - gridTop + emojiScroll) / cell).toInt()
            popCol = (gridDownX / cell).toInt().coerceIn(0, emojiCols - 1)
            popSince = SystemClock.uptimeMillis()
        }
        tracker?.recycle()
        tracker = VelocityTracker.obtain().also { it.addMovement(e) }
        clipHeld = false
        if (clipMode) timers.postDelayed(clipHold, 450)
        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        invalidate()
    }

    private fun gridMove(y: Float) {
        if (!gridDragging && Math.abs(y - gridDownY) > 8 * dp) {
            gridDragging = true
            popRow = -1
            timers.removeCallbacks(clipHold)
        }
        if (gridDragging) {
            scroll = (scroll - (y - gridLastY)).coerceIn(0f, maxScroll())
            invalidate()
        }
        gridLastY = y
    }

    private fun gridUp() {
        val id = gridPointer
        gridPointer = -1
        popSince = SystemClock.uptimeMillis()
        timers.removeCallbacks(clipHold)
        if (!gridDragging && clipMode) {
            clipTap()
        } else if (!gridDragging) {
            emojiAt(gridDownX, gridDownY)?.let(out::onEmoji)
        } else {
            tracker?.let {
                it.computeCurrentVelocity(1000)
                val v = -it.getYVelocity(id)
                if (Math.abs(v) > 300 * dp) {
                    flingV = v
                    flingLast = SystemClock.uptimeMillis()
                    postOnAnimation(flingStep)
                }
            }
        }
        tracker?.recycle()
        tracker = null
        invalidate()
    }

    private fun emojiAt(x: Float, y: Float): String? {
        if (y < gridTop) return null
        val row = ((y - gridTop + emojiScroll) / cell).toInt()
        val col = (x / cell).toInt().coerceIn(0, emojiCols - 1)
        return grid().at(row, col)
    }

    /** Rozpęd po puszczeniu palca: zwalnia płynnie i staje na krawędzi. */
    private val flingStep = object : Runnable {
        override fun run() {
            if (flingV == 0f) return
            val now = SystemClock.uptimeMillis()
            val dt = (now - flingLast) / 1000f
            flingLast = now
            val before = scroll
            scroll = (scroll + flingV * dt).coerceIn(0f, maxScroll())
            flingV *= Math.pow(0.04, dt.toDouble()).toFloat()
            if (Math.abs(flingV) < 40 * dp || (dt > 0f && scroll == before)) flingV = 0f
            invalidate()
            if (flingV != 0f) postOnAnimation(this)
        }
    }

    private fun drawEmojiGrid(c: Canvas) {
        if (goalIcon != null) {
            val t = progress(goalSince, SCROLL_TO)
            emojiScroll = (goalFrom + (goalTo - goalFrom) * ease(t)).coerceIn(0f, maxScroll())
            if (t >= 1f) goalIcon = null
        }
        val g = grid()
        val ch = cell
        c.save()
        c.clipRect(0f, gridTop, width.toFloat(), gridBottom)
        // Wciśnięte emoji dostaje tło, dopóki nie zaczniemy przewijać.
        if (gridPointer >= 0 && !gridDragging && emojiAt(gridDownX, gridDownY) != null) {
            val row = ((gridDownY - gridTop + emojiScroll) / ch).toInt()
            val col = (gridDownX / ch).toInt().coerceIn(0, emojiCols - 1)
            val top = gridTop + row * ch - emojiScroll
            rect.set(col * ch + 2 * dp, top + 2 * dp, (col + 1) * ch - 2 * dp, top + ch - 2 * dp)
            fill.color = theme.special
            c.drawRoundRect(rect, radius, radius, fill)
        }
        var row = (emojiScroll / ch).toInt()
        var top = gridTop + row * ch - emojiScroll
        while (top < gridBottom && row < g.rows) {
            for (col in 0 until emojiCols) {
                val s = g.at(row, col) ?: continue
                val x = col * ch + ch / 2
                val y = top + ch / 2
                val size = minOf((if (landscape) 24f else 28f) * 8 / prefs.emojiCols, ch / dp * 0.68f)
                if (row == popRow && col == popCol) {
                    // Rośnie pod palcem i wraca po puszczeniu.
                    val t = ease(progress(popSince, EMOJI_POP))
                    val z = 1 + 0.22f * if (gridPointer >= 0) t else 1 - t
                    c.save()
                    c.scale(z, z, x, y)
                    text(c, s, x, y, size, theme.text)
                    c.restore()
                    if (gridPointer < 0 && t >= 1f) popRow = -1
                } else text(c, s, x, y, size, theme.text)
            }
            row++
            top += ch
        }
        c.restore()
        drawSearchBox(c, 6 * dp, width - 6 * dp, false)
    }

    // ---------- Schowek ----------

    private val clipCols get() = if (landscape) 3 else 2
    private val clipW get() = (width - 6 * dp) / clipCols
    private val clipH get() = 76 * dp
    private var clipHeld = false

    /** Przytrzymanie karty: najpierw pokazuje przyciski, działa dopiero stuknięcie. */
    private val clipHold = Runnable {
        clipHeld = true
        clipArmed = clipAt(gridDownX, gridDownY)?.id ?: 0
        armedSince = SystemClock.uptimeMillis()
        if (clipArmed != 0L) buzz(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private fun clipAt(x: Float, y: Float): ClipCard? {
        val row = ((y - gridTop + clipScroll) / clipH).toInt()
        val col = ((x - 3 * dp) / clipW).toInt().coerceIn(0, clipCols - 1)
        return clips.getOrNull(row * clipCols + col)
    }

    private fun clipTap() {
        if (clipHeld) { clipHeld = false; return }
        val card = clipAt(gridDownX, gridDownY)
        val armed = clipArmed
        clipArmed = 0
        when {
            card == null -> Unit
            armed == card.id -> {
                // Lewa połowa karty: przypnij albo odepnij, prawa: usuń.
                val i = clips.indexOf(card)
                val left = gridDownX < 3 * dp + (i % clipCols + 0.5f) * clipW
                if (left && hasPinButton(card)) out.onClipPin(card.id) else out.onClipDelete(card.id)
            }
            armed == 0L -> out.onClip(card.id)
        }
    }

    private fun hasPinButton(c: ClipCard) = c.pinned || c.canPin

    private fun clipLayout(card: ClipCard, w: Int): StaticLayout {
        clipLayouts[card.id]?.let { if (it.width == w) return it }
        clipPaint.textSize = 14 * dp
        clipPaint.color = if (card.action) 0xFFFFFFFF.toInt() else theme.text
        val t = card.text.orEmpty().trim().take(300)
        return StaticLayout.Builder.obtain(t, 0, t.length, clipPaint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            .also { clipLayouts[card.id] = it }
    }

    /** Mała pinezka w rogu przypiętej karty. */
    private fun pinIcon(c: Canvas, x: Float, y: Float) {
        fill.color = theme.accent
        c.drawCircle(x, y - 2 * dp, 3.6f * dp, fill)
        rect.set(x - 0.8f * dp, y, x + 0.8f * dp, y + 6 * dp)
        c.drawRoundRect(rect, 0.8f * dp, 0.8f * dp, fill)
    }

    private fun drawClips(c: Canvas) {
        val mid = (strip - 4 * dp) / 2 + 2 * dp
        val v = note
        if (v != null) drawNote(c, v)
        else {
            textPaint.textAlign = Paint.Align.LEFT
            text(c, t(R.string.clipboard), 12 * dp, mid, 16f, theme.text)
            textPaint.textAlign = Paint.Align.RIGHT
            if (clips.any { !it.pinned && !it.action }) text(c, t(R.string.clear), width - 12 * dp, mid, 15f, theme.accent)
            textPaint.textAlign = Paint.Align.CENTER
        }
        c.save()
        c.clipRect(0f, gridTop, width.toFloat(), gridBottom)
        val going = progress(cardsSince, CARDS)
        if (going >= 1f) cardsGone.clear()
        for ((card, at) in cardsGone) drawCard(c, card, at, 1 - going)
        clips.forEachIndexed { i, card ->
            val from = cardFrom[card.id]
            val moved = from != null && going < 1f && changesRow(from, i)
            // W tym samym rzędzie karta jedzie, do innego przenika: po skosie wchodziły na siebie.
            if (moved) drawCard(c, card, from!!, 1 - going)
            drawCard(c, card, cardPos(card, i), if (moved || (cardsSince > 0 && from == null)) going else 1f)
        }
        c.restore()
        if (clips.all { it.action }) {
            val dim = (theme.text and 0x00FFFFFF) or ((0x99 * going).toInt() shl 24)
            val y = (gridTop + (if (clips.isEmpty()) 0f else clipH) + gridBottom) / 2
            text(c, t(R.string.copy_text_or_an_image), width / 2f, y - 11 * dp, 15f, dim)
            text(c, t(R.string.everything_disappears_after_an_hour), width / 2f, y + 11 * dp, 13f, dim)
        }
    }

    private fun changesRow(from: Pt, i: Int) = Math.abs(from.y - i / clipCols) > 0.01f

    /** Kolumna i wiersz karty; po zmianie listy ułamki, bo karta jedzie na nowe miejsce. */
    private fun cardPos(card: ClipCard, i: Int): Pt {
        val x = (i % clipCols).toFloat()
        val y = (i / clipCols).toFloat()
        val from = cardFrom[card.id] ?: return Pt(x, y)
        if (changesRow(from, i)) return Pt(x, y)
        val t = ease(progress(cardsSince, CARDS))
        return Pt(from.x + (x - from.x) * t, from.y + (y - from.y) * t)
    }

    private fun drawCard(c: Canvas, card: ClipCard, at: Pt, alpha: Float) {
        val l = 3 * dp + at.x * clipW + 3 * dp
        val t = gridTop + at.y * clipH - clipScroll + 3 * dp
        val r = l + clipW - 6 * dp
        val b = t + clipH - 6 * dp
        if (b < gridTop || t > gridBottom || alpha <= 0f) return
        rect.set(l, t, r, b)
        c.save()
        if (alpha < 1f) {
            c.saveLayerAlpha(rect, (255 * alpha).toInt())
            c.scale(0.85f + 0.15f * alpha, 0.85f + 0.15f * alpha, rect.centerX(), rect.centerY())
        }
        val armed = if (card.id == clipArmed) progress(armedSince, TINT) else 0f
        val down = gridPointer >= 0 && !gridDragging && clipAt(gridDownX, gridDownY) === card
        fill.color = when {
            card.id == clipArmed -> mix(theme.key, 0xFFFF453A.toInt(), armed)
            card.action -> if (down) mix(theme.accent, theme.key, 0.3f) else theme.accent
            down -> theme.special
            else -> theme.key
        }
        c.drawRoundRect(rect, radius, radius, fill)
        if (card.id == clipArmed) {
            val white = mix(0x00FFFFFF, 0xFFFFFFFF.toInt(), armed)
            if (hasPinButton(card)) {
                val m = rect.centerX()
                val y = rect.centerY()
                c.save()
                c.clipRect(l, t, m, b)
                fill.color = mix(theme.key, theme.accent, armed)
                c.drawRoundRect(rect, radius, radius, fill)
                c.restore()
                text(c, if (card.pinned) t(R.string.unpin) else t(R.string.pin), (l + m) / 2, y, 15f, white)
                text(c, t(R.string.delete), (m + r) / 2, y, 15f, white)
            } else text(c, t(R.string.delete), rect.centerX(), rect.centerY(), 17f, white)
        } else if (card.image != null) {
            // Miniatura wypełnia kartę, przycięta do środka.
            val img = card.image
            val s = maxOf(rect.width() / img.width, rect.height() / img.height)
            val w = (rect.width() / s).toInt()
            val h = (rect.height() / s).toInt()
            clipSrc.set((img.width - w) / 2, (img.height - h) / 2, (img.width + w) / 2, (img.height + h) / 2)
            c.save()
            path.reset()
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            c.clipPath(path)
            c.drawBitmap(img, clipSrc, rect, fill)
            c.restore()
        } else {
            val text = clipLayout(card, (r - l - (if (card.pinned) 30 else 20) * dp).toInt())
            c.save()
            c.translate(l + 10 * dp, t + maxOf(8 * dp, (b - t - text.height) / 2))
            text.draw(c)
            c.restore()
            if (card.pinned) pinIcon(c, r - 10 * dp, t + 11 * dp)
        }
        if (alpha < 1f) c.restore()
        c.restore()
    }

    // ---------- Pisanie gestem ----------

    private fun letterKeys() = keys.filter { it.type == KeyType.CHAR && it.label.length == 1 && it.label[0] in 'a'..'z' }

    private fun letterCenters(): Map<Char, Pt> = letterKeys().associate { it.label[0] to Pt(it.cx, it.cy) }

    private fun keyW(): Float = letterKeys().firstOrNull()?.let { it.cellR - it.cellL } ?: (width / 10f)

    /** Ślad palca: miękka linia w kolorze akcentu. */
    private fun drawTrail(c: Canvas, t: List<Pt>, alpha: Float) {
        if (t.size < 2) return
        // Widać tylko końcówkę ruchu, zwężającą się ku początkowi. Dekoder i tak dostaje cały ślad.
        val max = keyW() * 5
        trailPaint.color = theme.accent
        // Odcinki na siebie zachodzą, więc przezroczystość dopiero dla całości.
        c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (0xA0 * alpha).toInt())
        var d = 0f
        for (i in t.size - 1 downTo 1) {
            if (d >= max) break
            trailPaint.strokeWidth = (1.5f + 6.5f * (1 - d / max)) * dp
            c.drawLine(t[i].x, t[i].y, t[i - 1].x, t[i - 1].y, trailPaint)
            d += Swipe.dist(t[i], t[i - 1])
        }
        c.restore()
    }

    // ---------- Szukanie emoji ----------

    private fun startSearch() {
        if (finder == null) return   // dane jeszcze się ładują
        remember()
        query.setLength(0)
        searchMode = true
        emojiMode = false
        hideShift()
        page = Page.LETTERS
        typedOnPage = false
        updateResults()
        rebuild()
    }

    /** „Gotowe”: prosto do pisania, a nie z powrotem do siatki. */
    private fun closeSearch() {
        remember()
        searchMode = false
        flingV = 0f
        refreshQuick()
        shiftBackToText()
        page = Page.LETTERS
        typedOnPage = false
        rebuild()
    }

    private fun typeQuery(text: String) {
        if (query.length >= 30) return
        query.append(text)
        updateResults()
    }

    /** Bez zapytania: ostatnie i najpopularniejsze. */
    private fun updateResults() {
        results = if (query.isBlank()) (recent + EmojiSearch.POPULAR).distinct()
            else finder?.search(query.toString()) ?: emptyList()
        resultScroll = 0f
        flingV = 0f
        invalidate()
    }

    // Pionowo wyniki mają swój rząd pod polem, poziomo stoją obok niego.
    private val searchBoxW get() = if (landscape) width * 0.36f else width.toFloat()
    private val resultsL get() = if (searchMode && landscape) searchBoxW else 0f
    private val resultsMid get() = if (searchMode && landscape) (stripH - 4 * dp) / 2 + 2 * dp
        else if (searchMode || barH > 0f) stripH + (RESULTS / 2 - 3) * dp else (stripH - 4 * dp) / 2
    private val resultCell get() = 46 * dp
    private val rowItems get() = if (searchMode) results else quick

    /** Rząd emoji poza szukaniem: nad klawiszami albo (na stronach ze znakami) w pasku podpowiedzi. */
    private fun rowShown() = !searchMode && !panel() && (barH > 0f || rowInStrip())
    private fun rowInStrip() = barH == 0f && !searchMode && !panel() && page != Page.LETTERS && prefs.emojiInSymbols && emojiRow &&
        !stripTaken && voiceText == null
    /** Rząd emoji w pasku kończy się przed mikrofonem. */
    private fun rowR() = if (rowInStrip()) stripR else width.toFloat()
    private val rowT get() = if (barH > 0f && !searchMode) stripH - 4 * dp else 0f

    private fun refreshQuick() {
        quick = (recent + EmojiSearch.POPULAR).distinct().take(30)
        resultScroll = 0f
    }

    /** [SEARCH_CLEAR] (krzyżyk w polu), numer wyniku albo -1. */
    private fun searchSlotAt(x: Float, y: Float): Int {
        if (searchMode && inBox(x, y)) return if (x > searchBoxW - 52 * dp) SEARCH_CLEAR else -1
        return ((x - resultsL + resultScroll) / resultCell).toInt().let { if (it in rowItems.indices) it else -1 }
    }

    private fun inBox(x: Float, y: Float) = if (landscape) x < searchBoxW else y < stripH - 4 * dp

    private fun resultsDown(e: MotionEvent, index: Int) {
        rowPointer = e.getPointerId(index)
        resultDownX = e.getX(index)
        resultLastX = resultDownX
        // Dotknięcie w trakcie rozpędu tylko go zatrzymuje.
        rowSlot = if (flingV != 0f) -1 else searchSlotAt(resultDownX, e.getY(index))
        resultDragging = false
        resultsHeld = !searchMode || !inBox(resultDownX, e.getY(index))
        flingV = 0f
        tracker?.recycle()
        tracker = VelocityTracker.obtain().also { it.addMovement(e) }
        if (rowSlot != -1) buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        invalidate()
    }

    private fun resultsMove(x: Float) {
        if (resultsHeld && !resultDragging && Math.abs(x - resultDownX) > 8 * dp) {
            resultDragging = true
            rowSlot = -1
        }
        if (resultDragging) {
            scroll = (scroll - (x - resultLastX)).coerceIn(0f, maxScroll())
            invalidate()
        }
        resultLastX = x
    }

    private fun resultsUp(e: MotionEvent) {
        val i = e.actionIndex
        val slot = rowSlot
        val id = rowPointer
        rowPointer = -1
        rowSlot = -1
        if (resultDragging) {
            tracker?.let {
                it.addMovement(e)
                it.computeCurrentVelocity(1000)
                val v = -it.getXVelocity(id)
                if (Math.abs(v) > 300 * dp) {
                    flingV = v
                    flingLast = SystemClock.uptimeMillis()
                    postOnAnimation(flingStep)
                }
            }
        } else if (slot != -1 && e.getY(i) < strip && searchSlotAt(e.getX(i), e.getY(i)) == slot) {
            // Krzyżyk najpierw czyści wpisane, a na pustym polu wraca do siatki.
            if (slot != SEARCH_CLEAR) rowItems.getOrNull(slot)?.let {
                lastLetter = 0
                rowTap = true
                out.onEmoji(it)
                rowTap = false
            }
            else if (query.isEmpty()) openEmoji()
            else { query.setLength(0); updateResults() }
        }
        resultDragging = false
        tracker?.recycle()
        tracker = null
        invalidate()
    }

    /** Pole „Szukaj emoji”: w panelu przycisk, przy szukaniu pole z zapytaniem, kreską i krzyżykiem. */
    private fun drawSearchBox(c: Canvas, l: Float, r: Float, active: Boolean) {
        val mid = (stripH - 4 * dp) / 2 + 2 * dp
        rect.set(l, mid - 16 * dp, r, mid + 16 * dp)
        fill.color = theme.key
        c.drawRoundRect(rect, 16 * dp, 16 * dp, fill)
        val typed = active && query.isNotEmpty()
        val faint = (theme.text and 0x00FFFFFF) or 0x88000000.toInt()
        val x = l + 38 * dp
        val room = r - x - (if (active) 36 else 10) * dp
        text(c, "🔍", l + 21 * dp, mid, 15f, theme.text)
        textPaint.textAlign = Paint.Align.LEFT
        var shown = when {
            typed -> query.toString()
            active && !landscape -> t(R.string.type_eg_heart_cat_birthday)
            else -> t(R.string.search_emoji)
        }
        textPaint.textSize = (if (typed) 16f else fitSize(shown, 15f, room)) * dp
        // Za długie zapytanie: widać koniec, jak w polu tekstowym.
        while (textPaint.measureText(shown) > room && shown.length > 2) shown = "…" + shown.substring(2)
        textPaint.color = if (typed) theme.text else faint
        c.drawText(shown, x, mid - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
        val end = if (typed) x + textPaint.measureText(shown) + 2 * dp else x - 3 * dp
        textPaint.textAlign = Paint.Align.CENTER
        if (!active) return
        // Kreska kursora: widać, że litery idą tutaj, a nie do aplikacji.
        rect.set(end, mid - 9 * dp, end + 2 * dp, mid + 9 * dp)
        fill.color = theme.accent
        c.drawRoundRect(rect, dp, dp, fill)
        text(c, "✕", r - 20 * dp, mid, 15f, if (rowSlot == SEARCH_CLEAR) theme.text else faint)
    }

    private fun drawSearchStrip(c: Canvas) {
        drawSearchBox(c, 6 * dp, searchBoxW - (if (landscape) 4 else 6) * dp, true)
        val mid = resultsMid
        if (results.isEmpty()) {
            text(c, t(R.string.no_match_try_another_word), (resultsL + width) / 2, mid, 14f, theme.text)
            return
        }
        drawEmojiRow(c)
    }

    private fun drawEmojiRow(c: Canvas) {
        val mid = resultsMid
        val items = rowItems
        c.save()
        c.clipRect(resultsL, mid - 24 * dp, rowR(), mid + 24 * dp)
        var i = (resultScroll / resultCell).toInt()
        while (i < items.size) {
            val l = resultsL + i * resultCell - resultScroll
            if (l > rowR()) break
            if (i == rowSlot) {
                rect.set(l + 2 * dp, mid - 20 * dp, l + resultCell - 2 * dp, mid + 20 * dp)
                fill.color = theme.special
                c.drawRoundRect(rect, radius, radius, fill)
            }
            text(c, items[i], l + resultCell / 2, mid, 27f, theme.text)
            i++
        }
        c.restore()
    }

    // ---------- Animacje ----------

    /** Od 0 do 1 w czasie [ms] od [since]; póki trwa, prosimy o następną klatkę. */
    private fun progress(since: Long, ms: Float): Float {
        if (!animate) return 1f
        val t = (now - since) / ms
        if (t < 1f) moving = true
        return t.coerceIn(0f, 1f)
    }

    /** Szybki start, miękkie dojście. */
    private fun ease(t: Float) = 1 - (1 - t) * (1 - t) * (1 - t)

    private fun mix(a: Int, b: Int, t: Float): Int {
        if (t <= 0f) return a
        if (t >= 1f) return b
        fun ch(s: Int): Int { val x = a ushr s and 0xFF; val y = b ushr s and 0xFF; return (x + (y - x) * t).toInt() shl s }
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    private fun bubblesOn() = showPreview && prefs.previews && !landscape

    /** Palec puszczony: zapamiętuje, co ma zgasnąć. Litera jest już w drodze do pola. */
    private fun fadeOut(p: Press) {
        if (!animate) return
        val t = SystemClock.uptimeMillis()
        released[p.key] = t
        val bubble = p.key.type == KeyType.CHAR && bubblesOn()
        if (p.variants == null && !p.swiping && !bubble) return
        fades.removeAll { it.press.key === p.key }
        while (fades.size >= 4) fades.removeAt(0)
        // Napis z chwili puszczenia: zaraz potem shift może się wyłączyć.
        fades += Fade(p, shown(p.key.label), if (p.variants == null && !p.swiping) maxOf(t, p.since + BUBBLE_MIN) else t)
    }

    private fun drawFades(c: Canvas) {
        val it = fades.iterator()
        while (it.hasNext()) {
            val f = it.next()
            val p = f.press
            val a = 1 - progress(f.since, if (p.swiping) TRAIL_OUT else BUBBLE_OUT)
            if (a <= 0f) { it.remove(); continue }
            // Ten sam klawisz wciśnięty znowu ma już swój nowy dymek.
            if (presses.any { x -> x.key === p.key }) continue
            if (p.swiping) { p.trail?.let { t -> drawTrail(c, t, a) }; continue }
            // Tylko okolica dymka albo menu: mała warstwa rysuje się szybciej niż cały widok.
            if (p.variants != null) rect.set(p.popup) else rect.set(p.key.l - 2 * DROP * dp, 0f, p.key.r + 2 * DROP * dp, p.key.b)
            rect.inset(-12 * dp, -4 * dp)
            c.saveLayerAlpha(rect, (255 * a).toInt())
            if (p.variants != null) drawVariants(c, p) else drawPreview(c, p.key, f.label, 1f)
            c.restore()
        }
    }

    override fun onDraw(c: Canvas) {
        now = SystemClock.uptimeMillis()
        moving = false
        drawView(c)
        if (moving) postInvalidateOnAnimation()
    }

    private fun panel() = emojiMode || clipMode

    /** Nagrywa obecny widok tuż przed zmianą. Same polecenia rysowania, bez bitmapy. */
    private fun remember() {
        if (!animate || width <= 0 || height <= 0) return
        now = SystemClock.uptimeMillis()
        val p = Picture()
        drawAll(p.beginRecording(width, height))
        p.endRecording()
        before = p
        beforeH = height
        pageFrom = null
        beforePanel = panel()
        beforeSince = now
    }

    private fun drawView(c: Canvas) {
        val old = before
        val t = if (old == null) 1f else progress(beforeSince, PANEL_CHANGE)
        if (old == null || t >= 1f) {
            before = null
            drawAll(c)
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val slide = 28 * dp
        // Stary obraz prawie znika, zanim nowy się rozjaśni: razem robiły bałagan, a z przerwą mignięcie.
        // Panel wjeżdża od dołu przy otwieraniu i zjeżdża przy zamykaniu.
        c.drawColor(theme.bg)
        val gone = (t / 0.45f).coerceAtMost(1f)
        if (gone < 1f) {
            c.saveLayerAlpha(0f, 0f, w, h, (255 * (1 - gone)).toInt())
            // Szukanie jest wyższe: klawisze mają zostać na swoim miejscu, przy dole.
            c.translate(0f, h - beforeH + if (beforePanel) slide * gone else 0f)
            c.drawPicture(old)
            c.restore()
        }
        val shown = ease(((t - 0.2f) / 0.8f).coerceAtLeast(0f))
        c.saveLayerAlpha(0f, 0f, w, h, (255 * shown).toInt())
        if (panel()) c.translate(0f, slide * (1 - shown))
        drawAll(c)
        c.restore()
    }

    private fun tint(t: Tint, target: Int): Int {
        if (t.since == 0L) { t.from = target; t.to = target; t.since = 1 }
        if (target != t.to) {
            t.from = mix(t.from, t.to, progress(t.since, TINT))
            t.to = target
            t.since = now
        }
        return if (t.from == t.to) target else mix(t.from, t.to, progress(t.since, TINT))
    }

    /** Kapsułka pod aktualną kategorią emoji przesuwa się między nimi. */
    private fun drawTabMark(c: Canvas) {
        val icon = goalIcon ?: currentCategoryIcon()
        val k = keys.firstOrNull { it.type == KeyType.EMOJI_TAB && it.label == icon } ?: return
        if (tabTo < 0) { tabFrom = k.l; tabTo = k.l }
        if (k.l != tabTo) {
            tabFrom += (tabTo - tabFrom) * ease(progress(tabSince, KEY_OUT))
            tabTo = k.l
            tabSince = now
        }
        val l = tabFrom + (tabTo - tabFrom) * if (tabFrom == tabTo) 1f else ease(progress(tabSince, KEY_OUT))
        rect.set(l, k.t, l + k.r - k.l, k.b)
        fill.color = theme.special
        c.drawRoundRect(rect, radius, radius, fill)
    }

    private fun drawAll(c: Canvas) {
        c.drawColor(theme.bg)
        if (emojiMode) {
            drawEmojiGrid(c)
            drawTabMark(c)
            for (k in keys) drawKey(c, k, 1f)
            return
        }
        if (clipMode) {
            drawClips(c)
            for (k in keys) drawKey(c, k, 1f)
            return
        }
        val cursorMode = presses.any { it.cursorMode }
        if (searchMode) drawSearchStrip(c)
        else {
            if (rowShown() && !(rowInStrip() && (note != null || cursorMode))) drawEmojiRow(c)
            if (!cursorMode && !(stripTaken && stripFree) && (note != null || !rowInStrip())) drawStrip(c)
            if (!cursorMode && !(stripTaken && stripFree)) drawMic(c)
        }
        // Przesuwanie kursora spacją: napisy na klawiszach gasną i wracają.
        if (cursorMode != labelsHidden) { labelsHidden = cursorMode; labelsSince = now }
        val t = progress(labelsSince, LABELS)
        val labels = if (cursorMode) 1 - t else t
        if (!drawPageChange(c, labels)) for (k in keys) drawKey(c, k, labels)
        drawFades(c)
        for (p in presses) {
            if (p.key.type != KeyType.CHAR && p.variants == null) continue
            if (p.swiping) { p.trail?.let { drawTrail(c, it, 1f) }; continue }
            if (p.variants != null) drawVariants(c, p)
            else if (bubblesOn()) drawPreview(c, p.key, shown(p.key.label), ease(progress(p.since, BUBBLE_IN)))
        }
    }

    /**
     * Litery ↔ „123”. Klawisze jadą na nowe miejsca (gdy w rzędzie jest ich więcej, środkowy się dzieli),
     * a stary napis znika, zanim nowy się pojawi, więc nigdy nie leżą na sobie. False: nic nie trwa.
     */
    private fun drawPageChange(c: Canvas, labels: Float): Boolean {
        val from = pageFrom ?: return false
        val t = progress(pageSince, PAGE_CHANGE)
        val old = from.indices.groupBy { from[it].cellT }.values.toList()
        val new = keys.groupBy { it.cellT }.values.toList()
        if (t >= 1f || old.size != new.size) { pageFrom = null; return false }
        val s = ease(t)
        val out = (1 - t / 0.3f).coerceAtLeast(0f)
        val come = ((t - 0.3f) / 0.5f).coerceIn(0f, 1f)
        for (r in new.indices) {
            val a = old[r]
            val b = new[r]
            val n = maxOf(a.size, b.size)
            fun at(j: Int, size: Int) = if (n < 2) 0 else Math.round(j * (size - 1f) / (n - 1))
            fun left(j: Int): Float { val o = from[a[at(j, a.size)]]; return o.l + (b[at(j, b.size)].l - o.l) * s }
            fun right(j: Int): Float { val o = from[a[at(j, a.size)]]; return o.r + (b[at(j, b.size)].r - o.r) * s }
            for (j in 0 until n) drawKeyShape(c, b[at(j, b.size)], left(j), right(j))
            for (j in 0 until n) {
                val i = at(j, a.size)
                val m = at(j, b.size)
                val o = from[a[i]]
                val k = b[m]
                val label = if (k.type == KeyType.CHAR) shown(k.label) else k.label
                val same = o.type == k.type && pageFromLabels[a[i]] == label
                val x = (left(j) + right(j)) / 2
                // Przy podziale klawisza napis rysujemy raz.
                if (j == 0 || at(j - 1, b.size) != m) drawKeyLabel(c, k, label, x, if (same) labels else labels * come)
                if (!same && (j == 0 || at(j - 1, a.size) != i)) drawKeyLabel(c, o, pageFromLabels[a[i]], x, labels * out)
            }
        }
        return true
    }

    /** [labels]: widoczność napisów, 0 w trybie przesuwania kursora. */
    private fun drawKey(c: Canvas, k: Key, labels: Float) {
        if (k.type == KeyType.EMOJI_TAB) {
            // Kategorie bez tła klawisza, aktualną podświetla drawTabMark.
            text(c, k.label, k.cx, k.cy, 20f, theme.text)
            return
        }
        drawKeyShape(c, k, k.l, k.r)
        drawKeyLabel(c, k, if (k.type == KeyType.CHAR) shown(k.label) else k.label, k.cx, labels)
    }

    /** Przy szukaniu emoji enter nie wysyła, tylko wraca do pisania. */
    private val enterText get() = if (searchMode) t(R.string.done) else enterLabel

    private fun isAction(k: Key) = k.type == KeyType.ENTER && enterText != null

    private fun drawKeyShape(c: Canvas, k: Key, l: Float, r: Float) {
        val pressed = presses.any { it.key === k }
        val shiftOn = k.type == KeyType.SHIFT && shift != Shift.OFF
        val action = isAction(k)
        val light = k.type == KeyType.CHAR || k.type == KeyType.SPACE
        val rest = when {
            action -> theme.accent
            shiftOn -> if (dark) theme.text else theme.key
            light -> theme.key
            else -> theme.special
        }
        val down = when {
            action -> theme.special
            shiftOn -> rest
            // Litera bez dymka (wyłączony, poziomo) ciemnieje. W hasłach nic nie pokazujemy.
            k.type == KeyType.CHAR -> if (showPreview && !bubblesOn()) theme.special else rest
            k.type == KeyType.SPACE -> theme.special
            else -> theme.key
        }
        // Wciśnięcie widać od razu, po puszczeniu kolor wraca płynnie.
        val color = if (k.type == KeyType.SHIFT) tint(shiftBack, if (pressed) down else rest)
        else if (pressed || down == rest) down else released[k]?.let { mix(down, rest, progress(it, KEY_OUT)) } ?: rest
        rect.set(l, k.t + dp, r, k.b + dp)
        fill.color = theme.shadow
        c.drawRoundRect(rect, radius, radius, fill)
        rect.set(l, k.t, r, k.b)
        fill.color = color
        c.drawRoundRect(rect, radius, radius, fill)
    }

    /** Napis albo ikona klawisza; [x] to środek, bo klawisz może być w ruchu. */
    private fun drawKeyLabel(c: Canvas, k: Key, s: String, x: Float, labels: Float) {
        if (labels <= 0f) return
        val shiftOn = k.type == KeyType.SHIFT && shift != Shift.OFF
        val full = when {
            isAction(k) -> 0xFFFFFFFF.toInt()
            shiftOn && dark -> 0xFF0A0A0A.toInt()
            else -> theme.text
        }
        val solid = if (k.type == KeyType.SHIFT) tint(shiftInk, full) else full
        val ink = mix(solid and 0x00FFFFFF, solid, labels)
        when (k.type) {
            KeyType.CHAR -> {
                text(c, s, x, k.cy, if (s.length > 1) 18f else if (landscape || k.cellB - k.cellT < rowH - 1) 20f else 24f, ink)
                // Mała cyfra w rogu: wchodzi po przytrzymaniu.
                if (!landscape && !searchMode && digitsH == 0f) TextLogic.digitOf(k.label)?.let {
                    text(c, it, x + (k.r - k.l) / 2 - 7.5f * dp, k.t + 9 * dp, 10f, mix(theme.text and 0x00FFFFFF, theme.text, labels * 0.55f))
                }
            }
            KeyType.PAGE -> text(c, s, x, k.cy, 16f, ink)
            // Cichszy od liter: nikt go nie szuka wzrokiem.
            KeyType.SPACE -> if (canChangeLang()) langName(c, k, x, labels)
                else text(c, t(R.string.space), x, k.cy, 14f, mix(theme.text and 0x00FFFFFF, theme.text, labels * 0.55f))
            KeyType.ENTER -> enterText?.let { text(c, it, x, k.cy, fitSize(it, 16f, k.r - k.l - 8 * dp), ink) }
                ?: enterIcon(c, x, k.cy, ink)
            KeyType.SHIFT -> shiftIcon(c, x, k.cy, ink)
            KeyType.BACKSPACE -> backspaceIcon(c, x, k.cy, ink)
            KeyType.GLOBE -> globeIcon(c, x, k.cy, ink)
            KeyType.EMOJI -> emojiIcon(c, x, k.cy, ink)
            KeyType.EMOJI_TAB -> Unit
        }
    }

    /** Przy kilku językach spacja pokazuje bieżący. Pod palcem nazwa jedzie razem z nim, a z boku wchodzi następna. */
    private fun langName(c: Canvas, k: Key, x: Float, labels: Float) {
        val on = prefs.langs
        val half = (k.r - k.l) / 2
        val p = presses.firstOrNull { it.key.type == KeyType.SPACE && it.slide != 0f && !it.cursorMode }
        val left = 1 - ease(progress(langSince, LANG_CHANGE))
        // -1..1: gdzie jest nazwa bieżącego języka, w połówkach spacji.
        val at = if (p != null) (p.slide / half).coerceIn(-1f, 1f) else langFrom * left
        if (p == null && left <= 0f) langOld = null
        fun name(l: Lang, where: Float) {
            val seen = (1 - Math.abs(where)).coerceIn(0f, 1f)
            if (seen > 0f) text(c, spaceName(l), x + where * half, k.cy, 14f, mix(theme.text and 0x00FFFFFF, theme.text, labels * 0.55f * seen))
        }
        c.save()
        c.clipRect(k.l, k.t, k.r, k.b)
        name(prefs.lang, at)
        if (at != 0f) {
            val side = if (at < 0) 1 else -1
            name(if (p == null) langOld ?: prefs.lang else on[(on.indexOf(prefs.lang) + side).mod(on.size)], at + side)
        }
        c.restore()
    }

    /** Pasek: gdy zmienia się rodzaj treści (ikony, podpowiedzi, dyktowanie), nowa wchodzi płynnie. */
    private fun drawStrip(c: Canvas) {
        val kind = when {
            voiceText != null -> "głos"
            note != null -> "napis $note"
            toolsShown() -> "ikony $toolsOpen ${tools.firstOrNull()}"
            else -> "słowa"
        }
        if (kind != stripKind) {
            stripSince = if (stripKind.isEmpty()) 0 else now
            stripKind = kind
        }
        val t = ease(progress(stripSince, STRIP_CHANGE))
        if (t >= 1f) { drawStripContent(c); return }
        c.saveLayerAlpha(0f, 0f, stripR, stripH, (255 * t).toInt())
        c.translate(0f, 6 * dp * (1 - t))
        drawStripContent(c)
        c.restore()
    }

    /** Nowe słowo na swoim miejscu rozjaśnia się od połowy: czytelne od razu, ale bez skoku. */
    private fun wordAlpha(slot: Int, word: String?): Float {
        if (word != stripWords[slot]) { stripWords[slot] = word; wordSince[slot] = now }
        return 0.45f + 0.55f * progress(wordSince[slot], WORD_CHANGE)
    }

    private fun drawNote(c: Canvas, v: String) {
        var size = 15f
        textPaint.textSize = size * dp
        while (size > 11f && textPaint.measureText(v) > stripR - 24 * dp) { size -= 0.5f; textPaint.textSize = size * dp }
        text(c, v, stripR / 2f, (stripH - 4 * dp) / 2, size, theme.text)
    }

    private fun drawStripContent(c: Canvas) {
        voiceText?.let { v ->
            // Dyktowanie: widać koniec rozpoznanego tekstu, stuknięcie kończy.
            var shown = v
            textPaint.textSize = 16 * dp
            while (shown.length > 2 && textPaint.measureText(shown) > stripR - 32 * dp) shown = "…" + shown.drop(2)
            text(c, shown, stripR / 2f, (stripH - 4 * dp) / 2, 16f, theme.text)
            return
        }
        note?.let { drawNote(c, it); return }
        if (toolsShown()) { drawTools(c); return }
        if (stripL > 0f) {
            val dim = (theme.text and 0x00FFFFFF) or 0x99000000.toInt()
            if (stripSlot == SLOT_TOGGLE) toolBack(c, 0f, stripL)
            moreIcon(c, stripL / 2 + dp, (stripH - 4 * dp) / 2, dim)
        }
        val pill = suggestions.isNotEmpty() && keepWord != null
        if (pill != pillOn) { pillOn = pill; pillSince = now }
        if (suggestions.isEmpty() && hint == null) { stripWords.fill(null); return }
        val w = (stripR - stripL) / 3f
        val mid = (stripH - 4 * dp) / 2
        hint?.let { drawHint(c, it.first, it.second, stripL, 2 * w, mid) }
        for (slot in (if (hint != null) 2 else 0)..2) {
            val raw = wordInSlot(slot)
            val alpha = wordAlpha(slot, raw)
            if (raw == null) continue
            val word = if (slot == 0 && keepWord != null) (if (keysLang == Lang.PL) "„$raw”" else "“$raw”") else raw
            val l = stripL + slot * w
            // Kapsułka: słowo pod palcem albo poprawka, która wejdzie po spacji.
            val touched = slot == stripSlot
            if (touched || (slot == 1 && keepWord != null)) {
                rect.set(l + 5 * dp, mid - 16 * dp, l + w - 5 * dp, mid + 16 * dp)
                fill.color = if (touched) theme.key else mix(theme.bg, theme.special, progress(pillSince, TINT))
                c.drawRoundRect(rect, 16 * dp, 16 * dp, fill)
            }
            // Za długie słowo zmniejszamy, żeby zmieściło się w swoim miejscu.
            var size = 17f
            textPaint.textSize = size * dp
            while (size > 11f && textPaint.measureText(word) > w - 12 * dp) {
                size -= 1f
                textPaint.textSize = size * dp
            }
            // Dalej za długie (fraza ze skrótu): ucinamy z „…”.
            var shown = word
            while (shown.length > 2 && textPaint.measureText(shown) > w - 12 * dp) shown = shown.dropLast(2) + "…"
            text(c, shown, l + w / 2, mid, size, mix(theme.text and 0x00FFFFFF, theme.text, alpha))
        }
    }

    /** „pisze → piszę”: stare słowo przygaszone, nowe pełnym kolorem, w kapsułce, żeby nie wyglądało jak następne słowo. */
    private fun drawHint(c: Canvas, word: String, better: String, l: Float, w: Float, mid: Float) {
        val on = progress(hintSince, WORD_CHANGE)
        rect.set(l + 5 * dp, mid - 16 * dp, l + w - 5 * dp, mid + 16 * dp)
        fill.color = if (stripSlot == 0) theme.key else mix(theme.bg, theme.special, on)
        c.drawRoundRect(rect, 16 * dp, 16 * dp, fill)
        var from = "$word  →  "
        var size = fitSize(from + better, 17f, w - 30 * dp)
        // Dwa bardzo długie słowa: wystarczy nowe.
        if (textPaint.measureText(from + better) > w - 30 * dp) { from = "→  "; size = fitSize(from + better, 17f, w - 30 * dp) }
        textPaint.textSize = size * dp
        val a = textPaint.measureText(from)
        val b = textPaint.measureText(better)
        val x = l + (w - a - b) / 2
        val soft = mix(theme.special, theme.text, 0.6f)
        text(c, from, x + a / 2, mid, size, mix(theme.special, soft, on))
        text(c, better, x + a + b / 2, mid, size, mix(theme.special, theme.text, on))
    }

    /** Rozmiar napisu (dp), żeby zmieścił się w [maxW] pikselach; najmniej 11. */
    private fun fitSize(s: String, sizeDp: Float, maxW: Float): Float {
        var size = sizeDp
        textPaint.textSize = size * dp
        while (size > 11f && textPaint.measureText(s) > maxW) {
            size -= 0.5f
            textPaint.textSize = size * dp
        }
        return size
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, sizeDp: Float, color: Int) {
        textPaint.textSize = sizeDp * dp
        textPaint.color = color
        c.drawText(s, x, y - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
    }

    /**
     * Podgląd litery: kropla, która wyrasta z przyciemnionego klawisza. Czubek zostaje na klawiszu,
     * więc przy brzegu ekranu kropla lekko się pochyla. [open]: od 0 do 1, jak daleko już wyrosła.
     */
    private fun drawPreview(c: Canvas, k: Key, label: String, open: Float) {
        // Już pierwsza klatka jest czytelna: zaczynamy od połowy, nie od zera.
        val g = 0.5f + 0.5f * open
        val r = DROP * dp * (0.75f + 0.25f * open)
        val up = (k.t - 60 * dp).coerceAtLeast(1.5f * dp) + DROP * dp
        val x = k.cx.coerceIn(r + 2 * dp, width - r - 2 * dp)
        val y = k.cy + (up - k.cy) * g
        rect.set(k.l, k.t, k.r, k.b)
        fill.color = theme.special
        c.drawRoundRect(rect, radius, radius, fill)
        // Układ kropli: środek w zerze, czubek na osi w dół, potem obrót w stronę klawisza.
        val dx = k.cx - x
        val dy = k.b - 7 * dp - y
        val d = maxOf(hypot(dx, dy), r * 1.3f)
        val tip = 3.5f * dp
        path.reset()
        rect.set(-r, -r, r, r)
        path.arcTo(rect, 145f, 250f, true)
        val a = Math.toRadians(35.0)
        val sx = (r * cos(a)).toFloat()
        val sy = (r * sin(a)).toFloat()
        val n = (d - sy) * 0.42f
        // Bok schodzi po stycznej do koła i kończy się miękkim, zaokrąglonym czubkiem.
        path.cubicTo(sx - n * 0.57f, sy + n * 0.82f, tip * 1.6f, d - n * 0.75f, tip, d - tip)
        path.quadTo(0f, d + tip * 0.6f, -tip, d - tip)
        path.cubicTo(-tip * 1.6f, d - n * 0.75f, -sx + n * 0.57f, sy + n * 0.82f, -sx, sy)
        path.close()
        c.save()
        c.translate(x, y)
        c.rotate(-Math.toDegrees(atan2(dx, dy).toDouble()).toFloat())
        // Miękki cień z trzech obrysów, żeby kropla odcinała się od klawiszy.
        val w = stroke.strokeWidth
        stroke.color = 0x16000000
        for (i in 1..3) { stroke.strokeWidth = i * 2 * dp; c.drawPath(path, stroke) }
        stroke.strokeWidth = w
        fill.color = theme.bubble
        c.drawPath(path, fill)
        c.restore()
        text(c, label, x, y, 26f + 8f * open, theme.text)
    }

    private fun outline(c: Canvas) {
        val w = stroke.strokeWidth
        stroke.strokeWidth = 0.7f * dp
        stroke.color = theme.shadow
        c.drawPath(path, stroke)
        stroke.strokeWidth = w
    }

    private fun slotOf(p: Press) =
        if (p.reversed) (p.variants?.size ?: 1) - 1 - p.selected else p.selected

    /** Gdzie jest teraz podświetlenie w menu (numer komórki, w ruchu ułamek). */
    private fun selectedPos(p: Press): Float {
        val to = slotOf(p).toFloat()
        return p.selectedFrom + (to - p.selectedFrom) * ease(progress(p.selectedSince, MENU_MOVE))
    }

    private fun drawVariants(c: Canvas, p: Press) {
        val list = p.variants ?: return
        // Menu wyrasta z klawisza.
        val s0 = 0.75f + 0.25f * ease(progress(p.since, MENU_IN))
        c.save()
        c.scale(s0, s0, p.key.cx, p.popup.bottom)
        path.reset()
        val round = 16 * dp
        path.addRoundRect(p.popup, round, round, Path.Direction.CW)
        fill.color = theme.bubble
        c.drawPath(path, fill)
        outline(c)
        val hl = p.popup.left + selectedPos(p) * p.cellW
        rect.set(hl + 3 * dp, p.popup.top + 3 * dp, hl + p.cellW - 3 * dp, p.popup.bottom - 3 * dp)
        fill.color = theme.accent
        c.drawRoundRect(rect, round - 3 * dp, round - 3 * dp, fill)
        list.forEachIndexed { i, s ->
            val slot = if (p.reversed) list.size - 1 - i else i
            val l = p.popup.left + slot * p.cellW
            val on = i == p.selected
            // W polu hasła kropki zamiast liter: wybór działa, ale znaku nie widać.
            val label = if (showPreview) s else "•"
            text(c, label, l + p.cellW / 2, p.popup.centerY(), 23f, if (on) 0xFFFFFFFF.toInt() else theme.text)
        }
        c.restore()
    }

    // Własne ikony, rysowane kreską.

    private fun shiftIcon(c: Canvas, x: Float, y: Float, color: Int) {
        val u = dp
        path.reset()
        path.moveTo(x, y - 8.5f * u)
        path.lineTo(x + 8.5f * u, y)
        path.lineTo(x + 4 * u, y)
        path.lineTo(x + 4 * u, y + 6 * u)
        path.lineTo(x - 4 * u, y + 6 * u)
        path.lineTo(x - 4 * u, y)
        path.lineTo(x - 8.5f * u, y)
        path.close()
        stroke.color = color
        if (shift != Shift.OFF) { fill.color = color; c.drawPath(path, fill) }
        c.drawPath(path, stroke)
        if (shift == Shift.LOCK) c.drawLine(x - 4 * u, y + 9.5f * u, x + 4 * u, y + 9.5f * u, stroke)
    }

    private fun backspaceIcon(c: Canvas, x: Float, y: Float, color: Int) {
        val u = dp
        path.reset()
        path.moveTo(x - 11 * u, y)
        path.lineTo(x - 4.5f * u, y - 7.5f * u)
        path.lineTo(x + 10 * u, y - 7.5f * u)
        path.lineTo(x + 10 * u, y + 7.5f * u)
        path.lineTo(x - 4.5f * u, y + 7.5f * u)
        path.close()
        stroke.color = color
        c.drawPath(path, stroke)
        c.drawLine(x - 0.5f * u, y - 3 * u, x + 5.5f * u, y + 3 * u, stroke)
        c.drawLine(x + 5.5f * u, y - 3 * u, x - 0.5f * u, y + 3 * u, stroke)
    }

    private fun enterIcon(c: Canvas, x: Float, y: Float, color: Int) {
        val u = dp
        path.reset()
        path.moveTo(x + 9 * u, y - 6 * u)
        path.lineTo(x + 9 * u, y + 2 * u)
        path.lineTo(x - 9 * u, y + 2 * u)
        path.moveTo(x - 4.5f * u, y - 2.5f * u)
        path.lineTo(x - 9 * u, y + 2 * u)
        path.lineTo(x - 4.5f * u, y + 6.5f * u)
        stroke.color = color
        c.drawPath(path, stroke)
    }

    /** Własna buźka: okrąg, oczy i uśmiech. */
    private fun emojiIcon(c: Canvas, x: Float, y: Float, color: Int) {
        val r = 9 * dp
        stroke.color = color
        c.drawCircle(x, y, r, stroke)
        fill.color = color
        c.drawCircle(x - 3.2f * dp, y - 2.5f * dp, 1.3f * dp, fill)
        c.drawCircle(x + 3.2f * dp, y - 2.5f * dp, 1.3f * dp, fill)
        rect.set(x - 4.8f * dp, y - 3 * dp, x + 4.8f * dp, y + 5 * dp)
        c.drawArc(rect, 25f, 130f, false, stroke)
    }

    // ---------- Ikony w pasku ----------

    private fun toolBack(c: Canvas, l: Float, r: Float) {
        rect.set(l + 3 * dp, 4 * dp, r - 3 * dp, stripH - 8 * dp)
        fill.color = theme.special
        c.drawRoundRect(rect, radius, radius, fill)
    }

    /** Podczas słuchania mikrofon jest w kółku koloru akcentu. */
    private fun drawMic(c: Canvas) {
        if (micW <= 0f) return
        val x = stripR + micW / 2
        val y = (stripH - 4 * dp) / 2
        if (voiceText != null) {
            fill.color = theme.accent
            c.drawCircle(x, y, 17 * dp, fill)
        } else if (stripSlot == SLOT_MIC) toolBack(c, stripR, width.toFloat())
        micIcon(c, x, y, if (voiceText != null) 0xFFFFFFFF.toInt() else theme.text)
    }

    private fun drawTools(c: Canvas) {
        val first = if (toolsOpen) 1 else 0
        val w = stripR / (tools.size + first)
        val y = (stripH - 4 * dp) / 2
        if (toolsOpen) {
            if (stripSlot == SLOT_TOGGLE) toolBack(c, 0f, w)
            text(c, "✕", w / 2, y, 16f, theme.text)
        }
        tools.forEachIndexed { i, t ->
            val l = (i + first) * w
            if (stripSlot == SLOT_TOOL + i) toolBack(c, l, l + w)
            toolIcon(c, t, l + w / 2, y, if (t in toolsOff) (theme.text and 0x00FFFFFF) or 0x4D000000 else theme.text)
        }
    }

    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, round: Float = 2f) {
        rect.set(l, t, r, b)
        c.drawRoundRect(rect, round * dp, round * dp, stroke)
    }

    private fun toolIcon(c: Canvas, t: Tool, x: Float, y: Float, color: Int) {
        val u = dp
        stroke.color = color
        fill.color = color
        when (t) {
            Tool.CLIPBOARD -> {
                box(c, x - 7 * u, y - 7.5f * u, x + 7 * u, y + 9 * u)
                rect.set(x - 3.5f * u, y - 10 * u, x + 3.5f * u, y - 5.5f * u)
                c.drawRoundRect(rect, 1.5f * u, 1.5f * u, fill)
                c.drawLine(x - 3.5f * u, y - 1 * u, x + 3.5f * u, y - 1 * u, stroke)
                c.drawLine(x - 3.5f * u, y + 3.5f * u, x + 1.5f * u, y + 3.5f * u, stroke)
            }
            Tool.PASTE -> {
                box(c, x - 7 * u, y - 7.5f * u, x + 7 * u, y + 9 * u)
                rect.set(x - 3.5f * u, y - 10 * u, x + 3.5f * u, y - 5.5f * u)
                c.drawRoundRect(rect, 1.5f * u, 1.5f * u, fill)
                c.drawLine(x, y - 2.5f * u, x, y + 5 * u, stroke)
                c.drawLine(x - 3 * u, y + 2 * u, x, y + 5 * u, stroke)
                c.drawLine(x + 3 * u, y + 2 * u, x, y + 5 * u, stroke)
            }
            Tool.SELECT_ALL -> {
                // Same rogi ramki i pełny środek.
                for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                    c.drawLine(x + sx * 8.5f * u, y + sy * 8.5f * u, x + sx * 4.5f * u, y + sy * 8.5f * u, stroke)
                    c.drawLine(x + sx * 8.5f * u, y + sy * 8.5f * u, x + sx * 8.5f * u, y + sy * 4.5f * u, stroke)
                }
                rect.set(x - 4 * u, y - 4 * u, x + 4 * u, y + 4 * u)
                c.drawRoundRect(rect, 1.5f * u, 1.5f * u, fill)
            }
            Tool.UNDO -> {
                rect.set(x - 4 * u, y - 4.5f * u, x + 8 * u, y + 7.5f * u)
                c.drawArc(rect, -90f, 180f, false, stroke)
                c.drawLine(x + 2 * u, y - 4.5f * u, x - 8 * u, y - 4.5f * u, stroke)
                c.drawLine(x - 8 * u, y - 4.5f * u, x - 4 * u, y - 8.5f * u, stroke)
                c.drawLine(x - 8 * u, y - 4.5f * u, x - 4 * u, y - 0.5f * u, stroke)
                c.drawLine(x + 2 * u, y + 7.5f * u, x - 3 * u, y + 7.5f * u, stroke)
            }
            Tool.ONE_HAND -> {
                // Telefon z klawiaturą przysuniętą do boku.
                box(c, x - 8.5f * u, y - 8 * u, x + 8.5f * u, y + 8 * u, 3f)
                rect.set(x - 1.5f * u, y - 1 * u, x + 5.5f * u, y + 5 * u)
                c.drawRoundRect(rect, 1.3f * u, 1.3f * u, fill)
            }
            Tool.SETTINGS -> {
                // Suwaki, żeby nie udawać cudzej zębatki.
                for ((i, k) in floatArrayOf(3f, -3.5f, 1f).withIndex()) {
                    val ly = y + (i - 1) * 6.5f * u
                    c.drawLine(x - 9 * u, ly, x + 9 * u, ly, stroke)
                    c.drawCircle(x + k * u, ly, 2.8f * u, fill)
                }
            }
            Tool.COPY -> {
                box(c, x - 8 * u, y - 9 * u, x + 3 * u, y + 4 * u)
                box(c, x - 3 * u, y - 4 * u, x + 8 * u, y + 9 * u)
            }
            Tool.CUT -> {
                c.drawCircle(x - 4.5f * u, y + 6 * u, 2.8f * u, stroke)
                c.drawCircle(x + 4.5f * u, y + 6 * u, 2.8f * u, stroke)
                c.drawLine(x - 3 * u, y + 3.5f * u, x + 5 * u, y - 9 * u, stroke)
                c.drawLine(x + 3 * u, y + 3.5f * u, x - 5 * u, y - 9 * u, stroke)
            }
        }
    }

    /** Cztery kafelki: otwiera ikony, gdy w pasku są podpowiedzi. */
    private fun moreIcon(c: Canvas, x: Float, y: Float, color: Int) {
        fill.color = color
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            rect.set(x + sx * 4 * dp - 2.8f * dp, y + sy * 4 * dp - 2.8f * dp, x + sx * 4 * dp + 2.8f * dp, y + sy * 4 * dp + 2.8f * dp)
            c.drawRoundRect(rect, 1.3f * dp, 1.3f * dp, fill)
        }
    }

    /** Mikrofon: kapsuła, łuk podstawki i nóżka. */
    private fun micIcon(c: Canvas, x: Float, y: Float, color: Int) {
        stroke.color = color
        fill.color = color
        rect.set(x - 3.2f * dp, y - 9 * dp, x + 3.2f * dp, y + 3 * dp)
        c.drawRoundRect(rect, 3.2f * dp, 3.2f * dp, fill)
        rect.set(x - 6.5f * dp, y - 5 * dp, x + 6.5f * dp, y + 6 * dp)
        c.drawArc(rect, 0f, 180f, false, stroke)
        c.drawLine(x, y + 6 * dp, x, y + 9.5f * dp, stroke)
    }

    private fun globeIcon(c: Canvas, x: Float, y: Float, color: Int) {
        val r = 9 * dp
        stroke.color = color
        c.drawCircle(x, y, r, stroke)
        rect.set(x - r * 0.45f, y - r, x + r * 0.45f, y + r)
        c.drawOval(rect, stroke)
        c.drawLine(x - r, y, x + r, y, stroke)
    }
}
