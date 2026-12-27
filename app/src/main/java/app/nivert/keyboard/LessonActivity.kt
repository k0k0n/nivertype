package app.nivert.keyboard

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.nivert.keyboard.ui.GuideColors
import app.nivert.keyboard.ui.LessonCard
import app.nivert.keyboard.ui.SkyView
import app.nivert.keyboard.ui.StepBar
import app.nivert.keyboard.ui.dpi
import app.nivert.keyboard.ui.guideButton
import app.nivert.keyboard.ui.guideField
import app.nivert.keyboard.ui.guideLink
import app.nivert.keyboard.ui.label

/**
 * Nauka klawiatury: jedno polecenie naraz, pole i prawdziwa klawiatura pod spodem. Następne polecenie
 * przychodzi dopiero, gdy poprzednie się uda. Tekst z pola nigdzie nie trafia i klawiatura się go nie uczy.
 */
class LessonActivity : Activity() {
    private var steps = LessonStep.values().toList()
    private var step = LessonStep.FIX
    private var moves = emptySet<LessonMove>()
    private var start = ""
    private var praise = false
    /** null: klawiatury jeszcze nie było widać. false: ktoś ją schował. */
    private var visible: Boolean? = null
    private var ready = false

    private val system by lazy { SystemKeyboard(this) }
    private lateinit var sky: SkyView
    private lateinit var count: TextView
    private lateinit var bar: StepBar
    private lateinit var card: LessonCard
    private lateinit var links: View
    private lateinit var button: TextView
    private lateinit var field: EditText
    private val check = Runnable { check() }
    private val forward = Runnable { go(after(step)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        steps = LessonRules.steps(Settings.load(Settings.prefs(this)))
        val saved = savedInstanceState?.getString(STATE)
        step = steps.firstOrNull { it.name == saved } ?: steps.first()
        build()
        begin()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(STATE, step.name)
    }

    override fun onResume() {
        super.onResume()
        // Po drodze ktoś mógł coś wyłączyć w ustawieniach.
        steps = LessonRules.steps(Settings.load(Settings.prefs(this)))
        if (step !in steps) go(after(step))
        Lesson.listener = { move ->
            if (move != null && !praise) moves = moves + move
            later()
        }
        sky.move(true)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        Lesson.listener = null
        sky.move(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        field.removeCallbacks(check)
        field.removeCallbacks(forward)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Po zamknięciu systemowego wyboru klawiatury okno wraca do fokusu.
        if (hasFocus) refresh()
    }

    private fun build() {
        val side = dpi(16f)
        sky = SkyView(this)
        count = label(this, "", 15f, GuideColors.MUTED)
        bar = StepBar(this)
        card = LessonCard(this)
        button = guideButton(this)
        links = LinearLayout(this).apply {
            addView(guideLink(context).apply {
                text = t(R.string.lesson_stop)
                setOnClickListener { finish() }
            })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(guideLink(context).apply {
                text = t(R.string.lesson_skip)
                setOnClickListener { go(after(step)) }
            })
        }
        field = guideField(this, t(R.string.lesson_field)).apply {
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = later()
            })
        }
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(10f), 0, 0)
            addView(count, LinearLayout.LayoutParams(-1, -2))
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(8f); bottomMargin = dpi(14f) })
            addView(card, LinearLayout.LayoutParams(-1, -2))
            addView(button, LinearLayout.LayoutParams(-1, dpi(54f)).apply { topMargin = dpi(14f) })
            addView(links, LinearLayout.LayoutParams(-1, -2))
        }
        // Przewija się wszystko poza polem: ono zawsze stoi tuż nad klawiaturą.
        val scroll = ScrollView(this).apply {
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dpi(24f))
            addView(inside)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(side, 0, side, dpi(8f))
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(field, LinearLayout.LayoutParams(-1, -2))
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
                column.setPadding(side + bars.left, bars.top, side + bars.right, dpi(8f) + maxOf(bars.bottom, keyboard))
                if (keyboard > 0) visible = true else if (visible == true) visible = false
                later()
                ins
            }
        }
        setContentView(root)
    }

    // ---------- Ćwiczenia ----------

    private fun after(s: LessonStep) = steps.first { it.ordinal > s.ordinal || it == LessonStep.END }

    private fun go(to: LessonStep) {
        field.removeCallbacks(forward)
        step = to
        praise = false
        begin()
    }

    /** Pole dostaje to, na czym da się ćwiczyć. Po poprawce nic nie ruszamy, bo nie dałoby się jej cofnąć. */
    private fun begin() {
        moves = emptySet()
        when (step) {
            LessonStep.SUGGEST -> fill("")
            LessonStep.CURSOR, LessonStep.DELETE -> if (field.text.length < 3) fill(t(R.string.lesson_sample))
            else -> Unit
        }
        start = field.text.toString()
        refresh()
    }

    private fun fill(text: String) {
        if (field.text.toString() == text) return
        field.setText(text)
        field.setSelection(text.length)
    }

    private fun view() = LessonView(field.text.toString(), start, moves, Lesson.letters, Lesson.fixed)

    /** Klawiatura melduje gest, zanim tekst dotrze do pola, więc oceniamy chwilę później. */
    private fun later() {
        field.removeCallbacks(check)
        field.post(check)
    }

    private fun check() {
        if (ready && !praise && LessonRules.isDone(step, view())) {
            praise = true
            field.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            field.postDelayed(forward, PRAISE)
        }
        show()
    }

    private fun refresh() {
        val was = ready
        ready = system.isSelected()
        show()
        if (ready && step != LessonStep.END) {
            if (!was || !field.hasFocus()) openKeyboard()
        } else {
            getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        }
    }

    private fun openKeyboard() {
        field.requestFocus()
        field.post { getSystemService(InputMethodManager::class.java)?.showSoftInput(field, 0) }
    }

    private fun show() {
        val end = step == LessonStep.END
        val practice = ready && !end
        val all = steps.size - 1
        val at = steps.indexOf(step) + 1
        for (v in listOf(count, bar, field)) v.visibility = if (practice) View.VISIBLE else View.GONE
        links.visibility = if (end) View.GONE else View.VISIBLE
        button.visibility = if (practice) View.GONE else View.VISIBLE
        if (practice) {
            count.text = t(R.string.lesson_step_of, at, all)
            bar.set(at, all)
        }
        when {
            end -> {
                card.done(t(R.string.lesson_end), t(R.string.lesson_end_text, t(R.string.lesson_title)))
                button(t(R.string.lesson_close)) { finish() }
            }
            !ready -> {
                val on = system.isEnabled()
                card.task(t(R.string.lesson_not_ready), t(if (on) R.string.lesson_not_selected else R.string.guide_enable_lead), LessonPicture.TAP)
                if (on) button(t(R.string.select_the_keyboard)) { system.pick() }
                else button(t(R.string.turn_on_the_keyboard)) { system.openList() }
            }
            praise -> card.done(t(R.string.lesson_well_done), null)
            else -> {
                val h = LessonRules.hint(step, view())
                if (visible == false) card.task(t(h.title), t(R.string.lesson_open_keyboard), LessonPicture.TAP)
                else card.task(t(h.title), t(h.text, example()), h.picture)
            }
        }
    }

    private fun button(text: String, onClick: () -> Unit) {
        button.text = text
        button.setOnClickListener { onClick() }
    }

    /** Błąd z samych liter, w języku, w którym klawiatura teraz pisze: inaczej nic by nie poprawiła. */
    private fun example() = if (Settings.load(Settings.prefs(this)).lang == Lang.PL) "dziekuje" else "becuase"

    companion object {
        private const val STATE = "cwiczenie"
        const val PRAISE = 1_100L
    }
}
