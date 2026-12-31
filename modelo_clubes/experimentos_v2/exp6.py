"""Experimento 6: rating individual por posición (ESPN). Base = v2. Selección 2014-2022."""
import sys, warnings, glob; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023)); TAG = sys.argv[1] if len(sys.argv) > 1 else 'a'
F = pd.read_pickle('results/F.pkl').join(pd.read_pickle('experimentos_v2/cache/ESPN.pkl'))
U = ['es_ok'] + [f'u{k}_d' for k in ('att','ast','def','gk')]
X_ = ['es_ok'] + [f'x{k}_d' for k in ('att','ast','def','gk')]
B = [f'b{k}_d' for k in ('att','ast','def','gk')]
CAND = {'previa': U, 'once': X_, 'previa_bajas': U + B, 'solo_ataque_once': ['es_ok','xatt_d','batt_d'], 'arquero': ['es_ok','xgk_d','bgk_d']}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n], base=M.TODAS_MK), SEL); R.to_pickle(f'results/oof/x6{TAG}_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F); R = {'v2': pd.read_pickle('results/oof/x4_v2.pkl'), **{n: pd.read_pickle(f'results/oof/x6{TAG}_{n}.pkl') for n in CAND}}; idx = R['v2'].index
    for nom, m in (('todas', np.ones(len(idx), bool)), ('cubiertos', (X.es_ok == 1).reindex(idx).values)):
        y = R['v2'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['v2'], n_boot=500)
            print(f"{n:18s} ll={mt['logloss']:.5f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
