package app.nivert.keyboard.ota

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
import kotlin.math.abs
import kotlin.math.sin

internal fun megabytes(bytes: Long) = "%.1f MB".format(java.util.Locale(uiLanguage), bytes / 1_048_576.0)

/** Co mówi popup na danym etapie. Osobno od widoków, żeby dało się to sprawdzić testem. */
internal class PopupWords(s: UpdateState, installed: String) {
    private val name = s.update?.let { "Nivertype ${it.version}" }
    private val size = s.update?.asset?.size ?: 0
    val title = when (s.stage) {
        Stage.CHECKING, Stage.IDLE -> t(R.string.looking_for_updates)
        Stage.DOWNLOADING -> t(R.string.downloading, (s.progress * 100).toInt())
        Stage.INSTALLING -> t(R.string.installing)
        Stage.LATEST -> t(R.string.you_have_the_latest_version)
        Stage.ERROR -> t(R.string.it_didnt_work)
        Stage.AVAILABLE, Stage.READY -> name ?: t(R.string.new_nivertype_version_2)
    }
    val subtitle = when (s.stage) {
        Stage.AVAILABLE -> if (size > 0) t(R.string.new_version, megabytes(size)) else t(R.string.tap_to_see_the_changes_2)
        Stage.READY -> t(R.string.downloaded_ready_to_install)
        Stage.DOWNLOADING -> t(R.string.of, megabytes((size * s.progress).toLong()), megabytes(size))
        Stage.INSTALLING -> t(R.string.the_keyboard_will_be_right)
        Stage.ERROR -> name ?: t(R.string.version, installed)
        else -> t(R.string.version, installed)
    }
    val button = when (s.stage) {
        Stage.AVAILABLE -> t(R.string.update)
        Stage.READY -> t(R.string.install)
        Stage.DOWNLOADING -> t(R.string.cancel)
        Stage.ERROR -> t(R.string.retry)
        else -> null
    }
}

/**
 * Aktualizacja w małym popupie u góry. Spada jako kółko ze znakiem, rozsuwa się w pigułkę, a po stuknięciu pokazuje
 * listę zmian. Pobieranie wypełnia go wodą. Przesunięty w górę znika. Obok niego ekran działa normalnie.
 */
@SuppressLint("ViewConstructor")
internal class UpdatePopup(
    ctx: Context, private val installed: String,
    /** null = powiadomienia już działają albo propozycja już była. */
    private val askNotify: (() -> Unit)? = null,
    private val onPage: () -> Unit = {},
    /** Gdzie indziej niż na ekranie aktualizacji stuknięcie go otwiera, zamiast rozwijać listę. */
    private val onTap: (() -> Unit)? = null,
    private val onButton: (Stage) -> Unit,
    private val onClosed: () -> Unit,
) : FrameLayout(ctx) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val water = WaterView(ctx)
    private val mark = MarkView(ctx)
    private val title = label(ctx, "", 15f, Tokens.TEXT, medium).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val subtitle = label(ctx, "", 12.5f, Tokens.SECONDARY).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, ctx.dpi(3f), 0, 0) }
    private val button = label(ctx, "", 14f, Tokens.ON_ACCENT, medium).apply {
        gravity = Gravity.CENTER
        setPadding(ctx.dpi(15f), 0, ctx.dpi(15f), 0)
        foreground = pressable(Tokens.TOUCH)
        clipToOutline = true
    }
    private val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    private val more = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val card = Card(ctx)
    private var shown: Stage? = null
    private var move: ValueAnimator? = null
    private val leave = Runnable { close() }
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    /** Zamyka się właśnie albo już zniknął. */
    var closing = false
        private set
    var expanded = false
        private set

    /** Karta ma od razu pełny rozmiar, a widać z niej tylko okno: [wide] 0 to kółko, 1 pigułka, [tall] 1 to lista zmian. */
    private inner class Card(ctx: Context) : FrameLayout(ctx) {
        var wide = 0f
        var tall = 0f
        val seen = Rect()

        init {
            setBackgroundColor(Tokens.SHEET)
            clipToOutline = true
            elevation = ctx.dp(if (Tokens.dark) 10f else 8f)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) = o.setRoundRect(seen, minOf(seen.height() / 2f, context.dp(PILL / 2)))
            }
        }

        /** Obrys przycina tylko na karcie graficznej. Zwykłe płótno (zrzut, test) potrzebuje ścieżki. */
        override fun draw(c: Canvas) {
            if (!c.isHardwareAccelerated) c.clipPath(Path().apply {
                val round = minOf(seen.height() / 2f, context.dp(PILL / 2))
                addRoundRect(android.graphics.RectF(seen), round, round, Path.Direction.CW)
            })
            super.draw(c)
        }

        fun reshape() {
            val circle = context.dp(CIRCLE)
            val half = (circle + (width - circle) * wide) / 2
            val low = circle + (context.dp(PILL) - circle) * wide
            val bottom = low + (height - low).coerceAtLeast(0f) * tall
            seen.set((width / 2f - half).toInt(), 0, (width / 2f + half).toInt(), bottom.toInt())
            // Znak zostaje w lewym końcu pigułki, a w kółku na środku.
            mark.translationX = seen.left + (circle - mark.width) / 2 + context.dp(3f) * wide
            mark.translationY = (low - mark.height) / 2
            val words = ((wide - 0.45f) / 0.55f).coerceIn(0f, 1f)
            row.alpha = words
            more.alpha = ((tall - 0.3f) / 0.7f).coerceIn(0f, 1f)
            more.visibility = if (tall > 0f) VISIBLE else INVISIBLE
            water.layout(0, 0, width, bottom.toInt())
            invalidateOutline()
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            reshape()
        }
    }

    init {
        clipChildren = false
        clipToPadding = false
        val names = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
        }
        row.addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ctx.dpi(CIRCLE + 12f); rightMargin = ctx.dpi(10f) })
        row.addView(button, LinearLayout.LayoutParams(-2, ctx.dpi(36f)).apply { rightMargin = ctx.dpi(11f) })
        card.addView(water, LayoutParams(0, 0))
        card.addView(more, LayoutParams(-1, -2).apply { topMargin = ctx.dpi(PILL) })
        card.addView(row, LayoutParams(-1, ctx.dpi(PILL)))
        card.addView(mark, LayoutParams(ctx.dpi(CIRCLE - 4f), ctx.dpi(CIRCLE - 4f)))
        addView(card, LayoutParams(-1, -2))
        button.setOnClickListener { shown?.let(onButton) }
        card.setOnClickListener { tapped() }
        card.contentDescription = t(R.string.update_2)
        setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION")
            val top = if (android.os.Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.systemBars()).top else ins.systemWindowInsetTop
            setPadding(paddingLeft, top + ctx.dpi(6f), paddingRight, ctx.dpi(16f))
            ins
        }
        setPadding(0, ctx.dpi(6f), 0, ctx.dpi(16f))
        card.alpha = 0f
    }

    /** Na dużym ekranie popup nie rozlewa się na całą szerokość. */
    override fun onMeasure(w: Int, h: Int) {
        val side = maxOf(context.dpi(14f), (MeasureSpec.getSize(w) - context.dpi(420f)) / 2)
        if (paddingLeft != side) setPadding(side, paddingTop, side, paddingBottom)
        super.onMeasure(w, h)
    }

    private fun animate(ms: Long, step: (Float) -> Unit) {
        move?.end()
        move = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { step(it.animatedValue as Float) }
            start()
        }
    }

    /** [calm]: bez kółka, gdy ktoś sam poprosił o aktualizację i nie ma na co czekać. */
    fun open(calm: Boolean) {
        card.alpha = 1f
        card.translationY = -context.dp(130f)
        if (calm) card.wide = 1f
        card.reshape()
        // Przy otwieraniu ekranu czekamy, aż on sam przestanie się ruszać.
        val start = if (calm) 0L else 350L
        postDelayed({ if (!closing) card.animate().translationY(0f).setDuration(480).setInterpolator(OvershootInterpolator(0.9f)).start() }, start)
        postDelayed({ if (!closing) mark.play() }, start + 260)
        if (!calm) postDelayed({
            if (!closing) animate(430) { card.wide = it; card.reshape() }
        }, start + 950)
    }

    fun close() {
        if (closing) return
        closing = true
        removeCallbacks(leave)
        onClosed()
        card.animate().translationY(-context.dp(140f) - card.seen.height()).alpha(0f).setDuration(260)
            .setInterpolator(android.view.animation.AccelerateInterpolator(1.4f))
            .withEndAction { (parent as? android.view.ViewGroup)?.removeView(this) }.start()
    }

    private fun tapped() {
        if (closing || card.wide < 1f) return
        if (onTap != null) onTap.invoke() else if (more.childCount > 0) expand(!expanded)
    }

    fun expand(open: Boolean) {
        if (expanded == open) return
        expanded = open
        val from = card.tall
        animate(360) { card.tall = from + ((if (open) 1f else 0f) - from) * it; card.reshape() }
    }

    fun show(s: UpdateState) {
        if (closing) return
        val words = PopupWords(s, installed)
        title.text = words.title
        subtitle.text = words.subtitle
        water.fill(
            when (s.stage) {
                Stage.DOWNLOADING -> s.progress.coerceAtLeast(0.06f)
                Stage.INSTALLING -> 1f
                else -> 0f
            },
        )
        if (shown == s.stage) return
        val first = shown == null
        shown = s.stage
        button.text = words.button.orEmpty()
        button.visibility = if (words.button == null) GONE else VISIBLE
        // Niebieski przycisk ginąłby w wodzie.
        val quiet = s.stage == Stage.DOWNLOADING
        button.setTextColor(if (quiet) Tokens.TEXT else Tokens.ON_ACCENT)
        button.background = GlassDrawable(context.dp(18f), 0f, if (quiet) veil() else Tokens.ACCENT)
        if (!first && s.stage != Stage.CHECKING) mark.play()
        fillMore(s)
        // Powód, dla którego coś nie wyszło, ma być widać bez stukania.
        expand(s.note.isNotEmpty() && (s.stage == Stage.READY || s.stage == Stage.ERROR))
        removeCallbacks(leave)
        if (s.stage == Stage.LATEST) postDelayed(leave, 2800)
    }

    /** Półprzezroczysty odcień: widać przez niego wodę. */
    private fun veil() = if (Tokens.dark) Color.argb(46, 255, 255, 255) else Color.argb(22, 0, 0, 0)

    private fun fillMore(s: UpdateState) {
        more.removeAllViews()
        val side = context.dpi(18f)
        fun text(t: String) = label(context, t, 14f, Tokens.TEXT).apply { setLineSpacing(0f, 1.15f); setPadding(side, context.dpi(2f), side, context.dpi(12f)) }
        if (s.note.isNotEmpty()) more.addView(text(s.note))
        val u = s.update
        if (u != null && (s.stage == Stage.AVAILABLE || s.stage == Stage.READY) && s.note.isEmpty()) {
            more.addView(changes(u), LinearLayout.LayoutParams(-1, -2))
            askNotify?.let { ask -> more.addView(link(t(R.string.turn_on_update_notifications)) { it.visibility = GONE; ask() }) }
            more.addView(link(t(R.string.view_on_github)) { onPage() })
        }
        if (more.childCount > 0) more.setPadding(0, 0, 0, context.dpi(8f))
    }

    private fun link(text: String, onClick: (View) -> Unit) = label(context, text, 14f, Tokens.ACCENT, medium).apply {
        gravity = Gravity.CENTER
        minHeight = context.dpi(44f)
        foreground = pressable(Tokens.TOUCH)
        setOnClickListener(onClick)
    }

    private fun changes(u: Ota.Update): View {
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dpi(18f), context.dpi(2f), context.dpi(18f), context.dpi(6f))
        }
        fun items(all: List<String>) = all.forEach { i ->
            list.addView(LinearLayout(context).apply {
                addView(label(context, "•", 14f, Tokens.ACCENT).apply { setPadding(0, 0, context.dpi(9f), 0) })
                addView(label(context, i, 14f, Tokens.TEXT).apply { setLineSpacing(0f, 1.15f) }, LinearLayout.LayoutParams(0, -2, 1f))
                setPadding(0, 0, 0, context.dpi(8f))
            })
        }
        items(u.changes.firstOrNull { it.code == u.asset.code }?.items.orEmpty().ifEmpty { listOf(t(R.string.this_release_has_no_list)) })
        // Pominięte po drodze wersje też mają swoje zmiany.
        for (c in u.changes) if (c.code != u.asset.code) {
            list.addView(label(context, t(R.string.also_from_version, c.version), 12.5f, Tokens.SECONDARY, medium).apply { setPadding(0, context.dpi(6f), 0, context.dpi(8f)) })
            items(c.items)
        }
        return object : ScrollView(context) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(minOf(context.dpi(300f), resources.displayMetrics.heightPixels * 2 / 5), MeasureSpec.AT_MOST))
        }.apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(context.dpi(20f))
            addView(list)
        }
    }

    // ---------- Dotyk ----------

    private fun over(e: MotionEvent) = card.seen.contains((e.x - card.x).toInt(), (e.y - card.y).toInt())

    /** Kto dotyka obok pigułki, ten dotyka ekranu pod nią. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && (closing || !over(e))) return false
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false }
            // Listę zmian przewija się palcem, więc rozwiniętą kartę odsuwa się za górny rząd.
            MotionEvent.ACTION_MOVE -> if (!dragging && downY - e.y > slop && downY - e.y > abs(e.x - downX) &&
                (!expanded || downY - card.y < context.dp(PILL))) dragging = true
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
                else card.animate().translationY(0f).setDuration(220).start()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(leave)
        move?.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val CIRCLE = 48f
        const val PILL = 60f
    }
}

/** Znak Nivertype: trzy klawisze i spacja. [play] wciska je po kolei, jakby ktoś coś napisał. */
@SuppressLint("ViewConstructor")
private class MarkView(ctx: Context) : View(ctx) {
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

/** Woda w popupie podnosi się razem z pobieraniem. Stoi w miejscu, gdy w telefonie wyłączono animacje. */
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
        val tall = context.dp(3.5f)
        val top = height - level * (height + 3 * tall)
        wave(c, top - tall * 0.8f, tall, t * 1.1f + 2f)
        wave(c, top, tall, -t * 1.5f)
        if (ValueAnimator.areAnimatorsEnabled() && isShown) postInvalidateOnAnimation()
    }

    private fun wave(c: Canvas, top: Float, tall: Float, at: Float) {
        val long = context.dp(120f)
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
