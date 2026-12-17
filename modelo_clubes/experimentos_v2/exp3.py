import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023))
B = pd.read_pickle('results/F_v1.pkl').join(pd.read_pickle('experimentos_v2/cache/MK_200.pkl')[['mkr_d']]).join(pd.read_pickle('experimentos_v2/cache/TMX.pkl').drop(columns='gid')).join(pd.read_pickle('experimentos_v2/cache/ROT.pkl'))
def F_(K): return B.join(pd.read_pickle(f'experimentos_v2/cache/MT_{K}.pkl'))
MK=['mkr_d']; XI=['xi_ok','xi_rot_d','xi_d']; US=['us_ok','usual_d','usual_m']
CAND = {'base': (0.15, []), 'mk': (0.15, MK), 'mk_xi': (0.15, MK+XI), 'mk_xi_us': (0.15, MK+XI+US), 'mk_us': (0.15, MK+US),
        'mk_t08': (0.08, MK+['mktot']), 'mk_t15': (0.15, MK+['mktot']), 'mk_t30': (0.3, MK+['mktot'])}
def correr(n):
    K, ex = CAND[n]; R = E.walk_forward(F_(K), lambda: MultiX(ex), SEL); R.to_pickle(f'results/oof/x3_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(B); R = {n: pd.read_pickle(f'results/oof/x3_{n}.pkl') for n in CAND}; idx = R['base'].index
    for nom, m in (('todas', np.ones(len(idx), bool)), ('cubiertos', ((X.us_ok == 1) & (X.xi_ok == 1)).reindex(idx).values)):
        y = R['base'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['mk'], n_boot=500)
            print(f"{n:10s} ll={mt['logloss']:.5f} brier={mt['brier']:.5f} acc={mt['acc']:.4f} vs_mk={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g} recE={mt['rec_emp']:.3f}", flush=True)
