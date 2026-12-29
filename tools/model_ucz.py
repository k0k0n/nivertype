#!/usr/bin/env python3
"""Uczy mały model języka dla Nivertype: które słowo pasuje do pięciu z lewej i pięciu z prawej.

Użycie: model_ucz.py KATALOG_DANYCH WYMIAR MINUTY model.pt     (dane przygotowuje model_dane.py)
Wspólna tabela słów na wejściu i wyjściu, osobno początek i końcówka słowa, żeby rzadkie odmiany korzystały z częstych.
Potrzebuje: torch, numpy, rapidfuzz.
"""
import numpy as np,torch,time,sys,glob,torch.nn as nn,torch.nn.functional as F
S=sys.argv[1].rstrip('/')+'/'
T=str.maketrans('ąćęłńóśźż','acelnoszz')
W=open(S+'vocab.txt').read().split('\n'); V={w:i+2 for i,w in enumerate(W)}; N=len(W)+2
def cechy(f,ile):
    c={}; o=[0,1]
    for w in W: o.append(c.setdefault(f(w),len(c)+2))
    return torch.tensor(o),len(c)+2
SU,NS=cechy(lambda w:w[-3:],0); PR,NP=cechy(lambda w:w.translate(T)[:5],0)
def czesc(j):
    from rapidfuzz import process; from rapidfuzz.distance import OSA
    a,b=j; Q=[w.translate(T) for w in W]; o=np.zeros((b-a,40),np.int32)
    for i in range(a,b):
        w=Q[i]; m=1 if len(w)<5 else 2
        r=process.extract(w,Q,scorer=OSA.distance,score_cutoff=m,limit=60)
        k=[x[2]+2 for x in r if x[2]!=i][:40]; o[i-a,:len(k)]=k
    return a,o
def podobne():
    try: return np.load(S+'podobne.npy')
    except FileNotFoundError: pass
    from multiprocessing import Pool
    o=np.zeros((N,40),np.int32); n=len(W); t=time.time()
    with Pool(4) as p:
        for a,x in p.imap_unordered(czesc,[(i,min(n,i+1000)) for i in range(0,n,1000)]):
            o[a+2:a+2+len(x)]=x
            if a%20000==0: print('podobne',a,round(time.time()-t),flush=True)
    np.save(S+'podobne.npy',o); return o
class M(nn.Module):
    def __init__(s,d,h=512):
        super().__init__(); E=lambda n:nn.Embedding(n,d,sparse=True)
        s.w=E(N); s.su=E(NS); s.pr=E(NP); s.b=nn.Embedding(N,1,sparse=True)
        for e in (s.w,s.su,s.pr): nn.init.normal_(e.weight,0,.1)
        nn.init.zeros_(s.b.weight); s.net=nn.Sequential(nn.Linear(10*d,h),nn.ReLU(),nn.Linear(h,h//2),nn.ReLU(),nn.Linear(h//2,d))
        s.register_buffer('SU',SU); s.register_buffer('PR',PR)
    def e(s,k): return s.w(k)+s.su(s.SU[k])+s.pr(s.PR[k])
    def ctx(s,c): return s.net(s.e(c).flatten(1))
    def cand(s,k): return s.e(k),s.b(k).squeeze(-1)
if __name__=='__main__':
    DIM=int(sys.argv[2]); CZAS=float(sys.argv[3])*60; OUT=sys.argv[4]
    torch.set_num_threads(4); torch.manual_seed(1); rng=np.random.default_rng(1)
    P=podobne(); X=np.concatenate([np.zeros(8,np.int32)]+[np.load(f) for f in sorted(glob.glob(S+'[sn][0-9]*.npy'))]+[np.zeros(8,np.int32)])
    m=M(DIM); print('słów',len(X),'mln parametrów',sum(p.numel() for p in m.parameters())/1e6,flush=True)
    o1=torch.optim.Adagrad([p for n,p in m.named_parameters() if not n.startswith('net')],lr=.05); o2=torch.optim.Adam(m.net.parameters(),lr=1e-3)
    cn=np.load(S+'licz.npy')**.75; pn=cn/cn.sum(); cum=np.cumsum(pn); lq=torch.from_numpy(np.concatenate([[0,0],np.log(pn*256)])).float()
    of=np.array([-5,-4,-3,-2,-1,1,2,3,4,5]); B=8192; t0=time.time(); st=0; av=[0,0]
    while time.time()-t0<CZAS:
        fr=(time.time()-t0)/CZAS
        for g in o1.param_groups: g['lr']=.05*(1-.9*fr)
        for g in o2.param_groups: g['lr']=1e-3*(1-.95*fr)
        i=rng.integers(8,len(X)-8,B); i=i[X[i]>1]; c=X[i[:,None]+of]
        for a in range(3,-1,-1): c[:,a][c[:,a+1]==0]=0
        for a in range(6,10): c[:,a][c[:,a-1]==0]=0
        r=rng.random(len(i)); c[r<.3,5:]=0; q=(r>=.3)&(r<.5); c[q,6:]=0
        # Sąsiednie słowo też bywa źle wpisane: czasem nieznane, czasem podobne.
        z=rng.random(c.shape); c[(z<.04)&(c>1)]=1; q=(z>.95)&(c>1); s=P[c[q],rng.integers(0,8,q.sum())]; c[q]=np.where(s>0,s,c[q])
        y=X[i]; sim=P[y][:,rng.permutation(40)[:16]]; y=torch.from_numpy(y).long(); c=torch.from_numpy(c).long()
        neg=torch.from_numpy(np.searchsorted(cum,rng.random(256))+2).long().clamp(max=N-1)
        h=m.ctx(c); k=torch.cat([y[:,None],torch.from_numpy(sim).long()],1); e,b=m.cand(k); s=torch.einsum('bd,bkd->bk',h,e)+b; s=s.masked_fill(k==0,-1e4)
        cel=torch.zeros(len(y),dtype=torch.long); l1=F.cross_entropy(s,cel); e,b=m.cand(neg); s2=h@e.T+b-lq[neg]; s2=s2.masked_fill(neg[None]==y[:,None],-1e4)
        l2=F.cross_entropy(torch.cat([s[:,:1],s2],1),cel); l=l1+.5*l2
        o1.zero_grad(set_to_none=True); o2.zero_grad(set_to_none=True); l.backward(); o1.step(); o2.step(); st+=1; av[0]+=l1.item(); av[1]+=l2.item()
        if st%1000==0: print(st,round(time.time()-t0),'podobne',round(av[0]/1000,4),'ogółem',round(av[1]/1000,4),flush=True); av=[0,0]; torch.save(m.state_dict(),OUT)
    torch.save(m.state_dict(),OUT); print('KONIEC',st)
