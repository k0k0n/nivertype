package app.nivert.keyboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Ikony ustawień: rysowane kreską na siatce 24×24, bez plików graficznych. */
enum class Glyph(internal val draw: Path.() -> Unit) {
    SPARK({ star(10f, 13f, 7f); star(18.5f, 5.5f, 3f) }),
    TYPE({ line(5f, 6f, 19f, 6f); line(12f, 6f, 12f, 19f); line(5f, 6f, 5f, 8.5f); line(19f, 6f, 19f, 8.5f); line(9.5f, 19f, 14.5f, 19f) }),
    GLOBE({ circle(12f, 12f, 8.5f); line(3.5f, 12f, 20.5f, 12f); addOval(8f, 3.5f, 16f, 20.5f, android.graphics.Path.Direction.CW) }),
    SWAP({ line(4f, 8f, 19f, 8f, 15f, 4f); line(19f, 8f, 15f, 12f); line(20f, 16f, 5f, 16f, 9f, 12f); line(5f, 16f, 9f, 20f) }),
    SLIDERS({
        line(4f, 7f, 12f, 7f); circle(14.5f, 7f, 2.5f); line(17f, 7f, 20f, 7f)
        line(4f, 17f, 7f, 17f); circle(9.5f, 17f, 2.5f); line(12f, 17f, 20f, 17f)
    }),
    KEYS({ box(3f, 9f, 6.5f, 15f, 1.2f); box(8.75f, 9f, 15.25f, 15f, 1.2f); box(17.5f, 9f, 21f, 15f, 1.2f) }),
    SMILE({ circle(12f, 12f, 8.5f); arc(8f, 8.5f, 16f, 16f, 25f, 130f); line(9f, 9.2f, 9f, 10.2f); line(15f, 9.2f, 15f, 10.2f) }),
    CLIPBOARD({ box(5f, 5f, 19f, 21f, 2.5f); box(9f, 3f, 15f, 7f, 1.5f); line(9f, 12f, 15f, 12f); line(9f, 16f, 13f, 16f) }),
    MIC({ box(9f, 3f, 15f, 14f, 3f); arc(5.5f, 5f, 18.5f, 17.5f, 0f, 180f); line(12f, 17.5f, 12f, 21f) }),
    BOOK({ box(5f, 3.5f, 19f, 20.5f, 2.5f); line(5f, 16.5f, 19f, 16.5f); line(9f, 7.5f, 15f, 7.5f); line(9f, 11f, 13f, 11f) }),
    BACKUP({ line(12f, 15f, 12f, 4f, 8f, 8f); line(12f, 4f, 16f, 8f); line(4f, 14f, 4f, 20f, 20f, 20f); line(20f, 20f, 20f, 14f) }),
    KEYBOARD({
        box(2.5f, 5.5f, 21.5f, 18.5f, 3f); line(8.5f, 15f, 15.5f, 15f)
        for (x in listOf(6.5f, 10.2f, 13.8f, 17.5f)) line(x, 9.5f, x + 0.01f, 9.5f)
        for (x in listOf(8.3f, 12f, 15.7f)) line(x, 12.2f, x + 0.01f, 12.2f)
    }),
    INFO({ circle(12f, 12f, 8.5f); line(12f, 11f, 12f, 16f); line(12f, 8f, 12.01f, 8f) }),
    UPDATE({ arc(4f, 4f, 20f, 20f, -60f, 300f); line(12f, 8f, 12f, 15.5f, 9f, 12.5f); line(12f, 15.5f, 15f, 12.5f) }),
    SEARCH({ circle(10.5f, 10.5f, 6.5f); line(15.3f, 15.3f, 20.5f, 20.5f) }),
    CLOSE({ line(5f, 5f, 19f, 19f); line(19f, 5f, 5f, 19f) }),
    CHECK({ line(5f, 12.5f, 10f, 17.5f, 19f, 7.5f) }),
    LOCK({ box(5.5f, 10.5f, 18.5f, 20.5f, 3f); line(8.5f, 10.5f, 8.5f, 8f); arc(8.5f, 4f, 15.5f, 12f, 180f, 180f); line(15.5f, 8f, 15.5f, 10.5f) }),
    FLAG({ line(6f, 21f, 6f, 4.5f); line(6f, 4.5f, 18.5f, 4.5f, 15f, 9f, 18.5f, 13.5f, 6f, 13.5f) }),
    HOME({ line(3.5f, 11.5f, 12f, 4f, 20.5f, 11.5f); line(6f, 10f, 6f, 20f, 18f, 20f); line(18f, 20f, 18f, 10f) }),
}

private fun Path.line(vararg p: Float) {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
}

private fun Path.circle(x: Float, y: Float, r: Float) = addCircle(x, y, r, Path.Direction.CW)
private fun Path.box(l: Float, t: Float, r: Float, b: Float, c: Float) = addRoundRect(l, t, r, b, c, c, Path.Direction.CW)
private fun Path.arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) = addArc(l, t, r, b, start, sweep)

private fun Path.star(x: Float, y: Float, r: Float) {
    val k = r * 0.16f
    moveTo(x, y - r)
    quadTo(x + k, y - k, x + r, y)
    quadTo(x + k, y + k, x, y + r)
    quadTo(x - k, y + k, x - r, y)
    quadTo(x - k, y - k, x, y - r)
    close()
}

@SuppressLint("ViewConstructor")
class IconView(ctx: Context, glyph: Glyph, private val sizeDp: Float, color: Int = Tokens.ICON) : View(ctx) {
    private val path = Path().apply { glyph.draw(this) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * 24f / sizeDp
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dpi(sizeDp), context.dpi(sizeDp))

    override fun onDraw(c: Canvas) {
        c.scale(width / 24f, height / 24f)
        c.drawPath(path, paint)
    }
}
