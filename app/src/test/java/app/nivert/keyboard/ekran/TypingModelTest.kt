package app.nivert.keyboard.ekran

import app.nivert.keyboard.Prefs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Wszystko z [TypingTest] jeszcze raz, ale tak, jak ma to użytkownik: z modelem języka. */
@RunWith(RobolectricTestRunner::class)
class TypingModelTest : TypingTest() {
    override val zModelem = true

    @Test
    fun domyslnieWlaczony() = assertTrue(Prefs().model)
}
