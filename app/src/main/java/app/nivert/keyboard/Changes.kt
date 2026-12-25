package app.nivert.keyboard

/** Co nowego w jednej wersji. */
class Change(val version: String, val code: Long, val items: List<String>)

/**
 * Lista zmian. Ten sam tekst jest w aplikacji (`assets/zmiany.txt`) i w opisie wydania na GitHubie,
 * więc ekran aktualizacji pokazuje zmiany jeszcze przed instalacją. Czysty Kotlin.
 *
 * Format: `# 0.32 (32)`, pod spodem linie `- co się zmieniło`; najnowsza wersja pierwsza.
 */
object Changes {
    const val FILE = "zmiany.txt"
    private const val MAX_VERSIONS = 60
    private const val MAX_ITEMS = 20
    private const val MAX_LENGTH = 300
    private val header = Regex("""^# (\d[\d.]{0,14}) \((\d{1,9})\)$""")

    /** Linie w innym formacie pomijamy: opis wydania to tekst z sieci, więc ma też limity. */
    fun parse(text: String): List<Change> {
        val out = ArrayList<Change>()
        var items: ArrayList<String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val m = header.matchEntire(line)
            if (m != null) {
                if (out.size == MAX_VERSIONS) break
                items = ArrayList()
                out += Change(m.groupValues[1], m.groupValues[2].toLong(), items)
            } else if (line.startsWith("- ") && items != null && items.size < MAX_ITEMS) {
                val t = line.drop(2).filter { !it.isISOControl() }.trim()
                if (t.isNotEmpty()) items += t.take(MAX_LENGTH)
            }
        }
        return out
    }

    /** Wersje nowsze niż zainstalowana, aż do [upTo]. */
    fun between(all: List<Change>, installed: Long, upTo: Long) = all.filter { it.code > installed && it.code <= upTo }
}
