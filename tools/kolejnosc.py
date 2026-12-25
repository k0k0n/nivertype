#!/usr/bin/env python3
"""Układa dalszą część slowa.txt według tego, jak często słowa naprawdę stoją w tekstach.

Odmiany dołożone przez slownik.py stały na końcu w kolejności rzeczowników, od których pochodzą, więc
„hesterami” (ani razu w tekstach) były dla gestów tak samo dobre jak „gestami”. Pierwszych OD słów nie ruszamy:
na ich miejscach opiera się autokorekta. Niczego nie usuwamy.

Puszczaj na końcu, po bledy.py, a przed pary_filtr.py. Liczby słów: tools/licz_slowa.cpp.
Użycie: python3 tools/kolejnosc.py app/src/main/assets/slowa.txt napisy.txt web.txt
"""
import sys
from collections import Counter

OD = 60000

plik = sys.argv[1]
with open(plik, encoding="utf-8") as f:
    slowa = [w for w in f.read().split("\n") if w]
ile = Counter()
for nazwa in sys.argv[2:]:
    razem, c = 1, Counter()
    with open(nazwa, encoding="utf-8") as f:
        for linia in f:
            p = linia.rstrip("\n").split("\t")
            if p[0] == "#":
                razem = int(p[1])
            elif len(p) == 2:
                c[p[0].lower()] += int(p[1])
    for w in slowa:
        ile[w] += c[w.lower()] / razem
dalsze = sorted(slowa[OD:], key=lambda w: -ile[w])  # przy równych zostaje dotychczasowa kolejność
with open(plik, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(slowa[:OD] + dalsze) + "\n")
print(f"{len(slowa)} słów, bez wystąpień: {sum(ile[w] == 0 for w in dalsze)}")
