package app.nivert.keyboard.ota

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.nivert.keyboard.R
import app.nivert.keyboard.t
import app.nivert.keyboard.ui.GlassDrawable
import app.nivert.keyboard.ui.Tokens
import app.nivert.keyboard.ui.dp
import app.nivert.keyboard.ui.dpi
import app.nivert.keyboard.ui.label
import app.nivert.keyboard.ui.pressable

/**
 * Zaproszenie do aktualizacji w głównych Ustawieniach. Pigułka zjeżdża z góry od razu cała, a stuknięta prowadzi
 * do karty na ekranie aktualizacji: tam dzieje się cała aktualizacja. Przesunięta w górę albo zostawiona w spokoju znika.
 */
@SuppressLint("ViewConstructor")
internal class UpdatePopup(ctx: Context, private val onOpen: () -> Unit, private val onClosed: () -> Unit) : FrameLayout(ctx) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val card = LinearLayout(ctx)
    private val leave = Runnable { close() }
    private var downY = 0f
    private var dragging = false
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    /** Zamyka się właśnie albo już zniknął. */
    var closing = false
        private set

    init {
        clipChildren = false
        clipToPadding = false
        val names = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(ctx, "Nivertype", 15f, Tokens.TEXT, medium))
            addView(label(ctx, t(R.string.a_new_version), 12.5f, Tokens.SECONDARY).apply { setPadding(0, ctx.dpi(3f), 0, 0) })
        }
        val button = label(ctx, t(R.string.see), 14f, Tokens.ON_ACCENT, medium).apply {
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), 0)
            background = GlassDrawable(ctx.dp(19f), 0f, Tokens.ACCENT)
            foreground = pressable(Tokens.TOUCH)
            clipToOutline = true
            setOnClickListener { onOpen() }
        }
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = GlassDrawable(ctx.dp(PILL / 2), 0f, Tokens.SHEET)
        card.clipToOutline = true
        card.elevation = ctx.dp(if (Tokens.dark) 10f else 8f)
        card.setPadding(ctx.dpi(8f), 0, ctx.dpi(11f), 0)
        card.addView(MarkView(ctx), LinearLayout.LayoutParams(ctx.dpi(44f), ctx.dpi(44f)))
        card.addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ctx.dpi(12f); rightMargin = ctx.dpi(10f) })
        card.addView(button, LinearLayout.LayoutParams(-2, ctx.dpi(38f)))
        card.contentDescription = t(R.string.update_2)
        card.setOnClickListener { onOpen() }
        addView(card, LayoutParams(-1, ctx.dpi(PILL)))
        setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION")
            val top = if (android.os.Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.systemBars()).top else ins.systemWindowInsetTop
            setPadding(paddingLeft, top + ctx.dpi(6f), paddingRight, ctx.dpi(16f))
            ins
        }
        setPadding(0, ctx.dpi(6f), 0, ctx.dpi(16f))
    }

    /** Na dużym ekranie popup nie rozlewa się na całą szerokość. */
    override fun onMeasure(w: Int, h: Int) {
        val side = maxOf(context.dpi(14f), (MeasureSpec.getSize(w) - context.dpi(420f)) / 2)
        if (paddingLeft != side) setPadding(side, paddingTop, side, paddingBottom)
        super.onMeasure(w, h)
    }

    fun open() {
        card.translationY = -context.dp(130f)
        // Przy otwieraniu ekranu czekamy, aż on sam przestanie się ruszać.
        card.animate().translationY(0f).setStartDelay(350).setDuration(360).setInterpolator(DecelerateInterpolator(1.8f)).start()
        postDelayed(leave, STAYS_MS)
    }

    fun close() {
        if (closing) return
        closing = true
        removeCallbacks(leave)
        onClosed()
        card.animate().translationY(-context.dp(160f)).alpha(0f).setStartDelay(0).setDuration(260)
            .setInterpolator(AccelerateInterpolator(1.4f))
            .withEndAction { (parent as? ViewGroup)?.removeView(this) }.start()
    }

    private fun over(e: MotionEvent) = e.x >= card.left && e.x <= card.right && e.y >= card.top + card.translationY && e.y <= card.bottom + card.translationY

    /** Kto dotyka obok pigułki, ten dotyka ekranu pod nią. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && (closing || !over(e))) return false
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = e.y; dragging = false }
            MotionEvent.ACTION_MOVE -> if (downY - e.y > slop) dragging = true
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!dragging) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> card.translationY = minOf(0f, e.y - downY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                if (e.actionMasked == MotionEvent.ACTION_UP && downY - e.y > context.dp(26f)) close()
                else card.animate().translationY(0f).setStartDelay(0).setDuration(220).start()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(leave)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val PILL = 60f
        const val STAYS_MS = 10_000L
    }
}
