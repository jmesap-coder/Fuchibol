"""Fase 5: ensamble, regla de empate y selección. Solo usa predicciones OOF de las temporadas
de selección (2010/11-2022/23). Pesos se eligen en 2010-2017 y se verifican en 2018-2022."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
import numpy as np, pandas as pd
from scipy.optimize import minimize
from clubes import evaluate as E
from clubes.models import combinar

noms = ['elo_ordinal', 'multinomial_todas_C1', 'ordinal_todas', 'goles_dc', 'lgbm_l7_lento',
        'multinomial_nucleo', 'lgbm_l15', 'frecuencias_liga', 'goles_dc_sin_sot', 'multinomial_sin_sot']
R = {n: pd.read_pickle(f'results/oof/{n}.pkl') for n in noms}
base = R['elo_ordinal']; y = base.y.values
for n in noms: assert (R[n].index == base.index).all()
P = {n: E.P_de(R[n]) for n in noms}
A = (base.temporada <= 2017).values; B = ~A

def opt(miembros, mask):
    def f(th):
        w = dict(zip(miembros, np.exp(th[:-1]))); T = np.exp(th[-1])
        return E.metricas.__globals__['log_loss'](y[mask], combinar({k: P[k][mask] for k in miembros}, w, T), labels=[0, 1, 2])
    th = minimize(f, np.r_[np.log(np.ones(len(miembros)) / len(miembros)), 0.0], method='Nelder-Mead',
                  options=dict(maxiter=600, xatol=1e-3, fatol=1e-6)).x
    return dict(zip(miembros, np.exp(th[:-1]).round(4))), float(np.exp(th[-1]))

filas = []
def fila(nom, Pm, extra=None):
    for per, m in (('2010-17', A), ('2018-22', B), ('total', A | B)):
        mt = E.metricas(Pm[m], y[m]); mt.update(modelo=nom, periodo=per); filas.append(mt)

for n in noms: fila(n, P[n])
ENS = {
    'ens_mult_dc': ['multinomial_todas_C1', 'goles_dc'],
    'ens_mult_dc_lgbm': ['multinomial_todas_C1', 'goles_dc', 'lgbm_l7_lento'],
    'ens_mult_lgbm': ['multinomial_todas_C1', 'lgbm_l7_lento'],
}
config = {}
for en, mi in ENS.items():
    w, T = opt(mi, A)
    Pe = combinar({k: P[k] for k in mi}, w, T)
    fila(en, Pe); config[en] = dict(pesos=w, T=T)
    R[en] = base.assign(p_loc=Pe[:, 0], p_emp=Pe[:, 1], p_vis=Pe[:, 2]); P[en] = Pe
    R[en].to_pickle(f'results/oof/{en}.pkl')
M = pd.DataFrame(filas)
M.to_csv('results/fase5_metricas.csv', index=False)
print(M[M.periodo == '2018-22'].sort_values('logloss')[['modelo', 'logloss', 'brier', 'rps', 'acc', 'bal_acc', 'ece', 'f1_emp']].round(4).to_string())
print(config)
# comparaciones estadísticas pareadas en 2018-22 (periodo no usado para fijar pesos)
ll = {n: E.ll_por_partido(P[n][B], y[B]) for n in P}
comp = []
for a, b in [('ens_mult_dc', 'multinomial_todas_C1'), ('ens_mult_dc_lgbm', 'ens_mult_dc'),
             ('ens_mult_dc', 'elo_ordinal'), ('multinomial_todas_C1', 'elo_ordinal'),
             ('multinomial_todas_C1', 'multinomial_sin_sot'), ('goles_dc', 'goles_dc_sin_sot'),
             ('lgbm_l7_lento', 'multinomial_todas_C1'), ('ens_mult_dc', 'frecuencias_liga')]:
    c = E.comparar(ll[a], ll[b]); c.update(a=a, b=b); comp.append(c)
C = pd.DataFrame(comp)[['a', 'b', 'diff', 'ic_inf', 'ic_sup', 'p_valor']]
C.to_csv('results/fase5_comparaciones.csv', index=False); print(C.round(5).to_string())
json.dump(config, open('results/fase5_ensambles.json', 'w'), indent=1)
