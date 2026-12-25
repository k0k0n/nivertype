package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Angielska odmiana i czasy: całe zdania, słowo po słowie, z prawdziwym słownikiem i danymi. */
class EnglishGrammarTest {
    private val d = EnglishTest.dict
    private val f = ContextFixer(d, Neighbors(File("src/main/assets/kontekst_en.bin").readBytes()), EnglishGrammar)

    private fun type(text: String): String {
        val w = ArrayList<String>()
        val raw = ArrayList<String>()
        for (word in text.split(' ')) {
            w += (d.correct(word, sentenceStart = w.isEmpty(), fits = f.fits(w.lastOrNull().orEmpty())) ?: word).lowercase()
            raw += word
            val n = w.size
            if (n > 1) f.fix(if (n > 2) w[n - 3] else "", w[n - 2], w[n - 1], typedA = raw[n - 2], typedB = raw[n - 1])
                ?.let { w[n - 2] = it.first; w[n - 1] = it.second }
        }
        return w.joinToString(" ")
    }

    private fun check(pairs: List<Pair<String, String>>) =
        assertEquals(emptyList<String>(), pairs.mapNotNull { (a, b) -> type(a).takeIf { it != b }?.let { "$a -> $it, a nie $b" } })

    @Test fun mistakesAreFixed() = check(
        listOf(
            "he go to school" to "he goes to school",
            "she have a dog" to "she has a dog",
            "he don't know" to "he doesn't know",
            "she don't like it" to "she doesn't like it",
            "it work fine" to "it works fine",
            "i think it look good" to "i think it looks good",
            "he want to come" to "he wants to come",
            "she say hello" to "she says hello",
            "you was right" to "you were right",
            "we was there" to "we were there",
            "they was late" to "they were late",
            "they is my friends" to "they are my friends",
            "i is happy" to "i am happy",
            "i are tired" to "i am tired",
            "people is strange" to "people are strange",
            "these is mine" to "these are mine",
            "everyone are here" to "everyone is here",
            "did you went there" to "did you go there",
            "did he saw it" to "did he see it",
            "did she told you" to "did she tell you",
            "i didn't went" to "i didn't go",
            "i didnt saw him" to "i didn't see him",
            "she didn't knew" to "she didn't know",
            "we didn't had time" to "we didn't have time",
            "he doesn't likes me" to "he doesn't like me",
            "she doesn't has it" to "she doesn't have it",
            "does he has a car" to "does he have a car",
            "does she likes you" to "does she like you",
            "he can swims" to "he can swim",
            "she can goes now" to "she can go now",
            "i will went home" to "i will go home",
            "i couldn't found it" to "i couldn't find it",
            "i can't believed it" to "i can't believe it",
            "you should went" to "you should go",
            "i have went there" to "i have gone there",
            "i have saw it" to "i have seen it",
            "she has ate already" to "she has eaten already",
            "he has took my phone" to "he has taken my phone",
            "have you saw him" to "have you seen him",
            "i've never saw that" to "i've never seen that",
            "i have be there" to "i have been there",
            "i've be busy" to "i've been busy",
            "have you see it" to "have you seen it",
            "i have finish it" to "i have finished it",
            "she has already finish" to "she has already finished",
            "he's went home" to "he's gone home",
            "i want to went" to "i want to go",
            "i'm go home" to "i'm going home",
            "i am go home" to "i am going home",
            "i going to work" to "i'm going to work",
            "they going to school" to "they're going to school",
            "a apple" to "an apple",
            "an car" to "a car",
            "it takes a hour" to "it takes an hour",
            "an university" to "a university",
            "a old friend" to "an old friend",
            "your welcome" to "you're welcome",
            "were are you" to "where are you",
        )
    )

    /** Zdania, które wyglądają podobnie do błędów, a są dobre. */
    @Test fun goodSentencesStay() = check(
        listOf(
            "where did he go", "where'd he go", "make it work", "let it go", "one of you is right", "if i were you", "he wishes he were here",
            "my name is anna and he and she live here", "how dare he say that", "what do you got", "did you used to smoke", "i'll have you know",
            "all we had went well", "will went home", "it takes an hour", "a european car", "an mri scan", "a unique idea",
            "an unimportant thing", "what does she want", "could he have known", "he need not go", "they were late", "does it work",
            "i have never seen that", "he has gone home", "she suggested he go home", "you and i are friends", "what you do is great",
            "i used to go there", "i want to go", "we have work to do", "i had to go", "he read it", "she put it there",
        ).map { it to it }
    )

    /** Reguła poprawiła słowo, a następne nie może tego cofnąć. */
    @Test fun nextWordKeepsTheFix() {
        assertEquals("she has eaten all of it", type("she has ate all of it"))
        assertEquals("she doesn't know", type("she dont know"))
        assertEquals("he likes it a lot", type("he liek it a lot"))
        assertEquals("he goes to the shop but she doesn't know", type("he go to the shop but she don't know"))
    }
}
