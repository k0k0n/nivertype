#!/usr/bin/env python3
"""Odświeża slowa.txt bez liczenia tekstów od nowa. Można puszczać wiele razy.

1. Wielkie litery dla lematów z tools/wielka_litera.txt (narodowości, a od reformy pisowni z 2026 także mieszkańcy
   miast), we wszystkich formach: „rosjanie” -> „Rosjanie”.
2. Brakujące przypadki polskich nazwisk, które już są na liście: „Nawrocki” -> „Nawrockiego”.

Podpowiedzi następnych słów i kontekst trzymają małe litery, więc zmiana wielkości ich nie psuje.
Użycie: python3 tools/aktualizacja.py app/src/main/assets/slowa.txt   (potem dopisz.py i bledy.py)
"""
import os
import re
import sys

import morfeusz2

M = morfeusz2.Morfeusz(generate=True)
BEZ = str.maketrans("ąćęłńóśźż", "acelnoszz")
# Dopisane nazwiska nie wchodzą wyżej: nie mają poprawiać zwykłych słów ani wygrywać w gestach.
NAJWYZEJ = 30000
# Bez ogonków wyglądałyby jak częstsze słowo i zabrały mu poprawkę.
CZESTE = 100000


def formy(lemat):
    return {f for f, l, t, n, k in M.generate(lemat) if f.isalpha() and l.split(":")[0] == lemat or f == lemat}


def wielkie(slowa, plik):
    zapis = {}
    with open(plik, encoding="utf-8") as f:
        for linia in f:
            for lemat in linia.split("#")[0].split():
                for f_ in formy(lemat) | {lemat} if lemat.isupper() else {x[:1].upper() + x[1:] for x in
                          formy(lemat) | formy(lemat.lower()) | {lemat}}:
                    zapis[f_.lower()] = f_
    # „Turki” i „turki”, „Anielka” i „anielka”: forma, która jest też innym zwykłym słowem, zostaje.
    lematy = {z for z in open(plik, encoding="utf-8").read().replace("\n", " ").split()}
    zmian = 0
    for i, w in enumerate(slowa):
        z = zapis.get(w)
        if z is None:
            continue
        inne = [t for a, b, t in M.analyse(w) if a == 0 and b == 1 and t[2] != "ign" and t[1][0].islower()
                and t[1].split(":")[0].capitalize() not in lematy]
        if not inne:
            slowa[i] = z
            zmian += 1
    # „sikorski”: SGJP zna to wyłącznie jako nazwisko.
    for i, w in enumerate(slowa):
        if re.search(r"(sk|ck|dzk)(i|a|iego|iemu|im|iej|ą)$", w):
            t = [x for a, b, x in M.analyse(w.capitalize()) if a == 0 and b == 1 and x[2] != "ign"]
            if t and all("nazwisko" in x[3] for x in t):
                slowa[i] = w.capitalize()
                zmian += 1
    return zmian


def nazwiska(slowa):
    miejsce = {w.lower(): i for i, w in enumerate(slowa)}
    golo = {}
    for w, i in miejsce.items():
        golo.setdefault(w.translate(BEZ), i)
    nowe = {}
    # Żona Nawrockiego to Nawrocka: druga płeć wchodzi razem z odmianą.
    pary = [(i, w) for i, w in enumerate(slowa)]
    pary += [(i, w[:-1] + "a") for i, w in pary if re.search(r"^[A-ZĆŁŚŹŻ].+(sk|ck|dzk)i$", w) and (w[:-1] + "a").lower() not in miejsce]
    for i, w in pary:
        if not re.fullmatch(r"[A-ZĆŁŚŹŻ][a-ząćęłńóśźż]{3,}", w):
            continue
        for a, b, t in M.analyse(w):
            if not (a == 0 and b == 1 and t[0] == w and "nazwisko" in t[3] and t[2].startswith(("adj:sg:nom", "subst:sg:nom"))):
                continue
            przym = re.search(r"(sk|ck|dzk)[ia]$", w)
            # Rzeczownikowe tylko z polską końcówką: odmiana obcych („Johną”) to sam szum.
            if not przym and not re.search(r"(ak|ek|ik|yk|czuk|icz|wicz|orz|owski|ny|ski)$", w):
                continue
            rodz = "f" if w.endswith("a") else "m"
            for f, l, tag, naz, kw in M.generate(t[1]):
                s = tag.split(":")
                if l != t[1] or "nazwisko" not in naz or "sg" not in s[1].split(".") or s[2] == "voc" or not f.isalpha() or not f[0].isupper():
                    continue
                if not przym and s[-1][0] != rodz:
                    continue
                n = f.lower()
                if len(n) < 5 or n in miejsce or golo.get(n.translate(BEZ), CZESTE) < CZESTE:
                    continue
                m = max(NAJWYZEJ, int(i * 1.3))
                if n not in nowe or nowe[n][0] > m:
                    nowe[n] = (m, f)
    wynik, i = [], 0
    for m, f in sorted(nowe.values()):
        while i < len(slowa) and len(wynik) < m:
            wynik.append(slowa[i])
            i += 1
        wynik.append(f)
    return wynik + slowa[i:], len(nowe)


def main(plik):
    with open(plik, encoding="utf-8") as f:
        slowa = [w for w in f.read().split("\n") if w]
    przed = len(slowa)
    zmian = wielkie(slowa, os.path.join(os.path.dirname(os.path.abspath(__file__)), "wielka_litera.txt"))
    slowa, ile = nazwiska(slowa)
    assert len({w.lower() for w in slowa}) == len(slowa)
    with open(plik, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(slowa) + "\n")
    print(f"wielka litera: {zmian}, odmiany nazwisk: {ile}, {przed} -> {len(slowa)} słów")


if __name__ == "__main__":
    main(sys.argv[1])
