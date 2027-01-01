from exp import *
from multiprocessing import Pool
S=range(2015,2023); T3=['ARG','BRA','COL']
F0,_=motor(G,False); F1,_=motor(G,True); x0,x1=X(F0),X(F1)
def descanso(F):
    E0=pd.read_pickle('/tmp/w/espn.pkl'); E0=E0[E0.st.str.contains('FULL|FINAL')]; import collections,bisect
    q=collections.defaultdict(set)
    for r in F.itertuples(): q[r.home].add(r.date); q[r.away].add(r.date)
    for r in E0[E0.lg.str.startswith('conmebol')].itertuples():
        d=(r.t-pd.Timedelta(hours=4)).tz_localize(None).normalize()
        for k in (r.hk,r.ak):
            if isinstance(k,str): q[k].add(d)
    q={k:sorted(v) for k,v in q.items()}
    def dd(k,f): v=q[k]; i=bisect.bisect_left(v,f); return min((f-v[i-1]).days,30) if i else 30
    def nn(k,f,n): v=q[k]; return bisect.bisect_left(v,f)-bisect.bisect_left(v,f-pd.Timedelta(days=n))
    h=[dd(a,b) for a,b in zip(F.home,F.date)]; a=[dd(a,b) for a,b in zip(F.away,F.date)]
    return np.log1p(h)-np.log1p(a), np.array([nn(a,b,15) for a,b in zip(F.home,F.date)])-np.array([nn(a,b,15) for a,b in zip(F.away,F.date)]), np.array([x<=4 for x in h],float)-np.array([x<=4 for x in a],float)
r,n,c=descanso(F1); x1['rest2']=r-x1.rest_d; x1['n15']=n; x1['corto']=c
class Sim:
    """Un parámetro por variable: suma b*v al logit local y lo resta al visitante. Sin intercepto."""
    def __init__(s,cols,l2=20): s.cols,s.l2=cols,l2
    def fit(s,x,y,w,base):
        A=x[s.cols].values.astype(float); D=np.array([1,0,-1.])
        def f(b):
            z=A@b; P=softmax(base+z[:,None]*D); g=(P-np.eye(3)[y])@D; return -(w*np.log(P[np.arange(len(y)),y])).sum()+s.l2/2*b@b, A.T@(w*g)+s.l2*b
        s.b=minimize(f,np.zeros(A.shape[1]),jac=True,method='L-BFGS-B').x; return s
    def logits(s,x,base): return base+(x[s.cols].values.astype(float)@s.b)[:,None]*np.array([1,0,-1.])
def wfs(F,x,cols,divs,l2=20,vida=8.,S=S):
    ap=(F.nprev_h>=10)&(F.nprev_a>=10)&(F.groupby('div').cumcount()>=300); out=[];bs=[]
    for T in S:
        c=pd.Timestamp(f'{T}-07-01'); te=F['div'].isin(divs)&ap&(F.date>=c)&(F.date<c+pd.DateOffset(years=1)); tr=F['div'].isin(divs)&ap&(F.date<c)
        if not te.any(): continue
        m=Sim(cols,l2).fit(x[tr],F.y[tr].values,E.pesos_tiempo(F[tr],c,vida).values,gen(x[tr],T)); bs.append(m.b); out.append(pd.DataFrame(softmax(m.logits(x[te],gen(x[te],T))),index=F.index[te]))
    return pd.concat(out),bs[-1].round(3)
if __name__=='__main__':
    R=wf(F0,x0,None,T3,S); G1=wf(F1,x1,None,T3,S); ok=F0.mk_loc[R.index].notna(); mk=F0.loc[R.index][ok][['mk_loc','mk_emp','mk_vis']].set_axis([0,1,2],axis=1)
    cmp(F0,'mercado vs base',mk,R[ok]); cmp(F0,'mercado vs gen+tiros',mk,G1[ok]); cmp(F1,'gen+tiros',G1,R)
    x1['uno']=1.
    for cols in (['uno'],['sube'],['baja'],['sube','baja'],['ldist'],['clasico'],['sube','baja','clasico'],['rest2'],['n15'],['corto'],['forma_d'],['log_sot','log_sh','log_co'],['elo_d'],['pi_gd']):
        P,b=wfs(F1,x1,cols,T3); Q_=[wfs(F1,x1,cols,[d]) for d in T3]; cmp(F1,f'{cols} {b}',P,G1); cmp(F1,f'   por liga {[list(q[1]) for q in Q_]}'[:34],pd.concat([q[0] for q in Q_]).loc[G1.index],G1)
