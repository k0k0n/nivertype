package app.nivert.keyboard

import android.annotation.TargetApi
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestionInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.inline.InlinePresentationSpec

/**
 * Pasek z loginem i hasłem od menedżera haseł (Android 11+). Klawiatura mówi tylko, ile ma miejsca
 * i w jakich kolorach. Przyciski rysuje system w swoim procesie, a po stuknięciu tekst wpisuje system,
 * więc klawiatura nie dostaje ani loginu, ani hasła. Bez sieci, nic nie zapisujemy.
 */
@TargetApi(30)
object Logins {
    private const val MAX = 3
    private const val HEIGHT = 36

    fun request(ctx: Context, dark: Boolean): InlineSuggestionsRequest {
        val dp = ctx.resources.displayMetrics.density
        val h = (HEIGHT * dp).toInt()
        val spec = InlinePresentationSpec.Builder(Size((36 * dp).toInt(), h), Size((190 * dp).toInt(), h))
            .setStyle(style(ctx, dark)).build()
        return InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(MAX).build()
    }

    /** [done] dostaje gotowe przyciski w kolejności menedżera. */
    fun inflate(ctx: Context, r: InlineSuggestionsResponse, done: (List<View>) -> Unit) {
        // Tylko autouzupełnianie: własne pomysły systemu zasłaniałyby podpowiedzi słów.
        val list = r.inlineSuggestions.filter { it.info.source == InlineSuggestionInfo.SOURCE_AUTOFILL }.take(MAX)
        if (list.isEmpty()) return
        val views = arrayOfNulls<View>(list.size)
        var left = list.size
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        list.forEachIndexed { i, s ->
            s.inflate(ctx, size, ctx.mainExecutor) { v ->
                views[i] = v
                if (--left == 0) done(views.filterNotNull())
            }
        }
    }

    /**
     * Wygląd przycisków w formacie, który czytają menedżery haseł (androidx.autofill, wersja „v1”).
     * To zwykły Bundle, więc składamy go sami i nie dokładamy biblioteki.
     */
    fun style(ctx: Context, dark: Boolean): Bundle {
        val dp = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        fun part(kind: String, fill: Bundle.() -> Unit) = Bundle().apply { putBoolean(kind, true); fill() }
        val back = Icon.createWithResource(ctx, if (dark) R.drawable.login_dark else R.drawable.login_light)
        val ink = if (dark) 0xFFFFFFFF.toInt() else 0xFF0A0A0A.toInt()
        fun text(size: Float, color: Int) = part("text_view_style") {
            putFloat("text_size", size)
            putInt("text_color", color)
        }
        val v1 = part("style_v1") {
            putBundle("chip_style", part("view_style") {
                putParcelable("background", back)
                putIntArray("padding", intArrayOf(px(12), 0, px(12), 0))
            })
            putBundle("single_icon_chip_style", part("view_style") {
                putParcelable("background", back)
                putIntArray("padding", intArrayOf(px(8), 0, px(8), 0))
            })
            putBundle("title_style", text(14f, ink))
            putBundle("subtitle_style", text(12f, (ink and 0x00FFFFFF) or 0x99000000.toInt()))
        }
        return Bundle().apply {
            putStringArrayList("androidx.autofill.inline.ui.version:key", arrayListOf(V1))
            putBundle(V1, v1)
        }
    }

    private const val V1 = "androidx.autofill.inline.ui.version:v1"
}
