package app.nivert.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AimTest {
    private val keys = HashMap<Char, Pt>().also { m ->
        listOf("qwertyuiop" to 0f, "asdfghjkl" to .5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (l, o) ->
            l.forEachIndexed { i, c -> m[c] = Pt(100f * (i + o + .5f), 150f * (r + .5f)) }
        }
    }
    private val size = Touches.sizeOf(100f, 150f)
    private fun Aim.at(hit: Char, dx: Float, dy: Float = 0f) =
        pick(size, hit, keys.getValue(hit).let { Pt(it.x + dx * 100, it.y + dy * 150) }, keys, 100f, 150f)

    @Test
    fun palec() {
        val a = Aim()
        assertEquals("bez nauki nic się nie zmienia", 'r', a.at('r', -0.45f))
        // Ktoś zwykle trafia o ćwierć klawisza w prawo.
        repeat(60) { for (c in "etaoinr") a.learn(size, c, 0.25f, 0f) }
        assertEquals("lewa krawędź „r” to u niego „e”", 'e', a.at('r', -0.45f))
        assertEquals('r', a.at('r', 0.45f))
        assertEquals("środek klawisza zawsze zostaje", 'r', a.at('r', 0f))
        assertEquals("także na literach, których jeszcze nie było", 'd', a.at('f', -0.45f))
        assertEquals("inny rozmiar uczy się osobno", 'r', a.pick("1x1", 'r', Pt(305f, 75f), keys, 100f, 150f))
        val b = Aim.parse(a.serialize())
        assertEquals('e', b.at('r', -0.45f))
        assertTrue("najwyżej 0,3 klawisza", Aim().also { x -> repeat(500) { x.learn(size, 'e', 1f, 1f) } }.shift(size)!!.all { it <= 0.3f })
        for (zle in listOf("", "a", "1x1\t?\t1\t0\t0", "1x1\ta\t1\tNaN\t0", "1x1\ta\t5\t9\t0")) assertNull(zle, Aim.parse(zle).shift("1x1"))
    }

    /** Uczy się z liter, o które chodziło, a nie z wpisanych. */
    @Test
    fun uczaPoprawki() {
        val a = Aim()
        repeat(40) {
            val t = Touches()
            for (c in "jrst") t.add(c, keys.getValue(if (c == 'r') 'e' else c).let { Pt(it.x + if (c == 'r') 55f else 20f, it.y) }, keys, 100f, 150f)
            t.of("jrst")!!.teach(a, "jest")
        }
        val s = a.shift(size)!!
        assertTrue("„e” wciskane z prawej", s[('e' - 'a') * 2] > 0.25f)
        assertTrue(s[('j' - 'a') * 2] in 0.1f..0.25f)
    }

    private val dict by lazy { Dictionary.parse(File("src/main/assets/slowa.txt").readText()) }
    private val bytes by lazy { File("src/main/assets/model.bin").readBytes() }

    @Test
    fun modelSieUczy() {
        val m = WordModel(bytes, dict)
        val zdanie = listOf("zmień", "mi", "widżet", "na")
        val inne = listOf("idę", "dzisiaj", "do")
        fun ile() = m.fits(zdanie)!!("pulpicie")
        val przed = ile()
        val szkola = m.fits(inne)!!("szkoły")
        repeat(5) { m.learn(zdanie, "pulpicie") }
        assertTrue("po kilku razach wie więcej", ile() > przed + 1)
        assertTrue("podobne zdanie też korzysta", m.fits(listOf("daj", "ikonę", "na"))!!("pulpicie") > WordModel(bytes, dict).fits(listOf("daj", "ikonę", "na"))!!("pulpicie"))
        assertEquals("reszta języka zostaje", szkola, m.fits(inne)!!("szkoły"), 1f)
        m.learn(zdanie, "słowoktóregoniema")
        assertEquals(5, m.lesson.steps)

        val plik = m.lesson.serialize()
        assertFalse(m.lesson.dirty)
        val po = ile()
        val drugi = WordModel(bytes, dict)
        assertTrue(drugi.lesson.take(ModelLesson.parse(plik)!!))
        assertEquals(po, drugi.fits(zdanie)!!("pulpicie"), 0.02f)
        assertFalse("krótsza nauka nie zastępuje dłuższej", m.lesson.take(ModelLesson.parse(plik)!!))
        drugi.forget("pulpicie")
        assertTrue(drugi.fits(zdanie)!!("pulpicie") < po)
        m.lesson.clear()
        assertEquals(przed, ile(), 1e-4f)
        assertFalse("nauka innego modelu nie pasuje", m.lesson.take(ModelLesson(1, m.lesson.inputs, m.lesson.dim, m.lesson.words.size).also { it.steps = 9 }))

        for (zle in listOf("", "abc", "!!", plik.take(200), plik.replaceRange(0, 4, "AAAA"))) assertNull(ModelLesson.parse(zle))
        assertEquals(plik, ModelLesson.longer("", plik))
        assertEquals(plik, ModelLesson.longer(plik, ""))
        assertEquals("", ModelLesson.longer("śmieci", "śmieci"))
        val kopia = Backup.decrypt(Backup.encrypt(BackupData(lesson = plik, mistakes = "ab\tcd\t2"), "haslo123", 10), "haslo123")
        assertEquals(plik, kopia.lesson)
        assertEquals("ab\tcd\t2", kopia.mistakes)
    }
}
