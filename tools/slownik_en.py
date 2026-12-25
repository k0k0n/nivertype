#!/usr/bin/env python3
"""Buduje app/src/main/assets/slowa_en.txt: angielskie słowa od najczęstszego.

  python3 tools/slownik_en.py KATALOG_SCOWL en_full.txt large_en.msgpack.gz app/src/main/assets/slowa_en.txt

Które słowa: SCOWL (pakiet `scowl` w Debianie, Kevin Atkinson, licencja: licencje/SCOWL.txt), odmiany amerykańska,
brytyjska, kanadyjska i australijska do poziomu 70, a rzadsze (do 95) tylko gdy naprawdę padają. Spoza SCOWL
wchodzą częste słowa potoczne i nazwy z wordfreq. Kolejność: częstość z napisów (FrequencyWords, OpenSubtitles 2018)
i z wordfreq (oba CC BY-SA 4.0), więc plik wynikowy jest na CC BY-SA 4.0.

Apostrof zostaje w słowie („don't”). Formy bez apostrofu, które nie są osobnym słowem („dont”), wypadają,
żeby autokorekta miała co poprawiać. Wielkie litery z list nazw własnych SCOWL.
"""
import collections
import glob
import gzip
import math
import re
import sys

import msgpack

DOBRE = re.compile(r"^[a-z]+('[a-z]+)?$")
KRAJE = ("english", "american", "british", "british_z", "canadian", "australian")
# Litery, które są słowami.
JEDNOLITEROWE = {"a", "i"}
# Resztę dwuliterowych (symbole, skróty jednostek) klawiatura ma prawo wziąć za literówkę.
DWULITEROWE = set("to of in it is on he be we me my at so as do no if up by an or go us oh am mr hi tv uh ah de la dr ma em ha re ya um mm "
                  "st eh yo ii ex id ad co uk ho pa aw pm et ms jr dj km eu op pc vs ai ny pi ox ok ps cd dc hq cv ie eg la va ed al jo ty".split())
# Zawsze wielką literą, choć jest też inne znaczenie, albo SCOWL ich tak nie zna.
WIELKIE = "I I'm I'd I'll I've".split() + (
    "Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February April June July August September October "
    "November December English American British Christmas Easter Google YouTube Facebook Instagram WhatsApp TikTok "
    "iPhone iPad Android Netflix Spotify Uber Amazon Twitter Wikipedia ChatGPT Bluetooth PayPal LinkedIn GitHub "
    "TV UK EU USA CIA FBI DNA NYC NASA PC AI DJ OK iOS Mr Mrs Ms Dr Ed Al Jo Ty China Polish John Snapchat Pinterest Reddit Tesla Samsung Xiaomi Microsoft"
).split()
# Pospolite, choć są też nazwami: zostają małą literą.
MALE = set("may march will mark bill rich pat grace hope faith joy rose lily daisy ruby amber dawn eve art frank grant chase "
           "drew sue rob nick jack bob josh dick drew penny violet iris ivy holly olive basil robin jay ray gene dale glen "
           "cliff lance wade miles pierce hunter mason carter cooper baker cook smith taylor turner walker parker fisher "
           "mm pm mister mack chad miss sir turkey job nice reading bath rich earnest august".split()) - {"august"}
# Do poprawiania, nie do słownika: częste zapisy z błędem, które listy częstości znają jako słowa.
BLEDY = set("dont didnt doesnt isnt wasnt arent werent havent hasnt hadnt couldnt wouldnt shouldnt cant wont aint im ive youre youve "
            "youll youd theyre theyve theyll theyd weve whats thats theres heres wheres whos hes shes itll itd thatll thatd "
            "thankyou isn ain didn doesn wasn weren hasn hadn couldn wouldn shouldn aren alot aswell teh thier recieve wierd definately seperate untill tommorow tommorrow tomorow tonite noone "
            "becuase beacuse wich goverment occured alright".split()) - {"alright"}


def scowl(katalog):
    """słowo małymi -> (poziom, pisownia)."""
    out = {}
    for f in glob.glob(f"{katalog}/*"):
        nazwa = f.rsplit("/", 1)[1]
        m = re.match(r"^(.*?)(_variant_[12]|)-(words|upper|proper-names|contractions|abbreviations)\.(\d+)$", nazwa)
        if not m or m[1] not in KRAJE and not nazwa.startswith("variant_1"):
            continue
        rodzaj, poziom = m[3], int(m[4]) + (20 if "variant" in nazwa else 0)
        if rodzaj == "abbreviations":
            continue
        for w in open(f, encoding="latin-1").read().split("\n"):
            low = w.lower()
            if not DOBRE.match(low):
                continue
            # Zwykłe znaczenie wygrywa z nazwą, chyba że nazwa jest dużo pospolitsza.
            klucz = (poziom + (15 if low != w else 0), w)
            if low not in out or klucz < out[low]:
                out[low] = klucz
    return {w: (p - (15 if s != w else 0), s) for w, (p, s) in out.items()}


def main(katalog, napisy, wf, wynik):
    znane = scowl(katalog)
    czest = collections.Counter()
    pary = [l.split() for l in open(napisy, encoding="utf-8")]
    film = collections.Counter()
    for p in pary:
        if len(p) == 2 and DOBRE.match(p[0]):
            film[p[0]] += int(p[1])
    # OpenSubtitles 2018 rozbija skróty („don 't”), więc ich częstość bierzemy z wordfreq.
    suma = sum(film.values())
    kubelki = msgpack.unpackb(gzip.open(wf).read(), raw=False)[1:]
    siec = {}
    for cb, slowa in enumerate(kubelki):
        for w in slowa:
            w = w.replace("’", "'")
            if DOBRE.match(w):
                siec[w] = 10 ** (-cb / 100)
    siec["y'all"] = 3e-6   # wordfreq dzieli je na dwa słowa
    for w in set(film) | set(siec) | set(znane):
        a, b = film[w] / suma, siec.get(w, 0)
        czest[w] = b if "'" in w else (a * b) ** .5 if a and b else max(a, b) / 20
    wielkie = {w.lower(): w for w in WIELKIE}
    out = []
    for w, c in czest.items():
        if len(w) == 1 and w not in JEDNOLITEROWE or w in BLEDY or re.search(r"(.)\1\1", w):
            continue
        poziom, pisownia = znane.get(w, (999, w))
        if w in wielkie:
            pisownia = wielkie[w]
        elif poziom == 999:
            # Końcówka 's do znanego słowa: „mum's”. Reszta spoza SCOWL tylko, gdy jest naprawdę częsta.
            if "'" in w:
                if not (w.endswith("'s") and w[:-2] in znane and c > 3e-7):
                    continue
                pisownia = znane[w[:-2]][1] + "'s"
            elif c < (4e-6 if len(w) < 5 else 7e-7):
                continue
        elif "'" in w and w.endswith("'s"):
            if c < 1e-7:
                continue
        elif poziom > 70 and c < 3e-9 or poziom > 80 and c < 1.5e-8 or len(w) < 4 and poziom > 50 and c < 3e-6:
            continue
        if len(w) == 2 and w not in DWULITEROWE:
            continue
        if w in MALE:
            pisownia = w
        out.append((-c, w, pisownia))
    out.sort()
    # Forma bez apostrofu, która nie jest osobnym słowem, blokowałaby poprawkę.
    skroty = {w.replace("'", ""): -c for c, w, _ in out if "'" in w and not w.endswith("'s")}
    lista = [p for c, w, p in out if not (w in skroty and w not in znane)]
    open(wynik, "w", encoding="utf-8", newline="\n").write("\n".join(lista) + "\n")
    print(f"{len(lista)} słów, {sum("'" in w for w in lista)} z apostrofem, {sum(w != w.lower() for w in lista)} wielką literą")


if __name__ == "__main__":
    main(*sys.argv[1:5])
