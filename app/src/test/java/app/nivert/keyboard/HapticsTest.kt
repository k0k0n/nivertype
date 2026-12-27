package app.nivert.keyboard

import android.view.HapticFeedbackConstants.CLOCK_TICK
import android.view.HapticFeedbackConstants.KEYBOARD_TAP
import android.view.HapticFeedbackConstants.LONG_PRESS
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {
    @Test
    fun silaRosnie() {
        for (p in 2..Haptics.MAX) {
            assertTrue(Haptics.amplitude(p) > Haptics.amplitude(p - 1))
            assertTrue(Haptics.millis(p, KEYBOARD_TAP) > Haptics.millis(p - 1, KEYBOARD_TAP))
        }
        assertTrue(Haptics.amplitude(Haptics.MAX) <= 255)
        assertTrue(Haptics.millis(1, CLOCK_TICK) > 0)
        assertTrue(Haptics.millis(5, LONG_PRESS) > Haptics.millis(5, KEYBOARD_TAP))
    }

    @Test
    fun zlaSilaNieWywracaKlawiatury() {
        for (p in listOf(-5, 0, 99, Int.MAX_VALUE, Int.MIN_VALUE)) {
            assertTrue("$p", Haptics.amplitude(p) in 1..255)
            for (type in listOf(CLOCK_TICK, KEYBOARD_TAP, LONG_PRESS)) {
                assertTrue("$p", Haptics.millis(p, type) in 1..Haptics.millis(Haptics.MAX, LONG_PRESS))
            }
        }
    }
}
