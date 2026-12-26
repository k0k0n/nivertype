package app.nivert.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator

/**
 * Ramka na klawiaturę. W trybie jednej ręki zwęża ją i dosuwa do boku, a obok pokazuje dwa
 * przyciski: na drugą stronę i pełna szerokość. [KeyboardView] nic o tym nie wie: rysuje się
 * i czyta dotyk w swojej szerokości.
 */
@SuppressLint("ViewConstructor")
class KeyboardFrame(ctx: Context, val keyboard: KeyboardView, private val onHand: (Hand) -> Unit) : ViewGroup(ctx) {

    private val dp = resources.displayMetrics.density
    // Poziomo kciuk i tak nie sięga, a pól do pisania jest mało: tam zawsze pełna szerokość.
    private val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
    private var hand = Hand.OFF
    private var vibrate = true
    private var power = 0
    private var roundTop = false
    private val shape = Path()
    private val swap = SideButton(ctx)
    private val expand = SideButton(ctx).apply { contentDescription = t(R.string.full_width) }

    private val logins = LoginBar(ctx)

    init {
        setBackgroundColor(keyboard.backgroundColorInt)
        addView(keyboard)
        keyboard.onStripFree = ::showLogins
        addView(swap)
        addView(expand)
        addView(logins)
        swap.setOnClickListener { press(hand.other()) }
        expand.setOnClickListener { press(Hand.OFF) }
        swap.visibility = GONE
        expand.visibility = GONE
    }

    /** Przyciski menedżera haseł na pasku nad klawiszami. Pusta lista: zwykły pasek. */
    fun setLogins(list: List<View>) {
        logins.removeAllViews()
        list.forEach(logins::addView)
        showLogins()
    }

    /** Panel emoji, schowek, dyktowanie i menu znaków też używają paska: wtedy przyciski znikają. */
    private fun showLogins() {
        val any = logins.childCount > 0
        logins.visibility = if (any && keyboard.stripFree) VISIBLE else GONE
        keyboard.setStripTaken(any)
    }

    private fun press(h: Hand) {
        if (vibrate) Haptics.buzz(this, HapticFeedbackConstants.KEYBOARD_TAP, power)
        onHand(h)
    }

    fun applySettings(p: Prefs) {
        vibrate = p.vibrate
        power = p.vibratePower
        keyboard.applySettings(p)
        // Poziomo klawiatura bywa na całym ekranie, więc tam rogi zostają proste.
        if (roundTop != (p.roundTop && portrait)) {
            roundTop = !roundTop
            invalidate()
        }
        val next = if (portrait) p.hand else Hand.OFF
        if (next == hand) return
        hand = next
        swap.contentDescription = if (next == Hand.LEFT) t(R.string.move_to_the_right) else t(R.string.move_to_the_left)
        swap.pointsRight = next == Hand.LEFT
        for (b in arrayOf(swap, expand)) b.visibility = if (next == Hand.OFF) GONE else VISIBLE
        if (width > 0) slide()
        requestLayout()
    }

    /** Klawisze od razu są na nowym miejscu, a obraz (razem z dotykiem) dojeżdża do nich płynnie. */
    private fun slide() {
        val fromL = keyboard.left + keyboard.translationX
        val fromW = keyboard.width * keyboard.scaleX
        keyboard.animate().cancel()
        addOnLayoutChangeListener(object : OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                removeOnLayoutChangeListener(this)
                keyboard.pivotX = 0f
                keyboard.scaleX = fromW / keyboard.width
                keyboard.translationX = fromL - keyboard.left
                keyboard.animate().scaleX(1f).translationX(0f).setDuration(220)
                    .setInterpolator(DecelerateInterpolator(1.8f)).start()
                for (side in arrayOf(swap, expand)) {
                    side.animate().cancel()
                    side.alpha = 0f
                    side.animate().alpha(1f).setDuration(220).start()
                }
            }
        })
    }

    /**
     * Miejsce na pasek nawigacji pod klawiszami (tło sięga do samego dołu). Od `targetSdk` 35 na Androidzie 15+
     * system sam go nie zostawia. Na starszych zużywa te wartości wcześniej, więc tu przychodzą zera.
     */
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            if (i.left != paddingLeft || i.right != paddingRight || i.bottom != paddingBottom) setPadding(i.left, 0, i.right, i.bottom)
        }
        return insets
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = CORNER * dp
        shape.rewind()
        shape.addRoundRect(0f, 0f, w.toFloat(), h + r, r, r, Path.Direction.CW)
    }

    /** W zaokrąglonych rogach widać to, co aplikacja ma pod klawiaturą: okno klawiatury jest przezroczyste. */
    override fun draw(c: Canvas) {
        if (!roundTop) return super.draw(c)
        c.save()
        c.clipPath(shape)
        super.draw(c)
        c.restore()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val k = Hand.keyboardWidth(w - paddingLeft - paddingRight, dp, hand)
        keyboard.measure(MeasureSpec.makeMeasureSpec(k, MeasureSpec.EXACTLY), heightSpec)
        logins.measure(
            MeasureSpec.makeMeasureSpec(k, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(((KeyboardView.STRIP - 4) * dp).toInt(), MeasureSpec.EXACTLY),
        )
        val b = MeasureSpec.makeMeasureSpec((BUTTON * dp).toInt(), MeasureSpec.EXACTLY)
        swap.measure(b, b)
        expand.measure(b, b)
        setMeasuredDimension(w, keyboard.measuredHeight + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l - paddingLeft - paddingRight
        val h = b - t - paddingBottom
        val k = keyboard.measuredWidth
        val left = paddingLeft + if (hand == Hand.RIGHT) w - k else 0
        keyboard.layout(left, 0, left + k, h)
        logins.layout(left, 0, left + k, logins.measuredHeight)
        // Środek wolnego miejsca. Obok przycisków nic nie reaguje, więc chybiona litera niczego nie przełączy.
        val x = paddingLeft + (if (hand == Hand.RIGHT) 0 else k) + (w - k) / 2 - swap.measuredWidth / 2
        val gap = (14 * dp).toInt()
        val mid = (h + (KeyboardView.STRIP * dp).toInt()) / 2
        swap.layout(x, mid - gap / 2 - swap.measuredHeight, x + swap.measuredWidth, mid - gap / 2)
        expand.layout(x, mid + gap / 2, x + expand.measuredWidth, mid + gap / 2 + expand.measuredHeight)
    }

    // Dotyk w wolnym miejscu nie może przejść do aplikacji pod klawiaturą.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent) = true

    /**
     * Przyciski obok siebie, na środku paska. Rysuje je system na osobnej warstwie, której nie da się
     * przyciąć, dlatego te, które się nie mieszczą, w ogóle się nie pokazują.
     */
    private inner class LoginBar(ctx: Context) : ViewGroup(ctx) {
        private val gap = (6 * dp).toInt()
        private var used = 0

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val w = MeasureSpec.getSize(widthSpec)
            used = 0
            for (i in 0 until childCount) {
                val v = getChildAt(i)
                measureChild(v, MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), heightSpec)
                val next = used + (if (used > 0) gap else 0) + v.measuredWidth
                val fits = next <= w
                v.visibility = if (fits) VISIBLE else INVISIBLE
                if (fits) used = next
            }
            setMeasuredDimension(w, MeasureSpec.getSize(heightSpec))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            var x = (r - l - used) / 2
            for (i in 0 until childCount) {
                val v = getChildAt(i)
                if (v.visibility != VISIBLE) continue
                val y = (b - t - v.measuredHeight) / 2
                v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
                x += v.measuredWidth + gap
            }
        }
    }

    /** Okrągły przycisk obok klawiatury: strzałka w bok albo strzałka w obie strony. */
    private inner class SideButton(ctx: Context) : View(ctx) {
        /** null = pełna szerokość (↔). */
        var pointsRight: Boolean? = null
            set(v) { field = v; invalidate() }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * dp
            strokeCap = Paint.Cap.ROUND
            color = keyboard.textColorInt
        }
        private val r = RectF()

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            fill.color = if (isPressed) keyboard.keyColorInt else keyboard.specialColorInt
            r.set(2 * dp, 2 * dp, width - 2 * dp, height - 2 * dp)
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, fill)
            val x = width / 2f
            val y = height / 2f
            val a = 9 * dp
            val s = 4.5f * dp
            c.drawLine(x - a, y, x + a, y, line)
            if (pointsRight != false) { c.drawLine(x + a, y, x + a - s, y - s, line); c.drawLine(x + a, y, x + a - s, y + s, line) }
            if (pointsRight != true) { c.drawLine(x - a, y, x - a + s, y - s, line); c.drawLine(x - a, y, x - a + s, y + s, line) }
        }
    }

    private companion object {
        const val BUTTON = 48f
        /** Większe rogi ucinałyby dymki nad „q” i „p”. */
        const val CORNER = 16f
    }
}
