import sys; sys.path.insert(0,'.'); import pandas as pd, pickle, numpy as np, time
from experimentos_v2.tm_features import construir, valor_once
t=time.time()
F=pd.read_pickle('results/F_v1.pkl'); mp=pickle.load(open('experimentos_v2/cache/map.pkl','rb'))
X, starters, lu, pv = construir(F, mp); print('plantillas', time.time()-t, X.shape, flush=True)
agg = valor_once(F, X, lu, pv)
team2cid={t:c for c,t in mp.items()}
ch=F.home.map(team2cid); ca=F.away.map(team2cid)
a=agg.set_index(['fidx','club_id'])
for lado,cc in (('h',ch),('a',ca)):
    k=list(zip(X.index, cc.loc[X.index]))
    sub=a.reindex(k)
    X[f'xi_{lado}']=np.where(sub.nval.values>=9, sub.xi.values, np.nan)
X.to_pickle('experimentos_v2/cache/TMX.pkl'); print(X.describe().T.round(2).to_string()); print(time.time()-t)
