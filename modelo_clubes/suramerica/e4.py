from exp import *
from multiprocessing import Pool
S=range(2015,2023); T3=['ARG','BRA','COL']
V=[{}]+[dict(elo_k=k) for k in (9,20,27)]+[dict(pois_eta=k) for k in (.013,.03)]+[dict(sot_eta=k) for k in (.035,.1)]+[dict(pi_lam=k) for k in (.012,.035)]+[dict(elo_reg=k) for k in (0,.25)]+[dict(pois_reg=k) for k in (.1,.5)]+[dict(sot_reg=k) for k in (.1,.5)]+[dict(ceta=k) for k in (.03,.1)]
def una(v):
    import clubes.features as f; v=dict(v); e=v.pop('ceta',None)
    if e: f.RatingConteo.__init__.__defaults__=(e,.004,.25,8)
    F,_=motor(G,True,**v); return F[['div','y']],wf(F,X(F),None,T3,S)
if __name__=='__main__':
    with Pool(4,maxtasksperchild=1) as p: O=p.map(una,V,chunksize=1)
    for v,(F,P) in zip(V,O): cmp(F,str(v),P,O[0][1])
