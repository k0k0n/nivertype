package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitsTest {
    private val dict by lazy { Dictionary.parse(File("src/main/assets/slowa.txt").readText()) }

    @Test
    fun nawyki() {
        val p = UserPairs()
        assertNull("bez pisania nic nie wiemy", Habits(p, dict).gain("na"))
        repeat(40) { p.learn("na", "widżet") }
        repeat(40) { p.learn("to", "jest") }
        val g = Habits(p, dict).gain("na")!!
        assertTrue("po tym słowie ktoś zawsze tak pisze", g("widżet", 0f) > 3f)
        assertTrue("częste u niego, ale nie tutaj", g("jest", 0f) < 1f)
        assertTrue("reszta prawie nie traci", g("dom", 0f) in -1f..0f)
        assertTrue("i tak spodziewane zyskuje mniej", Habits(p, dict).gain("na", 20f)!!.let { it("widżet", 6f) < it("widżet", 0f) })
        p.forget("na", "widżet")
        assertTrue("zapomniana para przestaje działać", Habits(p, dict).gain("na")!!("widżet", 0f) <= 0f)
    }

    @Test
    fun sumyPar() {
        val p = UserPairs(maxPairs = 10)
        assertEquals(0, p.uses)
        repeat(3) { p.learn("a", "b") }
        p.learn("c", "b")
        assertEquals(listOf(4, 4, 3, 1), listOf(p.uses, p.usesOf("b"), p.usesAfter("a"), p.kindsAfter("a")))
        val z = UserPairs.parse(p.serialize())
        assertEquals(4, z.usesOf("b"))
        z.merge(p)
        z.restore(UserPairs.parse("a\tb\t2"))
        assertEquals(6, z.usesOf("b"))
        for (c in 'd'..'z') p.learn("$c", "x")
        assertEquals("po odchudzeniu sumy się zgadzają", p.all().sumOf { it.third }, p.uses)
    }

    @Test
    fun bledy() {
        val m = Mistakes()
        m.learn("Hestem", "gestem")
        assertEquals("raz to może być przypadek", emptyMap<String, Int>(), m.wanted("hestem"))
        m.learn("hestem", "gestem")
        assertEquals(mapOf("gestem" to 2), m.wanted("hestem"))
        repeat(2) { m.refuse("hestem", "jestem") }
        assertEquals(setOf("jestem"), m.refused("Hestem"))
        val z = Mistakes.parse(m.serialize())
        assertEquals(mapOf("gestem" to 2), z.wanted("hestem"))
        assertEquals(setOf("jestem"), z.refused("hestem"))
        // Zmiana zdania: cofnięta własna poprawka przestaje działać.
        z.refuse("hestem", "gestem")
        assertEquals(emptyMap<String, Int>(), z.wanted("hestem"))
        z.merge(m)
        assertEquals(mapOf("gestem" to 2), z.wanted("hestem"))
        z.forget("hestem", "gestem")
        assertEquals(emptyList<Any>(), z.all())
        for (zle in listOf("a\tb", "a b c", "pan1\tpan\t3", "ab\tcd\tx", "ab\tcd\t0")) assertEquals(zle, emptyList<Any>(), Mistakes.parse(zle).all())
        val pelne = Mistakes(most = 3)
        for (c in "abcde") pelne.learn("x$c", "słowo")
        assertEquals("najstarsze odpada", listOf("xc", "xd", "xe"), pelne.all().map { it.first })
    }
}
