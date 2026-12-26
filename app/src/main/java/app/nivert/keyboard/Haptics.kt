package app.nivert.keyboard

import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View

/** Drganie klawiszy: systemowe albo o własnej sile. */
object Haptics {
    const val MAX = 10

    /** Długość w milisekundach. Przytrzymanie czuć mocniej niż klawisz, a kroki przesuwania słabiej. */
    fun millis(power: Int, type: Int): Long {
        val tap = 6L + 3L * power
        return when (type) {
            HapticFeedbackConstants.LONG_PRESS -> tap * 2
            HapticFeedbackConstants.CLOCK_TICK -> tap / 2
            else -> tap
        }
    }

    /** Siła od 1 do 255, dla silników, które ją rozróżniają. */
    fun amplitude(power: Int): Int = 25 + 23 * power

    fun buzz(view: View, type: Int, power: Int) {
        val motor = if (power > 0) view.context.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() } else null
        if (motor == null) {
            view.performHapticFeedback(type)
            return
        }
        val strength = if (motor.hasAmplitudeControl()) amplitude(power) else VibrationEffect.DEFAULT_AMPLITUDE
        motor.vibrate(VibrationEffect.createOneShot(millis(power, type), strength))
    }
}
