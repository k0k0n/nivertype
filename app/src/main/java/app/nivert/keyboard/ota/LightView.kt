package app.nivert.keyboard.ota

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.animation.PathInterpolator
import app.nivert.keyboard.ui.Tokens
import app.nivert.keyboard.ui.dp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Kolory światła, te same co w launcherze Nivert. */
internal object Glow {
    /** Przy samych bokach karty krawędź gaśnie, żeby nie zaczynała się ani nie kończyła nagle. */
    fun atSides(edge: Float, wide: Float): Float = minOf(edge, wide - edge).div(SOFT_SIDE).coerceIn(0f, 1f)

    /** Kolor przygaszony pod białe napisy albo rozjaśniony pod ciemne. */
    fun tint(color: Int, darkInk: Boolean): Int {
        var c = spread(color, 1.35f, 1f)
        repeat(16) {
            val l = Color.luminance(c)
            if (darkInk && l < 0.42f) c = mix(c, Color.WHITE, 0.14f)
            if (!darkInk && l > 0.26f) c = mix(c, Color.BLACK, 0.08f)
        }
        return c
    }

    /** Kolor krawędzi na jasnym szkle, bo biel by tam zniknęła. */
    fun deep(tint: Int): Int = spread(tint, 2.4f, 0.84f)

    fun mix(a: Int, b: Int, t: Float): Int {
        fun part(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.rgb(part(Color.red(a), Color.red(b)), part(Color.green(a), Color.green(b)), part(Color.blue(a), Color.blue(b)))
    }

    /** Żywszy kolor: oddala składowe od najjaśniejszej. */
    private fun spread(c: Int, by: Float, dim: Float): Int {
        val top = maxOf(Color.red(c), Color.green(c), Color.blue(c))
        fun part(v: Int) = ((top - (top - v) * by) * dim).toInt().coerceIn(0, 255)
        return Color.rgb(part(Color.red(c)), part(Color.green(c)), part(Color.blue(c)))
    }

    private const val SOFT_SIDE = 7f
}

/**
 * Światło w szkle karty. Idzie od lewej do prawej razem z pobieraniem, a co 2 sekundy przebiega przez nie błysk.
 * Rysuje się tylko w ruchu: między błyskami, w tle i po skończonej pracy nic się nie dzieje.
 */
@SuppressLint("ViewConstructor")
internal class LightView(ctx: Context, private val corner: Float) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val one = ctx.dp(1f)
    private val darkInk = !Tokens.dark
    private val tint = Glow.tint(BLUE, darkInk)
    private val bright = Glow.mix(tint, Color.WHITE, if (darkInk) 0.35f else 0.62f)
    private val core = if (darkInk) Glow.deep(tint) else Color.WHITE

    /** Jaka część karty świeci. */
    private var level = 0f
    /** Gdzie jest błysk: od 0 do 1. Na obu końcach go nie widać. */
    private var sweep = 1f
    private var goal = 0f
    private var seen = false
    private var move: ValueAnimator? = null
    private var flash: ValueAnimator? = null
    private val again = Runnable { flash() }

    /** 0 = nic się nie dzieje, 1 = świeci cała karta. */
    fun fill(to: Float) {
        if (to == goal) return
        val new = goal == 0f
        goal = to
        move?.cancel()
        if (to == 0f) {
            // Przerwane albo skończone: światło gaśnie w miejscu.
            rest()
            animate().alpha(0f).setDuration(OFF_MS).withEndAction { level = 0f }.start()
            return
        }
        if (new) {
            animate().cancel()
            alpha = 1f
            level = 0f
        }
        move = run(level, to, MOVE_MS, SLOW_OUT) { level = it }
        if (new) wake()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        seen = isVisible
        if (isVisible) wake() else rest()
    }

    private fun wake() {
        rest()
        if (seen && goal > 0f) flash()
    }

    private fun rest() {
        removeCallbacks(again)
        flash?.cancel()
        sweep = 1f
    }

    private fun flash() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        flash = run(0f, 1f, FLASH_MS, SLOW_BOTH) { sweep = it }.apply {
            addListener(object : AnimatorListenerAdapter() {
                private var stopped = false
                override fun onAnimationCancel(a: Animator) { stopped = true }
                override fun onAnimationEnd(a: Animator) { if (!stopped) postDelayed(again, WAIT_MS) }
            })
        }
    }

    private fun run(from: Float, to: Float, ms: Long, way: TimeInterpolator, set: (Float) -> Unit) =
        ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            interpolator = way
            addUpdateListener { set(it.animatedValue as Float); invalidate() }
            start()
        }

    override fun onDraw(c: Canvas) {
        val wide = width.toFloat()
        val high = height.toFloat()
        val edge = wide * level
        if (edge <= 0f || high <= 0f) return
        val sides = Glow.atSides(edge / one, wide / one)
        // Im bliżej krawędzi, tym więcej światła zebrało się w szkle.
        across(0f, edge, 0f to tone(tint, 0.34f), 0.55f to tone(tint, 0.50f), 1f to tone(tint, 0.70f))
        c.drawRect(0f, 0f, edge, high, paint)
        // Reszta karty dostaje tylko poświatę zza krawędzi.
        val spill = 54 * one
        val out = 0.42f * sides
        across(edge, edge + spill, 0f to tone(tint, out), 0.40f to tone(tint, out * 0.36f), 1f to tone(tint, 0f))
        c.drawRect(edge, 0f, edge + spill, high, paint)

        c.save()
        c.clipRect(0f, 0f, edge, high)
        // Podświetlone szkło świeci na brzegach.
        val rim = 1.6f * one
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rim
        across(0f, edge, 0f to tone(bright, 0.10f), 1f to tone(bright, 0.85f))
        c.drawRoundRect(rim / 2, rim / 2, wide - rim / 2, high - rim / 2, corner - rim / 2, corner - rim / 2, paint)
        paint.style = Paint.Style.FILL
        if (sweep > 0f && sweep < 1f) {
            // Błysk wychodzi zza lewego boku, lekko pochylony, i gaśnie, dochodząc do krawędzi.
            val long = 110 * one
            val at = -long + (edge + long) * sweep
            val shine = 0.62f * (1f - sweep.pow(3))
            paint.shader = LinearGradient(
                at - long / 2, high / 2, at + long / 2, high * 0.28f,
                intArrayOf(tone(Color.WHITE, 0f), tone(Color.WHITE, shine), tone(Color.WHITE, 0f)), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, edge, high, paint)
        }
        c.restore()

        // Krawędź: miękki blask i cienka linia. Gdy dobiegnie do niej błysk, na chwilę rozbłyska.
        val hit = sin(((sweep - 0.62f) / 0.38f).coerceIn(0f, 1f) * PI.toFloat())
        val halo = (11f + 15f * hit) * one
        across(edge - halo, edge + halo, 0f to tone(bright, 0f), 0.5f to tone(bright, (0.42f + 0.34f * hit) * sides), 1f to tone(bright, 0f))
        c.drawRect(edge - halo, 0f, edge + halo, high, paint)
        val white = 0.95f * sides
        val ends = tone(core, white * 0.25f)
        paint.shader = LinearGradient(0f, 0f, 0f, high, intArrayOf(ends, tone(core, white), ends), null, Shader.TileMode.CLAMP)
        c.drawRect(edge - one, 0f, edge + one, high, paint)
    }

    private fun across(from: Float, to: Float, vararg stops: Pair<Float, Int>) {
        paint.shader = LinearGradient(from, 0f, to, 0f, IntArray(stops.size) { stops[it].second }, FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)
    }

    private fun tone(c: Int, alpha: Float) = (c and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)

    override fun onDetachedFromWindow() {
        move?.cancel()
        rest()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val BLUE = 0xFF35AEFF.toInt()
        const val MOVE_MS = 700L
        const val OFF_MS = 250L
        /** Razem 2 sekundy. */
        const val FLASH_MS = 1100L
        const val WAIT_MS = 900L
        val SLOW_OUT = PathInterpolator(0f, 0f, 0.2f, 1f)
        val SLOW_BOTH = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    }
}
