"""v3 SIN cuotas: multinomial con TODAS + ratings de tiros totales y córners. Ninguna variable usa cuotas.
Selección 2010-2022 (decisión) y prueba 2023-2026 (ya usada antes para v1 y v2)."""
import sys, warnings, json; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from clubes import models as M, evaluate as E
F = pd.read_pickle('results/F.pkl')
TAREAS = [('v3_seleccion', M.TODAS_V3, list(range(2010, 2023))), ('v1_seleccion', M.TODAS, list(range(2010, 2023))),
          ('test_v3', M.TODAS_V3, [2023, 2024, 2025, 2026]), ('test_v1', M.TODAS, [2023, 2024, 2025, 2026]),
          ('test_v2', M.TODAS_MK, [2023, 2024, 2025, 2026])]
def correr(t):
    nom, cols, temps = t
    R = E.walk_forward(F, lambda: M.Multinomial(cols), temps); R.to_pickle(f'results/oof/{nom}.pkl'); return nom
if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, TAREAS))
    R = {t[0]: pd.read_pickle(f'results/oof/{t[0]}.pkl') for t in TAREAS}
    out = {}
    for fase, a, b in (('seleccion', 'v3_seleccion', 'v1_seleccion'), ('prueba', 'test_v3', 'test_v1')):
        y = R[a].y.values; la, lb = E.ll_por_partido(E.P_de(R[a]), y), E.ll_por_partido(E.P_de(R[b]), y)
        out[fase] = dict(v3=E.metricas(E.P_de(R[a]), y), v1=E.metricas(E.P_de(R[b]), y), v3_vs_v1=E.comparar(la, lb))
    S = R['v3_seleccion']; s = S[S.temporada <= 2017]
    u = max((E.metricas(E.P_de(s), s.y.values, u)['f1_macro'], u) for u in np.round(np.arange(0.24, 0.34, 0.005), 3))[1]
    T = R['test_v3']; y = T.y.values; P = E.P_de(T)
    mk = T[['mk_loc', 'mk_emp', 'mk_vis']].notna().all(1).values
    Pm = np.where(mk[:, None], T[['mk_loc', 'mk_emp', 'mk_vis']].values, P)
    filas = []
    for nom, Pn in (('v3_sin_cuotas', P), ('v1_sin_cuotas', E.P_de(R['test_v1'])), ('v2_con_cuotas_previas', E.P_de(R['test_v2'])), ('bet365', Pm)):
        for reg, m in (('todas', np.ones(len(y), bool)), ('EUR', (T.region == 'EUR').values), ('SAM', (T.region == 'SAM').values)):
            filas.append(dict(modelo=nom, region=reg, **E.metricas(Pn[m], y[m])))
    pd.DataFrame(filas).to_csv('results/v3_test_metricas.csv', index=False)
    print(pd.DataFrame(filas)[['modelo','region','n','logloss','brier','acc','bal_acc','ece']].round(4).to_string(index=False))
    D = pd.DataFrame([dict(regla='argmax', **E.metricas(P, y)), dict(regla=f'alerta_{u}', **E.metricas(P, y, u))]); D.to_csv('results/v3_test_empate.csv', index=False)
    E.tabla_calibracion(P, y).to_csv('results/v3_test_calibracion.csv')
    out['umbral_empate'] = float(u)
    json.dump(out, open('results/v3_resumen.json', 'w'), indent=1, default=float)
    for f in ('seleccion', 'prueba'): print(f, {k: round(float(v), 5) for k, v in out[f]['v3_vs_v1'].items()}, 'v3', round(out[f]['v3']['logloss'], 4), 'acc', round(out[f]['v3']['acc'], 4))
    print('umbral', u); print(D[['regla','acc','prec_emp','rec_emp','f1_emp','f1_macro']].round(3).to_string())
