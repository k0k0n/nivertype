package app.nivert.keyboard

/** Ćwiczenia na prawdziwej klawiaturze, w kolejności. */
enum class LessonStep { FIX, UNDO, SUGGEST, HOLD, SWIPE, DIGITS, EMOJI, CURSOR, DELETE, END }

/** Co ktoś właśnie zrobił na klawiaturze. Sam gest, nigdy tekst. */
enum class LessonMove { FIX, UNDO, SUGGEST, HOLD, SWIPE, EMOJI, CURSOR }

/** Ruch palca narysowany obok polecenia. */
enum class LessonPicture { TAP, HOLD, SLIDE }

/** Od początku ćwiczenia: [moves] to wykonane gesty, [start] to tekst, od którego się zaczęło. */
data class LessonView(
    val text: String = "",
    val start: String = "",
    val moves: Set<LessonMove> = emptySet(),
    /** Klawiatura pokazuje litery, a nie cyfry, emoji albo schowek. */
    val letters: Boolean = true,
    /** Backspace cofnąłby teraz poprawkę. */
    val fixed: Boolean = false,
)

class LessonHint(val title: Int, val text: Int, val picture: LessonPicture)

/** Czysty Kotlin: kiedy ćwiczenie jest zaliczone i co podpowiedzieć. */
object LessonRules {
    /** Tylko to, co przy tych ustawieniach naprawdę zadziała. */
    fun steps(p: Prefs): List<LessonStep> = LessonStep.values().filter {
        when (it) {
            LessonStep.FIX, LessonStep.UNDO -> p.autoCorrect
            LessonStep.SUGGEST -> p.suggestions
            LessonStep.SWIPE -> p.swipe
            LessonStep.DIGITS -> !p.numberRow
            LessonStep.EMOJI -> Extra.EMOJI in p.bottom.all()
            else -> true
        }
    }

    private fun digits(s: String) = s.count(Char::isDigit)

    fun isDone(step: LessonStep, v: LessonView): Boolean = when (step) {
        LessonStep.FIX -> LessonMove.FIX in v.moves
        LessonStep.UNDO -> LessonMove.UNDO in v.moves
        LessonStep.SUGGEST -> LessonMove.SUGGEST in v.moves
        LessonStep.HOLD -> LessonMove.HOLD in v.moves
        LessonStep.SWIPE -> LessonMove.SWIPE in v.moves
        LessonStep.DIGITS -> digits(v.text) > digits(v.start) && v.letters
        LessonStep.EMOJI -> LessonMove.EMOJI in v.moves && v.letters
        LessonStep.CURSOR -> LessonMove.CURSOR in v.moves
        LessonStep.DELETE -> v.start.isNotEmpty() && v.text.isEmpty()
        LessonStep.END -> false
    }

    fun hint(step: LessonStep, v: LessonView): LessonHint {
        val tap = LessonPicture.TAP
        val hold = LessonPicture.HOLD
        val h = when (step) {
            LessonStep.FIX -> LessonHint(R.string.lesson_fix, R.string.lesson_fix_text, tap)
            LessonStep.UNDO -> LessonHint(R.string.lesson_undo, if (v.fixed) R.string.lesson_undo_text else R.string.lesson_undo_again, tap)
            LessonStep.SUGGEST -> LessonHint(R.string.lesson_suggest, R.string.lesson_suggest_text, tap)
            LessonStep.HOLD -> LessonHint(R.string.lesson_hold, R.string.lesson_hold_text, hold)
            LessonStep.SWIPE -> LessonHint(R.string.lesson_swipe, R.string.lesson_swipe_text, LessonPicture.SLIDE)
            LessonStep.DIGITS -> LessonHint(R.string.lesson_digits, when {
                digits(v.text) > digits(v.start) -> R.string.lesson_letters
                v.letters -> R.string.lesson_digits_text
                else -> R.string.lesson_digits_pick
            }, tap)
            LessonStep.EMOJI -> LessonHint(R.string.lesson_emoji, when {
                LessonMove.EMOJI in v.moves -> R.string.lesson_letters
                v.letters -> R.string.lesson_emoji_text
                else -> R.string.lesson_emoji_pick
            }, tap)
            LessonStep.CURSOR -> LessonHint(R.string.lesson_cursor, R.string.lesson_cursor_text, hold)
            LessonStep.DELETE -> LessonHint(R.string.lesson_delete, R.string.lesson_delete_text, hold)
            LessonStep.END -> LessonHint(R.string.lesson_end, R.string.lesson_end_text, tap)
        }
        // Pominięte ćwiczenie mogło zostawić cyfry albo emoji: bez liter następne się nie uda.
        val lost = !v.letters && step != LessonStep.DIGITS && step != LessonStep.EMOJI && step != LessonStep.END
        return if (lost) LessonHint(h.title, R.string.lesson_letters, tap) else h
    }
}

/**
 * Przez to klawiatura mówi ekranowi nauki, jaki gest się udał. Działa w pamięci jednego procesu,
 * nic nie zapisuje i nie zna tekstu. Bez otwartej nauki nikt tego nie słucha.
 */
object Lesson {
    var listener: ((LessonMove?) -> Unit)? = null

    var letters = true
        set(v) {
            if (field == v) return
            field = v
            listener?.invoke(null)
        }

    var fixed = false
        set(v) {
            val change = field != v
            field = v
            if (v) listener?.invoke(LessonMove.FIX) else if (change) listener?.invoke(null)
        }

    fun saw(move: LessonMove) { listener?.invoke(move) }
}
