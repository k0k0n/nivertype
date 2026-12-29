#!/usr/bin/env python3
"""Buduje zwroty.txt i zwroty_en.txt: zwroty z dwóch i trzech słów, w których pomyłka daje inne prawdziwe słowa.

Użycie: python3 tools/zwroty.py pl grammar.xml app/src/main/assets/zwroty.txt   (wymaga lxml)
        python3 tools/zwroty.py en grammar.xml app/src/main/assets/zwroty_en.txt

grammar.xml to reguły LanguageTool (Marcin Miłkowski, Daniel Naber i inni, LGPL 2.1 lub nowsza, licencje/LGPL-2.1.txt):
paczki org.languagetool:language-pl i language-en z Maven Central, plik org/languagetool/rules/pl/grammar.xml albo en.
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
if sys.argv[1] == 'en':
    NIE_GRUPY = {'FILED_WITH', 'AFFECT_EFFECT', 'CONFUSION_OF_DECENT_DESCENT', 'RITE_RIGHT', 'HEATH_HEALTH', 'SCENE_SEEN', 'DISCUS_DISCUSS',
                 'STYLE', 'REDUNDANCY', 'NIGGER_BIGGER', 'TESTES', 'RAMSTEIN_RAMMSTEIN', 'COPY_PASTE', 'ECONOMIC_ECONOMICAL', 'MASH_POTATOES'}
    NIE = """a was;air bnb;all the farther;all the further;area comprised of;as time progressed;are complains;bacterial decease;begs belief;
been complains;building side;abandoned side;christmas time;coarse after;constitutes of;copy pasting;could care less;can able to;can blackout;
construction side;disc break;ease off use;economic basis;electrical contract;surface contract;fast paste;for sell;full clean up;the clean up;
galaxy tap;garden snake;gardener snake;glad from;glad with;hardly never;her advise;health car;historic record;how ever;i backup;they backup;
we backup;you backup;in a party;in any from;in vein;in that moment;insure that;is contained of;is own;it so match;its that;jive with;key words;
laid ahead;land lover;laughing stock;make overs;my retards;near from;niece conference;no ones perfect;noones perfect;of complains;on behave;
over looked;over looking;over rated;pawn off;perspectives about;phillips arena;plays a factor;portland trailblazers;quite cheep;re cent;
re complains;safety deposit box;sams club;self fish;side ways;sky diving;striped of;take awhile;the negative site;the positive site;
turned of;switched of;urine analysis;vulnerable from;warehouse stationary;were complains;wide used;wildly accepted;wildly acceptable;
working progress;wide accepted;wide acceptable;who than;what so ever;where fore;ind message;ind words;ind feedback;another words;marriage anniversary;
to aide;to comeback;to shutdown;had comeback;got shutdown;got shutout;testes the;i em;feel tree to;motivation in study;varieties in;
must admin that;price sensibility;different tact;air apparent;all over sudden;for along time;in along time;along time;near by;away fro;
humans beings;it self;peak her interests;over seas;before hand;role call;other then;home seeker"""
    WLASNE = """for along time=for a long time;in along time=in a long time;turned of the=turned off the;it self=itself;my self=myself;your self=yourself;
him self=himself;her self=herself;our selves=ourselves;your selves=yourselves;some one=someone;some thing=something;any thing=anything;
every thing=everything;every where=everywhere;every body=everybody;some body=somebody;when ever=whenever;to gether=together;
al ready=already;have all ready=have already;has all ready=has already;i all ready=i already;he all ready=he already;
she all ready=she already;to morrow=tomorrow;yester day=yesterday;after noon=afternoon;week end=weekend;
week ends=weekends;birth day=birthday;boy friend=boyfriend;girl friend=girlfriend;class room=classroom;bed room=bedroom;bath room=bathroom;
home work=homework;air port=airport;foot ball=football;basket ball=basketball;grand mother=grandmother;
grand father=grandfather;police man=policeman;break fast=breakfast;web site=website;note book=notebook;tooth brush=toothbrush;
depend of=depend on;depends of=depends on;depending of=depending on;listen music=listen to music;listen me=listen to me;
explain me=explain to me;according with=according to;according the=according to the;consist from=consist of;consists from=consists of;
responsible of=responsible for;proud from=proud of;thanks god=thank god;in internet=on the internet;discuss about=discuss;
wait me=wait for me;wait him=wait for him;wait her=wait for her;more then=more than;less then=less than;better then=better than;
rather then=rather than;look likes=looks like;kind off=kind of;sort off=sort of;
go to shopping=go shopping;went to shopping=went shopping;going to shopping=going shopping;how it look=how it looks;
go to home=go home;went to home=went home;going to home=going home;went to abroad=went abroad;go to abroad=go abroad;
interested on=interested in;interested by=interested in;different of=different from;good look with=good luck with;

in case off=in case of;because off=because of;instead off=instead of;in front off=in front of;first off all=first of all;
many informations=much information;the informations=the information;some informations=some information;more informations=more information;
some advices=some advice;an advice=some advice;any informations=any information;any advices=any advice;
thank for your=thanks for your;thank for the=thanks for the;would of been=would have been;suppose to be=supposed to be;
suppose to do=supposed to do;use to be=used to be;what's you=what's your;more over=moreover;never the less=nevertheless;
none the less=nonetheless;how ever=however;where ever=wherever;an other=another;a other=another;every since=ever since;
a lot off=a lot of;lots off=lots of;one off the=one of the;all off the=all of the;some off the=some of the;most off the=most of the;
i wander if=i wonder if;i wander why=i wonder why;i wander how=i wonder how;i wander what=i wonder what;
quiet good=quite good;quiet nice=quite nice;quiet sure=quite sure;quit good=quite good;
nice to meat=nice to meet;to meat you=to meet you;can't weight=can't wait;can't weight to=can't wait to;
loose weight=lose weight;lose weigh=lose weight;to loose=to lose;don't loose=don't lose;will loose=will lose;gonna loose=gonna lose;
i'm board=i'm bored;so board=so bored;i no what=i know what;i no that=i know that;you no what=you know what;i don't no=i don't know;
let me no=let me know;don't now what=don't know what;don't now if=don't know if;don't now how=don't know how;i now what=i know what;
i now that=i know that;for real life=in real life;in the mourning=in the morning;
the hole day=the whole day;the hole time=the whole time;the hole week=the whole week;
my hole life=my whole life;whole in one=hole in one;in the passed=in the past;at lest=at least;at leased=at least;at list one=at least one;
take a brake=take a break;give me a brake=give me a break;weather or not=whether or not;
i except your=i accept your;please except=please accept;all accept=all except;desert menu=dessert menu;
buy the way=by the way;bye the way=by the way;bye myself=by myself;buy myself a=buy myself a;piece of mind=peace of mind;peace of cake=piece of cake;
a piece of advise=a piece of advice;some advise=some advice;any advise=any advice;good advise=good advice;to advice you=to advise you;
who's car=whose car;who's house=whose house;who's idea=whose idea;who's phone=whose phone;whose there=who's there;whose that=who's that;
whose coming=who's coming;whose going=who's going;there house=their house;there car=their car;there own=their own;their is=there is;
their are=there are;their was=there was;their were=there were;they're own=their own;
their going=they're going;their coming=they're coming;their not=they're not"""
NIE = {x.strip() for x in NIE.split(';')}
SLOWA = re.compile(r"[a-ząćęłńóśźż][a-ząćęłńóśźż']*( [a-ząćęłńóśźż][a-ząćęłńóśźż']*){1,2}")


def slowa(token):
    """Słowa, które pasują do kawałka reguły, albo None, gdy to coś więcej niż lista słów."""
    if token.tag != 'token' or len(token) or set(token.attrib) - {'regexp', 'case_sensitive'} or token.get('case_sensitive') == 'yes':
        return None
    x = (token.text or '').strip()
    if token.get('regexp') != 'yes':
        return [x] if x else None
    return x.split('|') if re.fullmatch(r"[\w|'’]+", x) else None


def wylaczona(rule):
    while rule is not None:
        if rule.get('default') in ('off', 'temp_off'):
            return True
        rule = rule.getparent()
    return False


zwroty = {}
drzewo = etree.parse(sys.argv[2], etree.XMLParser(load_dtd=True, resolve_entities=True, no_network=True))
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
        if srodek and SLOWA.fullmatch(zle) and zle not in NIE and re.fullmatch(r"[\w' ]+", dobrze) and zle != dobrze.lower() and len(zle.split()[-1]) > 1:
            zwroty[zle.replace('’', "'")] = dobrze
for para in WLASNE.replace('\n', '').split(';'):
    a, b = para.strip().split('=')
    if a != b:
        zwroty[a] = b
# Klawiatura patrzy na dwa ostatnie słowa, więc pierwsze z trzech musi zostać takie samo.
zwroty = {a: b for a, b in zwroty.items() if len(a.split()) == 2 and len(b.split()) <= 2 or a.split()[0] == b.split()[0].lower() and 2 <= len(b.split()) <= 3}
with open(sys.argv[3], 'w', encoding='utf-8', newline='\n') as f:
    f.writelines(f'{a}\t{b}\n' for a, b in sorted(zwroty.items()))
print(len(zwroty), 'zwrotów')
