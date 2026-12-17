"""Prueba final INTOCADA: temporadas 2023/24, 2024/25, 2025/26 y el inicio de 2026/27.
Arquitectura, variables, hiperparámetros, pesos y umbral de empate ya están fijados con datos
anteriores a julio de 2023. Cada temporada se predice con un modelo reentrenado solo con el pasado."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from sklearn.ensemble import RandomForestClassifier
from clubes import models as M, evaluate as E

F = pd.read_pickle('results/F.pkl')
TEST = [2023, 2024, 2025, 2026]
U = json.load(open('results/fase5_empate_mercado.json'))['umbral_empate']
ENS = json.load(open('results/fase5_ensambles.json'))

class EstiloV4RF:
    """Tu enfoque anterior trasladado a clubes: Random Forest con hojas mínimas de 2, pesos de clase
    'balanced' y variables de forma/Elo/h2h (aquí con historial causal y validación temporal)."""
    cols = ['elo_h', 'elo_a', 'elo_diff', 'gd5_h', 'gd5_a', 'ppg_h', 'ppg_a', 'drawr_h', 'drawr_a', 'h2h_gd', 'h2h_n']
    def fit(self, F, w=None):
        X = F[self.cols].fillna(1.35)
        self.m = RandomForestClassifier(200, min_samples_leaf=2, class_weight='balanced', max_features='sqrt',
                                        n_jobs=1, random_state=42).fit(X, F.y)
        return self
    def predict_proba(self, F): return self.m.predict_proba(F[self.cols].fillna(1.35))

e = ENS['ens_mult_dc_lgbm']
CAND = {
    'mayoritaria': M.Mayoritaria, 'frecuencias_liga': M.Frecuencias,
    'elo_ordinal': lambda: M.OrdinalLogit(M.ELO),
    'FINAL_multinomial': lambda: M.Multinomial(M.TODAS, C=1.0),
    'goles_dc': M.GolesDC,
    'ens_mult_dc_lgbm': lambda: M.Ensamble({'multinomial_todas_C1': M.Multinomial(M.TODAS), 'goles_dc': M.GolesDC(),
                                            'lgbm_l7_lento': M.LGBM(M.TODAS, n_jobs=1, num_leaves=7, learning_rate=0.02, n_estimators=600)},
                                           e['pesos'], e['T']),
    'estilo_v4_rf': EstiloV4RF,
}
def correr(n):
    R = E.walk_forward(F, CAND[n], TEST); R.to_pickle(f'results/oof/test_{n}.pkl'); return n

if __name__ == '__main__':
    with Pool(4) as p: list(p.imap_unordered(correr, sorted(CAND, key=lambda n: n not in ('estilo_v4_rf', 'ens_mult_dc_lgbm'))))
    R = {n: pd.read_pickle(f'results/oof/test_{n}.pkl') for n in CAND}
    base = R['FINAL_multinomial']; y = base.y.values
    P = {n: E.P_de(R[n]) for n in CAND}
    mk = base[['mk_loc', 'mk_emp', 'mk_vis']].notna().all(1).values
    P['mercado_bet365'] = np.where(mk[:, None], base[['mk_loc', 'mk_emp', 'mk_vis']].values, P['frecuencias_liga'])
    filas = []
    for n in P:
        for reg, m in (('todas', np.ones(len(y), bool)), ('EUR', (base.region == 'EUR').values), ('SAM', (base.region == 'SAM').values),
                       ('con_cuotas', mk)):
            mt = E.metricas(P[n][m], y[m]); mt.update(modelo=n, region=reg); filas.append(mt)
    T = pd.DataFrame(filas); T.to_csv('results/fase6_test_metricas.csv', index=False)
    cols = ['modelo', 'n', 'logloss', 'brier', 'rps', 'acc', 'bal_acc', 'f1_macro', 'ece', 'f1_loc', 'f1_emp', 'f1_vis']
    for reg in ('todas', 'con_cuotas', 'EUR', 'SAM'):
        print('==', reg); print(T[T.region == reg].sort_values('logloss')[cols].round(4).to_string(index=False))
    # regla de alerta de empate (umbral fijado en 2010-17)
    D = pd.DataFrame([dict(regla='argmax', **E.metricas(P['FINAL_multinomial'], y)),
                      dict(regla=f'alerta_empate_{U}', **E.metricas(P['FINAL_multinomial'], y, U))])
    D.to_csv('results/fase6_test_empate.csv', index=False)
    print(D[['regla', 'acc', 'bal_acc', 'f1_macro', 'prec_emp', 'rec_emp', 'f1_emp', 'f1_loc', 'f1_vis', 'pred_emp', 'real_emp']].round(3).to_string())
    print(E.matriz(P['FINAL_multinomial'], y).to_string()); print(E.matriz(P['FINAL_multinomial'], y, U).to_string())
    cal = E.tabla_calibracion(P['FINAL_multinomial'], y); cal.to_csv('results/fase6_test_calibracion.csv'); print(cal.round(3).to_string())
    ll = {n: E.ll_por_partido(P[n], y) for n in P}
    comp = []
    for a, b, m in [('FINAL_multinomial', 'elo_ordinal', None), ('FINAL_multinomial', 'frecuencias_liga', None),
                    ('FINAL_multinomial', 'estilo_v4_rf', None), ('FINAL_multinomial', 'goles_dc', None),
                    ('ens_mult_dc_lgbm', 'FINAL_multinomial', None), ('FINAL_multinomial', 'mercado_bet365', mk)]:
        mm = np.ones(len(y), bool) if m is None else m
        c = E.comparar(ll[a][mm], ll[b][mm]); c.update(a=a, b=b, n=int(mm.sum())); comp.append(c)
    C = pd.DataFrame(comp)[['a', 'b', 'n', 'diff', 'ic_inf', 'ic_sup', 'p_valor']]
    C.to_csv('results/fase6_test_comparaciones.csv', index=False); print(C.round(5).to_string())
    # por temporada
    S = pd.DataFrame([dict(temporada=t, modelo=n, **E.metricas(P[n][(base.temporada == t).values], y[(base.temporada == t).values]))
                      for t in TEST for n in ('FINAL_multinomial', 'elo_ordinal', 'mercado_bet365')])
    S.to_csv('results/fase6_test_por_temporada.csv', index=False)
    print(S.pivot(index='temporada', columns='modelo', values='logloss').round(4).to_string())
