package app.nivert.keyboard

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/** Drganie klawiszy: systemowe albo o własnej sile. */
object Haptics {
    const val MAX = 10

    /** Długość w milisekundach. Przytrzymanie czuć mocniej niż klawisz, a kroki przesuwania słabiej. */
    fun millis(power: Int, type: Int): Long {
        val tap = 6L + 3L * power.coerceIn(1, MAX)
        return when (type) {
            HapticFeedbackConstants.LONG_PRESS -> tap * 2
            HapticFeedbackConstants.CLOCK_TICK -> tap / 2
            else -> tap
        }
    }

    /** Siła od 1 do 255, dla silników, które ją rozróżniają. */
    fun amplitude(power: Int): Int = (25 + 23 * power.coerceIn(1, MAX)).coerceIn(1, 255)

    fun buzz(view: View, type: Int, power: Int) {
        val motor = if (power > 0) motor(view.context)?.takeIf { it.hasVibrator() } else null
        if (motor == null) {
            view.performHapticFeedback(type)
            return
        }
        val strength = if (motor.hasAmplitudeControl()) amplitude(power) else VibrationEffect.DEFAULT_AMPLITUDE
        val effect = VibrationEffect.createOneShot(millis(power, type), strength)
        // Drganie od dotyku: rządzi nim systemowy przełącznik wibracji przy dotyku.
        if (Build.VERSION.SDK_INT >= 33) motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else motor.vibrate(effect)
    }

    private fun motor(ctx: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
}
