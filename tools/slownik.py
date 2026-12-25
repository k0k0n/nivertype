#!/usr/bin/env python3
"""Przygotowuje app/src/main/assets/slowa.txt z listy częstości słów.

Źródło: FrequencyWords (Hermit Dave), content/2018/pl/pl_50k.txt,
na podstawie OpenSubtitles 2018, licencja CC BY-SA 4.0.
https://github.com/hermitdave/FrequencyWords

Użycie: python3 tools/slownik.py pl_full.txt app/src/main/assets/slowa.txt 30

Od wersji 0.12 źródłem jest content/2018/pl/pl_full.txt (ta sama licencja), obcięty do słów
występujących co najmniej N razy (trzeci argument, domyślnie 30): pl_50k nie miał wielu odmian
(np. „sporadycznie”, „wygodniejsza”), więc autokorekta nie miała na co poprawiać.

Od wersji 0.23 słowa rzadsze (od RZADKIE wystąpień) i te, które wyglądają na obce („niemiecki”
ma „ck”), wchodzą tylko wtedy, gdy zna je Morfeusz ze słownikiem SGJP (http://morfeusz.sgjp.pl,
licencja BSD-2, potrzebny tylko tutaj: pip install morfeusz2). Bez imion i nazwisk.

Od wersji 0.24 na koniec dochodzą brakujące przypadki rzeczowników i przymiotników, których formy
padają łącznie co najmniej ODMIANA razy: „powiadomienie” jest w napisach, „powiadomieniami” nie,
i autokorekta ucinała je do „powiadomienia”. Bez wołacza i stopniowania („prośbo”, „drewniejszy”).

Wynik: jedno słowo w linii, od najczęstszego. Odrzucamy znaki spoza
polskiego alfabetu, angielskie imiona i słowa z napisów, wtrącenia typu „eee”
oraz literówki bez ogonków („sie”, gdy „się” jest co najmniej 20× częstsze).
"""
import collections
import re
import sys

import morfeusz2

POLSKIE = re.compile(r"^[aąbcćdeęfghijklłmnńoóprsśtuwyzźż]+$")
OBCE = re.compile(r"th|sh|ph|ee|^y")
JEDNOLITEROWE = {"a", "i", "o", "u", "w", "z"}
OO_OK = ("zoo", "dooko", "koor", "koop")
BEZ_OGONKOW = str.maketrans("ąćęłńóśźż", "acelnoszz")
LITEROWKA = 20
RZADKIE = 5
ODMIANA = 100

MORFEUSZ = morfeusz2.Morfeusz(expand_tags=False)


def pospolite(nazwy: list) -> bool:
    return not nazwy or "nazwa_pospolita" in nazwy


def znane(w: str) -> bool:
    """Czy słownik SGJP zna to jako jedno zwykłe słowo (nie tylko imię albo nazwisko)."""
    for start, koniec, (_, _, tag, nazwa, _) in MORFEUSZ.analyse(w):
        if start == 0 and koniec == 1 and tag != "ign" and pospolite(nazwa):
            return True
    # Formy sklejone („zrobiłbym” = zrobił + by + m) mają kilka części, wszystkie znane.
    return w.endswith(KONCOWKI) and all(t[2] != "ign" and pospolite(t[3]) for _, _, t in MORFEUSZ.analyse(w))


KONCOWKI = ("em", "eś", "am", "aś", "om", "oś", "śmy", "ście", "bym", "byś", "by")


def dobre(w: str) -> bool:
    if not POLSKIE.match(w):
        return False
    if len(w) == 1:
        return w in JEDNOLITEROWE
    if re.search(r"(.)\1\1", w):
        return False
    return True


def obce(w: str) -> bool:
    """Wygląda na słowo z angielskich napisów."""
    if OBCE.search(w):
        return True
    if "ck" in w and "dzieck" not in w:
        return True
    if "oo" in w and not w.startswith(OO_OK):
        return True
    return False


def brakujace_odmiany(liczby: dict) -> list:
    """Przypadki znanych rzeczowników i przymiotników, których nie ma w [liczby]; najpierw od częstych."""
    lematy = collections.Counter()
    for w, n in liczby.items():
        moje = {t[1] for a, b, t in MORFEUSZ.analyse(w)
                if a == 0 and b == 1 and t[2].split(":")[0] in ("subst", "adj") and pospolite(t[3])}
        for lemat in moje:
            lematy[lemat] += n / len(moje)
    out = {}
    for lemat, n in sorted(lematy.items(), key=lambda x: (-x[1], x[0])):
        if n < ODMIANA:
            break
        for forma, _, tag, nazwa, kwalifikator in MORFEUSZ.generate(lemat):
            t = tag.split(":")
            if t[0] not in ("subst", "adj") or "com" in t or "sup" in t or "voc" in t:
                continue
            if kwalifikator or not pospolite(nazwa) or forma in liczby or len(forma) < 3 or not dobre(forma):
                continue
            out.setdefault(forma)
    return list(out)


def main(src: str, dst: str, minimum: int = 30) -> None:
    out = []
    liczby = {}
    pierwsze = {}  # forma bez ogonków -> liczba wystąpień najczęstszej wersji z ogonkami
    with open(src, encoding="utf-8") as f:
        for line in f:
            parts = line.split()
            if len(parts) != 2 or not dobre(parts[0]):
                continue
            w, n = parts[0], int(parts[1])
            if n < min(RZADKIE, minimum):
                break  # lista jest posortowana malejąco
            if (n < minimum or obce(w)) and not znane(w):
                continue
            golo = w.translate(BEZ_OGONKOW)
            if w == golo and pierwsze.get(golo, 0) >= LITEROWKA * n:
                continue
            if w != golo:
                pierwsze.setdefault(golo, n)
            out.append(w)
            liczby[w] = n
    # Forma bez ogonków, która w słowniku jest z ogonkami, blokowałaby poprawkę („palki”).
    odmiany = [w for w in brakujace_odmiany(liczby) if w.translate(BEZ_OGONKOW) != w or w not in pierwsze]
    print(f"{len(odmiany)} dołożonych odmian")
    out += odmiany
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    print(f"{len(out)} słów -> {dst}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 30)
