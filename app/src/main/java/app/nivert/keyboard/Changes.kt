package app.nivert.keyboard

/** Co nowego w jednej wersji. */
class Change(val version: String, val code: Long, val items: List<String>)

/**
 * Lista zmian. Cała jest w aplikacji (`assets/zmiany.txt`), a opis wydania na GitHubie ma z niej tylko najnowszą wersję,
 * więc ekran aktualizacji pokazuje zmiany jeszcze przed instalacją. Czysty Kotlin.
 *
 * Format: `# 0.32 (32)`, pod spodem linie `- co się zmieniło`; najnowsza wersja pierwsza.
 * To samo po angielsku jest niżej, w liniach `* what changed`. Wersje do 1.0.0 czytają tylko linie z „-”.
 */
object Changes {
    const val FILE = "zmiany.txt"
    private const val MAX_VERSIONS = 60
    private const val MAX_ITEMS = 20
    private const val MAX_LENGTH = 300
    private val header = Regex("""^# (\d[\d.]{0,14}) \((\d{1,9})\)$""")

    /** Linie w innym formacie pomijamy: opis wydania to tekst z sieci, więc ma też limity. */
    fun parse(text: String, english: Boolean = false): List<Change> {
        val out = ArrayList<Change>()
        var items: ArrayList<String>? = null
        var translated = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val m = header.matchEntire(line)
            if (m != null) {
                if (out.size == MAX_VERSIONS) break
                items = ArrayList()
                translated = false
                out += Change(m.groupValues[1], m.groupValues[2].toLong(), items)
                continue
            }
            val list = items ?: continue
            val en = line.startsWith("* ")
            if (en && !english || !en && (translated || !line.startsWith("- "))) continue
            // Jest tłumaczenie: polskie linie tej wersji ustępują.
            if (en && !translated) { list.clear(); translated = true }
            if (list.size < MAX_ITEMS) {
                val t = line.drop(2).filter { !it.isISOControl() }.trim()
                if (t.isNotEmpty()) list += t.take(MAX_LENGTH)
            }
        }
        return out
    }

    /** Wersje nowsze niż zainstalowana, aż do [upTo]. */
    fun between(all: List<Change>, installed: Long, upTo: Long) = all.filter { it.code > installed && it.code <= upTo }
}
