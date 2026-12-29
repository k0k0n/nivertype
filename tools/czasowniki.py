#!/usr/bin/env python3
"""Buduje app/src/main/assets/czasowniki_en.txt: formy angielskich czasowników, od najczęstszych.

Użycie: python3 tools/czasowniki.py formy.txt app/src/main/assets/slowa_en.txt app/src/main/assets/czasowniki_en.txt

formy.txt to wypisany słownik english.dict z LanguageTool (LGPL 2.1, licencje/LGPL-2.1.txt), linie „słowo<TAB>podstawa<TAB>rodzaj”:
paczka org.languagetool:english-pos-dict z Maven Central, wypisuje go morfologik-stemming (DictionaryLookup).
Linia wyniku: podstawa, he/she, przeszły, trzecia forma, „-ing” i „v”, gdy podstawa nie bywa rzeczownikiem ani przymiotnikiem.
"""
import collections
import re
import sys

ILE = 25_000  # Rzadszych słów nikt nie wpisze z błędem odmiany.
ZLE = set('ca ai wo gon gonna wanna gotta sha ta may might must can could will would shall should ought dare ma ve re found harry roger google shanghai marcel gee welsh lynch mar beware jimmy'.split())
ranga = {}
for i, l in enumerate(open(sys.argv[2], encoding='utf-8')):
    ranga.setdefault(l.split()[0].lower(), i) if l.strip() else None
formy = collections.defaultdict(lambda: collections.defaultdict(set))
inne = collections.defaultdict(set)
for l in open(sys.argv[1], encoding='utf-8'):
    slowo, podstawa, rodzaj = l.rstrip('\n').split('\t')
    if not re.fullmatch('[a-z]+', slowo):
        continue
    if rodzaj in ('VBZ', 'VBD', 'VBN', 'VBG', 'VB'):
        formy[podstawa][rodzaj].add(slowo)
    elif rodzaj != 'VBP':
        inne[slowo].add(rodzaj)
out = []
for b, f in formy.items():
    if b in ZLE or b == 'be' or b not in ranga or ranga[b] > ILE or not re.fullmatch('[a-z]+', b) or 'VB' not in f or b not in f['VB']:
        continue
    def naj(k):
        # Z „learned” i „learnt” bierzemy częstsze.
        return min((x for x in f[k] if x in ranga), key=ranga.get, default=None)
    w = [b] + [naj(k) for k in ('VBZ', 'VBD', 'VBN', 'VBG')]
    if None in w:
        continue
    out.append((ranga[b], w, 'v' if not inne[b] else ''))
out.sort()
with open(sys.argv[3], 'w', encoding='utf-8', newline='\n') as p:
    p.write('be is was been being v\n')
    p.writelines(' '.join([*w, v]).strip() + '\n' for _, w, v in out)
print(len(out) + 1, 'czasowników')
