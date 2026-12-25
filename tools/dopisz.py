#!/usr/bin/env python3
"""Dopisuje do slowa.txt słowa z tools/dopisane.txt („słowo miejsce”), których tam nie ma.

Miejsce to pozycja na liście od najczęstszych. Puszczaj po nowe_slowa.py, a przed bledy.py.
Zgłoszone braki dopisuj na dole dopisane.txt; miejsce 20000 jest bezpieczne (słowa dalsze niż
25 tys. autokorekta może uznać za literówkę częstszego słowa, a bliższe mocniej wpływają na gesty).

„słowo miejsce !” przesuwa słowo, które już jest na liście, ale stoi za nisko („git”).

Użycie: python3 tools/dopisz.py app/src/main/assets/slowa.txt
"""
import os
import sys

plik = sys.argv[1]
with open(plik, encoding="utf-8") as f:
    slowa = [w for w in f.read().split("\n") if w]
znane = {w.lower() for w in slowa}
przed = len(slowa)
nowe = []
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "dopisane.txt"), encoding="utf-8") as f:
    for linia in f:
        if linia.startswith("#") or not linia.strip():
            continue
        slowo, miejsce, *przesun = linia.split()
        if przesun and slowo.lower() in znane:
            slowa = [w for w in slowa if w.lower() != slowo.lower()]
            znane.discard(slowo.lower())
        if slowo.lower() not in znane:
            znane.add(slowo.lower())
            nowe.append((int(miejsce), slowo))
nowe.sort(key=lambda x: x[0])
wynik = []
i = 0
for miejsce, slowo in nowe:
    while i < len(slowa) and len(wynik) < miejsce:
        wynik.append(slowa[i])
        i += 1
    wynik.append(slowo)
wynik += slowa[i:]
with open(plik, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(wynik) + "\n")
print(f"{przed} -> {len(wynik)} słów")
