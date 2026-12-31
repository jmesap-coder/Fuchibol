"""Experimento 10: modelo SIN cuotas. Base = v1 (TODAS). Selección 2014-2022."""
import sys, warnings; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E, models as M
from experimentos_v2.modelos_x import MultiX, extra
SEL = list(range(2014, 2023))
F = (pd.read_pickle('results/F.pkl').join(pd.read_pickle('experimentos_v2/cache/TMX.pkl').drop(columns='gid')).join(pd.read_pickle('experimentos_v2/cache/ROT.pkl'))
     .join(pd.read_pickle('experimentos_v2/cache/EDAD.pkl')).join(pd.read_pickle('experimentos_v2/cache/PL_0.02_0.002.pkl')).join(pd.read_pickle('experimentos_v2/cache/ESPN.pkl')).join(pd.read_pickle('experimentos_v2/cache/FPL.pkl')))
MV=['mv_ok','mv_d']; XI=['xi_ok','xi_rot_d','xi_d']; US=['us_ok','usual_d']; ED=['ed_ok','edad_d']
PM=['pl_ok','pl_u_d','pl_baja_d']; PMX=['pl_ok','pl_x_d']
EU=['es_ok']+[f'u{k}_d' for k in ('att','ast','def','gk')]; EX=['es_ok']+[f'x{k}_d' for k in ('att','ast','def','gk')]
FP=['fp_ok','fu_d']; FX=['fpx_ok','fx_d']
CAND = {'v1': [], 'mv': MV, 'xi': XI, 'mv_xi': MV+XI, 'mv_xi_us': MV+XI+US, 'edad': ED,
        'pm_previa': PM, 'pm_once': PMX, 'espn_previa': EU, 'espn_once': EX, 'fpl_previa': FP, 'fpl_once': FX}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n], base=M.TODAS), SEL); R.to_pickle(f'results/oof/x10_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, CAND))
    X = extra(F); R = {n: pd.read_pickle(f'results/oof/x10_{n}.pkl') for n in CAND}; idx = R['v1'].index
    sub = {'todas': np.ones(len(idx), bool), 'TM_cubiertos': (X.xi_ok == 1).reindex(idx).values,
           'ESPN_cubiertos': (X.es_ok == 1).reindex(idx).values, 'Premier_FPL': (X.fpx_ok == 1).reindex(idx).values}
    filas = []
    for nom, m in sub.items():
        y = R['v1'].y.values[m]; ll = {n: E.ll_por_partido(E.P_de(R[n])[m], y) for n in R}
        print('==', nom, m.sum())
        for n in R:
            mt = E.metricas(E.P_de(R[n])[m], y); c = E.comparar(ll[n], ll['v1'], n_boot=500)
            filas.append(dict(conjunto=nom, modelo=n, n=m.sum(), logloss=mt['logloss'], acc=mt['acc'], d=c['diff'], ic_inf=c['ic_inf'], ic_sup=c['ic_sup'], p=c['p_valor']))
            print(f"{n:12s} ll={mt['logloss']:.5f} acc={mt['acc']:.4f} d={c['diff']:+.5f} [{c['ic_inf']:+.5f},{c['ic_sup']:+.5f}] p={c['p_valor']:.3g}", flush=True)
    pd.DataFrame(filas).to_csv('results/v3_seleccion_sin_cuotas.csv', index=False)
