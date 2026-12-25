// Liczy, jakie końcówki słów stoją po jakich (tuż przed i dwa słowa wstecz). Tekstu nie zapisuje.
// ./licz_zdanie slowa.txt 900 1100 wynik.bin BEZ_PIERWSZEGO < tekst (co 200. linia odłożona do wynik.bin.proba, nie jest liczona)
#include <bits/stdc++.h>
using namespace std;
static vector<string> lit(const string&w){vector<string>v;for(size_t i=0;i<w.size();){int n=(unsigned char)w[i]>=0xC0?2:1;v.push_back(w.substr(i,n));i+=n;}return v;}
static string tail(const string&w,int k){auto v=lit(w);string r;for(int i=max(0,(int)v.size()-k);i<(int)v.size();i++)r+=v[i];return r;}
int main(int c,char**a){
 int K=atoi(a[2]),E=atoi(a[3]);bool bez=atoi(a[5]);
 vector<string> top;unordered_map<string,int> id;{ifstream f(a[1]);string w;while(getline(f,w)&&(int)top.size()<K){string l=w; /* pierwsze słowa są małymi */ if(id.count(l)||!islower((unsigned char)l[0])&&(unsigned char)l[0]<128)continue;id[l]=2+top.size();top.push_back(l);}}
 // końcówki: z częstości 1/(miejsce+20)
 map<string,double> e3,e2;{ifstream f(a[1]);string w;double r=0;while(getline(f,w)){r++;if(id.count(w))continue;auto v=lit(w);if(v.size()<4)continue;e3[tail(w,3)]+=1/(r+20);e2[tail(w,2)]+=1/(r+20);}}
 vector<pair<double,string>> q;for(auto&p:e3)q.push_back({-p.second,p.first});sort(q.begin(),q.end());
 vector<string> ends;for(auto&p:q){if((int)ends.size()>=E*4/5)break;ends.push_back(p.second);}
 q.clear();for(auto&p:e2)q.push_back({-p.second,p.first});sort(q.begin(),q.end());for(auto&p:q){if((int)ends.size()>=E)break;ends.push_back(p.second);}
 unordered_map<string,int> ek;for(size_t i=0;i<ends.size();i++)ek[ends[i]]=2+top.size()+i;
 int N=2+top.size()+ends.size();vector<uint32_t>T1((size_t)N*N),T2((size_t)N*N);
 unordered_map<string,int> memo;memo.reserve(3000000);
 auto cls=[&](const string&w){auto it=memo.find(w);if(it!=memo.end())return it->second;int r=1;auto j=id.find(w);if(j!=id.end())r=j->second;else{auto t=ek.find(tail(w,3));if(t==ek.end())t=ek.find(tail(w,2));if(t!=ek.end())r=t->second;}if(memo.size()<2900000)memo[w]=r;return r;};
 ofstream pr(string(a[4])+".proba");string L;long n=0,words=0;ios::sync_with_stdio(false);
 while(getline(cin,L)){if(++n%200==0){pr<<L<<"\n";continue;}
  string w;int p1=0,p2=0;bool first=true;L+='\n';
  auto done=[&](){if(w.empty())return;int k=cls(w);words++;if(!(first&&bez)){T1[(size_t)p1*N+k]++;if(p1)T2[(size_t)p2*N+k]++;}first=false;p2=p1;p1=k;w.clear();};
  for(size_t i=0;i<L.size();i++){unsigned char x=L[i],y=i+1<L.size()?L[i+1]:0;
   if(x>='a'&&x<='z')w+=x;else if(x>='A'&&x<='Z')w+=x+32;
   else if(x==0xC3&&(y==0xB3||y==0x93)){w+="\xC3\xB3";i++;}
   else if((x==0xC4&&(y>=0x84&&y<=0x87||y==0x98||y==0x99))||(x==0xC5&&(y>=0x81&&y<=0x84||y==0x9A||y==0x9B||y>=0xB9&&y<=0xBC))){int z=y;if(x==0xC5&&(y==0x81||y==0x83||y==0xB9||y==0xBB))z++;if(x==0xC4&&!(y&1))z++;if(x==0xC5&&y==0x9A)z++;w+=(char)x;w+=(char)z;i++;}
   else{done();if(x!=' '&&x!='\n'&&x!='"'&&x!='\''&&x!='-'){p1=p2=0;first=true&&false;}if(x>=0xC0){while(i+1<L.size()&&((unsigned char)L[i+1]&0xC0)==0x80)i++;}}
  }}
 ofstream o(a[4],ios::binary);int h[3]={N,(int)top.size(),(int)ends.size()};o.write((char*)h,12);o.write((char*)T1.data(),T1.size()*4);o.write((char*)T2.data(),T2.size()*4);
 ofstream k(string(a[4])+".klasy");for(auto&t:top)k<<t<<"\n";k<<"\n";for(auto&t:ends)k<<t<<"\n";
 fprintf(stderr,"linii %ld slow %ld klas %d\n",n,words,N);}
