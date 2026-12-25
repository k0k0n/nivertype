package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {

    private val width = 1080f
    private val top = 120f
    private val rowH = 150f

    private fun build(page: Page) = Layouts.build(page, width, top, rowH, 16f, 30f)

    private fun rowsOf(keys: List<Key>) = keys.groupBy { it.cellT }.toSortedMap().values.toList()

    // ---------- Układ ----------

    @Test
    fun literyMajaPolskieQwerty() {
        val keys = build(Page.LETTERS)
        val rows = rowsOf(keys)
        assertEquals(4, rows.size)
        assertEquals("qwertyuiop", rows[0].joinToString("") { it.label })
        assertEquals("asdfghjkl", rows[1].joinToString("") { it.label })
        assertEquals(
            listOf(KeyType.SHIFT) + List(7) { KeyType.CHAR } + KeyType.BACKSPACE,
            rows[2].map { it.type },
        )
        assertEquals("zxcvbnm", rows[2].filter { it.type == KeyType.CHAR }.joinToString("") { it.label })
        assertEquals(
            listOf(KeyType.PAGE, KeyType.GLOBE, KeyType.SPACE, KeyType.ENTER),
            rows[3].map { it.type },
        )
    }

    @Test
    fun kazdyWierszWypelniaCalaSzerokoscBezDziur() {
        for (page in Page.values()) {
            for (row in rowsOf(build(page))) {
                assertEquals(0f, row.first().cellL, 0.01f)
                assertEquals(width, row.last().cellR, 0.5f)
                row.zipWithNext { a, b -> assertEquals(a.cellR, b.cellL, 0.01f) }
            }
        }
    }

    @Test
    fun widocznyKlawiszLezyWSwoimPoluDotyku() {
        for (page in Page.values()) {
            for (k in build(page)) {
                assertTrue(k.l >= k.cellL && k.r <= k.cellR && k.l < k.r)
                assertTrue(k.t >= k.cellT && k.b <= k.cellB && k.t < k.b)
            }
        }
    }

    @Test
    fun przyciskiStronProwadzaWeWlasciweMiejsca() {
        fun targets(p: Page) = build(p).filter { it.type == KeyType.PAGE }.map { it.label to it.target }
        assertEquals(listOf("?123" to Page.NUMBERS), targets(Page.LETTERS))
        assertEquals(listOf("=\\<" to Page.SYMBOLS, "ABC" to Page.LETTERS), targets(Page.NUMBERS))
        assertEquals(listOf("?123" to Page.NUMBERS, "ABC" to Page.LETTERS), targets(Page.SYMBOLS))
    }

    @Test
    fun klawiszeObokSpacji() {
        fun bottom(e: BottomRow) = rowsOf(Layouts.build(Page.LETTERS, width, top, rowH, 16f, 30f, e)).last()
        val dot = bottom(BottomRow(Extra.GLOBE, Extra.PERIOD))
        assertEquals(
            listOf(KeyType.PAGE, KeyType.GLOBE, KeyType.SPACE, KeyType.CHAR, KeyType.ENTER),
            dot.map { it.type },
        )
        assertEquals(".", dot[3].label)
        val none = bottom(BottomRow(Extra.NONE, Extra.NONE))
        assertEquals(listOf(KeyType.PAGE, KeyType.SPACE, KeyType.ENTER), none.map { it.type })
        assertEquals(",", bottom(BottomRow(Extra.COMMA, Extra.NONE))[1].label)
        // Klawisze 123 i Enter mają tę samą szerokość niezależnie od dodatków.
        for (row in listOf(dot, none)) {
            assertEquals(width * 0.125f, row.first().cellR - row.first().cellL, 0.5f)
            assertEquals(width * 0.175f, row.last().cellR - row.last().cellL, 0.5f)
            assertEquals(width, row.last().cellR, 0.5f)
        }
    }

    @Test
    fun mikrofonPoLewej() {
        val b = BottomRow(Extra.EMOJI, Extra.MIC).micToLeft()
        assertEquals(BottomRow(Extra.EMOJI, Extra.NONE, Extra.MIC), b)
        assertEquals(BottomRow(Extra.MIC, Extra.NONE), BottomRow(Extra.NONE, Extra.MIC).micToLeft())
        assertEquals(BottomRow(Extra.EMOJI, Extra.PERIOD), BottomRow(Extra.EMOJI, Extra.PERIOD).micToLeft())
        fun row(e: BottomRow) = rowsOf(Layouts.build(Page.LETTERS, width, top, rowH, 16f, 30f, e)).last()
        val old = row(BottomRow(Extra.EMOJI, Extra.MIC))
        val now = row(b)
        assertEquals(listOf(KeyType.PAGE, KeyType.EMOJI, KeyType.MIC, KeyType.SPACE, KeyType.ENTER), now.map { it.type })
        // Spacja sięga entera, jest szersza niż wcześniej, a 123 i enter stoją w miejscu.
        val s = now[3]
        assertEquals(now[4].cellL, s.cellR, 0.01f)
        assertTrue(s.cellR - s.cellL > old[2].cellR - old[2].cellL)
        assertEquals(old[4].cellL, now[4].cellL, 0.5f)
        assertEquals(old[0].cellR, now[0].cellR, 0.5f)
        // Wybór w ustawieniach: ten sam klawisz nie stoi w dwóch miejscach.
        assertEquals(BottomRow(Extra.MIC, Extra.NONE), b.with(0, Extra.MIC))
        assertEquals(BottomRow(Extra.NONE, Extra.NONE, Extra.MIC), b.with(0, Extra.NONE))
    }

    @Test
    fun rzadCyfr() {
        for (p in Page.values()) {
            val plain = rowsOf(Layouts.build(p, width, top, rowH, 16f, 30f))
            val rows = rowsOf(Layouts.build(p, width, top, rowH, 16f, 30f, digitsH = 100f))
            assertEquals(5, rows.size)
            assertEquals("1234567890", rows[0].joinToString("") { it.label })
            assertEquals(top + 100f, rows[1].first().cellT, 0.01f)
            assertEquals(plain.last().last().cellB + 100f, rows.last().last().cellB, 0.01f)
            // Cyfry nie powtarzają się w drugim rzędzie, reszta stoi jak bez nich.
            assertTrue(rows[1].none { it.label.any(Char::isDigit) })
            assertEquals(plain.drop(1).map { r -> r.map { it.label } }, rows.drop(2).map { r -> r.map { it.label } })
        }
        assertEquals(listOf("ę", "é"), TextLogic.variantsOf("e", digits = false).take(2))
        assertTrue(TextLogic.variantsOf("q", digits = false).isEmpty())
    }

    @Test
    fun paskEmoji() {
        val bar = Layouts.emojiBar(listOf("😀", "🐶"), width, 500f, rowH, 16f, 30f)
        assertEquals(listOf(KeyType.PAGE, KeyType.EMOJI_TAB, KeyType.EMOJI_TAB, KeyType.BACKSPACE), bar.map { it.type })
        assertEquals(Page.LETTERS, bar.first().target)
        assertEquals(width, bar.last().cellR, 0.5f)
        assertSame(bar[2], Layouts.hit(bar, bar[2].cx, 0f))
        val withEmoji = Layouts.build(Page.LETTERS, width, top, rowH, 16f, 30f, BottomRow(Extra.EMOJI, Extra.NONE))
        assertTrue(withEmoji.any { it.type == KeyType.EMOJI })
    }

    @Test
    fun cyfryMajaZlotowke() {
        assertTrue(build(Page.NUMBERS).any { it.label == "zł" })
    }

    // ---------- Trafianie w klawisze ----------

    @Test
    fun srodekKlawiszaTrafiaWTenKlawisz() {
        for (page in Page.values()) {
            val keys = build(page)
            for (k in keys) assertSame(k, Layouts.hit(keys, k.cx, k.cy))
        }
    }

    @Test
    fun przerwyMiedzyKlawiszamiNieSaMartwe() {
        val keys = build(Page.LETTERS)
        for (row in rowsOf(keys)) {
            val y = (row.first().cellT + row.first().cellB) / 2
            var x = 0f
            while (x < width) {
                val k = Layouts.hit(keys, x, y)
                assertNotNull("pusto przy x=$x", k)
                assertTrue(k in row)
                x += 3f
            }
        }
    }

    @Test
    fun dotykPozaKrawedziaTrafiaWNajblizszyKlawisz() {
        val keys = build(Page.LETTERS)
        val rows = rowsOf(keys)
        assertEquals("q", Layouts.hit(keys, -50f, rows[0].first().cy)?.label)
        assertEquals("p", Layouts.hit(keys, width + 50f, rows[0].first().cy)?.label)
        assertEquals(KeyType.SPACE, Layouts.hit(keys, width / 2, 99999f)?.type)
    }

    @Test
    fun pustyUkladNicNieTrafia() {
        assertEquals(null, Layouts.hit(emptyList(), 10f, 10f))
    }

    // ---------- Warianty ----------

    @Test
    fun pierwszyWariantToPolskiZnak() {
        val polskie = mapOf(
            "a" to "ą", "c" to "ć", "e" to "ę", "l" to "ł", "n" to "ń",
            "o" to "ó", "s" to "ś", "z" to "ż", "x" to "ź",
        )
        for ((key, pl) in polskie) assertEquals(key, pl, TextLogic.variantsOf(key).first())
        assertTrue("ź" in TextLogic.variantsOf("z"))
    }

    @Test
    fun klawiszBezWariantowDajePustaListe() {
        assertTrue(TextLogic.variantsOf("g").isEmpty())
        assertTrue(TextLogic.variantsOf("").isEmpty())
    }

    @Test
    fun cyfryPodGornymRzedem() {
        val row = "qwertyuiop".map { it.toString() }
        assertEquals("1234567890", row.joinToString("") { TextLogic.digitOf(it)!! })
        for (l in row) assertTrue(l, TextLogic.digitOf(l)!! in TextLogic.variantsOf(l))
        // Polski znak zostaje pierwszy, cyfra tuż za nim.
        assertEquals(listOf("ę", "3"), TextLogic.variantsOf("e").take(2))
        assertEquals(listOf("ó", "9"), TextLogic.variantsOf("o").take(2))
        assertEquals("7", TextLogic.variantsOf("u").first())
        assertNull(TextLogic.digitOf("a"))
        assertNull(TextLogic.digitOf("zł"))
        assertNull(TextLogic.digitOf(""))
    }

    // ---------- Wielkie litery ----------

    @Test
    fun wielkieLitery() {
        assertEquals("A", TextLogic.cased("a", true))
        assertEquals("Ą", TextLogic.cased("ą", true))
        assertEquals("a", TextLogic.cased("a", false))
        assertEquals("zł", TextLogic.cased("zł", true))
        assertEquals("ß", TextLogic.cased("ß", true))
        assertEquals("1", TextLogic.cased("1", true))
    }

    // ---------- Podwójna spacja ----------

    @Test
    fun podwojnaSpacjaPoSlowieDajeKropke() {
        assertTrue(TextLogic.doubleSpaceMakesPeriod("o "))
        assertTrue(TextLogic.doubleSpaceMakesPeriod("7 "))
        assertTrue(TextLogic.doubleSpaceMakesPeriod(") "))
        assertTrue(TextLogic.doubleSpaceMakesPeriod("” "))
    }

    @Test
    fun podwojnaSpacjaBezKropkiGdyNieMaSensu() {
        assertFalse(TextLogic.doubleSpaceMakesPeriod(null))
        assertFalse(TextLogic.doubleSpaceMakesPeriod(""))
        assertFalse(TextLogic.doubleSpaceMakesPeriod(" "))
        assertFalse(TextLogic.doubleSpaceMakesPeriod("  "))
        assertFalse(TextLogic.doubleSpaceMakesPeriod(". "))
        assertFalse(TextLogic.doubleSpaceMakesPeriod("ab"))
    }

    // ---------- Kasowanie słowami ----------

    @Test
    fun ostatnieSlowoRazemZeSpacjami() {
        assertEquals(4, TextLogic.lastWordLength("ala ma kota"))
        assertEquals(6, TextLogic.lastWordLength("ala ma kota  "))
        assertEquals(6, TextLogic.lastWordLength("źdźbło"))
        assertEquals(3, TextLogic.lastWordLength("ala"))
        assertEquals(0, TextLogic.lastWordLength(""))
    }

    @Test
    fun kasowanieSlowaKonczySieNaNowejLinii() {
        assertEquals(5, TextLogic.lastWordLength("raz\ndwa\n\n"))
    }

    @Test
    fun cudzyslowyPoPolsku() {
        assertEquals("„", TextLogic.smartPunctuation("\"", "")!!.text)
        assertEquals("„", TextLogic.smartPunctuation("\"", "a ")!!.text)
        assertEquals("„", TextLogic.smartPunctuation("\"", "(")!!.text)
        assertEquals("”", TextLogic.smartPunctuation("\"", "kot")!!.text)
        assertEquals("”", TextLogic.smartPunctuation("\"", "kot.")!!.text)
        assertEquals("’", TextLogic.smartPunctuation("'", "Mac")!!.text)
        assertEquals("‘", TextLogic.smartPunctuation("'", null)!!.text)
    }

    @Test
    fun dwaMyslnikiToPauza() {
        assertEquals(TextLogic.Smart(1, "—"), TextLogic.smartPunctuation("-", "a -"))
        assertEquals(null, TextLogic.smartPunctuation("-", "a "))
        assertEquals(null, TextLogic.smartPunctuation("a", "-"))
    }

    private fun comma(s: String): String? = TextLogic.commaAt(s)?.let { s.substring(0, it) + "," + s.substring(it) }

    @Test
    fun przecinekPrzedSpojnikiem() {
        assertEquals("wiem, że", comma("wiem że"))
        assertEquals("wiem, że ", comma("wiem że "))
        assertEquals("Chciałem, ale", comma("Chciałem ale"))
        assertEquals("idę, bo", comma("idę bo"))
        assertEquals("ty, a", comma("ty a"))
        assertEquals("zobacz, który", comma("zobacz który"))
        assertEquals("nie wiem, gdzie", comma("nie wiem gdzie"))
        assertEquals("Wiem, Że", comma("Wiem Że"))
    }

    @Test
    fun przecinekPrzedPrzyimkiem() {
        assertEquals("dom, w którym", comma("dom w którym"))
        assertEquals("ludzie, z którymi", comma("ludzie z którymi"))
        assertEquals(null, comma("W którym"))
    }

    @Test
    fun bezPrzecinka() {
        assertEquals(null, comma("mimo że"))
        assertEquals(null, comma("chyba że"))
        assertEquals(null, comma("nawet jeśli"))
        assertEquals(null, comma("podczas gdy"))
        assertEquals(null, comma("i że"))
        assertEquals(null, comma("tak że"))
        assertEquals("tak, ale", comma("tak ale"))
        assertEquals(null, comma("wiem, że"))      // już jest
        assertEquals(null, comma("że"))            // początek tekstu
        assertEquals(null, comma("Koniec. Że"))    // po kropce
        assertEquals(null, comma("wiem jak"))      // dwuznaczne: pomijamy
        assertEquals(null, comma("kawa czy"))
        assertEquals(null, comma("wiem żeś"))      // to nie spójnik z listy
    }

    private fun ze(s: String, comma: Boolean = true): String? =
        TextLogic.zeFix(s, comma)?.let { (i, t) -> s.substring(0, i) + t }

    @Test
    fun zeBezOgonkaToZe() {
        assertEquals("wiem, że jest", ze("wiem ze jest"))
        assertEquals("Myślę, że to", ze("Myślę ze to"))
        assertEquals("mówił, że chce", ze("mówił ze chce"))
        assertEquals("wiem, że zrobię", ze("wiem ze zrobię"))
        assertEquals("mimo że jest", ze("mimo ze jest"))     // bez przecinka po "mimo"
        assertEquals("wiem że jest", ze("wiem ze jest", comma = false))
    }

    @Test
    fun zePrzyimekZostaje() {
        assertEquals(null, ze("wyszedł ze szkoły"))
        assertEquals(null, ze("idę ze mną"))
        assertEquals(null, ze("rozmawiam ze sobą"))
        assertEquals(null, ze("ze względu"))
        assertEquals(null, ze("płakał ze złości"))
        assertEquals(null, ze("wrócił ze sklepu"))
        assertEquals(null, ze("wiem że jest"))       // już z ogonkiem
        assertEquals(null, ze("Ze jest"))            // brak słowa przed
        assertEquals(null, ze("wiem ze"))            // jeszcze nie ma następnego słowa
    }

    @Test
    fun znakPoSpacji() {
        fun po(before: String, t: String, ours: Boolean): String {
            val r = TextLogic.punctuationAfterSpace(t, before, ours) ?: return before + t
            return before.dropLast(r.delete) + r.text
        }
        // Z nagrania: „pomysł ?” i „island,  jak”.
        assertEquals("pomysł?", po("pomysł ", "?", false))
        assertEquals("island, ", po("island ", ",", true))
        assertEquals("co?! ", po("co? ", "!", true))
        assertEquals("(tak).", po("(tak) ", ".", false))
        // Buźki i wielokropek po ręcznej spacji zostają.
        assertEquals("super :", po("super ", ":", false))
        assertEquals("super :)", po(po("super ", ":", true), ")", true))
        assertEquals("Hej. .", po("Hej. ", ".", false))
        assertEquals("a  ?", po("a  ", "?", false))
        assertEquals("a?", po("a", "?", false))
    }

    @Test
    fun znakiNaStronie123() {
        val labels = build(Page.NUMBERS).filter { it.type == KeyType.CHAR }.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        // Nic nie zginęło przy przestawianiu.
        for (z in "-/:;()&@\".,?!'".map { it.toString() } + "zł") assertTrue(z, z in labels)
        assertEquals(",", TextLogic.variantsOf(".").first())
    }

    @Test
    fun stronyZeZnakamiJakWGboard() {
        fun rows(p: Page) = rowsOf(Layouts.build(p, width, top, rowH, 16f, 30f, BottomRow(Extra.EMOJI, Extra.NONE, Extra.MIC)))
            .map { r -> r.joinToString(" ") { if (it.type == KeyType.CHAR || it.type == KeyType.PAGE) it.label else it.type.name } }
        assertEquals(
            listOf("1 2 3 4 5 6 7 8 9 0", "@ # zł _ & - + ( ) /", "=\\< * \" ' : ; ! ? BACKSPACE", "ABC , SPACE . ENTER"),
            rows(Page.NUMBERS),
        )
        assertEquals(
            listOf("~ ` | • √ π ÷ × § ∆", "£ € $ ¢ ^ ° = { } \\", "?123 % © ® ™ ✓ [ ] BACKSPACE", "ABC < SPACE > ENTER"),
            rows(Page.SYMBOLS),
        )
        // Wszystko, co było wcześniej, dalej da się wpisać.
        val all = Page.values().flatMap { build(it) }.filter { it.type == KeyType.CHAR }.flatMap { listOf(it.label) + TextLogic.variantsOf(it.label) }
        for (z in "&@/\"()'%;.,?!:-[]{}#^*+=_\\|~<>€$£•") assertTrue("$z", z.toString() in all)
    }

    @Test
    fun noCommaInsideFixedPhrases() {
        for (t in listOf(
            "Od kiedy", "do kiedy", "od a", "To gdzie", "nie ma gdzie", "byle kiedy", "więc jeśli", "w razie gdyby",
            "dopiero gdy", "tym bardziej że",
        )) assertNull(t, TextLogic.commaAt(t))
        assertEquals(4, TextLogic.commaAt("wiem gdzie"))
        assertEquals(4, TextLogic.commaAt("więc ale"))
        assertNull(TextLogic.commaAt("więc że"))
        assertEquals(2, TextLogic.commaAt("to że"))
        assertEquals(3, TextLogic.commaAt("dom w którym"))
    }

    @Test
    fun prepositionZeStays() {
        for (t in listOf("wracam ze mszy", "wrócił ze Lwowa", "jeszcze ze dwa", "wezmę ze trzy", "idę ze lwem"))
            assertNull(t, TextLogic.zeFix(t, true))
        assertEquals(", że trzeba", TextLogic.zeFix("wiem ze trzeba", true)?.second)
    }

    @Test
    fun closingQuoteAndBracketAfterOurSpace() {
        assertEquals(TextLogic.Smart(1, "” "), TextLogic.closingAfterSpace("\"", "powiedział „dzień dobry ", true))
        assertNull(TextLogic.closingAfterSpace("\"", "„tak” i ", true))
        assertEquals(TextLogic.Smart(1, "\" "), TextLogic.closingAfterSpace("\"", "on \"tak ", false))
        assertEquals(TextLogic.Smart(1, ") "), TextLogic.closingAfterSpace(")", "(jutro ", true))
        assertNull(TextLogic.closingAfterSpace(")", "smutno :( ale ", true))
        assertNull(TextLogic.closingAfterSpace(")", "jutro ", true))
    }

    @Test
    fun secondSpaceAfterShortWord() {
        for (t in listOf("tak, a ", "to jest w ", "wiem, że ")) assertTrue(t, TextLogic.spaceIsExtra(t))
        for (t in listOf("dom ", "a", "a  ", "witamina A ", "", "tak. ", "2a ")) assertFalse(t, TextLogic.spaceIsExtra(t))
    }
}
