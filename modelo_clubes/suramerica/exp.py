import sys,pickle; sys.path.insert(0,'/home/user/fuchibol/modelo_clubes')
import pandas as pd,numpy as np
from scipy.optimize import minimize
from clubes.features import Motor; from clubes import models as M,evaluate as E
K=pickle.load(open('/tmp/w/cabezas.pkl','rb')); G=pd.read_pickle('/tmp/w/G.pkl')
Q=['hst','ast','hsh','ash','hco','aco']
def motor(G,tiros=True,**hp):
    m=Motor(**hp); f=[]
    for r in G[['date','div','nivel','home','away','temp_motor','hg','ag']+Q].itertuples(index=False):
        f.append(m.features(r[0],r[1],r[2],r[3],r[4],r[5])); q=r[8:] if tiros else [np.nan]*6
        m.actualizar(r[0],r[1],r[3],r[4],r[6],r[7],q[0],q[1]); m.tiros.actualizar(r[1],r[3],r[4],q[2],q[3]); m.corners.actualizar(r[1],r[3],r[4],q[4],q[5])
    return pd.concat([G,pd.DataFrame(f,index=G.index)],axis=1),m
def X(F):
    D=M.derivadas(F); da=(F.alt_h-F.alt_a).fillna(0)/1000
    D['sube']=da.clip(lower=0); D['baja']=(-da).clip(lower=0); D['ldist']=np.log1p(F.dist.fillna(0)/100); D['dist']=F.dist.fillna(0)/1000; D['clasico']=(F.dist.fillna(999)<40).astype(float)
    for d in ('ARG','BRA','COL'): D[d]=(F['div']==d).astype(float)
    return D
def softmax(L): L=L-L.max(1,keepdims=True); e=np.exp(L); return e/e.sum(1,keepdims=True)
class Previa:
    """Multinomial con penalización hacia unos coeficientes previos (logits de referencia dados)."""
    def __init__(s,cols,l2=100.): s.cols,s.l2=cols,l2
    def fit(s,x,y,w,base):
        A=x[s.cols].values.astype(float); s.mu=A.mean(0); s.sd=A.std(0)+1e-9; A=np.c_[np.ones(len(A)),(A-s.mu)/s.sd]; Y=np.eye(3)[y]; k=A.shape[1]; pen=np.r_[0.001,np.ones(k-1)]*s.l2
        def f(t):
            B=t.reshape(k,3); P=softmax(base+A@B); return -(w*np.log(P[np.arange(len(y)),y])).sum()+.5*(pen[:,None]*B*B).sum(), (A.T@(w[:,None]*(P-Y))+pen[:,None]*B).ravel()
        s.B=minimize(f,np.zeros(3*k),jac=True,method='L-BFGS-B').x.reshape(k,3); return s
    def logits(s,x,base): return base+np.c_[np.ones(len(x)),(x[s.cols].values-s.mu)/s.sd]@s.B
def gen(x,T):
    c,b=K[T]; return x[M.TODAS_V3].values@c.T+b
def wf(F,x,cols,divs,temps,l2=100.,vida=6.,base='gen',ent=None,ini='2012-07-01'):
    """base gen: parte de la cabeza general; 'nada': desde cero. ent: ligas con las que se entrena."""
    ap=(F.nprev_h>=10)&(F.nprev_a>=10)&(F.groupby('div').cumcount()>=300); out=[]
    for T in temps:
        c=pd.Timestamp(f'{T}-07-01'); te=F['div'].isin(divs)&ap&(F.date>=c)&(F.date<c+pd.DateOffset(years=1)); tr=F['div'].isin(ent or divs)&ap&(F.date<c)&(F.date>=ini)
        if not te.any(): continue
        b=(lambda z:gen(z,T)) if base=='gen' else (lambda z:np.zeros((len(z),3)))
        if cols is None: P=softmax(b(x[te]))
        else:
            m=Previa(cols,l2).fit(x[tr],F.y[tr].values,E.pesos_tiempo(F[tr],c,vida).values,b(x[tr])); P=softmax(m.logits(x[te],b(x[te])))
        out.append(pd.DataFrame(P,index=F.index[te]))
    return pd.concat(out)
def ll(F,P): return pd.Series(-np.log(P.values[np.arange(len(P)),F.y[P.index].values]),index=P.index)
def cmp(F,nom,P,R):
    d=F['div'][P.index]; a=ll(F,P); b=ll(F,R); s=f'{nom:34s}'
    for g in ('ARG','BRA','COL','*'):
        q=(a-b)[(d==g)|(g=='*')] if g!='*' else a-b
        if len(q)and (g!='*' or d.nunique()>1): s+=f' | {g} {a[q.index].mean():.4f} {q.mean()*1e4:+6.1f} (z {q.mean()/(q.std()/len(q)**.5+1e-12):+.1f})'
    print(s,flush=True)
