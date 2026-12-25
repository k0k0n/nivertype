package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChangesTest {

    @Test
    fun czytaListe() {
        val c = Changes.parse("Wstęp\n- bez wersji\n# 0.32 (32)\n- jeden\r\n-bez spacji\n-  dwa \n\n# 1.0.0 (40)\n- \n# zła\n- trzy")
        assertEquals(listOf("0.32", "1.0.0"), c.map { it.version })
        assertEquals(listOf("jeden", "dwa"), c[0].items)
        assertEquals(listOf("trzy"), c[1].items)
        assertTrue(Changes.parse("Build z gałęzi (abc)").isEmpty())   // opisy starych wydań
    }

    @Test
    fun tylkoNowsze() {
        val c = Changes.parse("# 0.34 (34)\n- d\n# 0.33 (33)\n- c\n# 0.32 (32)\n- b\n# 0.31 (31)\n- a")
        assertEquals(listOf(33L, 32L), Changes.between(c, installed = 31, upTo = 33).map { it.code })
    }

    @Test
    fun limity() {
        val c = Changes.parse("# 0.1 (1)\n" + "- ${"x".repeat(5000)}\n".repeat(100))
        assertEquals(20, c[0].items.size)
        assertTrue(c[0].items.all { it.length <= 300 })
        assertEquals("ab", Changes.parse("# 0.1 (1)\n- a\u0007b")[0].items[0])
    }

    /** Każde wydanie musi mieć opis: pierwszy wpis to wersja z build.gradle.kts. */
    @Test
    fun prawdziwyPlik() {
        val c = Changes.parse(File("src/main/assets/zmiany.txt").readText())
        val gradle = File("build.gradle.kts").readText()
        assertEquals(Regex("versionCode = (\\d+)").find(gradle)!!.groupValues[1].toLong(), c[0].code)
        assertEquals(Regex("versionName = \"(.+)\"").find(gradle)!!.groupValues[1], c[0].version)
        assertTrue(c.all { it.items.isNotEmpty() })
        assertEquals(c.map { it.code }.sortedDescending(), c.map { it.code })
    }
}
