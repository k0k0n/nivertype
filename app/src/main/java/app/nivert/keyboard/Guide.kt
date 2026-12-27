package app.nivert.keyboard

import android.content.Context

/** Kroki przewodnika. Numerowane są te między powitaniem a końcem. */
enum class GuideStep { WELCOME, ENABLE, SELECT, TRY, CUSTOMIZE, DONE }

/**
 * Czy i od którego kroku przewodnik ma się pokazać sam: tylko po świeżej instalacji,
 * dopóki ktoś go nie skończy albo nie pominie. Osobny plik, więc „Przywróć domyślne” go nie rusza.
 */
object Guide {
    private const val FILE = "przewodnik"
    private const val STEP = "krok"
    private const val END = -1

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Krok do pokazania albo null, gdy nie ma czego otwierać. */
    fun pending(ctx: Context): GuideStep? {
        val sp = prefs(ctx)
        if (sp.contains(STEP)) return GuideStep.values().getOrNull(sp.getInt(STEP, END))
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (info.firstInstallTime == info.lastUpdateTime) return GuideStep.WELCOME
        done(ctx)   // ktoś ma klawiaturę od dawna: po aktualizacji nic mu nie wyskakuje
        return null
    }

    fun save(ctx: Context, step: GuideStep) = prefs(ctx).edit().putInt(STEP, step.ordinal).apply()

    fun done(ctx: Context) = prefs(ctx).edit().putInt(STEP, END).apply()
}
