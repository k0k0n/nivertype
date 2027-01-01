package app.nivert.keyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

// Czysty Kotlin, bez Androida: to, czego [WordModel] nauczył się w telefonie.

/**
 * Różnice względem gotowego modelu: ostatnia warstwa i słowa, których dotknęła nauka. Same liczby, bez tekstu.
 * Tablic po wstawieniu już nie zmieniamy, tylko podmieniamy na nowe, więc czytać można z innego wątku w trakcie nauki.
 */
class ModelLesson(val base: Int, val inputs: Int, val dim: Int, rows: Int) {
    /** Wagi ostatniej warstwy (dim wierszy po inputs), za nimi dim przesunięć. */
    @Volatile var layer = FloatArray(inputs * dim + dim)
    /** Dla słowa: dim liczb do wektora i jedna do jego zwykłej częstości. */
    val words = arrayOfNulls<FloatArray>(rows)
    /** Ile słów już było. */
    @Volatile var steps = 0
    @Volatile var dirty = false

    /** Powrót o [part] w stronę gotowego modelu: bez tego po miesiącach pisania zapominałby zwykły język. */
    fun fade(part: Float) {
        layer = FloatArray(layer.size) { layer[it] * (1 - part) }
        for (i in words.indices) {
            val w = words[i] ?: continue
            val now = FloatArray(w.size) { w[it] * (1 - part) }
            words[i] = now.takeIf { size(it) > TINY }
        }
    }

    private fun size(w: FloatArray): Float { var s = 0f; for (x in w) s += x * x; return s }

    /** Przejmuje naukę z pliku, jeśli pasuje do tego modelu i jest w niej więcej. */
    fun take(from: ModelLesson): Boolean {
        if (from.base != base || from.layer.size != layer.size || from.words.size != words.size || from.steps <= steps) return false
        layer = from.layer
        for (i in words.indices) words[i] = from.words[i]
        steps = from.steps
        return true
    }

    fun clear() {
        layer = FloatArray(layer.size)
        words.fill(null)
        steps = 0
        dirty = false
    }

    fun serialize(): String {
        dirty = false
        val kept = words.indices.filter { words[it] != null }.sortedByDescending { size(words[it]!!) }.take(MOST)
        val b = ByteBuffer.allocate(28 + 4 + layer.size * 2 + kept.size * (8 + (dim + 1) * 2)).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(MAGIC).putInt(base).putInt(inputs).putInt(dim).putInt(words.size).putInt(steps).putInt(kept.size)
        fun put(a: FloatArray) {
            val s = maxOf(1e-9f, a.maxOf { Math.abs(it) }) / Short.MAX_VALUE
            b.putFloat(s)
            for (x in a) b.putShort(Math.round(x / s).toShort())
        }
        put(layer)
        for (i in kept) { b.putInt(i); put(words[i]!!) }
        return Base64.getEncoder().encodeToString(b.array())
    }

    companion object {
        private const val MAGIC = 0x314C564E   // „NVL1”
        private const val TINY = 1e-5f
        /** Tyle słów w pliku: razem najwyżej ok. 0,5 MB. */
        private const val MOST = 4000

        /** Null: pusty albo uszkodzony plik. */
        fun parse(text: String): ModelLesson? = try {
            val b = ByteBuffer.wrap(Base64.getDecoder().decode(text.trim())).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == MAGIC)
            val base = b.int
            val inputs = b.int
            val dim = b.int
            val rows = b.int
            val steps = b.int
            val n = b.int
            require(inputs in 1..4096 && dim in 1..1024 && rows in 1..2_000_000 && steps >= 0 && n in 0..MOST)
            fun get(size: Int): FloatArray {
                val s = b.float
                require(s.isFinite())
                return FloatArray(size) { b.short * s }
            }
            ModelLesson(base, inputs, dim, rows).also { l ->
                l.layer = get(inputs * dim + dim)
                l.steps = steps
                repeat(n) { val i = b.int; l.words[i] = get(dim + 1) }
            }
        } catch (_: RuntimeException) {
            null
        }

        /** Z dwóch nauk nie da się złożyć jednej, więc zostaje ta dłuższa. */
        fun longer(mine: String, other: String): String {
            val a = parse(mine)
            val b = parse(other) ?: return if (a == null) "" else mine
            return if (a == null || b.steps > a.steps) other else mine
        }
    }
}
