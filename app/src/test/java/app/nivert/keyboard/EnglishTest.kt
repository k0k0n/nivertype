package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pisanie po angielsku na prawdziwym słowniku. */
class EnglishTest {
    private val d = dict

    private fun fix(w: String) = d.correct(w, pair = { a, b -> "$a $b" in setOf("thank you", "in the", "of the", "i am") }) ?: w

    @Test fun contractionsNeedNoApostrophe() {
        for ((a, b) in listOf(
            "dont" to "don't", "Dont" to "Don't", "cant" to "can't", "wont" to "won't", "im" to "I'm", "ive" to "I've", "youre" to "you're",
            "didnt" to "didn't", "doesnt" to "doesn't", "isnt" to "isn't", "thats" to "that's", "theyre" to "they're", "wouldnt" to "wouldn't",
            "do'nt" to "don't", "didnr" to "didn't", "couldve" to "could've",
        )) assertEquals(a, b, fix(a))
    }

    @Test fun singleIIsCapital() {
        assertEquals("I", fix("i"))
        assertEquals("I'm", fix("i'm"))
        assertEquals("I", fix("I"))
        assertEquals("a", fix("a"))
        assertNull("cofnięte zostaje", d.correct("i", keep = setOf("i")))
    }

    @Test fun commonTypos() {
        val wrong = listOf(
            "teh" to "the", "recieve" to "receive", "becuase" to "because", "definately" to "definitely", "tomorow" to "tomorrow",
            "wierd" to "weird", "alot" to "a lot", "thabks" to "thanks", "hwllo" to "hello", "tge" to "the", "yiu" to "you",
            "beautifull" to "beautiful", "goverment" to "government", "seperate" to "separate", "freind" to "friend", "wjat" to "what",
            "monday" to "Monday", "english" to "English", "thankyou" to "thank you", "inthe" to "in the", "probaly" to "probably",
            "interesing" to "interesting", "restaraunt" to "restaurant", "tonigth" to "tonight", "somthing" to "something",
        ).mapNotNull { (a, b) -> fix(a).takeIf { it != b }?.let { "$a -> $it, a nie $b" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun goodWordsStay() {
        for (w in listOf(
            "well", "were", "its", "ill", "shell", "organise", "organize", "colour", "color", "gonna", "lol", "btw", "ghosted", "podcast", "mum's",
            "niece", "nested", "omw", "vibes", "mark", "will", "may", "their", "there",
        )) assertEquals(w, w, fix(w))
    }

    @Test fun polishRulesStayPolish() {
        assertFalse("bez rozdzielania „nie”", fix("niemam").startsWith("nie "))
        assertNull(TextLogic.smartPunctuation("'", "don", Lang.EN))
        assertEquals("“", TextLogic.smartPunctuation("\"", "say ", Lang.EN)?.text)
        assertEquals("„", TextLogic.smartPunctuation("\"", "mówi ")?.text)
        assertTrue(TextLogic.spaceIsExtra("the ", Lang.EN))
        assertFalse(TextLogic.spaceIsExtra("to ", Lang.EN))
        val en = Layouts.build(Page.NUMBERS, 1000f, 0f, 100f, 0f, 0f, lang = Lang.EN).map { it.label }
        assertTrue("$" in en && "zł" !in en)
        assertEquals("1", TextLogic.variantsOf("q", lang = Lang.EN).first())
        assertEquals("3", TextLogic.variantsOf("e", lang = Lang.EN).first())
        assertEquals("ę", TextLogic.variantsOf("e").first())
    }

    @Test fun apostropheIsPartOfTheWord() {
        assertEquals("don't", Words.currentWord("I don't"))
        assertEquals("don’t", Words.currentWord("I don’t"))
        assertEquals("t", Words.currentWord("'t"))
        assertEquals("", Words.currentWord("don'"))
        assertEquals("don't", Words.previousWord("I don't "))
        assertEquals("n't", Words.wordAfter("n't go"))
        assertEquals("n", Words.wordAfter("n' go"))
        assertEquals(listOf("don't"), d.suggest("dont", 1))
    }

    @Test fun learnedPairsKeepApostrophes() {
        val p = UserPairs()
        repeat(2) { p.learn("don’t", "worry") }
        assertEquals(listOf("worry"), UserPairs.parse(p.serialize()).next("don't"))
    }

    @Test fun olderBackupsStillOpen() {
        val new = BackupData("a\t2", "to\tjest\t3\n", "", "", "thank\tyou\t4\n")
        assertEquals(new, Backup.decrypt(Backup.encrypt(new, "hasłohasło", 10), "hasłohasło"))
        assertEquals(2, new.counts()[1])
        assertEquals(new.pairsEn, BackupData().merge(new).pairsEn)
    }

    /** Poprawki z sąsiednich słów na prawdziwych danych. */
    @Test fun neighborsDecide() {
        val f = ContextFixer(d, Neighbors(File("src/main/assets/kontekst_en.bin").readBytes()), null)
        for ((a, b) in listOf(
            "|their going" to "they're going", "is|taller then" to "taller than", "|its a" to "it's a", "should|of known" to "have known",
            "let me|no when" to "know when",
        )) {
            val (prev, pair) = a.split('|')
            val (x, y) = pair.split(' ')
            val got = f.fix(prev.substringAfterLast(' '), x, y) ?: (x to y)
            assertEquals(a, b, "${got.first} ${got.second}")
        }
        for (ok in listOf("their house", "than me", "its color", "your car", "my friend", "to go", "were you")) {
            val (x, y) = ok.split(' ')
            assertNull(ok, f.fix("", x, y))
        }
    }

    @Test fun nextWords() {
        val n = NextWords.parse(File("src/main/assets/pary_en.txt").readBytes())
        assertTrue("you" in n.suggest("thank"))
        assertTrue("know" in n.suggest("don't"))
        assertTrue("bez wulgaryzmów", n.suggest("what", limit = 20).none { it.startsWith("fuck") })
    }

    companion object { val dict by lazy { Dictionary.parse(File("src/main/assets/slowa_en.txt").readText(), Lang.EN) } }
}
