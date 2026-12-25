package app.nivert.keyboard

import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper

/**
 * Pole tekstowe z krótką pamięcią. Każde pytanie o tekst zatrzymuje klawiaturę, aż aplikacja odpowie,
 * a przy jednej spacji pytaliśmy o to samo kilka razy. Tekst czytamy raz i trzymamy najwyżej [FRESH] ms,
 * tylko do najbliższej zmiany. Nigdzie indziej nie trafia.
 */
class FieldText(val target: InputConnection) : InputConnectionWrapper(target, true) {
    private var before: CharSequence? = null
    private var after: CharSequence? = null
    private var beforeAt = 0L
    private var afterAt = 0L

    fun forget() {
        before = null
        after = null
    }

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
        if (n > SIZE || flags != 0) return super.getTextBeforeCursor(n, flags)
        val now = SystemClock.uptimeMillis()
        val text = before?.takeIf { now - beforeAt <= FRESH }
            ?: super.getTextBeforeCursor(SIZE, 0)?.also { before = it; beforeAt = now } ?: return null
        return if (text.length <= n) text else text.subSequence(text.length - n, text.length)
    }

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
        if (n > SIZE || flags != 0) return super.getTextAfterCursor(n, flags)
        val now = SystemClock.uptimeMillis()
        val text = after?.takeIf { now - afterAt <= FRESH }
            ?: super.getTextAfterCursor(SIZE, 0)?.also { after = it; afterAt = now } ?: return null
        return if (text.length <= n) text else text.subSequence(0, n)
    }

    // Wszystko, co może zmienić tekst albo kursor.
    private inline fun change(action: () -> Boolean): Boolean {
        forget()
        return action().also { forget() }
    }

    override fun commitText(text: CharSequence?, pos: Int) = change { super.commitText(text, pos) }
    override fun setComposingText(text: CharSequence?, pos: Int) = change { super.setComposingText(text, pos) }
    override fun setComposingRegion(start: Int, end: Int) = change { super.setComposingRegion(start, end) }
    override fun finishComposingText() = change { super.finishComposingText() }
    override fun deleteSurroundingText(l: Int, r: Int) = change { super.deleteSurroundingText(l, r) }
    override fun deleteSurroundingTextInCodePoints(l: Int, r: Int) = change { super.deleteSurroundingTextInCodePoints(l, r) }
    override fun setSelection(start: Int, end: Int) = change { super.setSelection(start, end) }
    override fun sendKeyEvent(e: KeyEvent?) = change { super.sendKeyEvent(e) }
    override fun performContextMenuAction(id: Int) = change { super.performContextMenuAction(id) }
    override fun performEditorAction(action: Int) = change { super.performEditorAction(action) }
    override fun endBatchEdit() = change { super.endBatchEdit() }

    private companion object {
        /** Tyle znaków z każdej strony kursora (najwięcej, o ile pyta klawiatura przy pisaniu). */
        const val SIZE = 128
        const val FRESH = 50L
    }
}
