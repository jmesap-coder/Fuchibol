"""Experimento 8: rating por posición con Fantasy Premier League (solo Premier). Base = v2. Selección 2017-2022."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2017, 2023))
F = pd.read_pickle('results/F.pkl').join(pd.read_pickle('experimentos_v2/cache/FPL.pkl'))
CAND = {'v2': [], 'previa': ['fp_ok','fu_d'], 'once': ['fpx_ok','fx_d'], 'previa_bajas': ['fp_ok','fu_d','fpx_ok','fb_d']}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n], base=M.TODAS_MK), SEL); R.to_pickle(f'results/oof/x8_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F); R = {n: pd.read_pickle(f'results/oof/x8_{n}.pkl') for n in CAND}; idx = R['v2'].index
    m = (X.fpx_ok == 1).reindex(idx).values; y = R['v2'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
    print('== Premier con datos', m.sum())
    for n in R:
        mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['v2'], n_boot=1000)
        print(f"{n:14s} ll={mt['logloss']:.5f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
