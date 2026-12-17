"""Experimento 1 (todas las ligas, temporadas de selección 2010-2022): rating de mercado de partidos previos y ClubElo."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E
from experimentos_v2.modelos_x import MultiX
SEL = list(range(2010, 2023))
F = pd.read_pickle('results/F_v1.pkl')
CE = pd.read_pickle('experimentos_v2/cache/CE.pkl')
def cargar(K): return F.join(pd.read_pickle(f'experimentos_v2/cache/MK_{K}.pkl')[['mkr_d']]).join(CE)
CAND = {'mk130': (130, ['mkr_d']), 'mk200': (200, ['mkr_d']), 'mk320': (320, ['mkr_d']), 'mk200r0.0': ('200r0.0', ['mkr_d']), 'mk200r0.4': ('200r0.4', ['mkr_d'])}

def correr(n):
    K, ex = CAND[n]; R = E.walk_forward(cargar(K), lambda: MultiX(ex), SEL); R.to_pickle(f'results/oof/x1_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(3) as p: list(p.imap_unordered(correr, CAND))
    R = {n: pd.read_pickle(f'results/oof/x1_{n}.pkl') for n in ['base','mk80']+list(CAND)}; y = R['base'].y.values
    ll = {n: E.ll_por_partido(E.P_de(R[n]), y) for n in R}
    for n in R:
        mt = E.metricas(E.P_de(R[n]), y); c = E.comparar(ll[n], ll['base'], n_boot=500)
        print(f"{n:10s} ll={mt['logloss']:.5f} brier={mt['brier']:.5f} acc={mt['acc']:.4f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
