package app.nivert.keyboard.ota

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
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
import app.nivert.keyboard.uiLanguage
import kotlin.math.PI
import kotlin.math.sin

internal fun megabytes(bytes: Long) = "%.1f MB".format(java.util.Locale(uiLanguage), bytes / 1_048_576.0)

/** Co mówi karta na danym etapie. Osobno od widoków, żeby dało się to sprawdzić testem. */
internal class UpdateWords(s: UpdateState, installed: String) {
    private val name = s.update?.let { "Nivertype ${it.version}" }
    private val size = s.update?.asset?.size ?: 0
    private val version = t(R.string.version, installed)
    val title = when (s.stage) {
        Stage.IDLE -> "Nivertype"
        Stage.CHECKING -> t(R.string.looking_for_updates)
        Stage.DOWNLOADING -> t(R.string.downloading, (s.progress * 100).toInt())
        Stage.INSTALLING -> t(R.string.installing)
        Stage.LATEST -> t(R.string.you_have_the_latest_version)
        Stage.ERROR -> t(R.string.it_didnt_work)
        Stage.AVAILABLE, Stage.READY -> name ?: t(R.string.new_nivertype_version_2)
    }
    val subtitle = when (s.stage) {
        Stage.AVAILABLE -> if (size > 0) t(R.string.new_version, megabytes(size)) else version
        Stage.READY -> t(R.string.downloaded_ready_to_install)
        Stage.DOWNLOADING -> t(R.string.of, megabytes((size * s.progress).toLong()), megabytes(size))
        Stage.INSTALLING -> t(R.string.the_keyboard_will_be_right)
        Stage.ERROR -> name ?: version
        else -> version
    }
    val button = when (s.stage) {
        Stage.IDLE, Stage.LATEST -> t(R.string.check_for_updates)
        Stage.AVAILABLE -> t(R.string.update)
        Stage.READY -> t(R.string.install)
        Stage.DOWNLOADING -> t(R.string.cancel)
        Stage.ERROR -> t(R.string.retry)
        Stage.CHECKING, Stage.INSTALLING -> null
    }
}

/** Karta na ekranie aktualizacji: stan, postęp i jedyny przycisk. Pobieranie wypełnia ją światłem. */
@SuppressLint("ViewConstructor")
internal class UpdateCard(ctx: Context, private val installed: String, onButton: (Stage) -> Unit) : FrameLayout(ctx) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val light = LightView(ctx, ctx.dp(CORNER))
    private val title = label(ctx, "", 17f, Tokens.TEXT, medium)
    private val subtitle = label(ctx, "", 13f, Tokens.SECONDARY).apply { setPadding(0, ctx.dpi(3f), 0, 0) }
    private val note = label(ctx, "", 14f, Tokens.TEXT).apply { setLineSpacing(0f, 1.15f); setPadding(ctx.dpi(2f), ctx.dpi(10f), ctx.dpi(2f), 0) }
    private val button = label(ctx, "", 16f, Tokens.ON_ACCENT, medium).apply {
        gravity = Gravity.CENTER
        foreground = pressable(Tokens.TOUCH)
        clipToOutline = true
    }
    private var stage = Stage.IDLE

    init {
        background = GlassDrawable(ctx.dp(CORNER), 0f)
        clipToOutline = true
        val names = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
        }
        val top = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(MarkView(ctx), LinearLayout.LayoutParams(ctx.dpi(46f), ctx.dpi(46f)))
            addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ctx.dpi(12f) })
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(14f), ctx.dpi(14f), ctx.dpi(14f), ctx.dpi(14f))
            addView(top)
            addView(note)
            addView(button, LinearLayout.LayoutParams(-1, ctx.dpi(48f)).apply { topMargin = ctx.dpi(12f) })
        }
        addView(light, LayoutParams(-1, -1))
        addView(column, LayoutParams(-1, -2))
        button.setOnClickListener { onButton(stage) }
    }

    fun show(s: UpdateState) {
        val words = UpdateWords(s, installed)
        stage = s.stage
        title.text = words.title
        subtitle.text = words.subtitle
        note.text = s.note
        note.visibility = if (s.note.isEmpty()) GONE else VISIBLE
        light.fill(
            when (s.stage) {
                Stage.DOWNLOADING -> s.progress.coerceAtLeast(0.02f)
                Stage.INSTALLING -> 1f
                else -> 0f
            },
        )
        button.text = words.button.orEmpty()
        button.visibility = if (words.button == null) GONE else VISIBLE
        // Niebieski przycisk ginąłby w świetle.
        val quiet = s.stage == Stage.DOWNLOADING
        // Szary podpis na świetle byłby za blady.
        subtitle.setTextColor(if (quiet || s.stage == Stage.INSTALLING) Tokens.TEXT else Tokens.SECONDARY)
        button.setTextColor(if (quiet) Tokens.TEXT else Tokens.ON_ACCENT)
        button.background = GlassDrawable(context.dp(24f), 0f, if (quiet) veil() else Tokens.ACCENT)
    }

    /** Półprzezroczysty odcień: widać przez niego światło. */
    private fun veil() = if (Tokens.dark) Color.argb(46, 255, 255, 255) else Color.argb(22, 0, 0, 0)

    private companion object {
        const val CORNER = 22f
    }
}

/** Znak Nivertype: trzy klawisze i spacja. [play] wciska je po kolei, jakby ktoś coś napisał. */
@SuppressLint("ViewConstructor")
internal class MarkView(ctx: Context) : View(ctx) {
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x2F, 0x6F, 0xED) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var at = 1f
    private var run: ValueAnimator? = null

    fun play() {
        run?.cancel()
        run = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1050
            interpolator = LinearInterpolator()
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val s = width / 100f
        c.drawCircle(width / 2f, height / 2f, width / 2f, blue)
        key(c, s, 32f, 40f, 11f, 0.00f)
        key(c, s, 50f, 40f, 11f, 0.17f)
        key(c, s, 68f, 40f, 11f, 0.34f)
        key(c, s, 50f, 60f, 47f, 0.54f)
    }

    private fun key(c: Canvas, s: Float, x: Float, y: Float, wide: Float, from: Float) {
        val p = ((at - from) / 0.42f).coerceIn(0f, 1f)
        val down = sin(p * PI).toFloat()
        val k = 1f - 0.3f * down
        white.alpha = (255 * (1f - 0.35f * down)).toInt()
        val w = wide * k / 2
        val h = 12f * k / 2
        c.drawRoundRect((x - w) * s, (y - h) * s, (x + w) * s, (y + h) * s, 3.2f * s, 3.2f * s, white)
    }

    override fun onDetachedFromWindow() {
        run?.cancel()
        super.onDetachedFromWindow()
    }
}
