# cabeza general v3 por temporada (walk-forward) -> coef sobre variables sin escalar
import sys,pickle; sys.path.insert(0,'/home/user/fuchibol/modelo_clubes')
import pandas as pd,numpy as np
from multiprocessing import Pool
from clubes import models as M,evaluate as E
F=pd.read_pickle('/tmp/w/F.pkl'); ok=E.apto(F)
def una(T):
    c=pd.Timestamp(f'{T}-07-01'); tr=F[ok&(F.date>='2004-07-01')&(F.date<c)]; m=M.Multinomial(M.TODAS_V3).fit(tr,E.pesos_tiempo(tr,c,6.0).values).m
    return T,(m[1].coef_/m[0].scale_, m[1].intercept_-(m[1].coef_/m[0].scale_)@m[0].mean_)
if __name__=='__main__':
    with Pool(4) as p: pickle.dump(dict(p.imap_unordered(una,range(2014,2027))),open('/tmp/w/cabezas.pkl','wb'))
