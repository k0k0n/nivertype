package app.nivert.keyboard

import android.content.Context
import android.content.SharedPreferences

/** Tryb jednej ręki: przy którym boku stoi zwężona klawiatura. */
enum class Hand(private val titleId: Int) {
    OFF(R.string.off_2), LEFT(R.string.left), RIGHT(R.string.right);

    val title: String get() = t(titleId)

    fun other() = if (this == LEFT) RIGHT else LEFT

    companion object {
        /** 80% szerokości, a na dużych ekranach najwyżej 400 dp, żeby kciuk sięgał. */
        fun keyboardWidth(full: Int, density: Float, hand: Hand): Int =
            if (hand == OFF) full else minOf(full * 0.8f, 400 * density).toInt()
    }
}

/** Ustawienia klawiatury. Zapisywane są tylko te przełączniki, nigdy tekst użytkownika. */
data class Prefs(
    val suggestions: Boolean = true,
    val heightPct: Int = 115,
    val vibrate: Boolean = true,
    /** 0: drganie jak w systemie. 1..[Haptics.MAX]: własna siła. */
    val vibratePower: Int = 0,
    val previews: Boolean = true,
    val autoCaps: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val learning: Boolean = true,
    val smartPunctuation: Boolean = true,
    val autoCorrect: Boolean = true,
    val commas: Boolean = true,
    val recentEmoji: Boolean = true,
    /** Rząd ostatnich i popularnych emoji nad klawiszami. */
    val emojiBar: Boolean = false,
    /** To samo w pasku na stronach ze znakami. */
    val emojiInSymbols: Boolean = false,
    /** Ile emoji w rzędzie panelu: im mniej, tym większe. */
    val emojiCols: Int = 8,
    val swipe: Boolean = true,
    val nextWords: Boolean = true,
    val learnPairs: Boolean = true,
    /** Nauka, gdzie trafia palec ([Aim]). */
    val finger: Boolean = true,
    val voiceOffline: Boolean = true,
    /** Mikrofon na stałe po prawej stronie paska nad klawiszami. */
    val mic: Boolean = true,
    val tools: Boolean = true,
    val clipboard: Boolean = true,
    val sound: Boolean = false,
    val bottom: BottomRow = BottomRow(Extra.EMOJI, Extra.PERIOD),
    val hand: Hand = Hand.OFF,
    val numberRow: Boolean = false,
    /** Zaokrąglone górne rogi klawiatury (próba: zależą od tego, co aplikacja ma pod spodem). */
    val roundTop: Boolean = true,
    val autofill: Boolean = true,
    val context: Boolean = true,
    /** Mały model języka ([WordModel]), na razie tylko polski. */
    val model: Boolean = true,
    /** Także w polach, które proszą o brak podpowiedzi, a wyglądają na zwykły tekst (Notatki Google). */
    val everywhere: Boolean = true,
    /** Folder ze zrzutami ekranu (adres z systemowego okna) albo null. */
    val shots: String? = null,
    /** Karta „Włącz zrzuty ekranu” w schowku, dopóki nie ma folderu. */
    val shotsHint: Boolean = true,
    /** Języki pisania, zawsze co najmniej jeden, i ten, w którym się teraz pisze. */
    val langs: List<Lang> = listOf(Lang.PL),
    val lang: Lang = langs.first(),
    /** Oba języki naraz: język rozpoznajemy przy każdym słowie, a [lang] to ten główny. */
    val bilingual: Boolean = false,
)

object Settings {
    const val FILE = "ustawienia"
    const val SUGGESTIONS = "podpowiedzi"
    const val HEIGHT = "wysokosc"
    const val VIBRATE = "wibracja"
    const val VIBRATE_POWER = "wibracja_sila"
    const val PREVIEWS = "dymki"
    const val AUTO_CAPS = "wielka_litera"
    const val DOUBLE_SPACE = "kropka_po_spacji"
    const val LEARNING = "uczenie"
    const val SMART = "inteligentna_interpunkcja"
    const val AUTO_CORRECT = "autokorekta"
    const val COMMAS = "przecinki"
    const val RECENT_EMOJI = "ostatnie_emoji"
    /** Ostatnio użyte emoji w noBackupFilesDir. */
    const val RECENT_FILE = "ostatnie_emoji.txt"
    const val EMOJI_BAR = "pasek_emoji"
    const val EMOJI_SYMBOLS = "emoji_przy_znakach"
    const val EMOJI_COLS = "emoji_w_rzedzie"
    const val MIN_EMOJI_COLS = 5
    const val MAX_EMOJI_COLS = 10
    /** Plik ze skrótami (zamiana tekstu) w noBackupFilesDir. */
    const val SHORTCUTS_FILE = "skroty.txt"
    const val REPORTS_FILE = "zgloszenia.txt"
    /** Znacznik czasu: ustawienia zmieniły skróty, klawiatura wczytuje je od nowa. */
    const val SHORTCUTS_CHANGED = "skroty_zmiana"
    /** Znacznik czasu: zmiana mówi klawiaturze, żeby zapomniała ostatnie emoji. */
    const val CLEAR_EMOJI = "wyczysc_emoji"
    const val SOUND = "dzwiek"
    const val SWIPE = "gesty"
    const val NEXT_WORDS = "nastepne_slowo"
    const val LEARN_PAIRS = "uczenie_par"
    const val FINGER = "uczenie_palca"
    const val VOICE_OFFLINE = "glos_offline"
    const val MIC = "mikrofon_w_pasku"
    /** Kiedy przywrócono domyślne (żeby klawiatura zauważyła). */
    const val RESET = "przywrocono"
    const val TOOLS = "pasek_ikon"
    const val CLIPBOARD = "schowek"
    /** Przypięte teksty ze schowka w noBackupFilesDir. */
    const val PINS_FILE = "przypiete.txt"
    /** Znacznik czasu: zmiana mówi klawiaturze, żeby zapomniała przypięte teksty. */
    const val CLEAR_PINS = "wyczysc_przypiete"
    /** Znacznik czasu: zmiana mówi klawiaturze, żeby zapomniała nauczone pary. */
    const val CLEAR_PAIRS = "wyczysc_pary"
    /** Znacznik czasu: zmiana mówi klawiaturze, żeby zapomniała, gdzie trafia palec. */
    const val CLEAR_AIM = "wyczysc_palec"
    /** Znacznik czasu: zmiana mówi klawiaturze, żeby zapomniała nauczone słowa. */
    const val CLEAR_WORDS = "wyczysc_slowa"
    const val WORDS_FILE = "slowa_uzytkownika.txt"
    /** Własne poprawki i cofnięte poprawki klawiatury, patrz [Mistakes]. */
    /** Zwykłe chybienia palca, patrz [Aim]. */
    const val AIM_FILE = "palec.txt"
    const val MISTAKES_FILE = "bledy.txt"
    /** Znacznik czasu: wczytano kopię danych, klawiatura czyta swoje pliki od nowa. */
    const val RESTORED = "wczytano_kopie"
    const val LEFT = "lewy_klawisz"
    const val RIGHT = "prawy_klawisz"
    const val LEFT2 = "lewy_klawisz_2"
    /** Miejsca obok spacji w kolejności z [BottomRow.all]. */
    val EXTRAS = listOf(LEFT, LEFT2, RIGHT)

    const val HAND = "jedna_reka"
    /** Ostatnio używana strona: na nią wraca ikona w pasku. */
    const val HAND_SIDE = "jedna_reka_strona"

    const val NUMBER_ROW = "rzad_cyfr"
    const val ROUND_TOP = "zaokraglone_rogi"
    /** Pasek z loginem i hasłem od menedżera haseł. */
    const val AUTOFILL = "hasla_z_menedzera"

    /** Poprawki z sąsiednich słów („u rób” -> „i rób”). */
    const val CONTEXT = "poprawki_z_kontekstu"
    const val MODEL = "model_jezyka"
    const val EVERYWHERE = "poprawki_wszedzie"
    const val SHOTS = "zrzuty_folder"
    const val SHOTS_HINT = "zrzuty_karta"

    /** Włączone języki pisania (kody po przecinku) i bieżący. */
    const val LANGS = "jezyki"
    const val LANG = "jezyk"
    const val BILINGUAL = "dwa_jezyki_naraz"

    fun langs(sp: SharedPreferences): List<Lang> =
        sp.getString(LANGS, null)?.split(',')?.mapNotNull(Lang::of)?.distinct()?.sorted()?.ifEmpty { null } ?: listOf(Lang.PL)

    fun setLang(sp: SharedPreferences, l: Lang) = sp.edit().putString(LANG, l.code).apply()

    /** Ostatniego języka nie da się wyłączyć. */
    fun toggleLang(sp: SharedPreferences, l: Lang, on: Boolean) {
        val now = langs(sp)
        val new = (if (on) now + l else now - l).distinct().ifEmpty { now }
        sp.edit().putString(LANGS, new.sorted().joinToString(",") { it.code }).apply()
    }

    /**
     * Raz, zaraz po instalacji: kto nie ma w telefonie polskiego, zaczyna od angielskiego. Przy aktualizacji
     * ([fresh] = false) nic się nie zmienia: zostaje polski.
     */
    fun firstLang(sp: SharedPreferences, fresh: Boolean, phone: List<String>) {
        if (sp.contains(LANGS)) return
        val l = if (fresh && phone.isNotEmpty() && Lang.PL.code !in phone) Lang.EN else Lang.PL
        sp.edit().putString(LANGS, l.code).putString(LANG, l.code).apply()
    }

    const val MIN_HEIGHT = 80
    const val MAX_HEIGHT = 150

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(sp: SharedPreferences): Prefs {
        val d = Prefs()
        val langs = langs(sp)
        return Prefs(
            langs = langs,
            lang = Lang.of(sp.getString(LANG, null))?.takeIf { it in langs } ?: langs.first(),
            bilingual = langs.size > 1 && sp.getBoolean(BILINGUAL, d.bilingual),
            suggestions = sp.getBoolean(SUGGESTIONS, d.suggestions),
            heightPct = sp.getInt(HEIGHT, d.heightPct).coerceIn(MIN_HEIGHT, MAX_HEIGHT),
            vibrate = sp.getBoolean(VIBRATE, d.vibrate),
            vibratePower = sp.getInt(VIBRATE_POWER, d.vibratePower).coerceIn(0, Haptics.MAX),
            previews = sp.getBoolean(PREVIEWS, d.previews),
            autoCaps = sp.getBoolean(AUTO_CAPS, d.autoCaps),
            doubleSpacePeriod = sp.getBoolean(DOUBLE_SPACE, d.doubleSpacePeriod),
            learning = sp.getBoolean(LEARNING, d.learning),
            smartPunctuation = sp.getBoolean(SMART, d.smartPunctuation),
            autoCorrect = sp.getBoolean(AUTO_CORRECT, d.autoCorrect),
            commas = sp.getBoolean(COMMAS, d.commas),
            recentEmoji = sp.getBoolean(RECENT_EMOJI, d.recentEmoji),
            emojiBar = sp.getBoolean(EMOJI_BAR, d.emojiBar),
            emojiInSymbols = sp.getBoolean(EMOJI_SYMBOLS, d.emojiInSymbols),
            emojiCols = sp.getInt(EMOJI_COLS, d.emojiCols).coerceIn(MIN_EMOJI_COLS, MAX_EMOJI_COLS),
            swipe = sp.getBoolean(SWIPE, d.swipe),
            nextWords = sp.getBoolean(NEXT_WORDS, d.nextWords),
            learnPairs = sp.getBoolean(LEARN_PAIRS, d.learnPairs),
            finger = sp.getBoolean(FINGER, d.finger),
            voiceOffline = sp.getBoolean(VOICE_OFFLINE, d.voiceOffline),
            mic = sp.getBoolean(MIC, d.mic),
            tools = sp.getBoolean(TOOLS, d.tools),
            clipboard = sp.getBoolean(CLIPBOARD, d.clipboard),
            sound = sp.getBoolean(SOUND, d.sound),
            bottom = bottom(sp, d.bottom),
            hand = hand(sp.getString(HAND, null), d.hand),
            numberRow = sp.getBoolean(NUMBER_ROW, d.numberRow),
            roundTop = sp.getBoolean(ROUND_TOP, d.roundTop),
            autofill = sp.getBoolean(AUTOFILL, d.autofill),
            context = sp.getBoolean(CONTEXT, d.context),
            model = sp.getBoolean(MODEL, d.model),
            everywhere = sp.getBoolean(EVERYWHERE, d.everywhere),
            shots = sp.getString(SHOTS, null),
            shotsHint = sp.getBoolean(SHOTS_HINT, true),
        )
    }

    private fun hand(name: String?, default: Hand) = Hand.values().firstOrNull { it.name == name } ?: default

    /** Zapis strony (z ustawień, z paska i z przycisków obok klawiatury). */
    fun setHand(sp: SharedPreferences, h: Hand) {
        val e = sp.edit().putString(HAND, h.name)
        if (h != Hand.OFF) e.putString(HAND_SIDE, h.name)
        e.apply()
    }

    /** Ikona w pasku: włącza po ostatnio używanej stronie (na początku prawej) albo wyłącza. */
    fun toggleHand(sp: SharedPreferences) =
        setHand(sp, if (hand(sp.getString(HAND, null), Hand.OFF) == Hand.OFF) hand(sp.getString(HAND_SIDE, null), Hand.RIGHT) else Hand.OFF)

    private fun bottom(sp: SharedPreferences, d: BottomRow): BottomRow {
        // Do 1.8 mikrofon stał obok spacji. Teraz jest w pasku, a jego miejsce bierze spacja.
        val mic = EXTRAS.any { sp.getString(it, null) == OLD_MIC }
        val b = BottomRow(extra(sp.getString(LEFT, null), d.left), extra(sp.getString(RIGHT, null), d.right), extra(sp.getString(LEFT2, null), d.left2))
        // Pod przytrzymanym mikrofonem były kropka i przecinek. Bez nich na dole nie zostałby żaden znak.
        return if (mic && b.right == Extra.NONE && b.all().none { it == Extra.PERIOD || it == Extra.COMMA }) b.copy(right = Extra.PERIOD) else b
    }

    fun setBottom(sp: SharedPreferences, b: BottomRow) {
        val e = sp.edit()
        EXTRAS.zip(b.all()) { key, extra -> e.putString(key, extra.name) }
        e.apply()
    }

    private fun extra(name: String?, default: Extra) =
        if (name == OLD_MIC) Extra.NONE else Extra.values().firstOrNull { it.name == name } ?: default

    private const val OLD_MIC = "MIC"
}
