package app.nivert.keyboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.nivert.keyboard.ui.Glyph
import app.nivert.keyboard.ui.GuideColors
import app.nivert.keyboard.ui.SkyView
import app.nivert.keyboard.ui.StepBar
import app.nivert.keyboard.ui.dp
import app.nivert.keyboard.ui.dpi
import app.nivert.keyboard.ui.guideButton
import app.nivert.keyboard.ui.guideCard
import app.nivert.keyboard.ui.guideField
import app.nivert.keyboard.ui.guideHead
import app.nivert.keyboard.ui.guideLink
import app.nivert.keyboard.ui.guideLogo
import app.nivert.keyboard.ui.guideNote
import app.nivert.keyboard.ui.guidePill
import app.nivert.keyboard.ui.guideTick
import app.nivert.keyboard.ui.label
import app.nivert.keyboard.ui.rise

/**
 * Przewodnik: włączenie i wybranie klawiatury, próba autokorekty i najważniejsze ustawienia.
 * Sam pokazuje się po świeżej instalacji, a potem jest w Ustawieniach.
 */
class GuideActivity : Activity() {

    private var step = GuideStep.WELCOME
    private var firstRun = false
    private var shown: List<Any> = emptyList()

    private lateinit var sky: SkyView
    private lateinit var header: LinearLayout
    private lateinit var count: TextView
    private lateinit var bar: StepBar
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var primary: TextView
    private lateinit var back: TextView
    private lateinit var later: TextView
    private var order = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        firstRun = Guide.pending(this) != null
        BackGate(this) { stepBack() }.set(true)
        val name = savedInstanceState?.getString(STATE) ?: intent.getStringExtra(EXTRA_STEP)
        step = GuideStep.values().firstOrNull { it.name == name } ?: GuideStep.WELCOME
        build()
        remember()
        render(0)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE, step.name)
    }

    override fun onResume() {
        super.onResume()
        sky.move(true)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        sky.move(false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Po zamknięciu systemowego wyboru klawiatury okno wraca do fokusu.
        if (hasFocus) refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    /** Tylko do Androida 15, dalej działa [BackGate]. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = stepBack()

    private fun stepBack() {
        if (step == GuideStep.WELCOME) close() else go(GuideStep.values()[step.ordinal - 1])
    }

    private fun build() {
        val side = dpi(22f)
        sky = SkyView(this)
        count = label(this, "", 13f, GuideColors.MUTED)
        val skip = guideLink(this, GuideColors.INK).apply {
            text = t(R.string.guide_skip)
            setOnClickListener { close() }
        }
        header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(count, LinearLayout.LayoutParams(0, -2, 1f))
            addView(skip)
        }
        bar = StepBar(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true   // żeby kursor nie wskakiwał sam w pole
            setPadding(0, dpi(18f), 0, dpi(20f))
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dpi(24f))
            addView(content)
        }
        primary = guideButton(this)
        back = guideLink(this).apply {
            text = t(R.string.back)
            setOnClickListener { stepBack() }
        }
        later = guideLink(this)
        val row = LinearLayout(this).apply {
            addView(back)
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(later)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, dpi(8f), side, dpi(6f))
            addView(header, LinearLayout.LayoutParams(-1, dpi(48f)))
            addView(bar)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(primary, LinearLayout.LayoutParams(-1, dpi(54f)))
            addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        val root = FrameLayout(this).apply {
            addView(sky, FrameLayout.LayoutParams(-1, -1))
            addView(column, FrameLayout.LayoutParams(-1, -1))
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { _, ins ->
                val bars = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val keyboard = ins.getInsets(WindowInsets.Type.ime()).bottom
                column.setPadding(side + bars.left, dpi(8f) + bars.top, side + bars.right, dpi(6f) + maxOf(bars.bottom, keyboard))
                ins
            }
        }
        setContentView(root)
    }

    // ---------- Stan telefonu ----------

    private fun id() = ComponentName(this, KeyboardService::class.java)

    private fun enabledList() = getSystemService(InputMethodManager::class.java)?.enabledInputMethodList.orEmpty()

    private fun isEnabled() = enabledList().any { it.id == id().flattenToShortString() || it.id == id().flattenToString() }

    private fun current(): String = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.DEFAULT_INPUT_METHOD).orEmpty()

    private fun isSelected() = current() == id().flattenToShortString() || current() == id().flattenToString()

    private fun currentName(): String = enabledList().firstOrNull { it.id == current() }?.loadLabel(packageManager)?.toString()
        ?: t(R.string.guide_another_keyboard)

    private fun hasNivert() = try {
        packageManager.getPackageInfo(NIVERT, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun canAskNotify() = Build.VERSION.SDK_INT >= 33 && !Settings.prefs(this).getBoolean(SetupActivity.NOTIFY_ASKED, false) &&
        checkSelfPermission(SetupActivity.NOTIFY) != PackageManager.PERMISSION_GRANTED

    private fun state(): List<Any> = listOf(isEnabled(), isSelected(), current(), hasNivert(), canAskNotify())

    /** Po powrocie z ustawień telefonu: ptaszki i przyciski mają mówić prawdę. */
    private fun refresh() {
        if (state() != shown) render(0)
    }

    // ---------- Kroki ----------

    private fun remember() {
        if (firstRun) Guide.save(this, step)
    }

    private fun go(to: GuideStep) {
        val direction = if (to.ordinal > step.ordinal) 1 else -1
        step = to
        remember()
        render(direction)
    }

    private fun next() = go(GuideStep.values()[step.ordinal + 1])

    private fun close() {
        Guide.done(this)
        finish()
    }

    private fun add(v: View, gap: Float = 12f) {
        content.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dpi(gap) })
        v.rise(order++)
    }

    private fun button(text: String, onClick: () -> Unit) {
        primary.text = text
        primary.setOnClickListener { onClick() }
    }

    private fun secondary(text: String?, onClick: () -> Unit = {}) {
        later.visibility = if (text == null) View.GONE else View.VISIBLE
        later.text = text
        later.setOnClickListener { onClick() }
    }

    /** [direction]: 1 w przód, -1 wstecz, 0 tylko odświeżenie tego samego kroku. */
    private fun render(direction: Int) {
        shown = state()
        content.removeAllViews()
        order = 0
        val numbered = step != GuideStep.WELCOME && step != GuideStep.DONE
        val steps = GuideStep.values().size - 2
        header.visibility = if (numbered) View.VISIBLE else View.GONE
        bar.visibility = header.visibility
        if (numbered) {
            count.text = t(R.string.guide_step_of, step.ordinal, steps)
            bar.set(step.ordinal, steps)
        }
        back.visibility = if (step == GuideStep.WELCOME) View.INVISIBLE else View.VISIBLE
        secondary(null)
        when (step) {
            GuideStep.WELCOME -> welcome()
            GuideStep.ENABLE -> enable()
            GuideStep.SELECT -> select()
            GuideStep.TRY -> tryOut()
            GuideStep.CUSTOMIZE -> customize()
            GuideStep.DONE -> done()
        }
        if (direction == 0) {
            // Odświeżenie: nic nie ma wjeżdżać od nowa.
            for (i in 0 until content.childCount) content.getChildAt(i).run { animate().cancel(); alpha = 1f; translationY = 0f }
            return
        }
        scroll.scrollTo(0, 0)
        content.translationX = direction * dp(40f)
        content.animate().translationX(0f).setDuration(300).setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start()
    }

    private fun welcome() {
        add(guideLogo(this, "Nivertype"), 20f)
        add(guideHead(this, t(R.string.guide_welcome_title), t(R.string.guide_welcome_lead)), 18f)
        add(guideCard(this, Glyph.GLOBE, t(R.string.guide_languages), t(R.string.guide_languages_what)))
        add(guideCard(this, Glyph.SPARK, t(R.string.guide_undo), t(R.string.guide_undo_what)))
        add(guideCard(this, Glyph.LOCK, t(R.string.guide_open_code), t(R.string.guide_open_code_what)))
        button(t(R.string.guide_start)) { next() }
        secondary(t(R.string.guide_skip_all)) { close() }
    }

    private fun enable() {
        val on = isEnabled()
        add(guideHead(this, t(R.string.turn_on_the_keyboard), t(R.string.guide_enable_lead)), 18f)
        add(guideCard(this, Glyph.KEYBOARD, "Nivertype", t(if (on) R.string.on_3 else R.string.off_3), if (on) guideTick(this) else null, on))
        add(guideCard(this, Glyph.INFO, t(R.string.guide_warning), t(R.string.guide_warning_what)))
        add(guideNote(this, t(R.string.guide_passwords)))
        if (on) button(t(R.string.guide_next)) { next() }
        else {
            button(t(R.string.turn_on_the_keyboard)) { openKeyboards() }
            secondary(t(R.string.guide_later)) { next() }
        }
    }

    private fun select() {
        val on = isEnabled()
        val selected = isSelected()
        add(guideHead(this, t(R.string.guide_select_title), t(R.string.guide_select_lead)), 18f)
        val what = when {
            selected -> t(R.string.selected)
            !on -> t(R.string.guide_enable_first)
            else -> t(R.string.guide_now, currentName())
        }
        add(guideCard(this, Glyph.KEYBOARD, "Nivertype", what, if (selected) guideTick(this) else null, selected))
        add(guideNote(this, t(R.string.guide_switch_back)))
        when {
            selected -> button(t(R.string.guide_next)) { next() }
            !on -> button(t(R.string.turn_on_the_keyboard)) { openKeyboards() }
            else -> button(t(R.string.select_the_keyboard)) { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        }
        if (!selected) secondary(t(R.string.guide_later)) { next() }
    }

    private fun tryOut() {
        // Przykład w języku, w którym klawiatura teraz pisze, bo inaczej nic by nie poprawiła.
        val sp = Settings.prefs(this)
        val polish = (Lang.of(sp.getString(Settings.LANG, null).orEmpty()) ?: Settings.langs(sp).first()) == Lang.PL
        val wrong = if (polish) "p9biera" else "h9use"
        val right = if (polish) "pobiera" else "house"
        add(guideHead(this, t(R.string.guide_try_title), t(R.string.guide_try_lead, wrong)), 16f)
        add(guideField(this, t(R.string.type_something)))
        if (!isSelected()) add(guideNote(this, t(R.string.guide_try_not_selected)))
        add(guideCard(this, Glyph.SPARK, t(R.string.guide_fixes), t(R.string.guide_fixes_what, wrong, right)))
        add(guideCard(this, Glyph.SWAP, t(R.string.guide_wrong), t(R.string.guide_wrong_what)))
        add(guideCard(this, Glyph.SEARCH, t(R.string.why_title), t(R.string.guide_why_what, t(R.string.suggestions_and_autocorrect))))
        button(t(R.string.guide_next)) { next() }
    }

    private fun customize() {
        add(guideHead(this, t(R.string.guide_custom_title), t(R.string.guide_custom_lead)), 18f)
        fun row(page: SetupPage, icon: Glyph, text: String) =
            add(guideCard(this, icon, page.title, text) { open(page) })
        row(SetupPage.LANGUAGES, Glyph.GLOBE, t(R.string.guide_custom_languages))
        row(SetupPage.LOOK, Glyph.SLIDERS, t(R.string.guide_custom_look))
        row(SetupPage.SHORTCUTS, Glyph.SWAP, t(R.string.guide_custom_shortcuts))
        row(SetupPage.VOICE, Glyph.MIC, t(R.string.guide_custom_voice))
        button(t(R.string.guide_next)) { next() }
    }

    private fun done() {
        add(guideLogo(this, null), 20f)
        add(guideHead(this, t(R.string.guide_done_title), t(R.string.guide_done_lead, t(R.string.guide_title))), 18f)
        val ask = if (canAskNotify()) guidePill(this, t(R.string.guide_turn_on)) {
            Settings.prefs(this).edit().putBoolean(SetupActivity.NOTIFY_ASKED, true).apply()
            requestPermissions(arrayOf(SetupActivity.NOTIFY), 1)
        } else null
        add(guideCard(this, Glyph.UPDATE, t(R.string.updates), t(R.string.guide_updates_what), ask))
        if (!hasNivert()) add(guideCard(this, Glyph.HOME, t(R.string.guide_nivert), t(R.string.guide_nivert_what), guidePill(this, t(R.string.guide_see)) { openSite() }))
        button(t(R.string.done)) { close() }
    }

    // ---------- Wyjścia ----------

    private fun openKeyboards() = startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS))

    private fun open(page: SetupPage) =
        startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_PAGE, page.name))

    /** Stronę otwiera przeglądarka: klawiatura sama z niczym się nie łączy. */
    private fun openSite() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE)))
        } catch (e: ActivityNotFoundException) {
            android.widget.Toast.makeText(this, SITE, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_STEP = "krok"
        private const val STATE = "krok"
        private const val NIVERT = "app.nivert.launcher"
        private const val SITE = "https://nivert.app/"
    }
}
