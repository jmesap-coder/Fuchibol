"""Prueba final intocada (jul 2023 - sep 2026) con las variantes fijadas en selección."""
import sys, warnings, json; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import pandas as pd, numpy as np
from clubes import evaluate as E
from experimentos_v2.modelos_x import MultiX, extra
TEST = [2023, 2024, 2025, 2026]
F = pd.read_pickle('results/F_v1.pkl').join(pd.read_pickle('experimentos_v2/cache/MK_200.pkl')[['mkr_d']]).join(pd.read_pickle('experimentos_v2/cache/TMX.pkl').drop(columns='gid'))
XI = ['xi_ok','xi_rot_d','xi_d']
CAND = {'final_anterior': [], 'previa_mercado': ['mkr_d'], 'con_once': ['mkr_d'] + XI}
def correr(n):
    R = E.walk_forward(F, lambda: MultiX(CAND[n]), TEST); R.to_pickle(f'results/oof/xt_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(3) as p: list(p.imap_unordered(correr, CAND))
    R = {n: pd.read_pickle(f'results/oof/xt_{n}.pkl') for n in CAND}; b = R['final_anterior']; y = b.y.values
    P = {n: E.P_de(R[n]) for n in R}
    mk = b[['mk_loc','mk_emp','mk_vis']].notna().all(1).values
    P['bet365'] = np.where(mk[:, None], b[['mk_loc','mk_emp','mk_vis']].values, P['final_anterior'])
    X = extra(F).reindex(b.index)
    filas = []
    for reg, m in (('todas', np.ones(len(y), bool)), ('EUR', (b.region == 'EUR').values), ('SAM', (b.region == 'SAM').values),
                   ('con_once_ambos', (X.xi_ok == 1).values)):
        ll = {n: E.ll_por_partido(P[n][m], y[m]) for n in P}
        for n in P:
            mt = E.metricas(P[n][m], y[m]); c = E.comparar(ll[n], ll['final_anterior'], n_boot=1000)
            filas.append(dict(region=reg, modelo=n, **mt, d_vs_anterior=c['diff'], ic_inf=c['ic_inf'], ic_sup=c['ic_sup'], p=c['p_valor']))
    T = pd.DataFrame(filas); T.to_csv('results/ext_test_metricas.csv', index=False)
    print(T[['region','modelo','n','logloss','brier','rps','acc','bal_acc','ece','f1_emp','d_vs_anterior','ic_inf','ic_sup','p']].round(4).to_string(index=False))
    ll = {n: E.ll_por_partido(P[n], y) for n in P}
    for a in ('previa_mercado','con_once'):
        c = E.comparar(ll[a], ll['bet365']); print(a, 'vs bet365', {k: round(v, 5) for k, v in c.items()})
    print(pd.DataFrame({t: {n: E.metricas(P[n][(b.temporada == t).values], y[(b.temporada == t).values])['logloss'] for n in P} for t in TEST}).round(4))
