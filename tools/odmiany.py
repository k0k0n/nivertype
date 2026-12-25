#!/usr/bin/env python3
"""Dopisuje na koniec slowa.txt rzadsze, ale poprawne słowa i odmiany („wyłapywaniem”, „kilkugodzinny”).

Autokorekta zmienia słowa, których nie zna, więc każde brakujące to ryzyko zepsucia dobrego tekstu. Słowo wchodzi,
gdy zna je Morfeusz (SGJP) jako zwykłe słowo, spotyka się w tekstach (liczby z tools/licz_slowa.cpp) i nie jest
słowem ze słownika bez ogonków („rozwiazanie”). Krótkich nie dopisujemy, bo za łatwo powstają przez pomyłkę.

Puszczaj po nowe_slowa.py, a przed dopisz.py i bledy.py. Wymaga: pip install morfeusz2
Użycie: python3 tools/odmiany.py app/src/main/assets/slowa.txt napisy.txt web.txt
"""
import sys
from collections import Counter

import morfeusz2

LITER = 7
MIN = 16  # suma wystąpień na miliard słów w obu zbiorach
STARE = {"daw.", "arch.", "przest.", "gwar.", "błęd."}
OGONKI = str.maketrans("ąćęłńóśźż", "acelnoszz")
m = morfeusz2.Morfeusz(expand_tags=False, generate=False)


def zwykle(w):
    return any(
        a == 0 and b == 1 and t[2] != "ign" and (not t[3] or "nazwa_pospolita" in t[3]) and not set(t[4]) & STARE
        for a, b, t in m.analyse(w)
    )


plik = sys.argv[1]
slowa = [w for w in open(plik, encoding="utf-8").read().split("\n") if w]
klucze = {w.lower().translate(OGONKI) for w in slowa}
ile = Counter()
for nazwa in sys.argv[2:]:
    razem, c = 1, Counter()
    for linia in open(nazwa, encoding="utf-8"):
        p = linia.rstrip("\n").split("\t")
        if p[0] == "#":
            razem = int(p[1])
        elif len(p) == 2 and p[0].isalpha() and len(p[0]) >= LITER:
            c[p[0].lower()] += int(p[1])
    for w, n in c.items():
        ile[w] += n / razem * 1e9
nowe = [w for w, n in sorted(ile.items(), key=lambda x: (-x[1], x[0]))
        if n >= MIN and w.translate(OGONKI) not in klucze and zwykle(w)]
with open(plik, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(slowa + nowe) + "\n")
print(f"{len(slowa)} -> {len(slowa) + len(nowe)} słów")
