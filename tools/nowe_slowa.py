#!/usr/bin/env python3
"""Dokłada do slowa.txt nowsze słowa, imiona, miasta i nazwy, z odmianą i właściwą pisownią.

Źródła (potrzebne tylko tutaj, nie w aplikacji):
- OPUS OpenSubtitles v2024 i OPUS NLLB v1 (teksty z internetu), https://opus.nlpl.eu: tylko liczby
  słów. Liczy je tools/licz_slowa.cpp w locie, bez zapisywania tekstu:
    curl -sL https://object.pouta.csc.fi/OPUS-OpenSubtitles/v2024/mono/pl.txt.gz | zcat | ./licz napisy.txt 5
    curl -sL https://object.pouta.csc.fi/OPUS-NLLB/v1/mono/pl.txt.gz | zcat | ./licz web.txt 5
- Morfeusz ze słownikiem SGJP (BSD-2): czy słowo jest poprawne, czy to imię albo miasto, odmiana.
- tools/nowe_slowa.txt: lista ułożona ręcznie (marki, slang), z odmianą.

Użycie: python3 tools/nowe_slowa.py slowa_z_slownik.py.txt napisy.txt web.txt wynik.txt

Kolejność dotychczasowych słów się nie zmienia: nowe wchodzą między nie według częstości. Nazwy
dostają wielkie litery, gdy tak pisze je co najmniej 95% tekstów (i SGJP nie zna ich tylko jako zwykłych
słów). Dołożone odmiany muszą choć raz paść w tekstach. Rzadkie obce nazwiska z filmów wypadają.
"""
import bisect
import collections
import os
import re
import sys

from slownik import BEZ_OGONKOW, LITEROWKA, MORFEUSZ, dobre, pospolite, znane

NAZWY = {"imię", "nazwa_geograficzna", "nazwa_firmy", "marka", "nazwa_organizacji"}
ZWYKLE = 0.08     # tyle razy na milion słów, żeby zwykłe nowe słowo weszło
NAZWA = 0.1      # to samo dla imion, miast i firm
ODMIANA = 0.5     # od tylu (cały wyraz) dokładamy brakujące przypadki
WIELKA = 0.95
WIELKA_NAZWA = 0.9   # dla imion i miejsc, które nie są też zwykłym słowem („Wrocław”)
SMIEC = 0.3      # rzadsze w internecie nazwy spoza SGJP wypadają (na milion słów)
RECZNE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "nowe_slowa.txt")


def wczytaj(plik: str, waga: float, razem: dict) -> None:
    with open(plik, encoding="utf-8") as f:
        wszystkie = int(f.readline().split("\t")[1])
        for line in f:
            zapis, n = line.rstrip("\n").split("\t")
            low = zapis.lower()
            if dobre(low) or re.fullmatch(r"[a-ząćęłńóśźż]+", low):
                razem.setdefault(low, collections.Counter())[zapis] += int(n) * waga * 1e6 / wszystkie


def nazwa_wlasna(w: str, nazwy=frozenset(NAZWY)) -> bool:
    """SGJP zna to jako imię, miejsce albo firmę."""
    return any(a == 0 and b == 1 and nazwy & set(t[3]) for a, b, t in MORFEUSZ.analyse(w.capitalize()))


def pisownia(w: str, zapisy: collections.Counter) -> str:
    """Najczęstszy zapis z wielką literą; „WROCŁAW” się nie liczy, bo to nagłówki."""
    duze = w.upper()
    if zapisy[duze] > 0.5 * sum(zapisy.values()):
        return duze if skrot(w) else w     # skrót z filmów spoza SGJP: zostaje, jak był
    inne = [z for z in zapisy if z != w and z != duze]
    return max(inne, key=lambda z: zapisy[z]) if inne else w.capitalize()


def skrot(w: str) -> bool:
    """„USA”, „FBI”: SGJP zna to jako skrótowiec."""
    return any(a == 0 and b == 1 and t[1].split(":")[0] == w.upper() for a, b, t in MORFEUSZ.analyse(w.upper()))


def obcy_smiec(w: str, ile_web: float, zapisy: collections.Counter) -> bool:
    """Rzadkie nazwisko z filmu albo sklejka: SGJP go nie zna, a w internecie prawie nie występuje."""
    return ile_web < SMIEC and wielka(w, zapisy) and \
        all(t[2] == "ign" for _, _, t in MORFEUSZ.analyse(w.capitalize()))


def wielka(w: str, zapisy: collections.Counter) -> bool:
    razem = sum(zapisy.values())
    czesc = 1 - zapisy[w] / razem if razem else 0
    if czesc < WIELKA_NAZWA:
        return False
    # „Ukraina” i „warszawa” (auto) to w SGJP też zwykłe słowa: rozstrzyga to, jak ludzie piszą.
    return czesc >= WIELKA and not znane(w) or nazwa_wlasna(w) and (czesc >= WIELKA or not znane(w))


def odmiana(lemat: str, dobra) -> list:
    out = []
    nazwa_ = dobra is not pospolite
    for forma, _, tag, nazwa, kwalifikator in MORFEUSZ.generate(lemat):
        t = tag.split(":")
        # Nazwy bez liczby mnogiej („Hollywoodach”), chyba że innej nie mają („Katowicach”).
        if nazwa_ and len(t) > 1 and "pt" not in t and "sg" not in t[1].split("."):
            continue
        if t[0] in ("subst", "adj") and not {"com", "sup", "voc"} & set(t) and not kwalifikator and dobra(nazwa):
            out.append(forma)
    return out


def main(baza: str, napisy: str, web: str, dst: str) -> None:
    with open(baza, encoding="utf-8") as f:
        stare = [w.strip() for w in f if w.strip()]
    sa = set(stare)
    razem = {}
    wczytaj(napisy, 1.0, razem)
    wczytaj(web, 0.3, razem)
    ile = {w: sum(z.values()) for w, z in razem.items()}
    sam_web = {}
    wczytaj(web, 1.0, sam_web)
    ile_web = {w: sum(z.values()) for w, z in sam_web.items()}

    # Częstość dotychczasowych słów wygładzona tak, żeby malała z miejscem na liście.
    okna = [sorted(ile.get(w, 0) for w in stare[i:i + 200]) for i in range(0, len(stare), 200)]
    mediany = [o[len(o) // 2] for o in okna]
    for i in range(len(mediany) - 2, -1, -1):
        mediany[i] = max(mediany[i], mediany[i + 1])
    progi = [-m for m in mediany]

    z_ogonkami = {}
    for w in stare:
        golo = w.translate(BEZ_OGONKOW)
        if golo != w:
            z_ogonkami[golo] = max(z_ogonkami.get(golo, 0), ile.get(w, 0))

    def blokuje(w: str) -> bool:
        """„maja” zamiast „mają”: wersja bez ogonków popsułaby poprawkę."""
        return w in z_ogonkami and z_ogonkami[w] >= ile.get(w, 0) / 5 or \
            w in z_ogonkami and z_ogonkami[w] * LITEROWKA >= ile.get(w, 0) and len(w) < 5

    nowe = {}     # małymi literami -> (pisownia, częstość)
    grupy = collections.Counter()
    lematy = collections.Counter()
    for w, n in ile.items():
        if w in sa or len(w) < 3 or not dobre(w) or blokuje(w):
            continue
        if n >= ZWYKLE and znane(w) and razem[w][w] >= 0.5 * n:
            nowe[w] = (w, n)
            grupy["zwykłe"] += 1
        elif n >= NAZWA and nazwa_wlasna(w) and wielka(w, razem[w]):
            nowe[w] = (pisownia(w, razem[w]), n)
            grupy["nazwy"] += 1
    # Odmiana: „Wrocław” jest, „Wrocławiem” może brakować.
    for w, (z, n) in nowe.items():
        for a, b, t in MORFEUSZ.analyse(z):
            if a == 0 and b == 1 and t[2].startswith(("subst", "adj")):
                lematy[t[1], z != w] += n
    for (lemat, nazwa), n in sorted(lematy.items(), key=lambda x: -x[1]):
        if n < ODMIANA:
            break
        for forma in odmiana(lemat, (lambda x: NAZWY & set(x)) if nazwa else pospolite):
            low = forma.lower()
            if low in sa or low in nowe or len(low) < 3 or not dobre(low) or blokuje(low) \
                    or low not in ile or (nazwa and not wielka(low, razem[low])):
                continue
            nowe[low] = (forma, ile.get(low, 0))
            grupy["odmiana"] += 1
    if os.path.exists(RECZNE):
        with open(RECZNE, encoding="utf-8") as f:
            for w in f.read().split("\n"):
                w = w.split("#")[0].split()
                for z in w:
                    if z[0] == "+":
                        z = temat + z[1:]
                    else:
                        temat = z
                    if not z.isalpha():
                        continue
                    low = z.lower()
                    if z != low and znane(low) and low in razem and razem[low][low] > 0.5 * ile[low]:
                        print("pominięte, bo to też zwykłe słowo:", z)   # „Temu” zepsułoby „temu”
                        continue
                    # Ręczna pisownia wygrywa także ze słowem, które już jest.
                    nowe[low] = (z, max(ile.get(low, 0), 0.5))
                    grupy["ręczne"] += 1

    zmienione = {}
    zmienione_recznie = set()
    for w in stare:
        if len(w) > 2 and w in razem and wielka(w, razem[w]) and \
                (nazwa_wlasna(w, NAZWY | {"nazwisko"}) or skrot(w)):   # bez „Games” z tytułów
            zmienione[w] = pisownia(w, razem[w])
    for w in list(nowe):
        if w in sa:
            zmienione[w] = nowe.pop(w)[0]
            zmienione_recznie.add(w)
    grupy["stare z wielkiej"] = len(zmienione)

    smieci = {w for i, w in enumerate(stare) if i >= 8000 and w not in zmienione_recznie
              and w in razem and obcy_smiec(w, ile_web.get(w, 0), razem[w])}
    grupy["wyrzucone"] = len(smieci)

    miejsca = collections.defaultdict(list)
    for w, (z, n) in nowe.items():
        miejsca[bisect.bisect_left(progi, -n)].append((-n, z))
    out = []
    for i in range(0, len(stare), 200):
        out += [z for _, z in sorted(miejsca.pop(i // 200, []))]
        out += [zmienione.get(w, w) for w in stare[i:i + 200] if w not in smieci]
    out += [z for k in sorted(miejsca) for _, z in sorted(miejsca[k])]
    assert len({w.lower() for w in out}) == len(out)
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    with open(dst + ".wyrzucone", "w", encoding="utf-8") as f:
        f.write("\n".join(w for w in stare if w in smieci))
    print(dict(grupy), f"{len(out)} słów -> {dst}")


if __name__ == "__main__":
    main(*sys.argv[1:5])
