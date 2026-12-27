package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonRulesTest {
    private fun done(s: LessonStep, v: LessonView) = LessonRules.isDone(s, v)

    @Test
    fun liczySieTylkoPrawdziwyGest() {
        assertFalse(done(LessonStep.SWIPE, LessonView("dom", "")))   // wystukane, nie narysowane
        assertTrue(done(LessonStep.SWIPE, LessonView("dom", "", setOf(LessonMove.SWIPE))))
        assertFalse(done(LessonStep.DELETE, LessonView("", "")))      // nie było czego kasować
        assertTrue(done(LessonStep.DELETE, LessonView("", "To jest próba")))
        // Cyfra i emoji są zaliczone dopiero po powrocie do liter.
        assertFalse(done(LessonStep.DIGITS, LessonView("a5", "a", letters = false)))
        assertTrue(done(LessonStep.DIGITS, LessonView("a5", "a")))
        assertFalse(done(LessonStep.EMOJI, LessonView("", "", setOf(LessonMove.EMOJI), letters = false)))
    }

    @Test
    fun podpowiedzZalezyOdTegoGdzieKtosJest() {
        fun text(s: LessonStep, v: LessonView) = LessonRules.hint(s, v).text
        assertEquals(R.string.lesson_undo_text, text(LessonStep.UNDO, LessonView(fixed = true)))
        assertEquals(R.string.lesson_undo_again, text(LessonStep.UNDO, LessonView()))
        assertEquals(R.string.lesson_digits_pick, text(LessonStep.DIGITS, LessonView(letters = false)))
        assertEquals(R.string.lesson_letters, text(LessonStep.DIGITS, LessonView("5", letters = false)))
        // Pominięte cyfry: następne ćwiczenie najpierw odsyła do liter.
        assertEquals(R.string.lesson_letters, text(LessonStep.SWIPE, LessonView(letters = false)))
    }

    @Test
    fun wylaczonychRzeczyNieUczymy() {
        assertEquals(LessonStep.values().toList(), LessonRules.steps(Prefs()))
        val bare = Prefs(autoCorrect = false, suggestions = false, swipe = false, numberRow = true, bottom = BottomRow(Extra.GLOBE, Extra.PERIOD))
        assertEquals(listOf(LessonStep.HOLD, LessonStep.CURSOR, LessonStep.DELETE, LessonStep.END), LessonRules.steps(bare))
    }
}
