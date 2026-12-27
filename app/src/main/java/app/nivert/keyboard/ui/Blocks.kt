package app.nivert.keyboard.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.nivert.keyboard.R
import app.nivert.keyboard.t

// Ustawienia (motyw telefonu, pełne tło, grupy inset grouped),
// na zwykłych widokach Androida: bez Compose i bez bibliotek.

/** Kolory ustawień. Ustawia je [use] według motywu telefonu, zanim powstanie pierwszy widok ekranu. */
object Tokens {
    var dark = true; private set
    var TEXT = 0; private set
    var BACKGROUND = 0; private set
    var SECONDARY = 0; private set      // drugorzędny tekst
    var HEADER = 0; private set
    var SEPARATOR = 0; private set
    var PRESSED = 0; private set        // dotknięty wiersz
    var TOUCH = 0; private set          // to samo na wierzchu karty (półprzezroczyste)
    var GROUP_FILL = 0; private set
    var FILL = 0; private set           // szary przycisk, kółko ikony
    var PLACEHOLDER = 0; private set
    var CHEVRON = 0; private set
    var ICON = 0; private set
    var ACCENT = 0; private set
    var DANGER = 0; private set
    var SWITCH_ON = 0; private set
    var SWITCH_OFF = 0; private set
    var SHEET = 0; private set
    /** Na niebieskim tle, w obu motywach. */
    const val ON_ACCENT = Color.WHITE

    init { use(true) }

    fun use(dark: Boolean) {
        this.dark = dark
        fun c(night: String, day: String) = Color.parseColor(if (dark) night else day)
        TEXT = c("#FFFFFF", "#000000")
        BACKGROUND = c("#000000", "#F2F2F7")
        SECONDARY = c("#99EBEBF5", "#993C3C43")
        HEADER = c("#8E8E93", "#6D6D72")
        SEPARATOR = c("#38383A", "#D1D1D6")
        PRESSED = c("#2C2C2E", "#E5E5EA")
        TOUCH = c("#14FFFFFF", "#14000000")
        GROUP_FILL = c("#1C1C1E", "#FFFFFF")
        FILL = c("#2C2C2E", "#E3E3E8")
        PLACEHOLDER = c("#4CEBEBF5", "#4C3C3C43")
        CHEVRON = c("#6BFFFFFF", "#4C3C3C43")
        ICON = c("#EBFFFFFF", "#E0000000")
        ACCENT = c("#0A84FF", "#007AFF")
        DANGER = c("#FF453A", "#FF3B30")
        SWITCH_ON = c("#34C759", "#34C759")
        SWITCH_OFF = c("#39393D", "#E9E9EB")
        SHEET = c("#2C2C2E", "#FFFFFF")
    }
}

val Context.isNight: Boolean
    get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

fun Context.dp(v: Float) = v * resources.displayMetrics.density
fun Context.dpi(v: Float) = dp(v).toInt()

private val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

/** Zaokrąglone tło grupy. Obwódka tylko, gdy [rim] > 0 (domyślnie jej nie ma). */
class GlassDrawable(private val radius: Float, private val rim: Float, private val fillColor: Int = Tokens.GROUP_FILL) :
    Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = rim }
    private val r = RectF()

    override fun onBoundsChange(b: Rect) {
        stroke.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(Color.argb(184, 255, 255, 255), Color.argb(41, 255, 255, 255), Color.argb(112, 255, 255, 255)),
            null, Shader.TileMode.CLAMP,
        )
    }

    override fun draw(c: Canvas) {
        r.set(bounds)
        c.drawRoundRect(r, radius, radius, fill)
        if (rim <= 0f) return
        r.inset(rim / 2, rim / 2)
        c.drawRoundRect(r, radius, radius, stroke)
    }

    override fun getOutline(o: Outline) = o.setRoundRect(bounds, radius)
    override fun setAlpha(a: Int) { fill.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Grupa wierszy (inset grouped). Linie między wierszami rysuje sama grupa. */
class Group(ctx: Context, separatorInset: Float = 16f) : LinearLayout(ctx) {
    private val line = Paint().apply { color = Tokens.SEPARATOR }
    private val inset = ctx.dp(separatorInset)
    private val thin = maxOf(1f, ctx.dp(0.6f))

    init {
        orientation = VERTICAL
        background = GlassDrawable(ctx.dp(24f), 0f)
        clipToOutline = true
        setWillNotDraw(false)
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val shown = (0 until childCount).map { getChildAt(it) }.filter { it.visibility == VISIBLE }
        for (i in 0 until shown.size - 1) {
            val y = shown[i].bottom.toFloat()
            c.drawRect(inset, y - thin, width.toFloat(), y, line)
        }
    }
}

/** Przełącznik: 51×31 dp, zielony, gałka przesuwa się sprężyście. */
@SuppressLint("ViewConstructor")
class SwitchRow(ctx: Context, initial: Boolean, private val onChange: (Boolean) -> Unit) : View(ctx) {
    var checked = initial
        private set
    private var pos = if (initial) 1f else 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(ctx.dp(3f), 0f, ctx.dp(1.5f), Color.argb(70, 0, 0, 0))
    }
    private val r = RectF()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // cień gałki
        isClickable = true
        contentDescription = t(R.string.toggle)
        setOnClickListener { set(!checked, true) }
    }

    fun set(on: Boolean, fromUser: Boolean) {
        if (on == checked) return
        checked = on
        ValueAnimator.ofFloat(pos, if (on) 1f else 0f).apply {
            duration = 220
            interpolator = android.view.animation.OvershootInterpolator(1.1f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        if (fromUser) onChange(on)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dpi(51f), context.dpi(31f))

    override fun onDraw(c: Canvas) {
        val p = pos.coerceIn(0f, 1f)
        track.color = blend(Tokens.SWITCH_OFF, Tokens.SWITCH_ON, p)
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawRoundRect(r, height / 2f, height / 2f, track)
        val pad = context.dp(2f)
        val d = height - 2 * pad
        val x = pad + (width - 2 * pad - d) * pos
        c.drawCircle(x + d / 2, height / 2f, d / 2, knob)
    }
}

/** Suwak: tor, wypełnienie w kolorze akcentu i biała gałka. Wartość co [step]. */
@SuppressLint("ViewConstructor")
class SliderRow(
    ctx: Context, private val min: Int, private val max: Int, private val step: Int,
    initial: Int, private val onChange: (Int, Boolean) -> Unit,
) : View(ctx) {
    var value = initial
        private set
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(ctx.dp(3f), 0f, ctx.dp(1.5f), Color.argb(80, 0, 0, 0))
    }
    private val r = RectF()
    private val knobR = ctx.dp(14f)

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), context.dpi(34f))

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> Unit
            else -> return true
        }
        val f = ((e.x - knobR) / (width - 2 * knobR)).coerceIn(0f, 1f)
        val v = (min + Math.round(f * (max - min) / step) * step).coerceIn(min, max)
        if (v != value) {
            value = v
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            invalidate()
            onChange(v, false)
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) onChange(value, true)
        return true
    }

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val h = context.dp(4f)
        val f = (value - min).toFloat() / (max - min)
        val x = knobR + (width - 2 * knobR) * f
        r.set(knobR, cy - h / 2, width - knobR, cy + h / 2)
        paint.color = Tokens.SWITCH_OFF
        c.drawRoundRect(r, h, h, paint)
        r.right = x
        paint.color = Tokens.ACCENT
        c.drawRoundRect(r, h, h, paint)
        c.drawCircle(x, cy, knobR, knob)
    }
}

/** Strzałka › (albo ‹ przy powrocie). */
@SuppressLint("ViewConstructor")
class Chevron(ctx: Context, private val left: Boolean = false, private val color: Int = Tokens.CHEVRON) :
    View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dpi(if (left) 10f else 8f), context.dpi(if (left) 17f else 14f))

    override fun onDraw(c: Canvas) {
        p.color = color
        val s = p.strokeWidth / 2
        val tip = if (left) s else width - s
        val base = if (left) width - s else s
        c.drawLine(base, s, tip, height / 2f, p)
        c.drawLine(tip, height / 2f, base, height - s, p)
    }
}

/** Ptaszek ✓ przy wybranej opcji. */
private class Check(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2.4f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Tokens.ACCENT
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dpi(18f), context.dpi(18f))

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val path = android.graphics.Path()
        path.moveTo(w * 0.15f, w * 0.55f)
        path.lineTo(w * 0.40f, w * 0.80f)
        path.lineTo(w * 0.88f, w * 0.22f)
        c.drawPath(path, p)
    }
}

/**
 * Ekran ustawień: stały pasek na górze (powrót, tytuł na środku), pod nim
 * przewijana kolumna i arkusz potwierdzenia od dołu. Budowanie: [title] albo [backBar], potem
 * [group], a w grupie wiersze przez [Rows].
 */
class Screen(private val act: Activity) {
    val ctx: Context = act

    // Przed pierwszym widokiem: każdy bierze kolory przy tworzeniu. Zmiana motywu tworzy ekran od nowa.
    init { Tokens.use(act.isNight) }

    val root = FrameLayout(act)
    private val pages = Pager(act)
    private val scroll = ScrollView(act)
    private val column = LinearLayout(act)
    private var target = column             // tu trafiają kolejne elementy, patrz [into]
    private val bar = FrameLayout(act)
    private val barTitle = label("", 17f, Tokens.TEXT, medium)
    private val backButton = FrameLayout(act)
    private val doneButton = label(t(R.string.done), 16f, Tokens.TEXT, medium)
    private var onBack: (() -> Unit)? = null
    private var isRoot = false

    init {
        act.window.apply {
            statusBarColor = Color.TRANSPARENT
            navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 30) {
                setDecorFitsSystemWindows(false)
            } else {
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    // Od Androida 11 ciemne ikony pasków ustawia sam motyw.
                    if (Tokens.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
        // Pełne tło: nic nie prześwituje.
        root.setBackgroundColor(Tokens.BACKGROUND)
        column.orientation = LinearLayout.VERTICAL
        column.isFocusableInTouchMode = true   // żeby kursor nie wskakiwał sam w pierwsze pole
        val side = act.dpi(16f)
        column.setPadding(side, act.dpi(4f), side, act.dpi(24f))
        scroll.setBackgroundColor(Tokens.BACKGROUND)   // podstrona zakrywa listę, gdy po niej jedzie
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        // Treść miękko znika przy krawędziach, zamiast urywać się pod paskiem.
        scroll.isVerticalFadingEdgeEnabled = true
        scroll.setFadingEdgeLength(act.dpi(28f))
        scroll.addView(column)
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> if (isRoot) barTitle.alpha = titleAlpha(y) }
        pages.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        backButton.apply {
            background = GlassDrawable(ctx.dp(21f), 0f)
            contentDescription = t(R.string.back)
            setOnClickListener { onBack?.invoke() }
            addView(Chevron(ctx, left = true, color = Tokens.TEXT), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
                rightMargin = ctx.dpi(2f)
            })
        }
        doneButton.apply {
            background = GlassDrawable(ctx.dp(20f), 0f)
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), 0)
            setOnClickListener { act.finish() }
        }
        barTitle.maxLines = 1
        barTitle.ellipsize = TextUtils.TruncateAt.END
        val m = act.dpi(12f)
        // Tytuł z marginesem na przycisk powrotu, żeby nigdy na niego nie wchodził.
        bar.addView(barTitle, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { leftMargin = act.dpi(66f); rightMargin = act.dpi(66f) })
        bar.addView(backButton, FrameLayout.LayoutParams(act.dpi(42f), act.dpi(42f), Gravity.CENTER_VERTICAL).apply { leftMargin = m })
        bar.addView(doneButton, FrameLayout.LayoutParams(-2, act.dpi(40f), Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = m })

        val all = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        all.addView(bar, LinearLayout.LayoutParams(-1, act.dpi(56f)))
        all.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(all, FrameLayout.LayoutParams(-1, -1))
        root.setOnApplyWindowInsetsListener { _, ins ->
            var keyboard = 0
            val (left, top, right, bottom) = if (Build.VERSION.SDK_INT >= 30) {
                keyboard = ins.getInsets(WindowInsets.Type.ime()).bottom
                // Z wycięciem na aparat: w poziomie jest z boku.
                val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                intArrayOf(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
            }
            all.setPadding(left, top, right, keyboard)
            column.setPadding(side, act.dpi(4f), side, act.dpi(24f) + if (keyboard > 0) 0 else bottom)
            ins
        }
        act.setContentView(root)
    }

    /** Mały tytuł pojawia się dopiero, gdy duży odjedzie pod pasek. */
    private fun titleAlpha(y: Int) = ((y - ctx.dp(28f)) / ctx.dp(30f)).coerceIn(0f, 1f)

    fun clear() {
        target = column
        column.removeAllViews()
    }

    /** Pusty pojemnik w kolumnie, do przebudowy bez ruszania reszty (np. wyniki szukania). */
    fun container(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        target.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    fun into(box: LinearLayout, fill: () -> Unit) {
        box.removeAllViews()
        target = box
        try { fill() } finally { target = column }
    }

    // ---------- Przejścia między stronami ----------

    /** Strona „pod spodem”: jej obraz widać, gdy podstrona odjeżdża za palcem. */
    private class Below(val picture: Picture, val scrollY: Int)

    private val stack = ArrayDeque<Below>()
    private var swiped = false
    private var anim: ValueAnimator? = null

    /** Obraz strony, dający się przesuwać i przyciemniać. */
    private class Ghost(ctx: Context, private val picture: Picture) : View(ctx) {
        private val under = Paint().apply { color = Tokens.BACKGROUND }
        private val black = Paint().apply { color = Color.BLACK }
        var dim = 0f
            set(v) { field = v; invalidate() }

        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), under)
            c.drawPicture(picture)
            black.alpha = (dim * if (Tokens.dark) 90 else 30).toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), black)
        }
    }

    private var ghost: Ghost? = null

    private fun dropGhost() {
        ghost?.let { pages.removeView(it) }
        ghost = null
    }

    /** p = 0: widać listę, p = 1: podstrona na miejscu. Lista cofa się o 30% i ciemnieje. */
    private fun place(top: View, under: View, p: Float) {
        top.translationX = pages.width * (1 - p)
        under.translationX = -0.3f * pages.width * p
        (under as? Ghost)?.dim = p
    }

    private fun animate(from: Float, to: Float, ms: Long, step: (Float) -> Unit, end: () -> Unit) {
        anim?.end()
        anim = ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            interpolator = android.view.animation.DecelerateInterpolator(1.8f)
            addUpdateListener { step(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    anim = null   // end() na zakończonym animatorze puściłby go od nowa
                    end()
                }
            })
            start()
        }
    }

    private fun snapshot() = Picture().also { p ->
        scroll.draw(p.beginRecording(scroll.width, scroll.height).apply { translate(-scroll.scrollX.toFloat(), -scroll.scrollY.toFloat()) })
        p.endRecording()
    }

    /** Po ułożeniu nowej treści, ale jeszcze przed jej narysowaniem. */
    private fun afterLayout(action: () -> Unit) {
        scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                v.removeOnLayoutChangeListener(this)
                action()
            }
        })
    }

    /**
     * Zmiana strony: podstrona wjeżdża z prawej na listę, a przy powrocie z niej zjeżdża.
     * [fill] buduje treść. Powrót trafia w to samo miejsce listy. Animatory szanują „Usuń animacje”.
     */
    fun go(back: Boolean, fill: () -> Unit) {
        anim?.end()
        dropGhost()
        val ready = scroll.width > 0
        val old = if (ready) snapshot() else null
        val y = if (back) stack.removeLastOrNull()?.scrollY ?: 0 else 0
        if (!back && old != null) stack.addLast(Below(old, scroll.scrollY))
        val follow = swiped
        swiped = false
        fill()
        afterLayout {
            scroll.scrollTo(0, y)
            if (isRoot) barTitle.alpha = titleAlpha(scroll.scrollY)
        }
        scroll.translationX = 0f
        if (old == null || follow) return
        val g = Ghost(ctx, old).also { ghost = it }
        pages.addView(g, if (back) -1 else 0, FrameLayout.LayoutParams(-1, -1))
        val step = if (back) { p: Float -> place(g, scroll, p) } else { p: Float -> place(scroll, g, p) }
        step(if (back) 1f else 0f)
        animate(if (back) 1f else 0f, if (back) 0f else 1f, if (back) 300 else 340, step) {
            scroll.translationX = 0f
            dropGhost()
        }
    }

    /** Miejsce na strony. Przesunięcie w prawo po podstronie cofa ją za palcem (suwaki mają pierwszeństwo). */
    private inner class Pager(ctx: Context) : FrameLayout(ctx) {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var dragging = false
        private var speed: android.view.VelocityTracker? = null
        private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - downX
                    if (dx > slop && dx > Math.abs(e.y - downY) * 1.5f && e.pointerCount == 1 &&
                        onBack != null && stack.isNotEmpty() && anim?.isRunning != true
                    ) {
                        dragging = true
                        startX = e.x
                        speed = android.view.VelocityTracker.obtain()
                        dropGhost()
                        ghost = Ghost(context, stack.last().picture).also { addView(it, 0, LayoutParams(-1, -1)) }
                        ghost?.let { place(scroll, it, 1f) }
                        return true
                    }
                }
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val g = ghost
            if (!dragging || g == null) return super.onTouchEvent(e)
            speed?.addMovement(e)
            val p = 1f - ((e.x - startX) / width).coerceIn(0f, 1f)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> place(scroll, g, p)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    val v = speed?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                    speed?.recycle()
                    speed = null
                    val leave = e.actionMasked == MotionEvent.ACTION_UP && (v > context.dp(350f) || p < 0.6f)
                    animate(p, if (leave) 0f else 1f, 220, { place(scroll, g, it) }) {
                        scroll.translationX = 0f
                        if (leave) {
                            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            swiped = true
                            onBack?.invoke()
                        }
                        dropGhost()
                    }
                }
            }
            return true
        }
    }

    private fun space(h: Float) = target.addView(View(ctx), LinearLayout.LayoutParams(1, ctx.dpi(h)))

    private fun setBar(text: String, back: (() -> Unit)?) {
        val changed = barTitle.text.toString() != text || isRoot != (back == null)
        isRoot = back == null
        onBack = back
        barTitle.text = text
        backButton.visibility = if (isRoot) View.GONE else View.VISIBLE
        doneButton.visibility = if (isRoot) View.VISIBLE else View.GONE
        barTitle.animate().cancel()
        if (isRoot) { barTitle.alpha = titleAlpha(scroll.scrollY); return }
        if (!changed) return
        barTitle.alpha = 0f
        barTitle.animate().alpha(1f).setDuration(240).start()
    }

    /** Duży tytuł. Po przewinięciu zastępuje go mały na pasku. */
    fun title(text: String) {
        setBar(text, null)
        target.addView(label(text, 32f, Tokens.TEXT, bold).apply { setPadding(ctx.dpi(4f), 0, 0, ctx.dpi(12f)) })
    }

    /** Podstrona: okrągły przycisk ‹ i tytuł na środku paska. */
    fun backBar(title: String, onBack: () -> Unit) {
        setBar(title, onBack)
        space(8f)
    }

    /** Pole „Szukaj”. [onChange] dostaje każdą zmianę. */
    fun search(initial: String, onChange: (String) -> Unit): EditText {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassDrawable(ctx.dp(22f), 0f)
            setPadding(ctx.dpi(14f), 0, ctx.dpi(4f), 0)
        }
        val clear = FrameLayout(ctx).apply {
            contentDescription = t(R.string.clear)
            addView(IconView(ctx, Glyph.CLOSE, 13f, Tokens.SECONDARY), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            visibility = if (initial.isEmpty()) View.GONE else View.VISIBLE
        }
        val e = EditText(ctx).apply {
            hint = t(R.string.search)
            setHintTextColor(Tokens.SECONDARY)
            setTextColor(Tokens.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            includeFontPadding = false
            setPadding(ctx.dpi(8f), 0, 0, 0)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setText(initial)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable) {
                    clear.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
                    onChange(s.toString())
                }
            })
        }
        clear.setOnClickListener { e.text.clear() }
        row.addView(IconView(ctx, Glyph.SEARCH, 18f, Tokens.SECONDARY))
        row.addView(e, LinearLayout.LayoutParams(0, ctx.dpi(44f), 1f))
        row.addView(clear, LinearLayout.LayoutParams(ctx.dpi(40f), ctx.dpi(44f)))
        target.addView(row, LinearLayout.LayoutParams(-1, ctx.dpi(44f)))
        space(26f)
        return e
    }

    /** Karta wersji: ikona w kółku, nazwa, wersja i dopisek; [highlight] wyróżnia dopisek. */
    fun card(icon: Glyph, title: String, line1: String, line2: String, highlight: Boolean, onClick: () -> Unit) {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassDrawable(ctx.dp(26f), 0f)
            foreground = pressable(Tokens.TOUCH)
            clipToOutline = true
            setPadding(ctx.dpi(16f), ctx.dpi(14f), ctx.dpi(16f), ctx.dpi(14f))
            setOnClickListener { onClick() }
        }
        row.addView(FrameLayout(ctx).apply {
            background = GlassDrawable(ctx.dp(28f), 0f, Tokens.FILL)
            addView(IconView(ctx, icon, 30f, Tokens.TEXT), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, LinearLayout.LayoutParams(ctx.dpi(56f), ctx.dpi(56f)))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(14f), 0, ctx.dpi(8f), 0) }
        col.addView(label(title, 20f, Tokens.TEXT, medium))
        col.addView(label(line1, 13.5f, Tokens.SECONDARY).apply { setPadding(0, ctx.dpi(4f), 0, 0) })
        col.addView(label(line2, 13.5f, if (highlight) Tokens.ACCENT else Tokens.SECONDARY, if (highlight) medium else regular).apply {
            setPadding(0, ctx.dpi(3f), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (highlight) row.addView(label(t(R.string.update), 15f, Tokens.ON_ACCENT, medium).apply {
            background = GlassDrawable(ctx.dp(18f), 0f, Tokens.ACCENT)
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), 0)
        }, LinearLayout.LayoutParams(-2, ctx.dpi(36f)))
        else row.addView(Chevron(ctx))
        target.addView(row, LinearLayout.LayoutParams(-1, -2))
        space(26f)
    }

    fun group(header: String? = null, footer: String? = null, icons: Boolean = false, block: Rows.() -> Unit): Group {
        if (header != null) {
            target.addView(label(header.uppercase(), 12.5f, Tokens.HEADER).apply {
                letterSpacing = 0.03f
                setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), ctx.dpi(7f))
            })
        }
        val g = Group(ctx, if (icons) 60f else 16f)   // linie od tekstu: 16 + ikona 30 + odstęp 14
        Rows(ctx, g).block()
        target.addView(g)
        if (footer != null) {
            target.addView(label(footer, 12.5f, Tokens.HEADER).apply {
                setLineSpacing(0f, 1.15f)
                setPadding(ctx.dpi(16f), ctx.dpi(7f), ctx.dpi(16f), 0)
            })
        }
        space(26f)
        return g
    }

    /** Własny widok na całą szerokość, z takim samym odstępem jak grupy. */
    fun add(v: View) {
        target.addView(v, LinearLayout.LayoutParams(-1, -2))
        space(26f)
    }

    /** Główny przycisk strony na całą szerokość: niebieski ([primary]) albo szary. */
    fun button(text: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = label(text, 17f, if (primary) Tokens.ON_ACCENT else Tokens.TEXT, medium).apply {
            gravity = Gravity.CENTER
            background = GlassDrawable(ctx.dp(27f), 0f, if (primary) Tokens.ACCENT else Tokens.FILL)
            foreground = pressable(if (primary) Color.argb(40, 255, 255, 255) else Tokens.TOUCH)
            clipToOutline = true
            setOnClickListener { onClick() }
        }
        target.addView(b, LinearLayout.LayoutParams(-1, ctx.dpi(54f)))
        return b
    }

    /** Napis pod głównym przyciskiem. Zwraca pole do odświeżania. */
    fun status(text: String): TextView {
        val t = label(text, 13.5f, Tokens.SECONDARY).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
            setPadding(ctx.dpi(16f), ctx.dpi(10f), ctx.dpi(16f), 0)
        }
        target.addView(t, LinearLayout.LayoutParams(-1, -2))
        space(22f)
        return t
    }

    fun note(text: String) {
        target.addView(label(text, 12f, Tokens.HEADER).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
            setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), 0)
        })
    }

    /** Arkusz potwierdzenia od dołu. */
    fun confirm(title: String, message: String?, action: String, destructive: Boolean = true, cancel: Boolean = true, onConfirm: () -> Unit) {
        val overlay = FrameLayout(ctx).apply {
            setBackgroundColor(Color.argb(102, 0, 0, 0))
            isClickable = true
            alpha = 0f
        }
        fun close() = overlay.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(overlay) }.start()
        overlay.setOnClickListener { close() }
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpi(10f)
            setPadding(p, p, p, p + bottomInset())
            isClickable = true
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassDrawable(ctx.dp(24f), 0f, Tokens.SHEET)
            clipToOutline = true
            gravity = Gravity.CENTER_HORIZONTAL
        }
        top.addView(label(title, 13.5f, Tokens.ICON, medium).apply {
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(18f), ctx.dpi(14f), ctx.dpi(18f), if (message == null) ctx.dpi(14f) else ctx.dpi(2f))
        })
        if (message != null) top.addView(label(message, 12.5f, Tokens.SECONDARY).apply {
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(18f), 0, ctx.dpi(18f), ctx.dpi(14f))
        })
        top.addView(View(ctx).apply { setBackgroundColor(Tokens.SEPARATOR) }, LinearLayout.LayoutParams(-1, maxOf(1, ctx.dpi(0.6f))))
        top.addView(sheetButton(action, if (destructive) Tokens.DANGER else Tokens.ACCENT, false) { close(); onConfirm() })
        sheet.addView(top)
        if (cancel) {
            sheet.addView(View(ctx), LinearLayout.LayoutParams(1, ctx.dpi(8f)))
            sheet.addView(sheetButton(t(R.string.cancel), Tokens.ACCENT, true) { close() }.apply {
                background = GlassDrawable(ctx.dp(24f), 0f, Tokens.SHEET)
            })
        }
        overlay.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.animate().alpha(1f).setDuration(160).start()
        sheet.translationY = ctx.dp(300f)
        sheet.animate().translationY(0f).setDuration(220).start()
    }

    private fun bottomInset(): Int {
        val ins = root.rootWindowInsets ?: return 0
        // Z klawiaturą: arkusz ma być nad nią, nie pod nią.
        return if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.ime()).bottom
        else @Suppress("DEPRECATION") ins.systemWindowInsetBottom
    }

    private fun sheetButton(text: String, color: Int, boldText: Boolean, onClick: () -> Unit) =
        label(text, 18f, color, if (boldText) medium else regular).apply {
            gravity = Gravity.CENTER
            minHeight = ctx.dpi(56f)
            setOnClickListener { onClick() }
            background = pressable()
        }

    private fun label(text: String, size: Float, color: Int, tf: Typeface = regular) = label(ctx, text, size, color, tf)
}

internal fun label(ctx: Context, text: String, size: Float, color: Int, tf: Typeface = regular) = TextView(ctx).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    setTextColor(color)
    typeface = tf
    includeFontPadding = false
}

internal fun pressable(color: Int = Tokens.PRESSED): Drawable = android.graphics.drawable.StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(color))
    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
}

private fun blend(a: Int, b: Int, t: Float): Int {
    fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
    return Color.argb(
        ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)),
        ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)),
    )
}

/** Wiersze grupy. Każdy ma min. 50 dp, podświetlenie przy dotyku i wcięcia. */
class Rows(private val ctx: Context, private val g: Group) {

    private fun row(onClick: (() -> Unit)?): LinearLayout = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ctx.dpi(50f)
        setPadding(ctx.dpi(16f), ctx.dpi(7f), ctx.dpi(14f), ctx.dpi(7f))
        if (onClick != null) {
            background = pressable()
            setOnClickListener { onClick() }
        }
        g.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    private fun labels(parent: LinearLayout, text: String, subtitle: String?, color: Int = Tokens.TEXT) {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(ctx, text, 16f, color).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        if (!subtitle.isNullOrBlank()) col.addView(label(ctx, subtitle, 12.5f, Tokens.SECONDARY).apply {
            setPadding(0, ctx.dpi(3f), 0, 0)
            setLineSpacing(0f, 1.12f)
        })
        parent.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun value(parent: LinearLayout, text: String?, color: Int = Tokens.SECONDARY): TextView {
        val t = label(ctx, text.orEmpty(), 16f, color).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = ctx.dpi(170f)
            setPadding(ctx.dpi(10f), 0, 0, 0)
        }
        parent.addView(t)
        return t
    }

    /** Przejście dalej: nazwa, wartość szarym tekstem i ›. Zwraca pole wartości do odświeżania. */
    fun nav(text: String, value: String? = null, subtitle: String? = null, icon: Glyph? = null, onClick: () -> Unit): TextView {
        val r = row(onClick)
        if (icon != null) r.addView(FrameLayout(ctx).apply {
            addView(IconView(ctx, icon, 24f), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, LinearLayout.LayoutParams(ctx.dpi(30f), ctx.dpi(30f)).apply { rightMargin = ctx.dpi(14f) })
        labels(r, text, subtitle)
        val v = value(r, value)
        r.addView(Chevron(ctx), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ctx.dpi(10f) })
        return v
    }

    fun toggle(text: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit): SwitchRow {
        lateinit var sw: SwitchRow
        val r = row { sw.set(!sw.checked, true) }
        labels(r, text, subtitle)
        sw = SwitchRow(ctx, checked, onChange)
        r.addView(sw, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ctx.dpi(12f) })
        return sw
    }

    /** Akcja: niebieski tekst, a niszcząca czerwony. */
    fun action(text: String, danger: Boolean = false, subtitle: String? = null, onClick: () -> Unit) {
        labels(row(onClick), text, subtitle, if (danger) Tokens.DANGER else Tokens.ACCENT)
    }

    /** Pozycja, którą można usunąć: tekst i mały krzyżyk. */
    fun removable(text: String, subtitle: String?, onClick: () -> Unit) {
        val r = row(onClick)
        labels(r, text, subtitle)
        r.addView(IconView(ctx, Glyph.CLOSE, 13f, Tokens.SECONDARY), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ctx.dpi(12f) })
    }

    fun info(text: String, value: String): TextView {
        val r = row(null)
        labels(r, text, null)
        return value(r, value)
    }

    /** Punkt listy: cały tekst, bez ucinania. */
    fun bullet(text: String) {
        val r = row(null)
        r.gravity = Gravity.TOP
        r.setPadding(ctx.dpi(16f), ctx.dpi(12f), ctx.dpi(16f), ctx.dpi(12f))
        r.minimumHeight = 0
        r.addView(label(ctx, "•", 15f, Tokens.ACCENT).apply { setPadding(0, 0, ctx.dpi(10f), 0) })
        r.addView(label(ctx, text, 15f, Tokens.TEXT).apply { setLineSpacing(0f, 1.15f) }, LinearLayout.LayoutParams(0, -2, 1f))
    }

    fun check(text: String, selected: Boolean, onClick: () -> Unit) {
        val r = row(onClick)
        labels(r, text, null)
        if (selected) r.addView(Check(ctx))
    }

    fun slider(text: String, min: Int, max: Int, step: Int, initial: Int, format: (Int) -> String, onChange: (Int) -> Unit) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(16f), ctx.dpi(12f), ctx.dpi(16f), ctx.dpi(8f))
        }
        val top = LinearLayout(ctx)
        top.addView(label(ctx, text, 16f, Tokens.TEXT), LinearLayout.LayoutParams(0, -2, 1f))
        val v = label(ctx, format(initial), 16f, Tokens.SECONDARY)
        top.addView(v)
        box.addView(top)
        box.addView(SliderRow(ctx, min, max, step, initial) { x, _ -> v.text = format(x); onChange(x) }.apply {
            setPadding(0, ctx.dpi(6f), 0, 0)
        })
        g.addView(box, LinearLayout.LayoutParams(-1, -2))
    }

    fun field(hint: String, password: Boolean = false, multiLine: Boolean = false): EditText {
        val e = EditText(ctx).apply {
            this.hint = hint
            setHintTextColor(Tokens.PLACEHOLDER)
            setTextColor(Tokens.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            minHeight = ctx.dpi(50f)
            setPadding(ctx.dpi(16f), ctx.dpi(12f), ctx.dpi(14f), ctx.dpi(12f))
            inputType = when {
                password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                multiLine -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (Build.VERSION.SDK_INT >= 29) textCursorDrawable = GradientDrawable().apply {
                setColor(Tokens.ACCENT)
                setSize(ctx.dpi(2f), 1)
            }
        }
        g.addView(e, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        return e
    }
}
