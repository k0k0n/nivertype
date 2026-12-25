package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EmojiTest {

    private val cats = listOf(Category("a", 0, "1 2 3 4 5"), Category("b", 0, "6 7"))
    private val grid = EmojiGrid(4, cats)

    @Test
    fun kategoriaZaczynaSieOdNowegoRzedu() {
        assertEquals(listOf(0, 2), grid.startRow.toList())
        assertEquals(3, grid.rows)
        assertEquals("5", grid.at(1, 0))
        assertNull(grid.at(1, 1))
        assertEquals("6", grid.at(2, 0))
    }

    @Test
    fun kategoriaDlaRzedu() {
        assertEquals(0, grid.categoryAt(0))
        assertEquals(0, grid.categoryAt(1))
        assertEquals(1, grid.categoryAt(2))
        assertEquals(1, grid.categoryAt(99))
    }

    @Test
    fun pozaSiatkaNicNieMa() {
        assertNull(grid.at(-1, 0))
        assertNull(grid.at(3, 0))
        assertNull(grid.at(0, 4))
    }

    @Test
    fun prawdziweEmojiBezDziurIDuplikatow() {
        val all = Emoji.categories.flatMap { it.items }
        assertTrue(all.size > 400)
        assertEquals(all.size, all.toSet().size)
        // Żaden „emoji” nie jest zwykłą literą ani cyfrą (np. przez literówkę w liście).
        assertTrue(all.none { it.length == 1 && it[0].isLetterOrDigit() })
        assertTrue(Emoji.categories.all { it.icon in it.items })
    }

    // ---------- Szukanie ----------

    private val search by lazy {
        EmojiSearch.parse(File("src/main/assets/emoji_pl.txt").readText(), hints)
    }
    private val hints by lazy { File("src/main/assets/emoji_hasla_pl.txt").readText() }

    @Test
    fun szukanieMaOpisDlaKazdegoEmoji() {
        val all = Emoji.categories.flatMap { it.items }.toSet()
        assertEquals(all.size, search.size)
    }

    @Test
    fun szukaniePoPolsku() {
        assertTrue("❤️" in search.search("serce"))
        assertTrue("😂" in search.search("śmiech"))
        assertTrue("😂" in search.search("smiech"))       // bez ogonków
        assertTrue("🐶" in search.search("pies"))
        assertTrue("🍕" in search.search("pizza"))
        assertTrue("🇵🇱" in search.search("polska"))
        assertEquals("🔥", search.search("ogień").first())
        // Kilka słów: każde musi pasować.
        assertTrue(search.search("czerwone serce").contains("❤️"))
        assertTrue(search.search("xyzzy").isEmpty())
        assertTrue(search.search("  ").isEmpty())
        assertTrue(search.search("s", limit = 5).size <= 5)
    }

    @Test
    fun haslaMajaTylkoEmojiZPanelu() {
        val all = Emoji.categories.flatMap { it.items }.toSet()
        val words = HashSet<String>()
        for (line in hints.lines().filter { it.isNotEmpty() }) {
            val (w, e) = line.split('\t')
            assertEquals(line, emptyList<String>(), e.split(' ').filter { it !in all })
            for (x in w.split(", ")) assertTrue("dwa razy: $x", words.add(x))
        }
        assertTrue(EmojiSearch.POPULAR.all { it in all })
    }

    @Test
    fun codzienneSlowa() {
        for ((q, e) in listOf("serc" to "❤️", "serduszko" to "❤️", "smutno" to "😢", "dzięki" to "🙏", "xd" to "😂", "psy" to "🐶",
            "kocham cię" to "❤️", "wkurzony" to "😡", "święta" to "🎄", "zmeczona" to "😴", "ok" to "👌", "nie" to "👎"))
            assertEquals(q, e, search.search(q).first())
        // Inna odmiana i literówki.
        assertTrue("🐱" in search.search("kotkami"))
        assertTrue("🍕" in search.search("pizzę"))
        for (q in listOf("serec", "srce", "sercw")) assertEquals(q, "❤️", search.search(q).first())
        assertTrue("😊" in search.search("usmeich"))
    }

    // ---------- Ostatnie ----------

    @Test
    fun ostatnieEmoji() {
        val r = RecentEmoji(max = 3)
        r.use("😀"); r.use("🐶"); r.use("😀")
        assertEquals(listOf("😀", "🐶"), r.items)
        r.use("🍕"); r.use("❤️")
        assertEquals(listOf("❤️", "🍕", "😀"), r.items)
        assertTrue(r.dirty)
        val back = RecentEmoji.parse(r.serialize(), max = 3)
        assertEquals(r.items, back.items)
        assertTrue(!r.dirty)
        r.clear()
        assertTrue(r.items.isEmpty())
    }

    @Test
    fun siatkaZOstatnimi() {
        val cats = listOf(Category("🕘", R.string.recent, "😀 🐶")) + Emoji.categories
        val g = EmojiGrid(8, cats)
        assertEquals("😀", g.at(0, 0))
        assertEquals(null, g.at(0, 2))
        assertEquals(1, g.categoryAt(1))
    }
}
