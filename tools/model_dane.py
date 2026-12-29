#!/usr/bin/env python3
"""Zamienia korpusy OPUS (sub.txt: OpenSubtitles v2024, nllb.txt: NLLB v1, po zdaniu w linii) na liczby dla model_ucz.py.

Użycie: model_dane.py KATALOG_DANYCH app/src/main/assets/slowa.txt [zdania_do_pominiecia.txt]
"""
import re,sys,numpy as np,collections,itertools
from multiprocessing import Pool
S=sys.argv[1].rstrip('/')+'/'
L=re.compile(r'[^\W\d_]+')
def lines(p,a,b):
    with open(p,encoding='utf-8',errors='ignore') as f: yield from itertools.islice(f,a,b)
def norm(l): return ' '.join(L.findall(l.lower()))
def licz(j):
    p,a,b=j; c=collections.Counter()
    for l in lines(p,a,b): c.update(L.findall(l.lower()))
    return c
def koduj(j):
    p,a,b,n=j; out=np.empty(60_000_000,dtype=np.int32); k=0; ile=0
    for l in lines(p,a,b):
        w=L.findall(l.lower())
        if not 3<=len(w)<=40: continue
        if ' '.join(w) in ZAK: continue
        out[k]=0;k+=1
        for x in w: out[k]=V.get(x,1);k+=1
        ile+=1
        if k>59_999_900: break
    np.save(S+f'{n}.npy',out[:k]); return n,k,ile
if __name__=='__main__':
    D=S; n={f:sum(1 for _ in open(D+f,'rb')) for f in ('sub.txt','nllb.txt')}; print(n)
    n['nllb.txt']-=30000   # ostatnie zdania zostają na egzamin
    n={'sub.txt':min(n['sub.txt'],24_000_000),'nllb.txt':min(n['nllb.txt'],14_000_000)}
    R={}
    for i,l in enumerate(open(sys.argv[2],encoding='utf-8')): R.setdefault(l.strip().lower(),i)
    J=[(D+f,i*m//8,(i+1)*m//8) for f,m in n.items() for i in range(8)]
    with Pool(4) as p: C=sum(p.imap_unordered(licz,[(a,b,b+(c-b)//2) for a,b,c in J]),collections.Counter())
    V={w:i+2 for i,(w,_) in enumerate(sorted(((w,C[w]+(3 if r<40000 else 0)) for w,r in R.items() if L.fullmatch(w)),key=lambda x:-x[1])[:200000])}
    open(S+'vocab.txt','w').write('\n'.join(V)); np.save(S+'licz.npy',np.array([max(1,C[w]) for w in V],dtype=np.int64))
    print('słów',sum(C.values()),'pokrycie',sum(C[w] for w in V)/sum(C.values()))
    ZAK={norm(l) for l in open(sys.argv[3],encoding='utf-8')} if len(sys.argv)>3 else set()
    with Pool(4) as p:
        for r in p.imap_unordered(koduj,[(a,b,c,f"{'s' if 'sub' in a else 'n'}{i}") for i,(a,b,c) in enumerate(J)]): print(r,flush=True)
