"""Reproduce con el motor integrado (clubes/features.py v2) la selección y la prueba final del modelo v2."""
import sys, warnings, json; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from scipy.optimize import minimize
from clubes.data import cargar; from clubes.features import construir
from clubes import models as M, evaluate as E
F, _ = construir(cargar()); F.to_pickle('results/F.pkl')
def correr(a):
    nom, temps = a
    R = E.walk_forward(F, lambda: M.Multinomial(M.TODAS_MK), temps); R.to_pickle(f'results/oof/{nom}.pkl'); return nom
if __name__ == '__main__':
    with Pool(2) as p: list(p.imap(correr, [('v2_seleccion', list(range(2010, 2023))), ('test_v2_multinomial_mk', [2023, 2024, 2025, 2026])]))
    S = pd.read_pickle('results/oof/v2_seleccion.pkl'); T = pd.read_pickle('results/oof/test_v2_multinomial_mk.pkl')
    A = pd.read_pickle('results/oof/test_FINAL_multinomial.pkl') if False else None
    for nom, R in (('seleccion', S), ('test', T)):
        mt = E.metricas(E.P_de(R), R.y.values); print(nom, {k: round(v, 4) for k, v in mt.items()})
    # ¿aporta el modelo v2 algo a las cuotas del propio partido? mezcla log-lineal ajustada SOLO en selección
    m = S[['mk_loc','mk_emp','mk_vis']].notna().all(1).values; Sm = S[m]; y = Sm.y.values
    Pm, Pk = E.P_de(Sm), Sm[['mk_loc','mk_emp','mk_vis']].values
    def ll(th): 
        L = th[0] * np.log(Pk) + th[1] * np.log(Pm); L -= L.max(1, keepdims=True); P = np.exp(L); P /= P.sum(1, keepdims=True)
        return -np.log(P[np.arange(len(y)), y]).mean()
    th = minimize(ll, [1.0, 0.0], method='Nelder-Mead').x; print('mezcla (mercado, modelo) en selección:', th.round(3), ll(th), 'solo mercado^1.07', ll([1.07, 0]))
    json.dump({'pesos_mercado_modelo': th.tolist()}, open('results/v2_mezcla_mercado.json', 'w'))
    mt = T[['mk_loc','mk_emp','mk_vis']].notna().all(1).values; Tm = T[mt]; yt = Tm.y.values
    for nom, w in (('mercado', [1, 0]), ('mercado^1.07', [1.07, 0]), ('mezcla', th)):
        L = w[0] * np.log(Tm[['mk_loc','mk_emp','mk_vis']].values) + w[1] * np.log(E.P_de(Tm)); L -= L.max(1, keepdims=True); P = np.exp(L); P /= P.sum(1, keepdims=True)
        print('test', nom, round(-np.log(P[np.arange(len(yt)), yt]).mean(), 5))
