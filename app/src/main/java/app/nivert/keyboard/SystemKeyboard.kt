package app.nivert.keyboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

/** Ekran systemu. Nie każdy telefon ma każdy: wtedy mówimy o tym, zamiast się zamknąć. */
internal fun Activity.openScreen(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, t(R.string.could_not_open_this_screen), Toast.LENGTH_LONG).show()
    } catch (e: SecurityException) {
        Toast.makeText(this, t(R.string.could_not_open_this_screen), Toast.LENGTH_LONG).show()
    }
}

/** Czy Android ma włączoną i wybraną naszą klawiaturę, i skąd to zmienić. */
internal class SystemKeyboard(private val activity: Activity) {
    private val id = ComponentName(activity, KeyboardService::class.java).let { setOf(it.flattenToShortString(), it.flattenToString()) }

    private fun manager() = activity.getSystemService(InputMethodManager::class.java)

    private fun list() = manager()?.enabledInputMethodList.orEmpty()

    fun current(): String = AndroidSettings.Secure.getString(activity.contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD).orEmpty()

    fun isEnabled() = list().any { it.id in id }

    fun isSelected() = current() in id

    fun currentName(): String = list().firstOrNull { it.id == current() }?.loadLabel(activity.packageManager)?.toString()
        ?: t(R.string.guide_another_keyboard)

    fun openList() = activity.openScreen(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS))

    fun pick() { manager()?.showInputMethodPicker() }
}
