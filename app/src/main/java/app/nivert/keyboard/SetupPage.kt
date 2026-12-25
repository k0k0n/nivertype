package app.nivert.keyboard

import java.text.Normalizer
import java.util.Locale

/** Strony ustawień i słowa, po których znajduje je szukajka. Czysty Kotlin. */
enum class SetupPage(val title: String, val keywords: String) {
    SUGGEST("Podpowiedzi i autokorekta", "słów następnego słowa literówki poprawianie ogonki logowanie hasła z menedżera autouzupełnianie google login poprawki z kontekstu sąsiednich zdanie ortografia notatki keep nie działa także w opornych aplikacjach wszędzie"),
    TYPING("Pisanie", "gestem gesty przeciąganie swipe przecinki przed spójnikami wielka litera na początku zdania kropka po dwóch spacjach inteligentna interpunkcja cudzysłów myślnik"),
    SHORTCUTS("Zamiana tekstu", "skróty skrót fraza dodaj"),
    LOOK("Wygląd i dźwięk", "tryb jednej ręki po lewej po prawej wąska kciuk wysokość rozmiar rząd cyfr nad literami cyfry liczby dymek z literą wibracja dźwięk klawiszy zaokrąglone rogi klawiatury"),
    KEYS("Klawisze obok spacji", "po lewej po prawej emoji kropka przecinek mikrofon globus dolny rząd enter"),
    EMOJI("Emoji", "zapamiętuj ostatnie emoji wyczyść buźki emotikony emotikonki pasek emoji nad klawiszami szybki dostęp przy znakach symbolach wielkość emoji rozmiar większe"),
    CLIPBOARD("Pasek i schowek", "ikony nad klawiszami historia schowka przypięte teksty wklej kopiuj cofnij obrazy zrzut zrzuty ekranu screen screeny folder pokazuj w schowku"),
    VOICE("Pisanie głosem", "mikrofon dyktowanie mowa zezwól tylko na telefonie offline"),
    LEARNED("Nauczone słowa", "ucz się nowych słów par zapamiętane pary usuń nauka"),
    BACKUP("Kopia danych", "kopia zapasowa backup hasło zapisz wczytaj plik przywróć"),
    SETUP("Klawiatura w systemie", "włącz klawiaturę wybierz domyślna pierwsze kroki"),
    ABOUT("O aplikacji", "prywatność licencje słownik domyślne ustawienia przywróć reset"),
    NEWS("Co nowego", "zmiany lista wersja nowości"),
    UPDATES("Aktualizacje", "ota wersja aktualizacja zainstaluj github sprawdź");

    companion object {
        /** Bez wielkości liter i polskich znaków: „wysokosc” znajduje „Wysokość”. */
        fun fold(s: String): String =
            Normalizer.normalize(s.trim().lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")

        private fun words(s: String) = fold(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

        /** Strony, w których każde wpisane słowo zaczyna jakieś słowo tytułu albo opisu. Trafienia w tytuł pierwsze. */
        fun search(query: String): List<SetupPage> {
            val q = words(query)
            if (q.isEmpty()) return emptyList()
            fun hit(text: String) = words(text).let { w -> q.all { a -> w.any { it.startsWith(a) } } }
            return values().filter { hit(it.title + " " + it.keywords) }.sortedBy { if (hit(it.title)) 0 else 1 }
        }
    }
}
