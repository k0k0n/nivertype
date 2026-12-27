package app.nivert.keyboard.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.nivert.keyboard.R
import app.nivert.keyboard.t

// Przewodnik: te same ciemne kolory i karty co w Nivert, w obu motywach telefonu.

/** Stałe kolory przewodnika. */
object GuideColors {
    const val NIGHT = 0xFF0B1020.toInt()
    const val INK = -1
    const val MUTED = 0xFFCDD6EE.toInt()
    const val CYAN = 0xFF8BE9FF.toInt()
    const val CARD = 0x1AFFFFFF
    const val EDGE = 0x33FFFFFF
}

private val semibold: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private val heavy: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

private fun shape(ctx: Context, fill: Int, corner: Float, edge: Int = 0) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = ctx.dp(corner)
    if (edge != 0) setStroke(ctx.dpi(1f), edge)
}

/** Przycisk ugina się pod palcem. Zwraca false, więc kliknięcie działa dalej. */
@SuppressLint("ClickableViewAccessibility")
private fun View.springy() = setOnTouchListener { v, e ->
    val down = e.actionMasked == MotionEvent.ACTION_DOWN
    if (down || e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
        v.animate().scaleX(if (down) 0.96f else 1f).scaleY(if (down) 0.96f else 1f).setStartDelay(0).setDuration(120).start()
    }
    false
}

/** Wejście od dołu, kolejne elementy jeden po drugim. */
fun View.rise(order: Int) {
    alpha = 0f
    translationY = context.dp(16f)
    animate().alpha(1f).translationY(0f).setStartDelay(80L + 60L * order).setDuration(320)
        .setInterpolator(DecelerateInterpolator(1.6f)).start()
}

/** Tło: granat z dwiema poświatami, które wolno krążą. Przy oszczędzaniu baterii i bez animacji stoją. */
class SkyView(ctx: Context) : View(ctx) {
    private var at = 0f
    private var anim: ValueAnimator? = null
    private val base = Paint()
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG)
    private val violet = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        base.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF101736.toInt(), 0xFF070A16.toInt(), Shader.TileMode.CLAMP)
        blue.shader = RadialGradient(0f, 0f, w * 0.85f, 0x552E7BFF, 0x002E7BFF, Shader.TileMode.CLAMP)
        violet.shader = RadialGradient(0f, 0f, w * 0.95f, 0x4A7A4DFF, 0x007A4DFF, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawRect(0f, 0f, w, h, base)
        glow(c, blue, w * (0.22f + 0.16f * Math.cos(at.toDouble()).toFloat()), h * (0.16f + 0.06f * Math.sin(at.toDouble()).toFloat()), w * 0.85f)
        glow(c, violet, w * (0.80f + 0.14f * Math.sin(at.toDouble()).toFloat()), h * (0.72f + 0.08f * Math.cos(at.toDouble()).toFloat()), w * 0.95f)
    }

    private fun glow(c: Canvas, p: Paint, x: Float, y: Float, r: Float) {
        c.save()
        c.translate(x, y)
        c.drawCircle(0f, 0f, r, p)
        c.restore()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    fun move(on: Boolean) {
        if (!on) {
            anim?.cancel()
            anim = null
            return
        }
        val saving = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        if (anim != null || saving || !ValueAnimator.areAnimatorsEnabled()) return
        anim = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 16_000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }
}

/** Kreski postępu: świeżo dodana wypełnia się płynnie. */
class StepBar(ctx: Context) : View(ctx) {
    private var done = 0
    private var total = 1
    private var fill = 1f
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    fun set(step: Int, of: Int) {
        val forward = step > done
        done = step
        total = of
        contentDescription = t(R.string.guide_step_of, step, of)
        anim?.cancel()
        fill = 1f
        if (forward) anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { fill = it.animatedValue as Float; invalidate() }
            start()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dpi(4f))

    override fun onDraw(c: Canvas) {
        val gap = context.dp(5f)
        val part = (width - gap * (total - 1)) / total
        val h = height.toFloat()
        for (i in 0 until total) {
            val x = i * (part + gap)
            r.set(x, 0f, x + part, h)
            paint.color = GuideColors.EDGE
            c.drawRoundRect(r, h, h, paint)
            if (i >= done) continue
            r.right = x + part * (if (i == done - 1) fill else 1f)
            paint.color = GuideColors.INK
            c.drawRoundRect(r, h, h, paint)
        }
    }
}

/** Ptaszek w kółku: ten krok jest już zrobiony. */
fun guideTick(ctx: Context): View = FrameLayout(ctx).apply {
    background = shape(ctx, 0x338BE9FF, 16f)
    contentDescription = t(R.string.done)
    addView(IconView(ctx, Glyph.CHECK, 18f, GuideColors.CYAN), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
    layoutParams = LinearLayout.LayoutParams(ctx.dpi(32f), ctx.dpi(32f))
}

/** Mały biały przycisk w karcie. */
fun guidePill(ctx: Context, text: String, onClick: () -> Unit): TextView =
    label(ctx, text, 15f, GuideColors.NIGHT, semibold).apply {
        gravity = Gravity.CENTER
        background = shape(ctx, GuideColors.INK, 18f)
        setPadding(ctx.dpi(14f), 0, ctx.dpi(14f), 0)
        minimumHeight = ctx.dpi(36f)
        setOnClickListener { onClick() }
        springy()
        layoutParams = LinearLayout.LayoutParams(-2, ctx.dpi(36f))
    }

/** Karta: ikona, tytuł z opisem i ewentualnie coś po prawej. [on] obwodzi ją na błękitno. */
fun guideCard(ctx: Context, icon: Glyph, title: String, text: String, trailing: View? = null, on: Boolean = false, onClick: (() -> Unit)? = null): View =
    LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = shape(ctx, GuideColors.CARD, 22f, if (on) GuideColors.CYAN else GuideColors.EDGE)
        setPadding(ctx.dpi(16f), ctx.dpi(14f), ctx.dpi(14f), ctx.dpi(14f))
        addView(IconView(ctx, icon, 22f, GuideColors.INK))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(14f), 0, ctx.dpi(10f), 0) }
        col.addView(label(ctx, title, 17f, GuideColors.INK, semibold))
        col.addView(label(ctx, text, 15f, GuideColors.MUTED).apply {
            setPadding(0, ctx.dpi(3f), 0, 0)
            setLineSpacing(0f, 1.12f)
        })
        addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) addView(trailing)
        if (onClick != null) {
            addView(Chevron(ctx, color = GuideColors.MUTED))
            setOnClickListener { onClick() }
            springy()
        }
    }

/** Duży tytuł i zdanie pod nim. */
fun guideHead(ctx: Context, title: String, lead: String): View = LinearLayout(ctx).apply {
    orientation = LinearLayout.VERTICAL
    addView(label(ctx, title, 28f, GuideColors.INK, heavy).apply { isAccessibilityHeading = true })
    addView(label(ctx, lead, 17f, GuideColors.MUTED).apply {
        setPadding(0, ctx.dpi(8f), 0, 0)
        setLineSpacing(0f, 1.2f)
    })
}

/** Dopisek ze znaczkiem „i”. */
fun guideNote(ctx: Context, text: String): View = LinearLayout(ctx).apply {
    addView(IconView(ctx, Glyph.INFO, 18f, 0xFF9FC3FF.toInt()))
    addView(label(ctx, text, 15f, GuideColors.MUTED).apply {
        setPadding(ctx.dpi(10f), 0, 0, 0)
        setLineSpacing(0f, 1.15f)
    }, LinearLayout.LayoutParams(0, -2, 1f))
}

/** Ikona aplikacji, która wskakuje sprężyście; obok nazwa, jeśli jest. */
fun guideLogo(ctx: Context, name: String?): View = LinearLayout(ctx).apply {
    gravity = Gravity.CENTER_VERTICAL
    val icon = LogoView(ctx)
    addView(icon, LinearLayout.LayoutParams(ctx.dpi(72f), ctx.dpi(72f)))
    if (name != null) addView(label(ctx, name, 24f, GuideColors.INK, heavy).apply { setPadding(ctx.dpi(14f), 0, 0, 0) })
    icon.scaleX = 0.4f
    icon.scaleY = 0.4f
    icon.animate().scaleX(1f).scaleY(1f).setStartDelay(120).setDuration(520)
        .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
}

/** Ikona aplikacji złożona z jej warstw, jako zaokrąglony kwadrat (bez maski producenta telefonu). */
private class LogoView(ctx: Context) : View(ctx) {
    private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.icon_bg) }
    private val front = ctx.getDrawable(R.drawable.ic_fg)!!
    private val r = RectF()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawRoundRect(r, context.dp(17f), context.dp(17f), back)
        // Warstwy ikony są o połowę większe niż to, co z nich widać.
        front.setBounds(-width / 4, -height / 4, width + width / 4, height + height / 4)
        front.draw(c)
    }
}

/** Główny przycisk na dole: biały, na całą szerokość. */
fun guideButton(ctx: Context): TextView = label(ctx, "", 18f, GuideColors.NIGHT, heavy).apply {
    gravity = Gravity.CENTER
    background = shape(ctx, GuideColors.INK, 16f)
    isClickable = true
    springy()
}

/** Napis-przycisk („Wstecz”, „Nie teraz”). */
fun guideLink(ctx: Context, color: Int = GuideColors.MUTED): TextView = label(ctx, "", 16f, color, semibold).apply {
    gravity = Gravity.CENTER
    minHeight = ctx.dpi(48f)
    setPadding(ctx.dpi(6f), 0, ctx.dpi(6f), 0)
    isClickable = true
}

/** Pole do wypróbowania na ciemnym tle. */
fun guideField(ctx: Context, hint: String): android.widget.EditText = android.widget.EditText(ctx).apply {
    this.hint = hint
    setHintTextColor(0x80CDD6EE.toInt())
    setTextColor(GuideColors.INK)
    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
    background = shape(ctx, 0x52000000, 16f, GuideColors.EDGE)
    minHeight = ctx.dpi(56f)
    setPadding(ctx.dpi(16f), ctx.dpi(12f), ctx.dpi(16f), ctx.dpi(12f))
    inputType = android.text.InputType.TYPE_CLASS_TEXT
    // Próbne słowa nie mają trafić do nauczonych.
    imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
}
