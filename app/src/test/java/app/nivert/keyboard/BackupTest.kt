package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private val dane = BackupData(
        words = "klawisz\t5\nżółwik\t2",
        pairs = "idę\tspać\t4\n",
        shortcuts = "zw\tzaraz wracam",
        pins = "ul. Długa 5\\nKraków\n😀",
    )
    // Mało powtórzeń, żeby test był szybki; jeden test sprawdza prawdziwą liczbę.
    private fun szyfruj(haslo: String = "tajne hasło") = Backup.encrypt(dane, haslo, iterations = 10)

    @Test
    fun `zapis i odczyt`() {
        assertEquals(dane, Backup.decrypt(szyfruj(), "tajne hasło"))
        assertEquals(dane, Backup.decrypt(Backup.encrypt(dane, "tajne hasło"), "tajne hasło"))
        assertEquals(BackupData(), Backup.decrypt(Backup.encrypt(BackupData(), "x", 10), "x"))
        assertEquals(listOf(2, 1, 1, 2), dane.counts())
    }

    @Test
    fun `polska litera w hasle zapisana dwoma znakami to to samo haslo`() {
        assertEquals(dane, Backup.decrypt(szyfruj("mysz ó"), "mysz o\u0301"))
    }

    @Test
    fun `w pliku nie widac tresci i kazdy jest inny`() {
        val a = szyfruj()
        val jawne = String(a, Charsets.ISO_8859_1)
        for (s in listOf("klawisz", "zaraz", "Kra", "tajne")) assertFalse(s, jawne.contains(s))
        assertFalse(a.contentEquals(szyfruj()))
    }

    @Test
    fun `zle haslo i kazda zmiana pliku sa odrzucane`() {
        val plik = szyfruj()
        assertThrows(Backup.BadPassword::class.java) { Backup.decrypt(plik, "Tajne hasło") }
        for (i in plik.indices) {
            val zly = plik.copyOf()
            zly[i] = (zly[i].toInt() xor 1).toByte()
            // Bajty liczby powtórzeń: wysokie wartości odrzucamy od razu, zamiast liczyć.
            val e = assertThrows(Exception::class.java) { Backup.decrypt(zly, "tajne hasło") }
            assertTrue("$i: $e", e is Backup.BadPassword || e is Backup.BadFile)
        }
        assertThrows(Backup.BadPassword::class.java) { Backup.decrypt(plik.copyOf(plik.size - 1), "tajne hasło") }
        for (zly in listOf(ByteArray(0), ByteArray(500), plik.copyOf(40))) {
            assertThrows(Backup.BadFile::class.java) { Backup.decrypt(zly, "tajne hasło") }
        }
    }

    @Test
    fun `kopia z Vertokey dalej sie wczytuje`() {
        assertEquals(dane, Backup.decrypt(Backup.encryptOld(dane, "tajne hasło", 10), "tajne hasło"))
    }

    @Test
    fun `scalanie niczego nie kasuje`() {
        val telefon = BackupData("klawisz\t2\nnowe\t3", "idę\tdo\t9\nidę\tspać\t7\n", "zw\tzaraz będę\nnr\t123", "mój")
        val razem = telefon.merge(dane)
        val w = UserWords.parse(razem.words)
        assertEquals(listOf(5, 3, 2), listOf("klawisz", "nowe", "żółwik").map(w::count))
        val p = UserPairs.parse(razem.pairs)
        assertEquals(7, p.count("idę", "spać"))
        assertEquals(9, p.count("idę", "do"))
        val s = Shortcuts.parse(razem.shortcuts)
        assertEquals("zaraz będę", s["zw"])
        assertEquals("123", s["nr"])
        assertEquals("mój\nul. Długa 5\\nKraków\n😀", razem.pins)
        // Drugi raz ta sama kopia: bez zmian.
        assertEquals(razem.counts(), razem.merge(dane).counts())
        assertEquals(razem.pins, razem.merge(dane).pins)
        assertEquals(5, UserWords.parse(razem.merge(dane).words).count("klawisz"))
    }

    @Test
    fun `scalanie trzyma limity i odrzuca smieci`() {
        val duzo = BackupData(
            words = "ok1\t5\ndobre\t-3\nfajne\t2\n",
            pins = (1..50).joinToString("\n") { "t$it" } + "\n" + "x".repeat(Clips.MAX_PIN_TEXT + 1),
        )
        val r = BackupData(pins = "mój").merge(duzo)
        assertEquals(listOf(1, 0, 0, Clips.MAX_PINS), r.counts())
        assertTrue(r.pins.startsWith("mój\nt1\n"))
    }
}
