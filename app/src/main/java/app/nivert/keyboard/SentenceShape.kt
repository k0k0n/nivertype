package app.nivert.keyboard

// Czysty Kotlin, bez Androida: czy słowo pasuje do zdania po swojej końcówce.

/**
 * Wzorce zdań (`zdanie.bin`, buduje `tools/zdanie.py`). Częste słowa mają własną klasę, reszta klasę swojej końcówki,
 * więc „pisałem gestem” pasuje („-łem” i „-tem”), a „pisałem jestem” nie, nawet gdy takiej pary słów nigdy nie było.
 */
class SentenceShape(private val data: ByteArray) {
    private val ids = HashMap<String, Int>()
    private val ends = HashMap<String, Int>()
    private val n: Int
    private val first: Int
    private val table: Int

    init {
        require(data.size > 16 && String(data, 0, 4) == "VZDA")
        fun int(at: Int) = (0..3).fold(0) { a, i -> a or ((data[at + i].toInt() and 0xFF) shl (8 * i)) }
        val words = int(4)
        n = 2 + words + int(8)
        first = 16 + int(12)
        table = (n * n + 1) / 2
        String(data, 16, int(12)).split('\n').forEachIndexed { i, w -> (if (i < words) ids else ends)[w] = i + 2 }
    }

    private fun kind(w: String): Int = when {
        w.isEmpty() -> START
        else -> ids[w] ?: ends[w.takeLast(3)] ?: ends[w.takeLast(2)] ?: OTHER
    }

    private fun level(at: Int, a: Int, b: Int): Float {
        val i = a * n + b
        val v = data[at + i / 2].toInt() and 0xFF
        return ((if (i % 2 == 0) v and 15 else v shr 4) - 8) * STEP
    }

    /** O ile bitów częściej niż zwykle takie słowo stoi po [prev], a przed nim [prev2] ("" to początek zdania). Małe litery. */
    fun fits(prev2: String, prev: String): (String) -> Float {
        val a = kind(prev)
        val b = kind(prev2)
        return { w ->
            val c = kind(w)
            val v = level(first, a, c) + if (a == START) 0f else level(first + table, b, c)
            // W tekstach przed „więc” stoi przecinek, a na telefonie często go nie ma: spójnik pasuje po każdym słowie.
            if (w in CLAUSE) maxOf(v, 0f) else v
        }
    }

    /** To samo tylko po [prev], bez słowa wcześniej. */
    fun after(prev: String, w: String): Float = level(first, kind(prev), kind(w)).let { if (w in CLAUSE) maxOf(it, 0f) else it }

    companion object {
        val CLAUSE = "więc że ale bo żeby czy gdy gdyż jeśli jeżeli ponieważ który która które których którzy którą którego której którym aby czyli lecz chociaż dlatego kiedy".split(' ').toSet()
        private const val START = 0
        private const val OTHER = 1
        private const val STEP = 0.75f
    }
}
