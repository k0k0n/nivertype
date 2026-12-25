#!/usr/bin/env python3
"""Buduje app/src/main/assets/zgoda.txt: słowa, przy których Agreement.kt myliłby się co do odmiany.

Użycie: python3 tools/zgoda.py app/src/main/assets/slowa.txt app/src/main/assets/zgoda.txt   (wymaga morfeusz2)

Klawiatura rozpoznaje „nowa” i „aplikacja” po tym, jakie inne końcówki są w słowniku. Te same końcówki miewają też
słowa innego rodzaju, np. „pana” (kogo?). Tu porównujemy jej domysł z Morfeuszem i zapisujemy same pomyłki.
"""
import sys

import morfeusz2

slownik, wynik = sys.argv[1:]
slowa = {w.strip().lower() for w in open(slownik, encoding='utf-8') if w.strip()}
m = morfeusz2.Morfeusz(generate=False, whitespace=morfeusz2.KEEP_WHITESPACES)


def przymiotnik(w):
    t = w[:-1]
    return t + 'ą' in slowa and (t + 'ej' in slowa or t + 'iej' in slowa) and (
        t + 'ych' in slowa or t + 'ich' in slowa or t.endswith('j') and t[:-1] + 'ich' in slowa)


def rzeczownik(w):
    return w[:-1] + 'ą' in slowa and w[:-1] + 'ę' in slowa and not przymiotnik(w)


def czyta(w):
    # Nazwisko („Woda”) liczy się tylko, gdy zwykłego słowa nie ma.
    zwykle = [x[2][2] for x in m.analyse(w) if x[2][2] != 'ign']
    return zwykle or [x[2][2] for x in m.analyse(w.capitalize())]


def mianownik(tagi):
    """Czy to imienna forma „kto? co?” rodzaju żeńskiego i żadnego innego przypadka."""
    imienne = [t for t in tagi if t.split(':')[0] in ('subst', 'adj', 'depr', 'ger', 'ppron12', 'ppron3', 'num', 'pact', 'ppas')]
    zle = [t for t in imienne if not ('sg' in t.split(':')[1] and set(t.split(':')[2].split('.')) <= {'nom', 'voc'} and t.split(':')[3].startswith('f'))]
    return bool(imienne) and not zle


pomylki = []
for w in sorted(slowa):
    if not w.endswith('a') or len(w) < 3 or not w.isalpha():
        continue
    a, r = przymiotnik(w), rzeczownik(w)
    if not (a or r):
        continue
    t = czyta(w)
    # Nowe słowa („checklista”), których Morfeusz nie zna: obie końcówki w słowniku wystarczą.
    if r and all(x == 'ign' for x in t):
        continue
    rodzaje = {x.split(':')[0] for x in t}
    dobrze = mianownik(t) and (rodzaje & {'adj', 'pact', 'ppas'} if a else 'subst' in rodzaje)
    # „podniosła rękę”: czasownik, choć jest i taki przymiotnik.
    if a and 'praet' in rodzaje | {x[2][2].split(':')[0] for x in m.analyse(w[:-1] + 'o')} or a and 'fin' in rodzaje and w != 'stara':
        dobrze = False
    if not dobrze:
        pomylki.append(w)
open(wynik, 'w', encoding='utf-8').write('\n'.join(pomylki) + '\n')
print(len(pomylki), 'słów')
