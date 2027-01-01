# Nivertype

[English](README.md)

Polska i angielska klawiatura na Androida: autokorekta, podpowiedzi i pisanie gestem działają **na telefonie**, bez wysyłania tego, co piszesz.
Od autora launchera [Nivert](https://github.com/k0k0n/nivert).

<p align="center">
  <img src="docs/zrzuty/klawiatura.png" width="48%" alt="Klawiatura z podpowiedziami, ciemny motyw">
  <img src="docs/zrzuty/emoji.png" width="41%" alt="Panel emoji z szukaniem">
</p>
<p align="center">
  <img src="docs/zrzuty/ustawienia.png" width="36%" alt="Wygląd, dźwięk i wibracje w ustawieniach">
</p>

## Co potrafi
- Autokorekta po polsku: ogonki, literówki, zgubione spacje i poprawki z sąsiednich słów
- Pisanie po angielsku z własnym słownikiem i autokorektą; język zmienia przesunięcie palcem po spacji, a oba mogą też działać naraz
- Poprawki biorą pod uwagę, gdzie dokładnie trafił palec
- Model języka polskiego, który czyta całe zdanie i podpowiada poprawki do wcześniejszych słów, i uczy się dalej w telefonie (można go wyłączyć)
- Pisanie gestem i podpowiadanie następnego słowa
- Emoji z szukaniem po polsku i angielsku
- Historia schowka i przypięte teksty
- Zamiana skrótów na całe zdania
- Tryb jednej ręki, rząd cyfr, własne klawisze obok spacji, regulowana wysokość
- Pisanie głosem z mikrofonu nad klawiszami, domyślnie rozpoznawane na telefonie
- Aplikacja po polsku i angielsku, razem z językiem telefonu
- Kopia nauczonych słów do pliku zaszyfrowanego hasłem

## Instalacja
Android 10 lub nowszy.

1. Pobierz plik `Nivertype.apk` z [ostatniego wydania](https://github.com/k0k0n/nivertype/releases/latest).
2. Otwórz go i pozwól przeglądarce albo menedżerowi plików instalować aplikacje.
3. Otwórz **Nivertype**. Krótki przewodnik pomoże włączyć klawiaturę, wybrać ją i wypróbować. Wrócisz do niego w Ustawienia → Przewodnik.

Klawiatura sama szuka nowych wersji co kilka godzin, na Wi-Fi od razu je pobiera i pokazuje powiadomienie. Stuknij je, żeby zainstalować, albo „Co nowego?”, żeby najpierw przeczytać zmiany. Sprawdzanie i pobieranie wyłączysz w aplikacji, w **Aktualizacjach**.

## Prywatność i bezpieczeństwo
- Internet służy tylko do aktualizacji. Kod sieciowy jest w jednym pakiecie (`ota`) i działa w osobnym procesie, a budowanie się nie uda, jeśli pojawi się gdzie indziej.
- Aktualizacja instaluje się tylko z podpisem takim samym jak zainstalowana klawiatura.
- Aplikacja niczego nie loguje, a lista jej uprawnień jest sprawdzana przy każdym budowaniu.
- W polach haseł nie ma dymków, podpowiedzi ani uczenia się.
- W aplikacji nie ma zewnętrznych bibliotek poza standardową biblioteką Kotlina.

Szczegóły: [PRIVACY.pl.md](PRIVACY.pl.md). Lukę w zabezpieczeniach zgłoś prywatnie, tak jak opisuje [SECURITY.pl.md](SECURITY.pl.md).

## Zgłaszanie błędów
Załóż [zgłoszenie](https://github.com/k0k0n/nivertype/issues/new/choose) i podaj model telefonu, wersję Androida i wersję Nivertype.
Zgłoszenia są publiczne, więc zasłoń na zrzutach prywatne rzeczy.

## Dla programistów
Kotlin bez Compose, rysowanie na `Canvas`, `minSdk 29`, `targetSdk 36`, Java 17.

```bash
./gradlew :app:testDebugUnitTest   # logika i klikanie po klawiaturze bez telefonu
./gradlew :app:lintRelease         # błąd linta zatrzymuje budowanie
./gradlew :app:assembleDebug       # APK do testów
```

- `Layout.kt`: układ klawiszy, polskie znaki, logika tekstu
- `KeyboardView.kt`: wygląd, dotyk, kolory (`Theme`)
- `KeyboardService.kt`: połączenie z systemem i polem tekstowym
- `Suggest.kt`, `Neighbors.kt`, `Swipe.kt`: podpowiedzi, autokorekta i pisanie gestem
- `Touches.kt`, `Aim.kt`, `WordModel.kt`, `ModelLesson.kt`: miejsca dotknięć, zwykłe chybienia palca, model języka i to, czego uczy się w telefonie
- `Habits.kt`, `Mistakes.kt`: nawyki w pisaniu i nauka na poprawkach
- `Lang.kt`: różnice między językami pisania
- `SetupActivity.kt` i `ui/`: ustawienia
- `res/values` i `res/values-pl`: teksty po angielsku i polsku, w kodzie przez `t()`
- `ota/`: aktualizacje, jedyny kod łączący się z internetem

Zrzuty ekranów z testów trafiają do `app/build/obrazy`.

## Słownik
`app/src/main/assets/slowa.txt` (ok. 482 tys. słów) powstaje skryptem `tools/slownik.py` z listy
`pl_full.txt` (słowa występujące co najmniej 30 razy, a od 5 razy te, które zna
[Morfeusz/SGJP](http://morfeusz.sgjp.pl), licencja BSD, tekst: `licencje/MORFEUSZ-SGJP.txt`, stąd też brakujące odmiany) z
[FrequencyWords](https://github.com/hermitdave/FrequencyWords) (Hermit Dave, OpenSubtitles 2018),
licencja CC BY-SA 4.0. Plik wynikowy jest na tej samej licencji. Część nazwisk, nazw i słów angielskich
(`tools/dopisane.txt`) wybrana z list [wordfreq](https://github.com/rspeer/wordfreq) (Robyn Speer, CC BY-SA 4.0).
Nowsze słowa, imiona, miasta i nazwy dokłada `tools/nowe_slowa.py`: częstości z
[OPUS](https://opus.nlpl.eu) (OpenSubtitles v2024 i NLLB v1, same liczby słów), odmiana i pisownia z
Morfeusza/SGJP oraz ręczna lista `tools/nowe_slowa.txt`. Błędy usuwa `tools/bledy.py`.
Wielkie litery i odmianę nazwisk odświeża `tools/aktualizacja.py`. Po każdej zmianie słownika puść `tools/odmiana.py` (przypadek, liczba i rodzaj słów z Morfeusza, plik `odmiana.bin`) i `tools/zgoda.py`: z niego wie, przy których słowach reguły odmiany się mylą.
Poprawki z sąsiednich słów (`kontekst.bin`) buduje `tools/kontekst.py` z liczb par słów z tych samych
zbiorów OPUS; w pliku są same odciski i liczby.

Stałe zwroty (`zwroty.txt`, „tak na prawdę” → „tak naprawdę”) pochodzą z polskich reguł
[LanguageTool](https://languagetool.org) (Marcin Miłkowski i inni, LGPL 2.1 lub nowsza, tekst: `licencje/LGPL-2.1.txt`). Wyciąga je `tools/zwroty.py`.

### Angielski
`app/src/main/assets/slowa_en.txt` (ok. 169 tys. słów, od najczęstszych) powstaje skryptem `tools/slownik_en.py`. Które słowa
istnieją i jak się je pisze, mówi [SCOWL](http://wordlist.aspell.net) (Kevin Atkinson, tekst licencji: `licencje/SCOWL.txt`),
a jak często padają: `en_full.txt` z FrequencyWords i lista angielska z wordfreq, obie CC BY-SA 4.0.

Formy czasowników (`czasowniki_en.txt`, skrypt `tools/czasowniki.py`) i stałe zwroty (`zwroty_en.txt`, skrypt `tools/zwroty.py`)
pochodzą z LanguageTool, tak jak polskie zwroty, na tej samej licencji. Czyta je `EnglishGrammar.kt`.

## Następne słowo
`app/src/main/assets/pary.txt` (ok. 154 tys. słów, do 20 najczęstszych następnych; pasek pokazuje 3, reszta pomaga gestom) powstaje
skryptem `tools/pary.py` z liczb, które `tools/licz_pary.cpp` zbiera strumieniem z polskich korpusów
[OPUS](https://opus.nlpl.eu): OpenSubtitles v2024 (P. Lison, J. Tiedemann, *OpenSubtitles2016: Extracting Large Parallel
Corpora from Movie and TV Subtitles*, LREC 2016) i NLLB v1 (teksty z internetu, waga 0,3). Ponad 2 mld par, tylko słowa ze
słownika, bez wulgaryzmów; samego tekstu nie zapisujemy.

Angielskie `pary_en.txt` i `kontekst_en.bin` powstają tak samo z angielskich części tych korpusów (z NLLB pierwsze 9 GB).

## Model języka
`app/src/main/assets/model.bin` (polski) powstaje skryptami `tools/model_dane.py`, `tools/model_ucz.py`
i `tools/model_zapis.py` z tekstów OpenSubtitles v2024 i NLLB v1 z OPUS. W pliku są same wagi, bez tekstów.

## Emoji
`app/src/main/assets/emoji_pl.txt` i `emoji_en.txt` (nazwy i słowa kluczowe do szukania emoji) powstają
skryptem `tools/emoji.py` z `common/annotations/pl.xml` i `en.xml` z [Unicode CLDR](https://github.com/unicode-org/cldr),
licencja Unicode License v3 (tekst: `licencje/UNICODE-LICENSE.txt`). Nazwy flag dopisane ręcznie.

## Licencja
Kod: [GPL-3.0](LICENSE). Listy słów (`slowa*.txt`, `pary*.txt`, `kontekst*.bin` i pliki `.txt` w `tools/`): [CC BY-SA 4.0](licencje/CC-BY-SA-4.0.txt).
Pozostałe teksty licencji są w katalogu [`licencje`](licencje).
