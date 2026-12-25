#!/usr/bin/env python3
"""Przygotowuje app/src/main/assets/pary.txt: najczęstsze następne słowa (podpowiedzi i gesty).

Źródła (OPUS, https://opus.nlpl.eu): napisy OpenSubtitles v2024 (P. Lison, J. Tiedemann, 2016)
i teksty z internetu NLLB v1. Tekstu nie zapisujemy: tools/licz_pary.cpp czyta go strumieniem
i liczy pary sąsiednich słów ze słownika w obrębie linii. Interpunkcja rozdziela parę, bo
klawiatura po interpunkcji nie podpowiada.

  g++ -O2 -o licz_pary tools/licz_pary.cpp; O=https://object.pouta.csc.fi; W=app/src/main/assets/slowa.txt
  curl -sL $O/OPUS-OpenSubtitles/v2024/mono/pl.txt.gz | zcat | ./licz_pary $W napisy.bin 28 test_filmy.txt 290000000 50
  curl -sL $O/OPUS-NLLB/v1/mono/pl.txt.gz | zcat | ./licz_pary $W web.bin 29 test_web.txt 0 5000
  python3 tools/pary.py $W napisy.bin web.bin app/src/main/assets/pary.txt        (wymaga numpy)

Angielski: ten sam przepis z en.txt.gz i slowa_en.txt, wynik w pary_en.txt. Z NLLB (52 GB) wystarczy początek:
  curl -sL $O/OPUS-NLLB/v1/mono/en.txt.gz | head -c 9000000000 | zcat | BEZ_PIERWSZEGO=1 ./licz_pary $W web.bin 28 test_web.txt 0 5000

Pliki .bin zawierają numery linii slowa.txt, więc po zmianie słownika liczymy od nowa.

Wynik: słowo, tab, do NA_SLOWO następnych słów rozdzielonych spacją (od najczęstszego), wszystko
małymi literami (pisownię nazw dodaje aplikacja). Pomijamy wulgaryzmy jako podpowiedzi oraz pary,
które wystąpiły rzadziej niż MIN razy.

Mierząc trafność, testuj na innych filmach (licz_pary odkłada koniec korpusu), nie na losowych
liniach: ten sam film ma po kilka wersji napisów i losowe linie mają bliźniaki w danych do liczenia.
"""
import re
import sys

import numpy as np

NA_SLOWO = 20
MIN = 50      # łącznie w obu zbiorach; niżej plik rośnie do 22 MB, a trafność o ok. 0,2 punktu
WEB = 0.3      # waga internetu: piszemy raczej tak, jak mówimy
WULGARNE = re.compile(r"^(kurw|chuj|huj|pierdol|jeb|pizd|spierd|wypierd|zajeb|odpierd|cip(?!her)|fiut|kutas|dziwk|szmat|cwel|pedał|cioto|"
                      r"\w*fuck|shit|bullshit|horseshit|bitch|cunt|dick(s|head|heads)?$|cock(s|sucker|suckers)?$|pussy|pussies|asshole|"
                      r"motherf|nigg(?!l)|fag(s|got|gots)?$|whore|slut|bastard|wank|twat|retard(s|ed)?$|tits$|jizz|cum$|dildo)")


def wczytaj(plik: str):
    x = np.fromfile(plik, dtype=np.uint64)
    para = (x >> np.uint64(24)).astype(np.int64)
    ile = (x & np.uint64(0xFFFFFF)).astype(np.float64)
    o = np.argsort(para)
    return para[o], ile[o]


def polacz(napisy, web):
    """Pary z obu zbiorów: (para, ile w napisach, ile w internecie)."""
    para = np.union1d(napisy[0], web[0])
    a = np.zeros(len(para))
    b = np.zeros(len(para))
    a[np.searchsorted(para, napisy[0])] = napisy[1]
    b[np.searchsorted(para, web[0])] = web[1]
    return para, a, b


def najlepsze(para, a, b, slowa, waga=WEB, minimum=MIN, na_slowo=NA_SLOWO) -> dict:
    wulg = np.array([bool(WULGARNE.match(w)) for w in slowa])
    ocena = a / a.sum() + waga * b / b.sum()
    m = (a + b >= minimum) & ~wulg[para & 0xFFFFF]
    p, o = para[m], ocena[m]
    kolej = np.lexsort((-o, p >> 20))
    p = p[kolej]
    x, y = p >> 20, p & 0xFFFFF
    start = np.flatnonzero(np.r_[True, x[1:] != x[:-1]])
    miejsce = np.arange(len(x)) - np.repeat(start, np.diff(np.r_[start, len(x)]))
    m = miejsce < na_slowo
    out = {}
    for i, j in zip(x[m].tolist(), y[m].tolist()):
        out.setdefault(slowa[i], []).append(slowa[j])
    return out


def slownik(plik: str) -> list:
    with open(plik, encoding="utf-8") as f:
        return [w.strip().lower() for w in f if w.strip()]


def zapisz(best: dict, dst: str) -> None:
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        for w, nast in best.items():
            f.write(w + "\t" + " ".join(nast) + "\n")


if __name__ == "__main__":
    lista = slownik(sys.argv[1])
    wynik = najlepsze(*polacz(wczytaj(sys.argv[2]), wczytaj(sys.argv[3])), lista)
    zapisz(wynik, sys.argv[4])
    print(f"{len(wynik)} słów z następnymi -> {sys.argv[4]}")
