package app.nivert.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.view.inputmethod.InputMethodManager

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

    fun openList() = activity.startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS))

    fun pick() { manager()?.showInputMethodPicker() }
}
