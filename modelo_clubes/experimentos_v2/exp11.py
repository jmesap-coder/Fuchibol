"""Experimento 11 (sin cuotas): ratings de tiros totales y córners. Base = v1. Selección 2014-2022 (y 2010-2022)."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2010, 2023))
F = pd.read_pickle('results/F.pkl').join(pd.read_pickle('experimentos_v2/cache/TIROS.pkl'))
CAND = {'v1': [], 'tiros': ['sh_ok','log_sh'], 'corners': ['co_ok','log_co'], 'tiros_corners': ['sh_ok','log_sh','co_ok','log_co']}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n], base=M.TODAS), SEL); R.to_pickle(f'results/oof/x11_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    R = {n: pd.read_pickle(f'results/oof/x11_{n}.pkl') for n in CAND}; y = R['v1'].y.values; ll = {n: E.ll_por_partido(E.P_de(R[n]), y) for n in R}
    for n in R:
        mt = E.metricas(E.P_de(R[n]), y); c = E.comparar(ll[n], ll['v1'], n_boot=500)
        print(f"{n:14s} ll={mt['logloss']:.5f} acc={mt['acc']:.4f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
