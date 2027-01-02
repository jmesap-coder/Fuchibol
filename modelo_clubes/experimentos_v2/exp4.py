"""Experimento 4: rating por jugador (plus-minus online). Base = modelo v2 (TODAS + rating de mercado).
Selección 2014-2022, partidos de las 14 ligas con once conocido para ambos equipos."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023))
B = pd.read_pickle('results/F.pkl')
def F_(k): return B.join(pd.read_pickle(f'experimentos_v2/cache/PL_{k}.pkl'))
P1 = ['pl_ok','pl_x_d']; P2 = ['pl_ok','pl_u_d','pl_baja_d']
CAND = {'v2': ('0.02_0.002', []),
        'x_0.02_0.002': ('0.02_0.002', P1), 'u_baja_0.02_0.002': ('0.02_0.002', P2), 'u_0.02_0.002': ('0.02_0.002', ['pl_ok','pl_u_d']),
        'x_0.01_0.001': ('0.01_0.001', P1), 'x_0.05_0.002': ('0.05_0.002', P1), 'x_0.02_0.0005': ('0.02_0.0005', P1), 'x_0.02_0.005': ('0.02_0.005', P1)}
def correr(n):
    k, ex = CAND[n]; R = E.walk_forward(F_(k), lambda: MultiX(ex, base=M.TODAS_MK), SEL); R.to_pickle(f'results/oof/x4_{n}.pkl'); return n
if __name__ == '__main__':
    import sys as s_
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F_('0.02_0.002')); R = {n: pd.read_pickle(f'results/oof/x4_{n}.pkl') for n in CAND}; idx = R['v2'].index
    for nom, m in (('todas', np.ones(len(idx), bool)), ('cubiertos', (X.pl_ok == 1).reindex(idx).values)):
        y = R['v2'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['v2'], n_boot=500)
            print(f"{n:20s} ll={mt['logloss']:.5f} brier={mt['brier']:.5f} acc={mt['acc']:.4f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
