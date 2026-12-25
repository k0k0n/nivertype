package app.nivert.keyboard

import java.io.File

// Czysty Kotlin, bez Androida: historia schowka i przyciski w pasku nad klawiszami.

/** Przycisk w pasku nad klawiszami, gdy nie ma w nim podpowiedzi. */
enum class Tool(private val aboutId: Int) {
    CLIPBOARD(R.string.clipboard_recently_copied),
    PASTE(R.string.paste_the_last_copied_item),
    SELECT_ALL(R.string.select_all_text_in_the),
    UNDO(R.string.undo_the_last_change),
    ONE_HAND(R.string.one_hand_narrower_keyboard),
    SETTINGS(R.string.nivertype_settings),
    COPY(R.string.copy_the_selection),
    CUT(R.string.cut_the_selection);

    val about: String get() = t(aboutId)

    companion object {
        val idle = listOf(CLIPBOARD, PASTE, SELECT_ALL, UNDO, ONE_HAND, SETTINGS)
        /** Zaznaczony tekst: to, co zwykle chcemy z nim zrobić. */
        val selection = listOf(COPY, CUT, PASTE, SELECT_ALL, CLIPBOARD)
    }
}

/** Plik z folderu ze zrzutami ekranu, który wskazał użytkownik. */
class Shot(val id: String, val name: String, val mime: String?, val time: Long, val size: Long)

object Shots {
    /** Podfolder ze zrzutami, gdy użytkownik wskazał folder wyżej („DCIM”, „Pictures”). */
    fun isFolder(name: String) = name.lowercase().let { "screenshot" in it || "zrzut" in it }

    fun isImage(s: Shot) = s.mime?.startsWith("image/") == true && !s.name.startsWith(".")

    /** Zrzuty z ostatniej godziny, których jeszcze nie było ([seen]), od najstarszego. */
    fun pick(all: List<Shot>, now: Long, seen: Set<String>, max: Int = 5): List<Shot> = all
        .filter {
            // Kropka na początku: system jeszcze zapisuje plik.
            isImage(it) && it.id !in seen &&
                it.size in 1..Clips.MAX_IMAGE && now - it.time < 60 * 60 * 1000L
        }
        .sortedByDescending { it.time }.take(max).reversed()
}

/** Skopiowana rzecz: tekst albo obraz (plik w pamięci podręcznej aplikacji). */
class Clip(val id: Long, val time: Long, val text: String?, val image: File?, val mime: String?, val pinned: Boolean = false)

/**
 * Historia schowka, od najnowszego. Teksty są tylko w pamięci i znikają po [ttl] ms. Wyjątek:
 * teksty przypięte przez użytkownika stoją na początku, nie wygasają i idą do pliku ([serializePins]). Usunięte obrazy trafiają do [dropped], które kasuje plik.
 */
class Clips(
    private val maxTexts: Int = 20,
    private val maxImages: Int = 5,
    private val ttl: Long = 60 * 60 * 1000L,
    private val dropped: (File) -> Unit = {},
) {
    private val list = ArrayList<Clip>()
    private var nextId = 1L

    val items: List<Clip> get() = list.filter { it.pinned } + list.filter { !it.pinned }
    val pins: Int get() = list.count { it.pinned }

    fun canPin(c: Clip) = c.text != null && !c.pinned && c.text.length <= MAX_PIN_TEXT && pins < MAX_PINS

    fun pin(id: Long): Boolean {
        val c = find(id)?.takeIf(::canPin) ?: return false
        list.remove(c)
        list.add(0, Clip(c.id, c.time, c.text, null, null, pinned = true))
        return true
    }

    /** Odpięty tekst ma jeszcze pełną godzinę, zamiast zniknąć od razu. */
    fun unpin(id: Long, now: Long): Boolean {
        val c = find(id)?.takeIf { it.pinned } ?: return false
        list.remove(c)
        list.add(0, Clip(c.id, now, c.text, null, null))
        trim(maxTexts) { it.text != null && !it.pinned }
        return true
    }

    fun clearPins() = removeWhere { it.pinned }

    /** Same przypięte teksty, jeden w linii, od najnowszego. */
    fun serializePins(): String = list.filter { it.pinned }.joinToString("\n") { escape(it.text!!) }

    /** Dokłada przypięte z pliku za już wczytanymi, bez powtórek i do limitu. */
    fun loadPins(data: String) {
        val mine = list.filter { it.pinned }.map { it.text }
        val new = data.split('\n').filter { it.isNotEmpty() }.map(::unescape).distinct()
        new.filter { it !in mine && it.length <= MAX_PIN_TEXT }.take(MAX_PINS - mine.size).forEach {
            list.add(Clip(nextId++, 0, it, null, null, pinned = true))
        }
    }

    fun addText(text: String, now: Long): Boolean {
        if (text.isBlank() || text.length > MAX_TEXT) return false
        // Przypięte już jest na początku.
        if (list.any { it.pinned && it.text == text }) return false
        // To samo skopiowane jeszcze raz wraca na początek zamiast się powtarzać.
        list.removeAll { it.text == text }
        list.add(0, Clip(nextId++, now, text, null, null))
        trim(maxTexts) { it.text != null && !it.pinned }
        return true
    }

    fun addImage(file: File, mime: String, now: Long) {
        list.add(0, Clip(nextId++, now, null, file, mime))
        trim(maxImages) { it.image != null }
    }

    fun find(id: Long) = list.firstOrNull { it.id == id }

    fun remove(id: Long) = removeWhere { it.id == id }

    /** Czyści historię. Przypięte zostają: usuwa się je osobno. */
    fun clear() = removeWhere { !it.pinned }

    /** Usuwa rzeczy starsze niż godzina. */
    fun expire(now: Long) = removeWhere { !it.pinned && now - it.time >= ttl }

    private fun trim(max: Int, kind: (Clip) -> Boolean) {
        val extra = list.filter(kind).drop(max)
        removeWhere { it in extra }
    }

    private fun removeWhere(test: (Clip) -> Boolean): Boolean {
        val gone = list.filter(test)
        list.removeAll(gone)
        gone.forEach { c -> c.image?.let(dropped) }
        return gone.isNotEmpty()
    }

    companion object {
        /** Dłuższych tekstów nie trzymamy (pamięć), zostają w zwykłym schowku systemu. */
        const val MAX_TEXT = 50_000
        const val MAX_PINS = 30
        const val MAX_PIN_TEXT = 5_000
        const val MAX_IMAGE = 20 * 1024 * 1024

        private fun escape(s: String) =
            s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")

        private fun unescape(s: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i++]
                if (c != '\\' || i == s.length) { out.append(c); continue }
                when (val n = s[i++]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    else -> out.append(n)
                }
            }
            return out.toString()
        }

        private val types = mapOf(
            "image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp", "image/gif" to "gif",
        )

        fun extension(mime: String): String? = types[mime]

        /**
         * W jakim formacie wysłać obraz do pola, które przyjmuje [accepted]: bez zmian, jeśli się da,
         * inaczej PNG albo JPEG. Null: pole nie przyjmuje obrazów (albo o tym nie mówi).
         */
        fun sendAs(mime: String, accepted: List<String>): String? {
            fun ok(m: String) = accepted.any {
                it == "*/*" || it.equals(m, true) || it.endsWith("/*") && m.startsWith(it.dropLast(1), true)
            }
            return (listOf(mime) + "image/png" + "image/jpeg").firstOrNull(::ok)
        }
        fun mimeOf(fileName: String): String? =
            types.entries.firstOrNull { it.value == fileName.substringAfterLast('.', "") }?.key

        /** Tylko nasze nazwy („12.png”): bez ścieżek i wychodzenia z katalogu. */
        fun validName(name: String): Boolean = Regex("[0-9]{1,19}\\.(png|jpg|webp|gif)").matches(name)
    }
}
