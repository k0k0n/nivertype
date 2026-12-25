#!/usr/bin/env python3
"""Usuwa z pary.txt słowa, których nie ma już w slowa.txt (po tools/nowe_slowa.py).

Użycie: python3 tools/pary_filtr.py app/src/main/assets/slowa.txt app/src/main/assets/pary.txt
"""
import sys

slowa, pary = sys.argv[1:3]
with open(slowa, encoding="utf-8") as f:
    znane = {w.strip().lower() for w in f}
with open(pary, encoding="utf-8") as f:
    linie = f.read().splitlines()
out = []
for linia in linie:
    slowo, _, nastepne = linia.partition("\t")
    zostaja = [w for w in nastepne.split(" ") if w in znane]
    if slowo in znane and zostaja:
        out.append(slowo + "\t" + " ".join(zostaja))
with open(pary, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(out) + "\n")
print(f"{len(linie)} -> {len(out)} linii")
