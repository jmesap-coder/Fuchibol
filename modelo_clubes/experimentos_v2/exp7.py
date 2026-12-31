"""Experimento 7: edad del once (Transfermarkt). Base = v2. Selección 2014-2022."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023))
F = pd.read_pickle('results/F.pkl').join(pd.read_pickle('experimentos_v2/cache/EDAD.pkl'))
CAND = {'edad': ['ed_ok','edad_d'], 'edad_m': ['ed_ok','edad_d','edad_m'], 'edad_2': ['ed_ok','edad_d','edad_m','edad2_d']}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n], base=M.TODAS_MK), SEL); R.to_pickle(f'results/oof/x7_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(3) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F); R = {'v2': pd.read_pickle('results/oof/x4_v2.pkl'), **{n: pd.read_pickle(f'results/oof/x7_{n}.pkl') for n in CAND}}; idx = R['v2'].index
    for nom, m in (('todas', np.ones(len(idx), bool)), ('cubiertos', (X.ed_ok == 1).reindex(idx).values)):
        y = R['v2'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['v2'], n_boot=500)
            print(f"{n:10s} ll={mt['logloss']:.5f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
