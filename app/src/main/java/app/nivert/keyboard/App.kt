package app.nivert.keyboard

import android.app.Application
import android.content.res.Resources

/** Działa w obu procesach: klawiatury i aktualizacji. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        texts = resources
        // W procesie aktualizacji ustawień nie ruszamy.
        if (getProcessName() == packageName) firstLanguage()
    }

    private fun firstLanguage() {
        val info = packageManager.getPackageInfo(packageName, 0)
        val mine = resources.configuration.locales
        Settings.firstLang(Settings.prefs(this), info.firstInstallTime == info.lastUpdateTime, (0 until mine.size()).map { mine[it].language })
    }
}

/** Zasoby aplikacji. Android podmienia w nich język w trakcie działania, więc tekstów nie trzymamy w polach. */
@Volatile private var texts: Resources? = null

/** Tekst w języku telefonu: `values-pl` albo `values` (angielski, także dla pozostałych języków). */
fun t(id: Int, vararg args: Any?): String {
    val r = checkNotNull(texts) { "Aplikacja jeszcze nie wystartowała" }
    return if (args.isEmpty()) r.getString(id) else r.getString(id, *args)
}

/** "pl" albo "en": język, w którym właśnie pokazujemy teksty. */
val uiLanguage: String get() = t(R.string.language)
