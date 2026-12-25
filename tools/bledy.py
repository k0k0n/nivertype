#!/usr/bin/env python3
"""Wyrzuca ze słownika błędy: listę z tools/bledy.txt i słowa ze złymi ogonkami („chodż”, „pomyslałem”),
których nie zna Morfeusz (SGJP), a które bez ogonków są dużo częstszym poprawnym słowem.

Użycie: python3 tools/bledy.py app/src/main/assets/slowa.txt   (potem tools/pary_filtr.py)
"""
import os
import sys

import morfeusz2

OGONKI = str.maketrans("ąćęłńóśźż", "acelnoszz")
sciezka = sys.argv[1]
slowa = [w for w in open(sciezka, encoding="utf-8").read().split("\n") if w]
lista = set()
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "bledy.txt"), encoding="utf-8") as f:
    for linia in f:
        if not linia.startswith("#"):
            lista.update(linia.split())

m = morfeusz2.Morfeusz(generate=False)


def poprawne(w):
    return all(t[2][2] != "ign" for t in m.analyse(w))


# Bez ogonków -> najczęstsze poprawne słowo.
wzor = {}
for i, w in enumerate(slowa):
    k = w.lower().translate(OGONKI)
    if k not in wzor and poprawne(w):
        wzor[k] = (i, w)

zle = []
zostaja = []
for i, w in enumerate(slowa):
    if w in lista:
        zle.append(w)
        continue
    k = w.lower().translate(OGONKI)
    j, dobre = wzor.get(k, (len(slowa), ""))
    if w == w.lower() and w != dobre.lower() and dobre == dobre.lower() and j * 5 < i and not poprawne(w):
        zle.append(w)
        continue
    zostaja.append(w)
with open(sciezka, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(zostaja) + "\n")
print(f"{len(slowa)} -> {len(zostaja)}")
print("brak na liście słownika:", sorted(lista - set(zle)))
print(" ".join(zle))
