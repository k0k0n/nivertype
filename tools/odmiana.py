#!/usr/bin/env python3
"""Buduje app/src/main/assets/odmiana.bin: przypadek, liczba i rodzaj każdego słowa ze slowa.txt.

Użycie: python3 tools/odmiana.py app/src/main/assets/slowa.txt app/src/main/assets/odmiana.bin   (wymaga morfeusz2)

Źródło: Morfeusz ze słownikiem SGJP (http://morfeusz.sgjp.pl, licencja BSD-2, licencje/MORFEUSZ-SGJP.txt).
Puszczaj po każdej zmianie slowa.txt: plik idzie słowo w słowo za listą.

Format (liczby od najmłodszego bajtu): "VODM", ile słów, ile klas, potem klasy (ile odczytań, odczytania po 4 bajty),
numer klasy każdego słowa (2 bajty) i numer hasła każdego słowa (3 bajty, 0 = brak).
Odczytanie: bity 0-6 przypadki, 7-11 rodzaje, 12 liczba mnoga, 13 przymiotnik, 14 czasownik, 15 inne,
16 stały zwrot z przyimkiem („od nowa”, „po polsku”).
"""
import struct
import sys

import morfeusz2

CASES = {c: 1 << i for i, c in enumerate('nom gen dat acc inst loc voc'.split())}
GENDERS = {g: 1 << (7 + i) for i, g in enumerate('m1 m2 m3 f n'.split())}
PLURAL, ADJ, VERB, OTHER, FIXED = (1 << i for i in (12, 13, 14, 15, 16))
NOUNS = {'subst', 'depr', 'ger'}
ADJECTIVES = {'adj', 'ppas', 'pact'}
VERBS = {'fin', 'praet', 'impt', 'inf', 'imps', 'bedzie', 'winien', 'pred', 'cond'}

plik, wynik = sys.argv[1:]
slowa = [w.lower() for w in open(plik, encoding='utf-8').read().split('\n') if w]
m = morfeusz2.Morfeusz(expand_tags=False, generate=False, whitespace=morfeusz2.KEEP_WHITESPACES)
klasy, hasla, numery, lematy = {}, {}, [], []


def bity(tag):
    czesci = tag.split(':')
    pos = czesci[0]
    if pos == 'adjp':
        return [FIXED]
    if pos not in NOUNS and pos not in ADJECTIVES:
        return [VERB if pos in VERBS else OTHER]
    liczby = przypadki = None
    rodzaje = 0
    for c in czesci[1:]:
        kawalki = c.split('.')
        if liczby is None and set(kawalki) <= {'sg', 'pl'}:
            liczby = kawalki
        elif przypadki is None and set(kawalki) <= set(CASES):
            przypadki = sum(CASES[k] for k in kawalki)
        elif not rodzaje and set(kawalki) <= set(GENDERS):
            rodzaje = sum(GENDERS[k] for k in kawalki)
    if not (liczby and przypadki and rodzaje):
        return [OTHER]
    # Stopień wyższy i imiesłów odmieniają się tak samo jak zwykły przymiotnik.
    typ = ADJ if pos in ADJECTIVES else 0
    return [przypadki | rodzaje | typ | (PLURAL if n == 'pl' else 0) for n in liczby]


for w in slowa:
    odczyty = [t for a, b, t in m.analyse(w) if a == 0 and b == 1 and t[2] != 'ign']
    # Nazwisko („Woda”) liczy się tylko, gdy zwykłego słowa nie ma.
    zwykle = [t for t in odczyty if not t[3] or any('pospolita' in n for n in t[3])] or None
    zbior = set()
    haslo = 0
    hasla_adj = False
    for t in zwykle or []:
        # Nazwy liter („te”, „be”) stoją w tekstach dużo rzadziej niż takie same zaimki i spójniki.
        if len(w) <= 2 and t[2].startswith('subst') and 'ncol' in t[2]:
            continue
        b = bity(t[2])
        zbior.update(b)
        # „polski” to częściej przymiotnik niż rzeczownik.
        if b[0] < VERB and (not haslo or b[0] & ADJ and not hasla_adj):
            hasla_adj = bool(b[0] & ADJ)
            lem = (t[1].split(':')[0], bool(b[0] & ADJ), t[2].split(':')[0] in ('ppas', 'pact', 'ger') and t[2].split(':')[0], 'neg' in t[2].split(':'))
            haslo = hasla.setdefault(lem, len(hasla) + 1)
    if not zbior:
        zbior = {OTHER}
    numery.append(klasy.setdefault(tuple(sorted(zbior)), len(klasy)))
    lematy.append(haslo)

assert len(klasy) < 65536
with open(wynik, 'wb') as f:
    f.write(b'VODM' + struct.pack('<II', len(slowa), len(klasy)))
    for k in klasy:
        f.write(struct.pack('<B', len(k)) + b''.join(struct.pack('<I', x) for x in k))
    f.write(b''.join(struct.pack('<H', x) for x in numery))
    f.write(b''.join(struct.pack('<I', x)[:3] for x in lematy))
print(f'{len(slowa)} słów, {len(klasy)} klas, {len(hasla)} haseł, bez odmiany {sum(1 for x in lematy if not x)}')
