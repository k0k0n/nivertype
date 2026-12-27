package app.nivert.keyboard

import java.io.File
import java.io.IOException

/**
 * Pliki z tym, czego nauczyła się klawiatura. Pisze do nich usługa i ustawienia, każde ze swojego wątku,
 * więc wszystko idzie przez jedną blokadę: dwa zapisy naraz trafiałyby w ten sam plik tymczasowy.
 */
internal object DataFiles {
    /**
     * Rośnie z każdą wczytaną kopią. Kto zlecił zapis, znając starszą liczbę, nie widział jeszcze danych z kopii
     * i nie może ich nadpisać.
     */
    @Volatile
    var round = 0
        private set

    /** Fałsz, gdy w międzyczasie weszła kopia i zapis był już nieaktualny. */
    @Synchronized
    fun write(f: File, text: String, known: Int = round): Boolean {
        if (known != round) return false
        // Najpierw do pliku tymczasowego, żeby przerwany zapis nie zepsuł listy.
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) throw IOException()
        return true
    }

    @Synchronized
    fun delete(f: File, known: Int = round) {
        if (known == round) f.delete()
    }

    /** Odczyt, zmiana i zapis bez niczego pomiędzy. */
    @Synchronized
    fun change(f: File, edit: (String) -> String) {
        write(f, edit(if (f.exists()) f.readText() else ""))
    }

    /** Wczytanie kopii: [job] czyta, łączy i zapisuje, a wszyscy inni czekają. */
    @Synchronized
    fun <T> restore(job: () -> T): T {
        round++
        return job()
    }
}
