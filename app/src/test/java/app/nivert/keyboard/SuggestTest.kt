package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SuggestTest {

    // Od najczęstszego.
    private val dict = Dictionary(
        listOf("nie", "się", "że", "ze", "niech", "niego", "kot", "kto", "żółw", "zostać", "seria"),
    )

    // ---------- Pomocnicze ----------

    @Test
    fun foldZdejmujeOgonkiIWielkieLitery() {
        assertEquals("zolw", Words.fold("Żółw"))
        assertEquals("zazolc gesla jazn", Words.fold("zażółć gęślą jaźń"))
        assertEquals("kot", Words.fold("KOT"))
    }

    @Test
    fun biezaceSlowoToLiteryPrzedKursorem() {
        assertEquals("ko", Words.currentWord("ala ma ko"))
        assertEquals("", Words.currentWord("ala ma "))
        assertEquals("żół", Words.currentWord("(żół"))
        assertEquals("", Words.currentWord("kot."))
        assertEquals("", Words.currentWord(""))
        assertEquals("", Words.currentWord(null))
    }

    @Test
    fun wielkoscLiterJakWpisano() {
        assertEquals("kot", Words.matchCase("kot", "ko"))
        assertEquals("Kot", Words.matchCase("kot", "Ko"))
        assertEquals("Kot", Words.matchCase("kot", "K"))
        assertEquals("KOT", Words.matchCase("kot", "KO"))
        assertEquals("Żółw", Words.matchCase("żółw", "Zo"))
    }

    // ---------- Podpowiedzi ----------

    @Test
    fun podpowiedziWedlugCzestosci() {
        assertEquals(listOf("nie", "niech", "niego"), dict.suggest("ni"))
        assertEquals(listOf("kot", "kto"), dict.suggest("k"))
    }

    @Test
    fun bezOgonkowTezTrafia() {
        assertEquals(listOf("żółw"), dict.suggest("zolw"))
        assertEquals(listOf("się", "seria"), dict.suggest("si").plus(dict.suggest("se")))
        assertEquals(listOf("że", "ze", "żółw"), dict.suggest("z"))
    }

    @Test
    fun wpisanyOgonekMusiSieZgadzac() {
        assertEquals(listOf("że", "żółw"), dict.suggest("ż"))
        assertEquals(listOf("żółw"), dict.suggest("żó"))
        // Litera bez ogonka może oznaczać tę z ogonkiem, w drugą stronę już nie.
        assertEquals(listOf("żółw"), dict.suggest("zó"))
        assertEquals(listOf("żółw"), dict.suggest("żo"))
        assertEquals(emptyList<String>(), dict.suggest("kó"))
    }

    @Test
    fun wielkaLiteraWPodpowiedziach() {
        assertEquals(listOf("Nie", "Niech", "Niego"), dict.suggest("Ni"))
        assertEquals(listOf("NIE", "NIECH", "NIEGO"), dict.suggest("NI"))
    }

    @Test
    fun brakPodpowiedzi() {
        assertEquals(emptyList<String>(), dict.suggest(""))
        assertEquals(emptyList<String>(), dict.suggest("xyz"))
        assertEquals(emptyList<String>(), dict.suggest("nie", limit = 0))
        assertEquals(listOf("nie"), dict.suggest("ni", limit = 1))
    }

    @Test
    fun parsowaniePliku() {
        val d = Dictionary.parse("nie\n\n  to \nsię\n")
        assertEquals(3, d.size)
        assertEquals(listOf("to"), d.suggest("t"))
    }

    // ---------- Słowa użytkownika ----------

    @Test
    fun slowoWchodziOdDrugiegoUzycia() {
        val u = UserWords()
        u.learn("Szczepan")
        assertEquals(listOf("seria"), dict.suggest("s", learned = u).filter { it.startsWith("sz") || it == "seria" })
        assertTrue("szczepan" !in dict.suggest("sz", learned = u))
        u.learn("szczepan")
        assertEquals(listOf("szczepan"), dict.suggest("sz", learned = u))
        assertEquals(listOf("Szczepan"), dict.suggest("Szc", learned = u))
    }

    @Test
    fun czestoUzywaneWyprzedzajaSlownik() {
        // Słowa na "kot" są w słowniku na miejscach 1000-1002, przed nimi same inne słowa.
        val big = Dictionary(List(1000) { "abc$it" } + listOf("kot", "kotek", "kotka"))
        val u = UserWords()
        repeat(2) { u.learn("kotlin") }   // ranga 1500: za słabo na trzy słownikowe
        assertEquals(listOf("kot", "kotek", "kotka"), big.suggest("kot", learned = u))
        repeat(20) { u.learn("kotlin") }  // ranga ok. 136: wyprzedza słownik
        assertEquals("kotlin", big.suggest("kot", learned = u).first())
    }

    @Test
    fun niePrzyjmujeSmieci() {
        val u = UserWords()
        u.learn("a")
        u.learn("abc123")
        u.learn("x".repeat(41))
        assertEquals(0, u.size)
        assertEquals(false, u.dirty)
    }

    @Test
    fun zapisIOdczyt() {
        val u = UserWords()
        repeat(3) { u.learn("szczepan") }
        u.learn("kuba")
        assertTrue(u.dirty)
        val text = u.serialize()
        assertEquals(false, u.dirty)
        val back = UserWords.parse(text + "\nzepsuta linia\n\tbez\n")
        assertEquals(2, back.size)
        assertEquals(3, back.count("szczepan"))
        assertEquals(1, back.count("Kuba"))
    }

    @Test
    fun przepelnienieZostawiaNajczestsze() {
        val u = UserWords(maxWords = 10)
        repeat(5) { u.learn("ważne") }
        for (i in 0 until 10) u.learn("slowo" + "abcdefghijk"[i])
        assertTrue(u.size <= 10)
        assertEquals(5, u.count("ważne"))
    }

    @Test
    fun slownikWie() {
        assertTrue(dict.contains("Się"))
        assertTrue(dict.contains("ze"))
        assertTrue(!dict.contains("sie"))
        assertTrue(!dict.contains("szczepan"))
    }

    // ---------- Prawdziwy słownik z APK ----------

    @Test
    fun prawdziwySlownik() {
        val f = File("src/main/assets/slowa.txt")
        assertTrue("brak ${f.absolutePath}", f.exists())
        val d = Dictionary.parse(f.readText())
        assertTrue(d.size > 300000)
        // Z nagrania: dobre słowo było ucinane do „powiadomienia”.
        for (w in listOf("powiadomieniami", "powiadomień", "aplikacjami", "systemowymi")) {
            assertTrue(w, d.contains(w))
            assertNull(w, d.correct(w))
        }
        assertEquals("systemowymi", d.correct("systemowimi"))
        assertEquals("powiadomień", d.correct("powiadomien"))
        assertNull("ucięta końcówka", Dictionary(listOf("powiadomienia")).correct("powiadomieniami"))
        // Zgłoszone z telefonu, a „ck” wycinał kiedyś filtr angielskich słów.
        for (w in listOf("efektywnością", "niemiecki", "grecki", "elegancki", "placki", "idee")) assertTrue(w, d.contains(w))
        assertEquals("się", d.suggest("sie").first())
        assertTrue("żółw" in d.suggest("zolw"))
        assertEquals("dziękuję", d.suggest("dzieku").first())
        assertEquals("Cześć", d.suggest("Czes").first())
        // Literówki bez ogonków wycięte przy budowie słownika.
        assertTrue("sie" !in d.suggest("sie"))
        assertTrue("dziekuje" !in d.suggest("dziekuje"))
        assertTrue("ze" in d.suggest("ze"))
        // Autokorekta na prawdziwym słowniku.
        assertEquals("się", d.correct("sie"))
        assertEquals("dzięki", d.correct("dzieki"))
        assertEquals("jestem", d.correct("jesten"))
        assertEquals("telefon", d.correct("telefno"))
        assertEquals("gdzie", d.correct("gdize"))
        assertEquals(null, d.correct("jestem"))
        assertEquals(null, d.correct("Kasia"))
        // Początek zdania: wielka litera to nie imię.
        assertEquals("Jestem", d.correct("Jesten", sentenceStart = true))
        assertEquals(null, d.correct("Jesten"))
        // Zamienione litery, brakująca litera, dwie literówki.
        assertEquals("potrzebuję", d.correct("potzrebuje"))
        // Przykłady z telefonu (0.11 ich nie poprawiała: słów nie było w słowniku).
        assertEquals("sporadycznie", d.correct("spordaucznie"))
        assertEquals("sporadycznie", d.correct("spodadyczjie"))
        assertEquals("wygodniejsza", d.correct("wygodjiejsza"))
        assertEquals("sensownego", d.correct("zensownwgo"))
        // Brakująca odmiana nie zmienia się na rzadkie słowo z inną końcówką.
        assertEquals(null, d.correct("wyglądowo"))
        // Bez szukania dwóch literówek (pasek podczas pisania) jest szybciej, ale mniej.
        assertEquals(null, d.correct("spodadyczjie", deep = false))
        assertEquals("wszystko", d.correct("wszytsko"))
        assertEquals("pójdziemy", d.correct("pojdzeimy"))
        assertEquals("wieczorem", d.correct("wieczorme"))
        // Literówki, które są w słowniku z napisów, ale bardzo rzadko.
        assertEquals("nie", d.correct("nei"))
        assertEquals("wszystko", d.correct("wszysko"))
        // Zgubiona spacja.
        assertEquals("nie wiem", d.correct("niewiem"))
        assertEquals("Nie mam", d.correct("Niemam", sentenceStart = true))
        // Poprawne słowa i skróty zostają.
        for (w in listOf("niekiedy", "niedobra", "aleja", "nwm", "pzdr", "spoko", "kocham", "rozumiem"))
            assertEquals(w, null, d.correct(w))
        // Od 0.31: nowsze słowa są znane, a nazwy dostają swoją pisownię.
        for (w in listOf("fotowoltaika", "koronawirus", "lajk", "screen", "powerbank", "krindż", "paczkomat", "blik", "nick", "temu", "polska"))
            assertNull(w, d.correct(w))
        for (w in listOf("Wrocław", "Warszawie", "Katowicach", "Zuzia", "Bartkiem", "YouTube", "TikTok", "Netflix", "Ukraina"))
            assertEquals(w, d.correct(w.lowercase()))
        assertTrue("Wrocław" in d.suggest("wrocł"))
        // Rzadkie słowa ze słownika prawie nigdy nie są ruszane (było 4%, ma być < 0,5%).
        val words = f.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val changed = (25000 until words.size).count { i -> d.correct(words[i]).let { it != null && !it.equals(words[i], ignoreCase = true) } }
        assertTrue("zmienione: $changed", changed * 200 < words.size - 25000)
    }

    // ---------- Autokorekta ----------

    @Test
    fun autokorektaDodajeOgonki() {
        assertEquals("się", dict.correct("sie"))
        assertEquals("Się", dict.correct("Sie"))
        assertEquals("żółw", dict.correct("zolw"))
        // Ogonek wpisany ręcznie zostaje: "żólw" też da "żółw", ale "że" nie zmieni się na "ze".
        assertEquals(null, dict.correct("że"))
        assertEquals(null, dict.correct("ze"))
    }

    @Test
    fun autokorektaPoprawiaLiterowke() {
        assertEquals("kot", dict.correct("kit"))     // sąsiedni klawisz
        assertEquals("niego", dict.correct("neigo"))  // zamienione litery
        assertEquals("niego", dict.correct("nieggo")) // litera za dużo
        assertEquals("zostać", dict.correct("zostc")) // litera za mało, ogonek dochodzi
    }

    @Test
    fun autokorektaNieRuszaPewnychSlow() {
        assertEquals(null, dict.correct("kot"))
        assertEquals(null, dict.correct("USA"))
        assertEquals(null, dict.correct("iPhone"))
        assertEquals(null, dict.correct("kit", keep = setOf("kit")))
        assertEquals(null, dict.correct("Kit"))       // wielka litera w środku zdania: tylko ogonki
        assertEquals("Kot", dict.correct("Kit", sentenceStart = true))
        assertEquals(null, dict.correct("kpt"))       // bez samogłoski: skrót, nie literówka
        assertEquals(null, dict.correct("k2t"))
        assertEquals(null, dict.correct("kt"))        // za krótkie na literówkę
        // Jedno przypadkowe użycie literówki jej nie chroni, dwa już tak.
        val u = UserWords()
        u.learn("kit")
        assertEquals("kot", dict.correct("kit", u))
        u.learn("kit")
        assertEquals(null, dict.correct("kit", u))
    }

    @Test
    fun autokorektaNaSlowoUzytkownika() {
        val u = UserWords()
        repeat(3) { u.learn("szczepan") }
        assertEquals("szczepan", dict.correct("szczepin", u))
    }

    @Test
    fun literowki() {
        assertTrue('w' in Typos.neighbors('e') && 'r' in Typos.neighbors('e') && 'd' in Typos.neighbors('e'))
        assertTrue('p' !in Typos.neighbors('e'))
        assertTrue('a' in Typos.neighbors('s') && 'z' in Typos.neighbors('s'))
        assertTrue(Typos.oneEdit("kot", "kto"))
        assertTrue(Typos.oneEdit("kot", "kott"))
        assertTrue(Typos.oneEdit("kot", "ko"))
        assertTrue(Typos.oneEdit("kot", "kit"))
        assertTrue(!Typos.oneEdit("kot", "kot"))
        assertTrue(!Typos.oneEdit("kot", "tok"))
        assertEquals(0, Typos.distance("kot", "kot", 2))
        assertEquals(1, Typos.distance("kot", "kto", 2))
        assertEquals(1, Typos.distance("telefno", "telefon", 2))
        assertEquals(2, Typos.distance("abcd", "badc", 2))
        assertEquals(3, Typos.distance("kot", "pies", 2))
        assertTrue("kto" in Typos.edits("kot") && "kt" in Typos.edits("kot") && "kort" in Typos.edits("kot"))
    }

    @Test
    fun slowoBezOgonkowZNauczonychNieBlokujeKorekty() {
        // W 0.9 "ktore" mogło trafić do nauczonych słów; nie może blokować "które".
        val u = UserWords()
        repeat(5) { u.learn("zolw") }
        assertTrue(dict.isFoldTwin("zolw"))
        assertTrue(!dict.isFoldTwin("żółw"))
        assertTrue(!dict.isFoldTwin("szczepan"))
        assertEquals("żółw", dict.correct("zolw", u))
        assertTrue("zolw" !in dict.suggest("zo", learned = u))
        // Prawdziwe nowe słowo nadal chroni.
        repeat(2) { u.learn("kit") }
        assertEquals(null, dict.correct("kit", u))
    }

    @Test
    fun nazwyMajaSwojaPisownie() {
        val d = Dictionary(listOf("jest", "Wrocław", "Kasia", "YouTube", "kasa"))
        assertEquals("Wrocław", d.correct("wrocław"))
        assertEquals("Wrocław", d.correct("wroclaw"))
        assertEquals("Wrocław", d.correct("wrocłsw"))          // literówka i wielka litera naraz
        assertEquals("YouTube", d.correct("youtube"))
        assertEquals("YouTube", d.correct("Youtube"))
        for (w in listOf("Wrocław", "WROCŁAW", "YouTube", "jest", "Kasia")) assertNull(w, d.correct(w))
        assertNull("cofnięte", d.correct("wrocław", keep = setOf("wrocław")))
        assertEquals(listOf("Wrocław"), d.suggest("wro"))
        assertEquals(listOf("WROCŁAW"), d.suggest("WRO"))
        assertTrue(d.contains("wrocław") && d.contains("Wrocław"))
        assertEquals("jest", d.display("jest"))
        val u = UserWords()
        repeat(3) { u.learn("Wrocław") }
        assertEquals(listOf("Wrocław"), d.suggest("wro", learned = u))   // bez drugiej wersji małą literą
    }

    // ---------- Zamiana tekstu ----------

    @Test
    fun skroty() {
        val s = Shortcuts()
        assertTrue(s.put("zw", "zaraz wracam"))
        assertTrue(s.put("Pzdr", "Pozdrawiam serdecznie!"))
        assertEquals("zaraz wracam", s.expand("zw"))
        assertEquals("Zaraz wracam", s.expand("Zw"))          // początek zdania
        assertEquals("Pozdrawiam serdecznie!", s.expand("pzdr")) // wielkość skrótu bez znaczenia
        assertEquals(null, s.expand("zwx"))
        assertEquals(null, s.expand(""))
        // Niepoprawne: cyfry, spacje, pusta fraza.
        assertTrue(!s.put("z2", "x"))
        assertTrue(!s.put("z w", "x"))
        assertTrue(!s.put("ok", "   "))
        // Fraza w jednej linii, bez tabulatorów.
        assertTrue(s.put("adr", "ul. Prosta 1\n00-001\tWarszawa"))
        assertEquals("ul. Prosta 1 00-001 Warszawa", s["adr"])
        s.remove("ADR")
        assertEquals(null, s["adr"])
    }

    @Test
    fun skrotyZapisIOdczyt() {
        val s = Shortcuts()
        s.put("zw", "zaraz wracam")
        s.put("btw", "przy okazji")
        assertEquals(listOf("btw", "zw"), s.entries.map { it.first })
        val back = Shortcuts.parse(s.serialize())
        assertEquals(s.entries, back.entries)
        assertEquals(0, Shortcuts.parse("bez tabulatora\n\tpusty skrót").size)
    }

    @Test fun sklejoneSlowa() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        val next = NextWords.parse(java.io.File("src/main/assets/pary.txt").readBytes())
        fun fix(w: String, start: Boolean = false) = d.correct(w, sentenceStart = start, pair = next::follows)
        for ((w, good) in listOf(
            "takjest" to "tak jest", "tojest" to "to jest", "mamnadzieję" to "mam nadzieję", "wdomu" to "w domu",
            "takbjest" to "tak jest", "jestemnw" to "jestem w", "napewno" to "na pewno", "wogole" to "w ogóle",
            "poprostu" to "po prostu", "conajmniej" to "co najmniej", "niemoge" to "nie mogę", "wziąść" to "wziąć",
            "będe" to "będę", "ziemii" to "ziemi", "wpolsce" to "w Polsce",
        )) assertEquals(good, fix(w))
        assertEquals("Tak jest", fix("Takjest", start = true))
        // Poprawne słowa, które wyglądają jak dwa, i zwykłe literówki.
        for (w in listOf("dobranoc", "zato", "niekiedy", "mogłaby", "powiedziałem", "naraz", "zanim", "dlatego")) assertNull(w, fix(w))
        assertEquals("uciekł", fix("uciekłw"))   // nie „uciekł w”
        assertEquals("telefon", fix("telefno"))
    }

    @Test fun podobneSlowa() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        assertTrue("że" in d.similar("ze"))
        assertTrue("kot" in d.similar("kit"))
        assertEquals("Kot", d.similar("Kit", listOf("kot")).first())
        assertTrue("kit" !in d.similar("kit"))
        assertTrue(d.similar("a1").isEmpty())
        assertEquals("wo", Words.wordAfter("wo, i"))
        assertEquals("", Words.wordAfter(" dalej"))
    }

    /** Częste błędy: bez ogonków trafiałyby na inne słowo. */
    @Test
    fun commonMisspellings() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        for ((a, b) in listOf(
            "kóry" to "który", "chod" to "chodź", "znaleść" to "znaleźć", "wpożądku" to "w porządku",
            "rzadnych" to "żadnych", "powinnien" to "powinien", "wszytko" to "wszystko", "spójż" to "spójrz",
            "uwieżyć" to "uwierzyć", "wydażyło" to "wydarzyło",
        )) assertEquals(b, d.correct(a))
    }

    @Test
    fun addressesAreLeftAlone() {
        for ((t, w) in listOf(
            "www.wroclaw" to "wroclaw", "jan@gmail" to "gmail", "@jan_kow" to "kow", "https://onet" to "onet",
            "#wakacje" to "wakacje", "user12kow" to "kow",
        )) assertTrue(t, Words.inAddress(t, w))
        for ((t, w) in listOf("ala ma" to "ma", "10zl" to "zl", "on/ona" to "ona", "(jutro" to "jutro", "koniec...ale" to "ale", "" to ""))
            assertTrue(t, !Words.inAddress(t, w))
    }

    /** „czy.sie”: kropka zamiast spacji, a nie adres. */
    @Test
    fun dotInsteadOfSpace() {
        assertEquals("czy", Words.missedSpace("nie wiem czy.sie", "sie"))
        assertTrue(!Words.inAddress("nie wiem czy.sie", "sie"))
        for ((t, w) in listOf("onet.pl" to "pl", "www.wroc" to "wroc", "m.in" to "in", "jan@firma.nowa" to "nowa", "wersja 1.nowa" to "nowa",
            "sklep.moja.strona" to "strona", "np.tak" to "tak", "koniec.Potem" to "Potem", "koniec...ale" to "ale", "koniec. ale" to "ale"))
            assertNull(t, Words.missedSpace(t, w))
    }

    /** Trzy pomyłki w bardzo długim słowie: dwa chybione klawisze i zgubiona litera. */
    @Test
    fun threeSlipsInLongWord() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        assertEquals("inteligentnej", d.correct("ibteligstnej"))
        assertFalse(Typos.neighborsAndLost("inteligentne", "inteligentnej"))
        assertFalse(Typos.neighborsAndLost("ibteligstnej", "inteligentny"))
    }

    /** Zdania z codziennego pisania: „nie” sklejone z czasownikiem, literówki w sklejonych słowach, shift w środku. */
    @Test
    fun ownersMistakes() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        val pair = { a: String, b: String -> a == "to" && b == "możemy" }
        for ((typed, good) in listOf(
            "niedziała" to "nie działa", "niedziala" to "nie działa", "niewoem" to "nie wiem", "noewiem" to "nie wiem",
            "noenwoem" to "nie wiem", "tovkozemy" to "to możemy", "dziasla" to "działa", "podlacOne" to "podłączone", "jEst" to "jest",
        )) assertEquals(good, d.correct(typed, pair = pair))
        for (s in listOf("iPhone", "eBay", "mBank", "iPad", "kWh", "onClick", "getName", "setValue", "mObywatel", "macOS", "dziąsła", "niedziela", "nieładnie", "niedola", "niechęć"))
            assertNull(s, d.correct(s, pair = pair))
    }

    @Test
    fun joinedWithoutMarks() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        assertEquals("No będę", d.correct("Nobede", sentenceStart = true))
        assertEquals("to będę", d.correct("tobede"))
        assertEquals("czy również", d.correct("czycrowniez"))
        assertEquals("w", d.correct("ww"))
        assertNull(d.correct("WW"))
    }

    /** Literówka wzięta na chwilę za nowe słowo. */
    @Test
    fun unlearning() {
        val u = UserWords()
        repeat(2) { u.learn("abcd") }
        u.unlearn("abcd")
        assertEquals(1, u.count("abcd"))
        u.unlearn("abcd"); u.unlearn("abcd")
        assertEquals(0, u.count("abcd"))
        assertEquals(0, u.size)
    }

    /** Nazwiska, imiona i nazwy: na początku zdania nie mogą zmienić się w inne słowo. */
    @Test
    fun namesAndBrandsStay() {
        val d = Dictionary.parse(java.io.File("src/main/assets/slowa.txt").readText())
        for (w in listOf("Kaczmarek", "Kwiatkowski", "Wiśniewski", "Zalewski", "David", "Kevin", "Chełm", "Konin", "Revolut", "Slack", "Santander"))
            assertNull(w, d.correct(w, sentenceStart = true))
        for (w in listOf("max", "śląskiego", "love", "brief", "content", "gamer")) assertNull(w, d.correct(w))
        assertEquals("VAT", d.correct("vat"))
    }

    @Test
    fun literaSpodCyfry() {
        assertEquals("p9biera" to "pobiera", Words.digitSlip("strona p9biera"))
        assertEquals("zu0a" to "zupa", Words.digitSlip("zu0a"))
        assertEquals("ko4a" to "kora", Words.digitSlip("(ko4a"))
        for (nie in listOf("mp3", "3d", "p99biera", "a.p9biera", "#p9ta", "p9a", "", "9")) assertNull(nie, Words.digitSlip(nie))
    }

}
