package app.nivert.keyboard.ota

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.animation.ValueAnimator
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.nivert.keyboard.ui.GlassDrawable
import app.nivert.keyboard.ui.Glyph
import app.nivert.keyboard.ui.IconView
import app.nivert.keyboard.ui.Tokens
import app.nivert.keyboard.ui.dp
import app.nivert.keyboard.ui.dpi
import app.nivert.keyboard.ui.label
import app.nivert.keyboard.ui.pressable
import kotlin.math.PI
import kotlin.math.sin

internal fun megabytes(bytes: Long) = "%.1f MB".format(java.util.Locale("pl"), bytes / 1_048_576.0)

/** Co mówi okno na danym etapie. Osobno od widoków, żeby dało się to sprawdzić testem. */
internal class WindowWords(s: UpdateState, installed: String) {
    val title = when (s.stage) {
        Stage.CHECKING, Stage.IDLE -> "Szukam aktualizacji"
        Stage.DOWNLOADING -> "Pobieram aktualizację"
        Stage.INSTALLING -> "Instaluję aktualizację"
        Stage.LATEST -> "Masz najnowszą wersję"
        Stage.ERROR -> "Coś poszło nie tak"
        Stage.AVAILABLE, Stage.READY -> "Dostępna aktualizacja"
    }
    val subtitle = s.update?.let { "Wersja ${it.version} • ${megabytes(it.asset.size)}" } ?: "Wersja $installed"

    /** Lewy (szary) i prawy (główny) przycisk. */
    val left = when (s.stage) {
        Stage.AVAILABLE, Stage.READY -> "GitHub"
        Stage.DOWNLOADING -> "Anuluj"
        else -> "Zamknij"
    }
    val right = when (s.stage) {
        Stage.AVAILABLE -> "Pobierz i zainstaluj"
        Stage.READY -> "Zainstaluj"
        Stage.DOWNLOADING -> "Pobierz w tle"
        Stage.ERROR -> "Spróbuj ponownie"
        else -> null
    }
}

/** Cała aktualizacja w jednym oknie: co się zmieniło, pobieranie i instalacja. */
@SuppressLint("ViewConstructor")
internal class UpdateWindow(
    ctx: Context, private val installed: String,
    /** null = powiadomienia już działają albo propozycja już była. */
    private val askNotify: (() -> Unit)?,
    private val onPage: () -> Unit, private val onClose: () -> Unit,
) : FrameLayout(ctx) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val water = WaterView(ctx)
    private val title = label(ctx, "", 20f, Tokens.TEXT, medium)
    private val subtitle = label(ctx, "", 13.5f, Tokens.SECONDARY).apply { setPadding(0, ctx.dpi(4f), 0, 0) }
    private val middle = FrameLayout(ctx)
    private val note = label(ctx, "", 13f, Tokens.SECONDARY).apply { gravity = Gravity.CENTER; setPadding(0, ctx.dpi(10f), 0, 0) }
    private val notifyRow = LinearLayout(ctx).apply { setPadding(0, ctx.dpi(12f), 0, 0) }
    private val buttons = LinearLayout(ctx)
    private var shown: Stage? = null
    private var percent: TextView? = null
    private var amount: TextView? = null

    init {
        setBackgroundColor(Color.argb(if (Tokens.dark) 150 else 102, 0, 0, 0))
        setOnClickListener { onClose() }
        // Woda na całą kartę, ale to treść decyduje, jak duża jest karta.
        val card = object : FrameLayout(ctx) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                water.layout(0, 0, r - l, b - t)
            }
        }.apply {
            background = GlassDrawable(ctx.dp(30f), 0f, if (Tokens.dark) Tokens.GROUP_FILL else Tokens.SHEET)
            clipToOutline = true
            isClickable = true
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpi(20f)
            setPadding(p, p, p, p)
        }
        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(FrameLayout(ctx).apply {
            contentDescription = "Zamknij okno"
            background = GlassDrawable(ctx.dp(17f), 0f, veil())
            addView(IconView(ctx, Glyph.CLOSE, 12f, Tokens.TEXT), LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { onClose() }
        }, LinearLayout.LayoutParams(ctx.dpi(34f), ctx.dpi(34f)))
        column.addView(head)
        // Stała wysokość środka: okno nie skacze, gdy listę zmian zastępuje woda. Na niskim ekranie środek się ścieśnia.
        column.addView(middle, LinearLayout.LayoutParams(-1, ctx.dpi(300f), 1f).apply { topMargin = ctx.dpi(14f) })
        column.addView(note)
        column.addView(notifyRow)
        column.addView(buttons, LinearLayout.LayoutParams(-1, ctx.dpi(48f)).apply { topMargin = ctx.dpi(14f) })
        card.addView(water, LayoutParams(0, 0))
        card.addView(column, LayoutParams(-1, -2))
        addView(card, LayoutParams(-1, -2, Gravity.CENTER))
        val m = ctx.dpi(18f)
        setPadding(m, m, m, m)
        askNotify?.let { ask -> notifyRow.addView(wide("Włącz powiadomienia o aktualizacjach", false) { notifyRow.visibility = GONE; ask() }, LinearLayout.LayoutParams(-1, ctx.dpi(44f))) }
            ?: run { notifyRow.visibility = GONE }
        show(Updates.state)
    }

    /** Na telefonie o dużym ekranie karta nie rozlewa się na całą szerokość. */
    override fun onMeasure(w: Int, h: Int) {
        val side = maxOf(context.dpi(18f), (MeasureSpec.getSize(w) - context.dpi(420f)) / 2)
        if (paddingLeft != side) setPadding(side, paddingTop, side, paddingBottom)
        super.onMeasure(w, h)
    }

    /** Półprzezroczysty odcień: widać przez niego wodę. */
    private fun veil() = if (Tokens.dark) Color.argb(36, 255, 255, 255) else Color.argb(18, 0, 0, 0)

    fun show(s: UpdateState) {
        val words = WindowWords(s, installed)
        title.text = words.title
        subtitle.text = words.subtitle
        note.text = if (s.stage == Stage.READY) s.note else ""
        note.visibility = if (note.text.isEmpty()) GONE else VISIBLE
        water.fill(
            when (s.stage) {
                Stage.CHECKING, Stage.IDLE -> 0.12f
                Stage.DOWNLOADING -> s.progress.coerceAtLeast(0.06f)
                Stage.INSTALLING -> 1f
                else -> 0f
            },
        )
        if (shown != s.stage) {
            shown = s.stage
            fillMiddle(s)
            fillButtons(words, s.stage)
        }
        percent?.text = "${(s.progress * 100).toInt()}%"
        val size = s.update?.asset?.size ?: 0
        amount?.text = "${megabytes((size * s.progress).toLong())} z ${megabytes(size)}"
    }

    private fun fillMiddle(s: UpdateState) {
        middle.removeAllViews()
        percent = null
        amount = null
        fun center(text: String) = middle.addView(
            label(context, text, 15f, Tokens.TEXT, medium).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) },
            LayoutParams(-1, -2, Gravity.CENTER),
        )
        when (s.stage) {
            Stage.DOWNLOADING -> middle.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(label(context, "", 64f, Tokens.TEXT, Typeface.create("sans-serif-light", Typeface.NORMAL)).also { percent = it })
                addView(label(context, "", 15f, Tokens.TEXT, medium).apply { setPadding(0, context.dpi(8f), 0, 0) }.also { amount = it })
            }, LayoutParams(-2, -2, Gravity.CENTER))
            Stage.INSTALLING -> center("Klawiatura zniknie na chwilę\ni wróci już zaktualizowana")
            Stage.ERROR -> center(s.note)
            Stage.LATEST -> center("Nic nowego do pobrania")
            Stage.CHECKING, Stage.IDLE -> center("To potrwa chwilę")
            Stage.AVAILABLE, Stage.READY -> s.update?.let { changes(it) }
        }
    }

    private fun changes(u: Ota.Update) {
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun block(head: String, items: List<String>) = list.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassDrawable(context.dp(18f), 0f, veil())
            setPadding(context.dpi(14f), context.dpi(13f), context.dpi(14f), context.dpi(5f))
            addView(label(context, head, 12f, Tokens.ACCENT, medium).apply { setPadding(0, 0, 0, context.dpi(8f)) })
            for (i in items) addView(LinearLayout(context).apply {
                addView(label(context, "•", 14.5f, Tokens.ACCENT).apply { setPadding(0, 0, context.dpi(9f), 0) })
                addView(label(context, i, 14.5f, Tokens.TEXT).apply { setLineSpacing(0f, 1.15f) }, LinearLayout.LayoutParams(0, -2, 1f))
                setPadding(0, 0, 0, context.dpi(9f))
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dpi(10f) })
        val latest = u.changes.firstOrNull { it.code == u.asset.code }
        if (latest == null || latest.items.isEmpty()) block("Co nowego", listOf("To wydanie nie ma listy zmian."))
        else block("Co nowego", latest.items)
        // Pominięte po drodze wersje też mają swoje zmiany.
        for (c in u.changes) if (c.code != u.asset.code) block("Także z wersji ${c.version}", c.items)
        middle.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(context.dpi(24f))
            addView(list)
        }, LayoutParams(-1, -1))
    }

    private fun fillButtons(words: WindowWords, stage: Stage) {
        buttons.removeAllViews()
        buttons.addView(wide(words.left, false) {
            when (stage) {
                Stage.AVAILABLE, Stage.READY -> onPage()
                Stage.DOWNLOADING -> Updates.cancel()
                else -> onClose()
            }
        }, LinearLayout.LayoutParams(0, -1, 1f))
        val right = words.right ?: return
        buttons.addView(wide(right, true, onWater = stage == Stage.DOWNLOADING) {
            if (stage == Stage.DOWNLOADING) onClose() else Updates.run(context)
        }, LinearLayout.LayoutParams(0, -1, 1.7f).apply { leftMargin = context.dpi(10f) })
    }

    /** [onWater]: odwrotne kolory, bo niebieski przycisk ginąłby w wodzie. */
    private fun wide(text: String, strong: Boolean, onWater: Boolean = false, onClick: () -> Unit) =
        label(context, text, 15f, if (onWater) Tokens.ACCENT else if (strong) Tokens.ON_ACCENT else Tokens.TEXT, medium).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            background = GlassDrawable(context.dp(24f), 0f, if (onWater) Tokens.ON_ACCENT else if (strong) Tokens.ACCENT else veil())
            foreground = pressable(Tokens.TOUCH)
            clipToOutline = true
            setOnClickListener { onClick() }
        }
}

/** Woda pod całym oknem podnosi się razem z pobieraniem. Stoi w miejscu, gdy w telefonie wyłączono animacje. */
@SuppressLint("ViewConstructor")
private class WaterView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var level = 0f
    private var goal = 0f
    private var rise: ValueAnimator? = null

    fun fill(to: Float) {
        if (to == goal) return
        goal = to
        rise?.cancel()
        rise = ValueAnimator.ofFloat(level, to).apply {
            duration = 700
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { level = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val a = Tokens.ACCENT
        fun tone(alpha: Int) = Color.argb(alpha, Color.red(a), Color.green(a), Color.blue(a))
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), tone(if (Tokens.dark) 90 else 60), tone(if (Tokens.dark) 170 else 110), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        if (level <= 0.001f || width == 0) return
        val t = SystemClock.uptimeMillis() % 60_000 / 1000f
        // Pełna szklanka chowa fale nad górną krawędzią.
        val tall = context.dp(5f)
        val top = height - level * (height + 3 * tall)
        wave(c, top - tall * 0.8f, tall, t * 1.1f + 2f)
        wave(c, top, tall, -t * 1.5f)
        if (ValueAnimator.areAnimatorsEnabled() && isShown) postInvalidateOnAnimation()
    }

    private fun wave(c: Canvas, top: Float, tall: Float, at: Float) {
        val long = context.dp(170f)
        val step = context.dp(6f)
        path.rewind()
        path.moveTo(0f, height.toFloat())
        var x = 0f
        while (x <= width + step) {
            val a = (x / long * 2 * PI).toFloat()
            path.lineTo(x, top + tall * (0.7f * sin(a + at) + 0.3f * sin(a * 1.9f - at * 0.7f)))
            x += step
        }
        path.lineTo(width + step, height.toFloat())
        path.close()
        c.drawPath(path, paint)
    }

    override fun onDetachedFromWindow() {
        rise?.cancel()
        super.onDetachedFromWindow()
    }
}
