package app.nivert.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class SwipeTest {

    // Klawisze 40 × 60 px, rzędy przesunięte jak na klawiaturze.
    private val keys: Map<Char, Pt> = HashMap<Char, Pt>().also { m ->
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (s, off) ->
            s.forEachIndexed { i, c -> m[c] = Pt(40f * (i + off + 0.5f), 60f * (r + 0.5f)) }
        }
    }

    /** Ruch palca jak u człowieka: punkt co 4 px, każda litera chybiona do ±0,3 klawisza, lekko wygładzony. */
    private fun gesture(word: String, rnd: Random): List<Pt> {
        val ideal = Swipe.idealPath(Words.fold(word), keys)!!
        val miss = ideal.map { Pt(it.x + (rnd.nextFloat() - 0.5f) * 24f, it.y + (rnd.nextFloat() - 0.5f) * 24f) }
        val out = ArrayList<Pt>()
        for (i in 1 until miss.size) {
            val a = miss[i - 1]
            val b = miss[i]
            val n = maxOf(2, (Swipe.dist(a, b) / 4f).toInt())
            for (s in 0 until n) {
                val t = s / n.toFloat()
                out += Pt(a.x + t * (b.x - a.x) + (rnd.nextFloat() - 0.5f) * 6f, a.y + t * (b.y - a.y) + (rnd.nextFloat() - 0.5f) * 6f)
            }
        }
        out += miss.last()
        return out.indices.map { i ->
            val a = out[maxOf(0, i - 2)]
            val b = out[minOf(out.size - 1, i + 2)]
            Pt((a.x + out[i].x + b.x) / 3, (a.y + out[i].y + b.y) / 3)
        }
    }

    @Test
    fun poslizgToNieGest() {
        val fresh = Long.MAX_VALUE
        assertTrue(Swipe.starts(1f, 150, fresh))        // „po”, „we”: sąsiednie litery
        assertTrue(!Swipe.starts(1.5f, 60, fresh))      // szybkie szarpnięcie
        assertTrue(!Swipe.starts(2f, 200, 300))         // w środku stukanego słowa
        assertTrue(Swipe.starts(3f, 200, 300))          // wyraźny ruch zawsze jest gestem
        assertTrue(Swipe.starts(1f, 150, 5000))         // dawno po ostatniej literze
    }

    @Test
    fun malySlownik() {
        val d = Dictionary.parse("dom\ndobry\nkot\ntak\n")
        val r = Swipe.decode(Swipe.idealPath("dobry", keys)!!, keys, 40f, d)
        assertEquals("dobry", r.first())
        assertTrue(Swipe.decode(listOf(Pt(0f, 0f)), keys, 40f, d).isEmpty())
    }

    @Test
    fun ogonkiIPodwojneLitery() {
        val d = Dictionary.parse("się\nsie\nlekko\nleko\n")
        assertEquals("się", Swipe.decode(Swipe.idealPath("sie", keys)!!, keys, 40f, d).first())
        // Podwójna litera to ten sam klawisz: ruch jak dla „leko”, wybiera częstsze.
        assertTrue("lekko" in Swipe.decode(Swipe.idealPath("leko", keys)!!, keys, 40f, d))
    }

    @Test
    fun poprzednieSlowo() {
        // „pod” i „pos” kończą się obok siebie: ruch w połowie drogi rozstrzyga poprzednie słowo.
        val d = Dictionary.parse("tak\npod\npos\n")
        val end = Pt((keys.getValue('s').x + keys.getValue('d').x) / 2, keys.getValue('s').y)
        val half = listOf(keys.getValue('p'), keys.getValue('o'), end)
        assertEquals("pod", Swipe.decode(half, keys, 40f, d).first())
        assertEquals("pos", Swipe.decode(half, keys, 40f, d, expected = listOf("pos")).first())
        // Wyraźny ruch wygrywa ze spodziewanym słowem.
        val tak = Swipe.idealPath("tak", keys)!!
        assertEquals("tak", Swipe.decode(tak, keys, 40f, d, expected = listOf("pos", "pod")).first())
    }

    /**
     * Niedbały ruch: klawisze jak na telefonie (108 × 163 px), litery chybione losowo (odchylenie
     * ok. 0,3 klawisza), środkowe ściągnięte do prostej, rogi mocno zaokrąglone.
     */
    private fun sloppy(word: String, k: Map<Char, Pt>, r: java.util.Random): List<Pt> {
        fun n() = r.nextGaussian().toFloat()
        val hit = Swipe.idealPath(Words.fold(word), k)!!.map { Pt(it.x + 32f * n(), it.y + 35f * n()) }
        val t = hit.mapIndexed { i, p ->
            if (i == 0 || i == hit.size - 1) return@mapIndexed p
            val q = 0.3f * r.nextFloat()
            Pt(p.x * (1 - q) + q * (hit[i - 1].x + hit[i + 1].x) / 2, p.y * (1 - q) + q * (hit[i - 1].y + hit[i + 1].y) / 2)
        }
        val line = Swipe.resample(t, (Swipe.length(t) / 5f).toInt() + 2)
        return line.indices.map { i ->
            val w = minOf(8, i, line.size - 1 - i)
            val part = line.subList(i - w, i + w + 1)
            Pt(part.sumOf { it.x.toDouble() }.toFloat() / part.size, part.sumOf { it.y.toDouble() }.toFloat() / part.size)
        }
    }

    /** Zgłoszone z telefonu: „teraz gestami” wchodziło jako „trząść hesterami”. Częste słowa nie przegrywają z takimi. */
    @Test
    fun bezDziwnychSlow() {
        val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        val k = keys.mapValues { Pt(it.value.x * 2.7f, it.value.y * 163f / 60f) }
        val r = java.util.Random(5)
        fun trafione(w: String, ruch: (List<Pt>) -> List<Pt>) =
            (1..50).count { Swipe.decode(ruch(sloppy(w, k, r)), k, 108f, d).firstOrNull() == w }
        val gestami = (1..50).count { Swipe.decode(Swipe.resample(gesture("gestami", Random(it)), 60), keys, 40f, d).firstOrNull() == "gestami" }
        assertTrue("gestami $gestami/50", gestami >= 40)
        // Para nauczona przez pomyłkę („pierwsze hesterami”) nie może potem wygrywać zawsze.
        val poPomylce = (1..50).count {
            Swipe.decode(Swipe.resample(gesture("gestami", Random(it)), 60), keys, 40f, d, expected = listOf("hesterami")).firstOrNull() == "gestami"
        }
        assertTrue("gestami po pomyłce $poPomylce/50", poPomylce >= 40)
        // Prawy kciuk nie dociąga do lewego brzegu: ślad przesunięty w prawo o pół klawisza.
        for ((w, min) in listOf("teraz" to 35, "dzisiaj" to 40, "zobacz" to 40, "sprawdzam" to 45, "gestami" to 20)) {
            val n = trafione(w) { slad -> slad.map { Pt(it.x + 0.5f * 108f, it.y) } }
            assertTrue("$w po przesunięciu $n/50", n >= min)
        }
    }

    @Test
    fun niedbalyRuch() {
        val lines = File("src/main/assets/slowa.txt").readLines()
        val d = Dictionary.parse(lines.joinToString("\n"))
        val k = keys.mapValues { Pt(it.value.x * 2.7f, it.value.y * 163f / 60f) }
        val r = java.util.Random(11)
        // Zgłoszone z telefonu: zamiast „wkrótce” wchodziło „wirus”.
        val soon = (1..100).count { Swipe.decode(sloppy("wkrótce", k, r), k, 108f, d).firstOrNull() == "wkrótce" }
        assertTrue("wkrótce $soon/100", soon >= 95)
        // Rzadsze, długie słowo spoza pierwszych 80 tys.
        val rare = (1..50).count { Swipe.decode(sloppy("efektywnością", k, r), k, 108f, d).firstOrNull() == "efektywnością" }
        assertTrue("efektywnością $rare/50", rare >= 43)
        // Co siódme z 3000 najczęstszych słów: krótkie i długie, bez wybierania łatwych.
        val words = lines.take(3000).map { it.lowercase() }.filterIndexed { i, w -> i % 7 == 0 && w.length > 2 && Words.fold(w).all { it in 'a'..'z' } }
        val found = words.map { it to Swipe.decode(sloppy(it, k, r), k, 108f, d) }
        val top1 = found.count { it.second.firstOrNull() == it.first }
        val top3 = found.count { it.first in it.second }
        assertTrue("trafione $top1/${words.size}", top1 >= words.size * 75 / 100)
        assertTrue("w top 3 $top3/${words.size}", top3 >= words.size * 88 / 100)
    }

    @Test
    fun prawdziwySlownik() {
        val d = Dictionary.parse(File("src/main/assets/slowa.txt").readText())
        val words = ("dobry jestem dziękuję się kocham telefon wiadomość zaraz dzisiaj cześć wiem nie tak może bardzo " +
            "jutro samochód pracy dom kiedy gdzie dlaczego dobranoc spotkanie później chcesz zrobić mamy ładnie super " +
            "dzięki jedziemy będę idę domu sklep kolacja obiad szkoła tydzień weekend rano wieczorem kochanie pozdrawiam").split(" ")
        val rnd = Random(7)
        var top1 = 0
        var top3 = 0
        for (w in words) {
            val r = Swipe.decode(gesture(w, rnd), keys, 40f, d)
            if (r.firstOrNull() == w) top1++
            if (w in r) top3++
        }
        assertTrue("trafione $top1/${words.size}", top1 >= words.size * 9 / 10)
        assertTrue("w top 3 $top3/${words.size}", top3 >= words.size - 2)
    }
}
