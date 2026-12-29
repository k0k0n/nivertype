package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Angielska odmiana i czasy: całe zdania, słowo po słowie, z prawdziwym słownikiem i danymi. */
class EnglishGrammarTest {
    private val d = EnglishTest.dict
    private val f = ContextFixer(d, Neighbors(File("src/main/assets/kontekst_en.bin").readBytes()), EnglishGrammar.load { File("src/main/assets/$it").readBytes() })

    private fun type(text: String): String {
        val w = ArrayList<String>()
        val raw = ArrayList<String>()
        for (word in text.split(' ')) {
            w += (d.correct(word, sentenceStart = w.isEmpty(), fits = f.fits(w.lastOrNull().orEmpty())) ?: word).lowercase()
            raw += word
            val n = w.size
            val one = if (n > 1) f.join(if (n > 2) w[n - 3] else "", w[n - 2], w[n - 1]) else null
            if (one != null) { w.removeAt(n - 1); raw.removeAt(n - 1); w[n - 2] = one; continue }
            if (n > 1) f.fix(if (n > 2) w[n - 3] else "", w[n - 2], w[n - 1], typedA = raw[n - 2], typedB = raw[n - 1])
                ?.let { (x, y) ->
                    // „want go” -> „want to go”: przybyło słowo.
                    w[n - 2] = x
                    w[n - 1] = y.substringBefore(' ')
                    if (' ' in y) { w += y.substringAfter(' '); raw += word }
                }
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

    /** Słowa mylone ze słuchu, zgubione „to” i stałe zwroty. */
    @Test fun mixedUpWordsAreFixed() = check(
        listOf(
            "it's to late" to "it's too late", "you talk to much" to "you talk too much", "its not fair" to "it's not fair",
            "you can by it" to "you can buy it", "i can here you" to "i can hear you", "i do no want that" to "i do not want that",
            "you an me" to "you and me", "and the are here" to "and they are here", "how much people" to "how many people",
            "there is many reasons" to "there are many reasons", "thanks for you help" to "thanks for your help",
            "she is older then me" to "she is older than me", "you know were they are" to "you know where they are",
            "i want go home" to "i want to go home", "i would like have it" to "i would like to have it", "it is more easier" to "it is easier",
            "i am agree" to "i agree", "i'm agree with you" to "i agree with you", "i don't going there" to "i don't go there",
            "did you forgot it" to "did you forget it", "looking forward to hear from you" to "looking forward to hearing from you",
            "he left without say a word" to "he left without saying a word", "i want to login" to "i want to log in",
            "it depends of you" to "it depends on you", "please explain me" to "please explain to me", "i can do it my self" to "i can do it myself",
            "its been a while" to "it's been a while",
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
            "it fails too often", "i think it's just too new", "neither tom nor mary", "there was lots of stuff", "at the end of its life",
            "nothing like that", "do you guys want it", "he quit his job", "it goes to many people", "this is your doing", "all your talking",
            "make it look like that", "it would be quite nice", "from day to day", "is there going to be more", "over their heads", "each other then",
            "she need not worry", "does he still have it", "he had had enough", "i know that that is true", "no more better days", "to the best of my knowledge",
            "i need help with this", "what a lovely day", "the more the better", "i was going to sleep", "he is used to working", "one of these is mine",
            "if this were true", "she told me about it", "we have to talk", "are you sure about that", "you have no idea", "i do not know",
            "what you did destroyed him", "i got an a in physics", "he is wasting its time and money", "we are pretty much friends",
            "get it in in time", "what it is is a mistake", "i don't freaking know",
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
