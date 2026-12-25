#!/usr/bin/env python3
"""Buduje app/src/main/assets/kontekst.bin: jak często dwa słowa stoją obok siebie (poprawki z kontekstu).

Użycie (pliki .bin z tools/licz_pary.cpp; SLOWNIK_LICZENIA to slowa.txt z chwili liczenia, bo .bin ma numery linii):
  python3 tools/kontekst.py SLOWNIK_LICZENIA napisy.bin web.bin app/src/main/assets/slowa.txt app/src/main/assets/kontekst.bin

Szósty argument (angielski: 490000000) przelicza liczby tak, żeby wszystkich słów było tyle, ile zakłada aplikacja
(Neighbors.TOTAL); bez niego zostają takie, jakie wyszły z korpusu.

Format (little endian): "VKON", liczba kubełków (int32), rozmiary kubełków (po bajcie), wpisy po 2 bajty.
Klucz pary to 64-bitowy skrót obu słów: górne 32 bity wybierają kubełek, dolne 12 to odcisk. Wpis:
odcisk << 4 | poziom, a liczba wystąpień to ok. MIN * 2^poziom. Samych słów w pliku nie ma. Pojedyncze słowa
(para z pustym) mają poziomy liczone tak samo, ale od MIN_SLOWO.
"""
import sys

import numpy as np

from pary import wczytaj

MIN = 12
MIN_SLOWO = 200
WEB = 0.07       # waga jednej pary z internetu wobec pary z napisów
NA_KUBELEK = 8
M64 = (1 << 64) - 1


def skrot(s: str) -> int:
    h = 0xCBF29CE484222325
    for b in s.encode():
        h = ((h ^ b) * 0x100000001B3) & M64
    return h


def klucz(a, b):
    """To samo co Context.key w Suggest.kt."""
    with np.errstate(over="ignore"):
        x = a * np.uint64(0x9E3779B97F4A7C15) + b
        x ^= x >> np.uint64(32)
        x *= np.uint64(0xD6E8FEB86659FD93)
        x ^= x >> np.uint64(32)
        x *= np.uint64(0xD6E8FEB86659FD93)
        return x ^ (x >> np.uint64(32))


def main():
    stare, napisy, web, nowe, wynik = sys.argv[1:6]
    slowa = [w.lower() for w in open(stare, encoding="utf-8").read().split("\n") if w]
    znane = {w.lower() for w in open(nowe, encoding="utf-8").read().split("\n") if w}
    czy = np.array([w in znane for w in slowa])
    H = np.array([skrot(w) for w in slowa], dtype=np.uint64)
    a, b = wczytaj(napisy), wczytaj(web)
    m = b[1] * WEB >= 0.5
    b = (b[0][m], b[1][m])
    para = np.concatenate([a[0], b[0]])
    ile = np.concatenate([a[1], b[1] * WEB])
    o = np.argsort(para, kind="stable")
    para, ile = para[o], ile[o]
    start = np.flatnonzero(np.r_[True, para[1:] != para[:-1]])
    ile = np.add.reduceat(ile, start)
    para = para[start]
    x, y = para >> 20, para & 0xFFFFF
    m = czy[x] & czy[y]
    x, y, ile = x[m], y[m], ile[m]
    if len(sys.argv) > 6:
        ile = ile * (float(sys.argv[6]) / ile.sum())
    # Słowo liczymy z par, w których stoi (średnio z obu stron).
    solo = (np.bincount(x, ile, len(slowa)) + np.bincount(y, ile, len(slowa))) / 2
    m = ile >= MIN
    k = klucz(H[x[m]], H[y[m]])
    poz = np.log2(ile[m] / MIN)
    s = np.flatnonzero(solo >= MIN_SLOWO)
    k = np.concatenate([k, klucz(H[s], np.uint64(0))])
    poz = np.concatenate([poz, np.log2(solo[s] / MIN_SLOWO)])
    poz = np.clip(np.rint(poz), 0, 15).astype(np.uint16)
    n = len(k) // NA_KUBELEK
    kub = ((k >> np.uint64(32)) * np.uint64(n)) >> np.uint64(32)
    odcisk = (k & np.uint64(0xFFF)).astype(np.uint16)
    # W kubełku najczęstsze pierwsze: przy tym samym odcisku wygrywa częstsza para.
    o = np.lexsort((-poz.astype(int), kub))
    rozm = np.bincount(kub.astype(np.int64), minlength=n)
    assert rozm.max() < 256
    with open(wynik, "wb") as f:
        f.write(b"VKON" + np.array([n], dtype="<i4").tobytes())
        f.write(rozm.astype(np.uint8).tobytes())
        f.write((odcisk << 4 | poz)[o].astype("<u2").tobytes())
    print(f"{m.sum()} par, {len(s)} słów, suma {solo.sum():.0f}, {(8 + n + 2 * len(k)) / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
