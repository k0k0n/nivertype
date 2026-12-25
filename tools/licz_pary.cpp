// Liczy pary sąsiednich słów ze słownika w tekście ze stdin. Tekstu nie zapisuje, poza odłożoną
// próbką z publicznego korpusu do mierzenia trafności (nie jest liczona).
//
// g++ -O2 -o licz_pary tools/licz_pary.cpp
// curl -sL ADRES/pl.txt.gz | zcat | ./licz_pary slowa.txt wynik.bin BITY proba.txt OD CO [pomin.txt]
//
// BITY: rozmiar tablicy (2^BITY par po 8 bajtów). Próbka: co CO-ta linia od linii OD. Gdy OD > 0,
// dalsze linie w ogóle nie są liczone (inne filmy). Linie z pomin.txt też nie są liczone.
// BEZ_PIERWSZEGO=1: nie liczy pierwszego słowa linii. NLLB jest ułożone alfabetycznie, więc gdy bierzemy tylko
// jego początek, pierwsze słowa byłyby zawyżone.
// Wynik: liczby 64-bitowe, (słowo << 44) | (następne << 24) | ile razy; słowo = numer linii w slowa.txt.
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <string>
#include <string_view>
#include <unordered_map>
#include <unordered_set>
#include <vector>
using namespace std;
typedef uint64_t u64;
static const u64 ILE = (1ull << 24) - 1;

// Zamienia polskie i łacińskie litery na małe w miejscu.
static void male(char* s, ssize_t n) {
    for (ssize_t i = 0; i < n; i++) {
        unsigned char a = s[i];
        if (a >= 'A' && a <= 'Z') s[i] = a + 32;
        else if (i + 1 < n && a >= 0xC3 && a <= 0xC5) {
            unsigned char b = s[i + 1];
            if (a == 0xC3 && b == 0x93) s[i + 1] = (char)0xB3;
            else if (a == 0xC4 && (b == 0x84 || b == 0x86 || b == 0x98)) s[i + 1] = b + 1;
            else if (a == 0xC5 && (b == 0x81 || b == 0x83 || b == 0x9A || b == 0xB9 || b == 0xBB)) s[i + 1] = b + 1;
            i++;
        }
    }
}
// Długość litery (małej, polskiej) albo 0.
static int litera(const char* s, ssize_t zostalo) {
    unsigned char a = s[0], b = zostalo > 1 ? s[1] : 0;
    if (a >= 'a' && a <= 'z') return 1;
    if (a == 0xC3) return b == 0xB3 ? 2 : 0;
    if (a == 0xC4) return b == 0x85 || b == 0x87 || b == 0x99 ? 2 : 0;
    if (a == 0xC5) return b == 0x82 || b == 0x84 || b == 0x9B || b == 0xBA || b == 0xBC ? 2 : 0;
    return 0;
}
// ’ na zwykły apostrof, żeby „don’t” i „don't” były jednym słowem. Zwraca nową długość.
static ssize_t apostrofy(char* s, ssize_t n) {
    if (!strstr(s, "\xE2\x80\x99")) return n;
    ssize_t j = 0;
    for (ssize_t i = 0; i < n;) {
        if (i + 2 < n && !memcmp(s + i, "\xE2\x80\x99", 3)) { s[j++] = '\''; i += 3; } else s[j++] = s[i++];
    }
    s[j] = 0;
    return j;
}
static u64 mieszaj(u64 x) { x ^= x >> 31; x *= 0x9E3779B97F4A7C15ull; return x ^ (x >> 29); }

static vector<u64> t;
static u64 maska, zajete = 0;
static void dodaj(u64 para, u64 ile) {
    u64 i = mieszaj(para) & maska;
    while (t[i] && (t[i] >> 24) != para) i = (i + 1) & maska;
    if (!t[i]) { t[i] = para << 24; zajete++; }
    u64 n = (t[i] & ILE) + ile;
    t[i] = (para << 24) | (n > ILE ? ILE : n);
}
// Pełna tablica: pary widziane raz wypadają.
static void przerzedz() {
    vector<u64> z;
    for (u64 x : t) if ((x & ILE) > 1) z.push_back(x);
    fill(t.begin(), t.end(), 0);
    zajete = 0;
    for (u64 x : z) dodaj(x >> 24, x & ILE);
}

int main(int argc, char** argv) {
    // Para (0, 0) dałaby pusty wpis, więc numery w tablicy są o 1 większe.
    static vector<string> slowa;
    { ifstream f(argv[1]); string w; while (getline(f, w)) if (!w.empty()) { male(&w[0], w.size()); slowa.push_back(w); } }
    unordered_map<string_view, u64> nr;
    nr.reserve(slowa.size() * 3);
    for (size_t i = 0; i < slowa.size(); i++) nr.emplace(slowa[i], i + 1);
    t.assign(1ull << atoi(argv[3]), 0);
    maska = t.size() - 1;
    FILE* proba = fopen(argv[4], "w");
    u64 od = strtoull(argv[5], 0, 10), co = strtoull(argv[6], 0, 10);
    hash<string_view> skrot;
    unordered_set<u64> pomin;
    if (argc > 7) { ifstream f(argv[7]); string l; while (getline(f, l)) { male(&l[0], l.size()); pomin.insert(skrot(l)); } }
    // Powtórzone dłuższe linie (kilka wersji napisów, kopie stron) liczymy raz; 2^28 odcisków.
    vector<uint32_t> byly(1u << 28, 0);
    const char* STOPKA[] = {"napisy", "napisów", "ripowa", "synchro", "korekta", "tłumaczenie", "subtitle", "corrected by", "sync by", "www", "http"};
    bool filmy = od > 0, bezPierwszego = getenv("BEZ_PIERWSZEGO");
    char* l = nullptr;
    size_t cap = 0;
    ssize_t n;
    u64 linie = 0, par = 0, powt = 0;
    while ((n = getline(&l, &cap, stdin)) > 0) {
        linie++;
        if ((linie & 0x7FFFFF) == 0) {
            FILE* g = fopen((string(argv[2]) + ".log").c_str(), "w");
            fprintf(g, "%llu linii %llu par %llu roznych %llu powtorek\n", (unsigned long long)linie, (unsigned long long)par, (unsigned long long)zajete, (unsigned long long)powt);
            fclose(g);
        }
        if (l[n - 1] == '\n') l[--n] = 0;
        bool dop = linie % co == 0;
        if (filmy && linie >= od) { if (dop) { fputs(l, proba); fputc('\n', proba); } continue; }
        if (!filmy && dop) { fputs(l, proba); fputc('\n', proba); }
        n = apostrofy(l, n);
        male(l, n);
        u64 h = skrot(string_view(l, n));
        if (n > 25) {
            uint32_t odcisk = (uint32_t)(h >> 32) | 1;
            uint32_t& m = byly[h & (byly.size() - 1)];
            if (m == odcisk) { powt++; continue; }
            m = odcisk;
        }
        if (!filmy && dop) continue;   // po zapamiętaniu odcisku, żeby kopia próbki też wypadła
        if (!pomin.empty() && pomin.count(h)) continue;
        if (filmy) { bool zle = false; for (auto s : STOPKA) if (strstr(l, s)) { zle = true; break; } if (zle) continue; }
        u64 poprz = 0;
        bool pierwsze = bezPierwszego;
        for (ssize_t i = 0; i < n;) {
            int d = litera(l + i, n - i);
            if (!d) {
                // Biały znak zostawia parę, wszystko inne ją rozdziela.
                if (l[i] != ' ' && l[i] != '\t' && l[i] != '\r') poprz = 0;
                i++;
                continue;
            }
            ssize_t p = i;
            // Apostrof między literami należy do słowa („don't”).
            while (i < n && ((d = litera(l + i, n - i)) || (l[i] == '\'' && i + 1 < n && litera(l + i + 1, n - i - 1) && (d = 1)))) i += d;
            auto w = nr.find(string_view(l + p, i - p));
            u64 id = w == nr.end() || pierwsze ? 0 : w->second;
            pierwsze = false;
            if (poprz && id) { dodaj(poprz << 20 | id, 1); par++; if (zajete * 10 > t.size() * 7) przerzedz(); }
            poprz = id;
        }
    }
    FILE* o = fopen(argv[2], "wb");
    for (u64 x : t) if ((x & ILE) > 1) {
        u64 y = (((x >> 44) - 1) << 44) | ((((x >> 24) & 0xFFFFF) - 1) << 24) | (x & ILE);
        fwrite(&y, 8, 1, o);
    }
    fclose(o);
    fclose(proba);
    fprintf(stderr, "%llu linii, %llu par\n", (unsigned long long)linie, (unsigned long long)par);
}
