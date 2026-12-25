#!/usr/bin/env python3
"""Buduje app/src/main/assets/zdanie.bin: jakie końcówki słów stoją po jakich (dopasowanie poprawki do zdania).

Użycie (pliki z tools/licz_zdanie.cpp): python3 tools/zdanie.py app/src/main/assets/zdanie.bin napisy.bin web.bin

Format: "VZDA", liczba częstych słów i końcówek (int32), długość napisów (int32), napisy po wierszu, potem dwie tablice
klas x klas po 4 bity: o ile bitów klasa jest częstsza po tej tuż przed nią i po tej dwa słowa wstecz niż w ogóle.
Klasa 0 to początek zdania, 1 to reszta, dalej częste słowa i końcówki. Wartość w aplikacji: (poziom - 8) * 0,75.
"""
import sys

import numpy as np

KROK = 0.75
PEWNOSC = 30     # tyle zdań „na oko” trzeba, żeby para klas przeważyła nad samą częstością


def tablica(t):
    p = t.sum(0) / t.sum()
    n = t.sum(1, keepdims=True)
    q = (t + PEWNOSC * p) / (n + PEWNOSC)
    v = np.log2(np.maximum(q, 1e-12) / np.maximum(p, 1e-12))
    v[:, p == 0] = 0
    v = np.clip(np.rint(v / KROK) + 8, 0, 15).astype(np.uint8).ravel()
    if len(v) % 2:
        v = np.append(v, 8).astype(np.uint8)
    return (v[0::2] | v[1::2] << 4).tobytes()


def main():
    wynik, *pliki = sys.argv[1:]
    suma = None
    for p in pliki:
        d = open(p, "rb").read()
        n, k, e = np.frombuffer(d[:12], "<i4")
        t = np.frombuffer(d[12:], "<u4").reshape(2, n, n).astype(np.float64)
        suma = t if suma is None else suma + t
    napisy = "\n".join(w for w in open(pliki[0] + ".klasy", encoding="utf-8").read().split("\n") if w).encode()
    with open(wynik, "wb") as f:
        f.write(b"VZDA" + np.array([k, e, len(napisy)], "<i4").tobytes() + napisy)
        f.write(tablica(suma[0]) + tablica(suma[1]))


if __name__ == "__main__":
    main()
