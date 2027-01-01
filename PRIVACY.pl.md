# Prywatność

[English](PRIVACY.md)

Nivertype nie ma konta, reklam ani narzędzi śledzących. Autor nie prowadzi serwera i nie dostaje z aplikacji żadnych danych.
**To, co piszesz, nie opuszcza telefonu przez Nivertype.** Wyjątek może dotyczyć tylko pisania głosem i jest opisany niżej.

## Z czym łączy się aplikacja
| Adres | Po co | Co jest wysyłane |
|---|---|---|
| `api.github.com` i serwery plików GitHuba | aktualizacje | samo pytanie o najnowsze wydanie i pobranie pliku |

GitHub widzi też adres IP, jak przy zwykłym otwarciu strony. Klawiatura sprawdza aktualizacje w tle co kilka godzin
i gdy o to poprosisz. Sprawdzanie w tle wyłączysz w aplikacji, w **Aktualizacjach**.

## Zgody
| Zgoda | Do czego |
|---|---|
| Mikrofon | pisanie głosem, dopiero po stuknięciu mikrofonu nad klawiszami |
| Powiadomienia | informacja o nowej wersji |
| Instalowanie aplikacji | aktualizacje Nivertype |
| Folder ze zrzutami ekranu | zrzuty w schowku; tylko odczyt folderu, który wskażesz |

Mowę rozpoznaje usługa systemu, domyślnie na telefonie. Jeśli wyłączysz „Tylko na telefonie (offline)”, usługa (np. Google) może wysłać nagranie na swój serwer.

## Co klawiatura zapisuje na telefonie
- Nauczone słowa i pary słów, samodzielnie poprawione literówki i cofnięte poprawki, nauka modelu języka (same liczby, bez tekstu), zwykłe chybienie palca dla każdej litery, Twoje skróty, przypięte teksty i ostatnie emoji. Usuniesz je w ustawieniach, a uczenie się można wyłączyć.
- Ostatnia odpowiedź GitHuba o najnowszym wydaniu, żeby nie pobierać jej bez potrzeby jeszcze raz.
- Miejsce, w które trafił palec przy ostatnich literach, jest tylko w pamięci i służy do wyboru poprawki. Znika przy zmianie pola.
- Historia schowka jest w pamięci, a kopie obrazów w prywatnym katalogu aplikacji. Wszystko znika po godzinie.
- W polach haseł klawiatura niczego się nie uczy.
- Android nie dołącza tych danych do swojej kopii zapasowej. Plik kopii powstaje tylko na Twoje polecenie i jest szyfrowany hasłem (AES-256).
- Odinstalowanie Nivertype usuwa wszystkie dane z telefonu poza kopiami, zapisanymi przez Ciebie do pliku.
