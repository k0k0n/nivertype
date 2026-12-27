package app.nivert.keyboard

import android.app.Activity
import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * „Wstecz” obsługiwane przez ekran. Od Androida 16 system nie woła już onBackPressed, tylko zgłoszone tu działanie.
 * Zgłaszamy je tylko wtedy, gdy jest się gdzie cofnąć: inaczej system sam zamyka ekran, ze swoją animacją.
 */
internal class BackGate(private val activity: Activity, private val action: () -> Unit) {
    private var callback: OnBackInvokedCallback? = null

    fun set(on: Boolean) {
        if (Build.VERSION.SDK_INT < 33 || on == (callback != null)) return
        val dispatcher = activity.onBackInvokedDispatcher
        callback?.let { dispatcher.unregisterOnBackInvokedCallback(it) }
        callback = if (on) OnBackInvokedCallback { action() }.also {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
        } else null
    }
}
