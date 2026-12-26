# Bezpieczeństwo

[English](SECURITY.md)

Luka w zabezpieczeniach Nivertype? Nie zakładaj publicznego zgłoszenia.
Użyj prywatnego formularza: zakładka **Security → Report a vulnerability** w tym repozytorium.

Opisz, jak odtworzyć problem, i podaj wersję klawiatury oraz Androida. Poprawki dostaje najnowsze wydanie.

## Co Cię chroni
- Kod sieciowy jest tylko w pakiecie `ota` i działa w osobnym procesie `:ota`. Budowanie wydania się nie uda, jeśli pojawi się gdzie indziej.
- Budowanie wydania sprawdza też dokładną listę 7 uprawnień, brak logowania i wyłączony tryb debugowania.
- Certyfikat podpisu musi mieć ten odcisk SHA-256:
  `ce0bcbeaa2a7904dd446205cedb08e057564287a9fcf43c2c0498f4667cb6f69`
- Aktualizacja zainstaluje się tylko wtedy, gdy zgadza się aplikacja, wersja i podpis.
- W aplikacji nie ma zewnętrznych bibliotek poza standardową biblioteką Kotlina.

Pobrany plik sprawdzisz poleceniem `apksigner verify --print-certs nivertype-….apk`
