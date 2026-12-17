"""Experimento 2: variables de Transfermarkt. Evaluación en temporadas 2014-2022 (selección),
sobre los partidos de las 14 ligas cubiertas con plantilla y once disponibles para ambos equipos."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023))
F = pd.read_pickle('results/F_v1.pkl').join(pd.read_pickle('experimentos_v2/cache/MK_200.pkl')[['mkr_d']]).join(pd.read_pickle('experimentos_v2/cache/TMX.pkl').drop(columns='gid'))
MV = ['mv_ok','mv_d']; XI = ['xi_ok','xi_rot_d','xi_d']; RA = ['rall_ok','restall_d','n14all_d']; MK = ['mkr_d']
CAND = {'base': [], 'mv': MV, 'mv_abs': MV+['abs_mv_d'], 'rall': RA, 'xi': XI, 'mv_xi': MV+XI, 'mv_xi_rall': MV+XI+RA,
        'mk': MK, 'mk_mv': MK+MV, 'mk_mv_rall': MK+MV+RA, 'mk_mv_xi': MK+MV+XI, 'mk_mv_xi_rall': MK+MV+XI+RA}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n]), SEL); R.to_pickle(f'results/oof/x2_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F); R = {n: pd.read_pickle(f'results/oof/x2_{n}.pkl') for n in CAND}
    idx = R['base'].index
    for nom, m in (('todas', np.ones(len(idx), bool)), ('cubiertos', ((X.mv_ok == 1) & (X.xi_ok == 1)).reindex(idx).values)):
        y = R['base'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['base'], n_boot=500)
            print(f"{n:14s} ll={mt['logloss']:.5f} brier={mt['brier']:.5f} acc={mt['acc']:.4f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
