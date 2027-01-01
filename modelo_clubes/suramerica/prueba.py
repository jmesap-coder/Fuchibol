from cop import *; from exp import *
import json
T3=['ARG','BRA','COL']; S=range(2023,2027); res={}
F0,_=motor(G,False); F1,_=motor(G,True); x0,x1=X(F0),X(F1)
R=wf(F0,x0,None,T3,S); P=wf(F1,x1,None,T3,S); cmp(F1,'ligas: gen+tiros vs gen sin tiros',P,R)
ok=F0.mk_loc[R.index].notna(); cmp(F0,'mercado vs nuevo',F0.loc[R.index][ok][['mk_loc','mk_emp','mk_vis']].set_axis([0,1,2],axis=1),P[ok])
# Colombia tal como está en la app: datos desde 2023, regresión 2023-04..2025-05
GC=G[(G['div']=='COL')&(G.date>='2023-01-01')].copy(); FC,_=motor(GC,False); xC=X(FC)
from sklearn.linear_model import LogisticRegression; from sklearn.pipeline import make_pipeline; from sklearn.preprocessing import StandardScaler
tr=(FC.date>='2023-04-01')&(FC.date<'2025-06-01'); te=FC.date>='2025-06-01'; h=make_pipeline(StandardScaler(),LogisticRegression(C=.1)).fit(xC[tr][['elo_d','log_lam']],FC.y[tr])
A=pd.DataFrame(h.predict_proba(xC[te][['elo_d','log_lam']]),index=FC.index[te]); A=A.loc[A.index.isin(P.index)]; cmp(F1,'COL nuevo vs app actual (jun25-dic26)',P.loc[A.index],A)
h2=wf(F0,x0,['elo_d','log_lam'],['COL'],S,l2=10,base='nada'); cmp(F1,'COL nuevo vs cabeza actual c/ historia',P.loc[h2.index],h2)
for d in T3:
    i=P.index[F1['div'][P.index]==d]; 
    for n,Z in (('antes',R),('nuevo',P)): q=E.metricas(Z.loc[i].values,F1.y[i].values); print(d,n,{k:round(q[k],4) for k in('n','logloss','brier','acc','ece')})
i=A.index
for n,Z in (('app',A),('nuevo',P)): q=E.metricas(Z.loc[i].values,F1.y[i].values); print('COL jun25+',n,{k:round(q[k],4) for k in('n','logloss','brier','acc','ece')})
for T in S: j=P.index[F1.temporada[P.index]==T]; cmp(F1,f'temporada {T}',P.loc[j],R.loc[j])
ms,pais,mp,el,nom=partidos(F0)
for m in ms: m['sube3']=min(m['sube'],m['alta'])
c=[dia(f'{y}-{m}-01') for y in range(2023,2028) for m in ('01','07')][1:-1]+[dia('2027-02-01')]; c=sorted(set(c))
b,_=recorrer(ms,pais,c); p,mo=recorrer(ms,pais,c,ex=['sube3'],l_ex=10.); d=p-b; te=[m for m in ms if c[0]<=m['dia']<c[-1]]; al=np.array([m['sube3']>.3 for m in te])
print('COPAS',len(b),b.mean().round(4),p.mean().round(4),f'{d.mean()*1e4:+.1f} z {d.mean()/d.std()*len(d)**.5:+.1f}; con altura n={al.sum()} {b[al].mean():.4f}->{p[al].mean():.4f} z {d[al].mean()/d[al].std()*al.sum()**.5:+.1f}',mo.V)
