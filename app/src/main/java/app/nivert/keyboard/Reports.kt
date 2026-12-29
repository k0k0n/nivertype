package app.nivert.keyboard

// Złe poprawki, które ktoś sam zgłosił. Lista leży w telefonie i wychodzi z niego tylko przyciskiem „Udostępnij listę”.

/** [typed]: co było wpisane, [got]: co zrobiła klawiatura („” = nic), [wanted]: jak miało być. */
class Report(val typed: String, val got: String, val wanted: String)

object Reports {
    const val MAX = 500
    private const val LONGEST = 300

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim().take(LONGEST)

    fun parse(text: String): List<Report> = text.split('\n').mapNotNull { l ->
        l.split('\t').takeIf { it.size == 3 && it[0].isNotEmpty() && it[2].isNotEmpty() }?.let { Report(it[0], it[1], it[2]) }
    }

    fun serialize(list: List<Report>) = list.joinToString("") { "${it.typed}\t${it.got}\t${it.wanted}\n" }

    /** Null, gdy nie ma czego zgłosić: puste pole albo [wanted] to dokładnie to, co klawiatura zostawiła. */
    fun make(typed: String, got: String, wanted: String): Report? {
        val r = Report(clean(typed), clean(got), clean(wanted))
        return r.takeIf { it.typed.isNotEmpty() && it.wanted.isNotEmpty() && it.wanted != it.got.ifEmpty { it.typed } }
    }

    /** Nowe na końcu, bez powtórek, najstarsze wypadają. */
    fun add(list: List<Report>, r: Report) =
        (list.filterNot { it.typed == r.typed && it.got == r.got && it.wanted == r.wanted } + r).takeLast(MAX)

    /** Tekst do wysłania: jedno zgłoszenie w linii. */
    fun share(list: List<Report>, version: String) =
        "Nivertype $version\n" + list.joinToString("\n") { "${it.typed} | ${it.got.ifEmpty { "-" }} | ${it.wanted}" }
}
