// Liczy zapisy słów (z wielkością liter) w środku zdania; tekst ze stdin, wynik: zapis<TAB>liczba.
#include <cstdio>
#include <string>
#include <unordered_map>
#include <vector>
#include <cstring>
using namespace std;
static inline bool plc(unsigned a,unsigned b){ // litery polskie w UTF-8
  if(a==0xC3) return b==0xB3||b==0x93;
  if(a==0xC4) return b==0x84||b==0x85||b==0x86||b==0x87||b==0x98||b==0x99;
  if(a==0xC5) return b==0x81||b==0x82||b==0x83||b==0x84||b==0x9A||b==0x9B||(b>=0xB9&&b<=0xBC);
  return false; }
int main(int c,char**v){ int mn=atoi(v[2]); unordered_map<string,unsigned> m; m.reserve(1<<24);
  size_t cap=1<<20; char*l=(char*)malloc(cap); ssize_t n; unsigned long long tot=0,lines=0; string w;
  FILE*lg=nullptr;
  while((n=getline(&l,&cap,stdin))>0){ lines++; bool start=true, bad=false, any=false; 
    for(ssize_t i=0;i<=n;){ unsigned a=i<n?(unsigned char)l[i]:0, b=i+1<n?(unsigned char)l[i+1]:0; int len=0;
      if(isalpha(a)&&a<128) len=1; else if(plc(a,b)) len=2;
      if(len){ w.append(l+i,len); i+=len; continue; }
      if(a>=128){ bad=true; i++; while(i<n&&((unsigned char)l[i]&0xC0)==0x80) i++; if(a>=0xC3&&a<=0xDF){ continue; } }
      else { if(isdigit(a)||a=='_'||a=='@'||a=='/') bad=true; i++; }
      if(!w.empty()){ bool dom=(a=='.'&&i<n&&isalpha((unsigned char)l[i]));
        tot++; if(!bad&&!start&&!dom&&w.size()<=48) m[w]++; w.clear(); start=false; }
      if(a==' '||a>=128) bad=false; else if(a=='.'||a=='@'||a=='/') bad= i<n&&l[i]!=' ';
      if(a=='.'||a=='!'||a=='?'||a==':'||a=='"'||a=='-'||a==0xE2) start=true;
      if(a==0) break; }
    w.clear();
    if((lines&0xFFFFF)==0){ lg=fopen((string(v[1])+".log").c_str(),"w"); fprintf(lg,"%llu linii %llu slow %zu zapisow\n",lines,tot,m.size()); fclose(lg);
      if(m.size()>25000000){ for(auto it=m.begin();it!=m.end();) if(it->second<2) it=m.erase(it); else ++it; } } }
  FILE*o=fopen(v[1],"w"); fprintf(o,"#\t%llu\n",tot); for(auto&p:m) if((int)p.second>=mn) fprintf(o,"%s\t%u\n",p.first.c_str(),p.second); fclose(o); }
