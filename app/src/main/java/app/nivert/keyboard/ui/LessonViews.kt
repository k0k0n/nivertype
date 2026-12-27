package app.nivert.keyboard.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.nivert.keyboard.LessonPicture

/** Karta z jednym poleceniem: rysunek ruchu palca, tytuł i co zrobić. */
class LessonCard(ctx: Context) : LinearLayout(ctx) {
    private val picture = MoveView(ctx)
    private val tick = IconView(ctx, Glyph.CHECK, 40f, GuideColors.CYAN)
    private val title: TextView = label(ctx, "", 21f, GuideColors.INK, Typeface.create("sans-serif", Typeface.BOLD))
    private val text: TextView = label(ctx, "", 17f, GuideColors.INK).apply {
        setPadding(0, ctx.dpi(4f), 0, 0)
        setLineSpacing(0f, 1.15f)
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF101736.toInt())
            cornerRadius = ctx.dp(24f)
            setStroke(ctx.dpi(2f), GuideColors.CYAN)
        }
        setPadding(ctx.dpi(16f), ctx.dpi(16f), ctx.dpi(16f), ctx.dpi(16f))
        // Nowe polecenie czyta też czytnik ekranu.
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        val side = FrameLayout(ctx).apply {
            addView(picture, FrameLayout.LayoutParams(-1, -1))
            addView(tick, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        val column = LinearLayout(ctx).apply {
            orientation = VERTICAL
            addView(title)
            addView(text)
        }
        addView(side, LayoutParams(ctx.dpi(56f), ctx.dpi(56f)))
        addView(column, LayoutParams(0, -2, 1f).apply { marginStart = ctx.dpi(14f) })
    }

    fun task(head: String, what: String, move: LessonPicture) {
        picture.move = move
        fill(head, what, false)
    }

    fun done(head: String, what: String?) = fill(head, what, true)

    private fun fill(head: String, what: String?, ok: Boolean) {
        picture.visibility = if (ok) View.GONE else View.VISIBLE
        tick.visibility = if (ok) View.VISIBLE else View.GONE
        // Bez zmiany nic nie ustawiamy, żeby czytnik nie powtarzał polecenia przy każdej literze.
        if (title.text.toString() != head) title.text = head
        if (text.text.toString() != what.orEmpty()) text.text = what.orEmpty()
        text.visibility = if (what == null) View.GONE else View.VISIBLE
    }
}

/** Palec stuka, trzyma (obręcz się wypełnia) albo jedzie. Bez animacji w systemie rysunek stoi. */
private class MoveView(ctx: Context) : View(ctx) {
    var move = LessonPicture.TAP
        set(v) { if (field != v) { field = v; invalidate() } }

    private var at = 0.7f
    private var anim: ValueAnimator? = null
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(3f)
        strokeCap = Paint.Cap.ROUND
        color = GuideColors.CYAN
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GuideColors.INK }
    private val box = RectF()

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        anim?.cancel()
        anim = null
        if (!isVisible || !ValueAnimator.areAnimatorsEnabled()) return
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_400
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val finger = context.dp(10f)
        val ring = minOf(x, y) - context.dp(3f)
        when (move) {
            LessonPicture.TAP -> {
                line.alpha = (255 * (1 - at)).toInt()
                c.drawCircle(x, y, finger + (ring - finger) * at, line)
                c.drawCircle(x, y, finger, dot)
            }
            LessonPicture.HOLD -> {
                line.alpha = 64
                c.drawCircle(x, y, ring, line)
                line.alpha = 255
                box.set(x - ring, y - ring, x + ring, y + ring)
                c.drawArc(box, -90f, 360f * at, false, line)
                c.drawCircle(x, y, finger, dot)
            }
            LessonPicture.SLIDE -> {
                val from = finger
                val to = width - finger
                val now = from + (to - from) * at
                line.alpha = 90
                c.drawLine(from, y, to, y, line)
                line.alpha = 255
                c.drawLine(from, y, now, y, line)
                c.drawCircle(now, y, finger, dot)
            }
        }
    }
}
