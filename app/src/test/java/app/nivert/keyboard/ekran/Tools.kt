package app.nivert.keyboard.ekran

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.window.OnBackInvokedCallback
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.KeyboardView

// Wspólne pomocniki testów, które klikają po klawiaturze i ustawieniach (Robolectric).

const val JASNY = "pl-w411dp-h891dp-notnight-420dpi"
const val POZIOMO = "pl-w891dp-h411dp-land-420dpi"
const val POZIOMO_JASNY = "pl-w891dp-h411dp-land-notnight-420dpi"

const val DOWN = MotionEvent.ACTION_DOWN
const val UP = MotionEvent.ACTION_UP
const val MOVE = MotionEvent.ACTION_MOVE

val app
    get() = RuntimeEnvironment.getApplication()!!

/** Mija [n] milisekund: ruszają animacje i wszystko, co klawiatura odłożyła na później. */
fun ms(n: Long) = ShadowLooper.idleMainLooper(n, TimeUnit.MILLISECONDS)

/** To samo klatka po klatce, dla animacji ustawień liczonych przez system. */
fun klatki(n: Long) = repeat((n / 16).toInt()) { ms(16) }

/** Systemowe „Usuń animacje” ([wlaczone] = false). */
fun animacje(wlaczone: Boolean) {
    ValueAnimator::class
        .java
        .getDeclaredMethod("setDurationScale", Float::class.javaPrimitiveType)
        .apply { isAccessible = true }
        .invoke(null, if (wlaczone) 1f else 0f)
}

/** Czeka na wątki w tle (czytanie obrazów, zapis plików, szyfrowanie), najwyżej 20 sekund. */
fun czekajAz(co: String, gotowe: () -> Boolean) {
    val koniec = System.nanoTime() + 20_000_000_000
    ShadowLooper.idleMainLooper()
    while (!gotowe()) {
        if (System.nanoTime() > koniec) throw AssertionError("Nie doczekałem się: $co")
        Thread.sleep(10)
        ShadowLooper.idleMainLooper()
    }
}

/** Gdy nic nie powinno się stać, nie ma na co czekać: dajemy wątkom w tle chwilę. */
fun chwila() =
    repeat(4) {
        Thread.sleep(75)
        ShadowLooper.idleMainLooper()
    }

/**
 * Gest „Wstecz” tak, jak robi to system: od Androida 16 woła najważniejsze zgłoszone działanie
 * (albo sam zamyka ekran), a wcześniej onBackPressed.
 */
@Suppress("DEPRECATION")
fun Activity.wstecz() {
    if (Build.VERSION.SDK_INT < 36) return onBackPressed()
    val prawdziwy = onBackInvokedDispatcher.pole("mActualDispatcher")
        ?: throw AssertionError("Okno nie jest jeszcze na ekranie")
    val gora = generateSequence<Class<*>>(prawdziwy.javaClass) { it.superclass }
        .firstNotNullOf { k -> k.declaredMethods.firstOrNull { it.name == "getTopCallback" } }
        .apply { isAccessible = true }
        .invoke(prawdziwy)
    (gora as OnBackInvokedCallback).onBackInvoked()
}

// ---------- Prywatne pola i metody ----------

private fun Any.znajdz(nazwa: String): Field =
    generateSequence<Class<*>>(javaClass) { it.superclass }
        .firstNotNullOf { k -> k.declaredFields.firstOrNull { it.name == nazwa } }
        .apply { isAccessible = true }

fun Any.pole(nazwa: String): Any? = znajdz(nazwa).get(this)

fun Any.ustaw(nazwa: String, wartosc: Any?) = znajdz(nazwa).set(this, wartosc)

fun Any.wywolaj(nazwa: String, vararg a: Any): Any? =
    javaClass.declaredMethods
        .first { it.name == nazwa && it.parameterCount == a.size }
        .apply { isAccessible = true }
        .invoke(this, *a)

// ---------- Widoki ----------

/** Układa widok na ekranie; bez [h] widok sam wybiera wysokość. */
fun View.uloz(w: Int = 1080, h: Int? = null) {
    measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        if (h != null) View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        else View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
    )
    layout(0, 0, measuredWidth, measuredHeight)
}

fun View.dotyk(akcja: Int, x: Float, y: Float) {
    val t = SystemClock.uptimeMillis()
    val e = MotionEvent.obtain(t, t, akcja, x, y, 0)
    dispatchTouchEvent(e)
    e.recycle()
}

fun View.stuknij(x: Float, y: Float) {
    dotyk(DOWN, x, y)
    dotyk(UP, x, y)
    ms(1)
}

fun View.wszystkie(): List<View> =
    listOf(this) +
        if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).wszystkie() }
        else emptyList()

fun View.teksty() = wszystkie().filterIsInstance<TextView>().map { it.text.toString() }

// ---------- Ekrany ----------

/** Otwiera ekran ustawień albo aktualizacji i układa go w rozmiarze telefonu. */
inline fun <reified A : Activity> otworz(intent: Intent = Intent()): A =
    Robolectric.buildActivity(A::class.java, intent).setup().get().also { it.uloz() }

fun Activity.uloz() = window.decorView.uloz(1080, 2340)

fun Activity.widoki() = window.decorView.wszystkie()

fun Activity.teksty() = window.decorView.teksty()

fun Activity.pierwszePole() = widoki().filterIsInstance<EditText>().first()

/** Klika napis albo najbliższy klikalny widok, w którym leży. */
fun Activity.kliknij(napis: String) {
    var v: View? = widoki().filterIsInstance<TextView>().last { it.text.toString() == napis }
    while (!v!!.hasOnClickListeners()) v = v.parent as? View
    v.performClick()
    uloz()
}

fun Activity.zapisz(nazwa: String) {
    uloz()
    window.decorView.zapisz(nazwa)
}

// ---------- Obrazy ----------

fun View.obraz(): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

/** Do obejrzenia w `app/build/obrazy`. Testy tych plików nie porównują. */
fun Bitmap.zapisz(nazwa: String) {
    val f = File("build/obrazy/$nazwa.png").apply { parentFile!!.mkdirs() }
    f.outputStream().use { compress(Bitmap.CompressFormat.PNG, 90, it) }
}

fun View.zapisz(nazwa: String) = obraz().zapisz(nazwa)

/** Kilka obrazów na jednej planszy, po [kolumny] w rzędzie, pomniejszone o połowę. */
fun List<Bitmap>.plansza(nazwa: String, kolumny: Int) {
    val w = maxOf { it.width } / 2 + 10
    val h = maxOf { it.height } / 2 + 10
    val rzedy = (size + kolumny - 1) / kolumny
    val b = Bitmap.createBitmap(kolumny * w, rzedy * h, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    c.drawColor(Color.MAGENTA)
    c.scale(0.5f, 0.5f)
    forEachIndexed { i, x -> c.drawBitmap(x, i % kolumny * w * 2f, i / kolumny * h * 2f, null) }
    b.zapisz(nazwa)
}

// ---------- Udawane otoczenie ----------

/** Zapisuje w [log], o co klawiatura prosi usługę: „onText[a]”. [potem] może na to odpowiedzieć. */
fun nasluch(log: MutableList<String>, potem: (String, Any?) -> Unit = { _, _ -> }) =
    Proxy.newProxyInstance(
        KeyboardView::class.java.classLoader,
        arrayOf(KeyboardView.Listener::class.java),
    ) { _, m, a ->
        log += m.name + (a?.take(1) ?: "")
        potem(m.name, a?.firstOrNull())
        null
    } as KeyboardView.Listener

/** Systemowy dostawca plików z folderami zrzutów. */
class FakeFolder : ContentProvider() {
    companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"

        /** Folder -> pliki: id, nazwa, typ, czas zmiany, rozmiar. */
        var pliki = mapOf<String, List<List<Any>>>()
        var pytan = 0
        var zakaz = false

        fun czysty() {
            pliki = emptyMap()
            pytan = 0
            zakaz = false
        }
    }

    override fun onCreate() = true

    override fun getType(u: Uri) = "image/png"

    override fun insert(u: Uri, v: ContentValues?) = null

    override fun update(u: Uri, v: ContentValues?, a: String?, b: Array<String>?) = 0

    override fun delete(u: Uri, a: String?, b: Array<String>?) = 0

    override fun query(
        u: Uri,
        p: Array<String>?,
        a: String?,
        b: Array<String>?,
        c: String?,
    ): Cursor {
        if (zakaz) throw SecurityException("brak zgody")
        return MatrixCursor(p!!).apply {
            if (u.lastPathSegment == "children") {
                pytan++
                pliki[u.pathSegments[u.pathSegments.size - 2]].orEmpty().forEach { addRow(it) }
            } else addRow(listOf(7L))
        }
    }
}
