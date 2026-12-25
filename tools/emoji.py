#!/usr/bin/env python3
"""Przygotowuje app/src/main/assets/emoji_pl.txt i emoji_en.txt: nazwy i słowa kluczowe emoji do szukania.

Źródło: Unicode CLDR, common/annotations/pl.xml albo en.xml, licencja Unicode License v3
(https://github.com/unicode-org/cldr, https://www.unicode.org/license.txt).

Użycie: python3 tools/emoji.py pl.xml app/src/main/java/app/nivert/keyboard/Emoji.kt app/src/main/assets/emoji_pl.txt
(dla angielskiego to samo z en.xml i emoji_en.txt)

Bierzemy tylko emoji, które są w Emoji.kt (te pokazujemy w panelu). Wynik: emoji, tab,
nazwa i słowa kluczowe rozdzielone "|", nazwa pierwsza.
"""
import re
import sys
import xml.etree.ElementTree as ET

VS = "\ufe0f"
# Flagi: nazwy krajów nie są w pliku adnotacji, więc dopisujemy je tutaj.
FLAGS_PL = {
    "🇵🇱": "Polska", "🇪🇺": "Unia Europejska", "🇩🇪": "Niemcy", "🇬🇧": "Wielka Brytania|Anglia",
    "🇺🇸": "Stany Zjednoczone|USA|Ameryka", "🇺🇦": "Ukraina", "🇫🇷": "Francja", "🇪🇸": "Hiszpania",
    "🇮🇹": "Włochy", "🇳🇱": "Holandia", "🇨🇿": "Czechy", "🇸🇰": "Słowacja", "🇱🇹": "Litwa",
    "🇳🇴": "Norwegia", "🇸🇪": "Szwecja", "🇮🇪": "Irlandia",
}
FLAGS_EN = {
    "🇵🇱": "Poland", "🇪🇺": "European Union|EU", "🇩🇪": "Germany", "🇬🇧": "United Kingdom|UK|Great Britain|England",
    "🇺🇸": "United States|USA|America", "🇺🇦": "Ukraine", "🇫🇷": "France", "🇪🇸": "Spain",
    "🇮🇹": "Italy", "🇳🇱": "Netherlands|Holland", "🇨🇿": "Czechia", "🇸🇰": "Slovakia", "🇱🇹": "Lithuania",
    "🇳🇴": "Norway", "🇸🇪": "Sweden", "🇮🇪": "Ireland",
}


def main(xml: str, kt: str, dst: str) -> None:
    english = dst.endswith("_en.txt")
    flags, flag = (FLAGS_EN, "flag") if english else (FLAGS_PL, "flaga")
    names, words = {}, {}
    for a in ET.parse(xml).getroot().iter("annotation"):
        cp = a.get("cp").replace(VS, "")
        parts = [p.strip() for p in (a.text or "").split("|") if p.strip()]
        if a.get("type") == "tts":
            names[cp] = parts[0]
        else:
            words[cp] = parts
    src = open(kt, encoding="utf-8").read()
    body = src[src.index("val categories"):src.index("class EmojiGrid")]
    ours = []
    for s in re.findall(r'"([^"]*)"', body):
        for e in s.split():
            if any(ord(ch) > 0x2000 for ch in e) and e not in ours:
                ours.append(e)
    out, missing = [], []
    for e in ours:
        key = e.replace(VS, "")
        if e in flags:
            out.append(e + f"\t{flag}: " + flags[e].split("|")[0] + f"|{flag}|" + flags[e])
            continue
        if key not in names:
            missing.append(e)
            continue
        kw = [names[key]] + [w for w in words.get(key, []) if w != names[key]]
        out.append(e + "\t" + "|".join(kw))
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    print(f"{len(out)} emoji -> {dst}, bez opisu: {' '.join(missing) or 'brak'}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])
