package app.nivert.keyboard

// Czysty Kotlin, bez Androida: jak pisze właściciel telefonu.

/**
 * Nawyki z par słów nauczonych w telefonie ([UserPairs]): które słowa i w jakiej kolejności ktoś pisze częściej niż inni.
 * Im więcej napisane, tym więcej znaczą, ale nigdy nie zagłuszają słownika i zdania.
 */
class Habits(private val pairs: UserPairs, private val dict: Dictionary, private val most: Float = TRUST, private val slow: Float = SLOW, private val near: Float = NEAR) {
    /**
     * O ile bitów (log2) słowo zyskuje po [prev], bo ten ktoś tak pisze. [fits]: ile bitów daje mu już samo zdanie
     * (słowo i tak spodziewane zyskuje mniej). [top]: najwyżej tyle bitów. Null, gdy wiemy jeszcze za mało.
     */
    fun gain(prev: String, top: Float = MOST): ((String, Float) -> Float)? {
        val n = pairs.uses
        if (n < ENOUGH) return null
        val p = Words.lower(prev)
        val after = pairs.usesAfter(p)
        val kinds = pairs.kindsAfter(p)
        // Dużo napisane w ogóle albo dużo właśnie po tym słowie.
        val trust = most * maxOf(n / (n + slow), after / (after + near))
        return { w, fits ->
            val own = pairs.usesOf(w) / n.toFloat()
            // Słowa, które już stały po tym poprzednim, a resztę szansy dostają jego zwykłe słowa.
            val here = if (after == 0) own else (pairs.count(p, w) + kinds * own) / (after + kinds)
            val rank = dict.rankOf(w)
            val usual = 1f / (10f * ((if (rank < 0) UNKNOWN else rank) + 10f))
            val sentence = pow2(fits.coerceIn(-MOST, MOST))
            (log2(((1 - trust) * sentence + trust * here / usual) / sentence)).coerceIn(-1f, top)
        }
    }

    private fun log2(x: Float) = (Math.log(x.toDouble()) / LN2).toFloat()
    private fun pow2(x: Float) = Math.pow(2.0, x.toDouble()).toFloat()

    companion object {
        /** Tyle słów trzeba napisać, zanim nawyki w ogóle się odezwą. */
        private const val ENOUGH = 30
        private const val TRUST = 0.5f
        private const val SLOW = 400f
        private const val NEAR = 20f
        private const val UNKNOWN = 50_000
        /** Najwięcej bitów z nawyku przy poprawkach, pasku i gestach. */
        const val MOST = 8f
        private const val LN2 = 0.6931471805599453
    }
}
