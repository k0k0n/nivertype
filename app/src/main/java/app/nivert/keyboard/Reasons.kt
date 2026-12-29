package app.nivert.keyboard

// Dlaczego autokorekta zostawiła słowo. Tylko w pamięci: nic nie trafia do pliku, a po zamknięciu klawiatury znika.

/** Co się stało ze słowem po spacji. */
enum class Reason(val text: Int) {
    FIXED(R.string.why_fixed),
    FIELD(R.string.why_field),
    OFF(R.string.why_off),
    SELECTION(R.string.why_selection),
    MIDDLE(R.string.why_middle),
    ADDRESS(R.string.why_address),
    SWIPED(R.string.why_swiped),
    KEPT(R.string.why_kept),
    LEARNED(R.string.why_learned),
    LOADING(R.string.why_loading),
    KNOWN(R.string.why_known),
    NOTHING(R.string.why_nothing),
}

/** Ostatnie słowa do ekranu „Dlaczego nie poprawiło?”. */
object Reasons {
    /** [before]: początek tego samego zdania, żeby zgłoszenie miało sens bez przepisywania. */
    class Item(val word: String, val now: String?, val reason: Reason, val before: String = "")

    private const val LAST = 8
    private val items = ArrayDeque<Item>()

    val last: List<Item> @Synchronized get() = items.reversed()

    @Synchronized
    fun add(word: String, now: String?, reason: Reason, before: String = "") {
        items.addLast(Item(word, now, reason, before))
        while (items.size > LAST) items.removeFirst()
    }

    @Synchronized
    fun clear() = items.clear()
}
