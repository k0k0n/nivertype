#!/usr/bin/env python3
"""Buduje app/src/main/assets/zwroty.txt: zwroty z dwóch i trzech słów, w których pomyłka daje inne prawdziwe słowa.

Użycie: python3 tools/zwroty.py grammar.xml app/src/main/assets/zwroty.txt   (wymaga lxml)

grammar.xml to polskie reguły LanguageTool (Marcin Miłkowski i inni, LGPL 2.1 lub nowsza, licencje/LGPL-2.1.txt):
paczka org.languagetool:language-pl z Maven Central, plik org/languagetool/rules/pl/grammar.xml.
Bierzemy tylko reguły złożone z samych słów i z jedną podpowiedzią. Reszta potrzebuje rozbioru całego zdania.
"""
import itertools
import re
import sys

from lxml import etree

# Styl, powtórzenia i spory o poprawność to nie literówki.
NIE_GRUPY = {'STYLE', 'REDUNDANCY', 'SYNTAX', 'SEMANTICS', 'SOWICH', 'BROD_BROD', 'VS', 'TYPOGRAPHY', 'WARTY', 'RZUC_GUME',
             'DAL_DA', 'PADL_DESZCZ', 'WYSTEPUJE_BRAK', 'UMIE_ROZUMIE', 'STRUJ', 'WESPOL_BURK', 'TA_PORA', 'I_LUB', 'TEN_POMARANCZ'}
NIE = """przed mną;w linię;po pół godzinie;pół kila;tora kila;dwa kila;w oka mgnieniu;wszem i wobec;w światle;przy światle;spod łba;
w dniu jutrzejszym;w dniu wczorajszym;z bark;bez rękaw;bez rękawa;na chodach;po chodach;z razu;z pory;z pomarańcza;za staży;
puki co;co i róż;a nad to;dla tego bo;dla tego gdyż;dla tego iż;dla tego ponieważ;ty samym;a pro po;do starty;na umyślnie;z goła;
o jej;w niwecz;rzec jasna;pół razy;pół godzin;wkoło macieju;na rzec;jako rzec;gdyż bowiem;coraz najbardziej;nie zowąd;z nów"""
WLASNE = """pod katem=pod kątem;nad razie=na razie;w stonie=w stanie;puki co=póki co;do puki=dopóki;w skutek=wskutek;w okół=wokół;
do okoła=dookoła;po mimo=pomimo;na przeciwko=naprzeciwko;na codzień=na co dzień;po niżej=poniżej;po wyżej=powyżej;po między=pomiędzy;
co raz=coraz;po tym kątem=pod tym kątem;
w między czasie=w międzyczasie;nie ma sensy=nie ma sensu;rzecz jasno=rzecz jasna"""
NIE = {x.strip() for x in NIE.split(';')}
SLOWA = re.compile(r'[a-ząćęłńóśźż]+( [a-ząćęłńóśźż]+){1,2}')


def slowa(token):
    """Słowa, które pasują do kawałka reguły, albo None, gdy to coś więcej niż lista słów."""
    if token.tag != 'token' or len(token) or set(token.attrib) - {'regexp', 'case_sensitive'} or token.get('case_sensitive') == 'yes':
        return None
    x = (token.text or '').strip()
    if token.get('regexp') != 'yes':
        return [x] if x else None
    return x.split('|') if re.fullmatch(r'[\w|]+', x) else None


def wylaczona(rule):
    while rule is not None:
        if rule.get('default') in ('off', 'temp_off'):
            return True
        rule = rule.getparent()
    return False


zwroty = {}
drzewo = etree.parse(sys.argv[1], etree.XMLParser(load_dtd=True, resolve_entities=True, no_network=True))
for rule in drzewo.iter('rule'):
    grupa = rule.getparent()
    if wylaczona(rule) or (grupa.get('id') or rule.get('id')) in NIE_GRUPY or rule.get('id') in NIE_GRUPY:
        continue
    if any(x.find(z) is not None for x in (rule, grupa) for z in ('antipattern', 'filter')):
        continue
    wzor = rule.find('pattern')
    propozycje = rule.findall('message/suggestion') + rule.findall('suggestion')
    if wzor is None or len(propozycje) != 1:
        continue
    czesci, od, do = [], None, None
    for e in wzor:
        if e.tag == 'marker':
            od = len(czesci)
            czesci += list(e)
            do = len(czesci)
        elif isinstance(e.tag, str):
            czesci.append(e)
    if od is None:
        od, do = 0, len(czesci)
    listy = [slowa(e) for e in czesci]
    p = propozycje[0]
    if None in listy or not 2 <= len(listy) <= 3 or len(p):
        continue
    for wybor in itertools.product(*listy):
        zle = ' '.join(wybor).lower()
        try:
            srodek = re.sub(r'\\(\d)', lambda m: wybor[int(m.group(1)) - 1], (p.text or '').strip())
        except IndexError:
            continue
        dobrze = ' '.join([*wybor[:od], srodek, *wybor[do:]]).strip()
        if srodek and SLOWA.fullmatch(zle) and zle not in NIE and re.fullmatch(r'[\w ]+', dobrze) and zle != dobrze.lower() and min(map(len, zle.split())) > 0 and len(zle.split()[-1]) > 1:
            zwroty[zle] = dobrze
for para in WLASNE.replace('\n', '').split(';'):
    a, b = para.split('=')
    zwroty[a.strip()] = b.strip()
# Klawiatura patrzy na dwa ostatnie słowa, więc pierwsze z trzech musi zostać takie samo.
zwroty = {a: b for a, b in zwroty.items() if len(a.split()) == 2 and len(b.split()) <= 2 or a.split()[0] == b.split()[0].lower() and 2 <= len(b.split()) <= 3}
with open(sys.argv[2], 'w', encoding='utf-8', newline='\n') as f:
    f.writelines(f'{a}\t{b}\n' for a, b in sorted(zwroty.items()))
print(len(zwroty), 'zwrotów')
