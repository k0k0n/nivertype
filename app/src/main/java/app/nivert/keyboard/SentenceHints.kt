package app.nivert.keyboard

/** Podpowiedź do wcześniejszego słowa w zdaniu: „pisze” -> „piszę”. [at]: gdzie słowo zaczyna się w tekście. */
class SentenceHint(val at: Int, val word: String, val better: String)

/** Szuka w pisanym zdaniu słowa, które nie pasuje do reszty. Niczego nie zmienia, więc może pytać śmielej niż autokorekta. */
class SentenceHints(private val model: WordModel, private val dict: Dictionary) {
    /** [text] do kursora, po spacji albo po końcu zdania. [skip]: słowa, o które nie pytamy, [tired]: pary, które ktoś już pominął. */
    fun find(text: CharSequence, cut: Boolean, skip: (String) -> Boolean = { false }, tired: (String, String) -> Boolean = { _, _ -> false }): SentenceHint? {
        val done = text.trimEnd().lastOrNull()?.let { it in ENDS } == true
        val words = sentence(text, cut)
        if (words.size < MIN_WORDS) return null
        val low = words.map { it.value.lowercase() }
        // Ostatniego słowa jeszcze nie oceniamy: dopiero następne mówi, czy pasuje.
        val last = if (done) words.lastIndex else words.lastIndex - 1
        var best: SentenceHint? = null
        var sure = 0f
        for (i in maxOf(0, last - LOOK_BACK)..last) {
            val w = words[i].value
            // Nazwy, skróty i słowa spoza słownika zostają. Wielka litera na początku zdania to nie nazwa.
            if (w.drop(1).any { it.isUpperCase() } || w[0].isUpperCase() && i > 0 || !dict.contains(low[i]) || skip(low[i])) continue
            val (better, by) = model.doubt(low[i], low.subList(0, i).takeLast(NEAR), low.drop(i + 1).take(NEAR)) ?: continue
            val margin = by + if (Words.fold(better) == Words.fold(low[i])) MARKS else SLIP
            if (margin <= sure || tired(low[i], better)) continue
            sure = margin
            best = SentenceHint(words[i].range.first, w, Words.matchCase(dict.display(better), w))
        }
        return best
    }

    private fun sentence(text: CharSequence, cut: Boolean): List<MatchResult> {
        val end = text.trimEnd().trimEnd { it in ENDS }.length
        var from = text.subSequence(0, end).indexOfLast { it in ENDS || it == '\n' } + 1
        if (from == 0 && cut) from = text.indexOf(' ') + 1
        return if (from >= end) emptyList() else WORD.findAll(text.subSequence(0, end), from).toList()
    }

    private companion object {
        private const val ENDS = ".!?…"
        private const val NEAR = 5
        private const val LOOK_BACK = 5
        private const val MIN_WORDS = 3
        /** O ile słabsza niż przy samodzielnej poprawce może być podpowiedź: sam ogonek i inna litera. */
        private const val MARKS = 5f
        private const val SLIP = 3.5f
        private val WORD = Regex("\\p{L}+")
    }
}
