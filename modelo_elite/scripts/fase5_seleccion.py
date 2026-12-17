"""FASE 5: ensamble y regla de decisión ajustados SOLO en validación (2014-2021);
después, evaluación única en la prueba final 2022-2026."""
import sys, json, glob, os; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from scipy.optimize import minimize
from futbol.models import Ensamble
from futbol.evaluate import metricas, P_de, ll_por_partido, comparar, matriz, tabla_calibracion
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 30)
OOF = {os.path.basename(f)[:-4]: pd.read_pickle(f) for f in glob.glob('results/oof/*.pkl')}
key = ['date', 'home', 'away']
base = OOF['multinomial_red'][key + ['tournament', 'imp', 'venue', 'y']].reset_index(drop=True)
P = {}
for k, R in OOF.items():
    M = base.merge(R[key + ['p_loc', 'p_emp', 'p_vis']], on=key, how='left')
    if M.p_loc.isna().any():                      # v4: solo partidos con sus features (todas)
        print(k, 'faltan', M.p_loc.isna().sum())
    P[k] = M[['p_loc', 'p_emp', 'p_vis']].values
y = base.y.values; yr = base.date.dt.year.values
VAL, TEST = yr <= 2021, yr >= 2022
V1, V2 = yr <= 2017, (yr >= 2018) & (yr <= 2021)

def ll(Pm, m): return metricas(Pm[m], y[m])['logloss']

# ---------------- ensamble log-lineal: pesos >= 0 (su suma actúa como temperatura)
POOL = [k for k in ['multinomial_red', 'dos_etapas_red', 'ordinal_red', 'poisson_dc_red', 'lgbm_red',
                    'extra_trees_red', 'mlp_red', 'elo_ordinal'] if k in P]
def ajusta(m):
    def f(t):
        w = dict(zip(POOL, np.log1p(np.exp(t))))
        Pe = Ensamble.combinar({k: P[k][m] for k in POOL}, w)
        return ll_por_partido(Pe, y[m]).mean()
    t = minimize(f, np.full(len(POOL), -1.0), method='Nelder-Mead', options=dict(maxiter=3000, xatol=1e-3, fatol=1e-6)).x
    return dict(zip(POOL, np.log1p(np.exp(t))))
w1 = ajusta(V1)
E1 = Ensamble.combinar({k: P[k] for k in POOL}, w1)
mejor_ind = min(POOL, key=lambda k: ll(P[k], V1))
chequeo = dict(pesos_2014_2017=w1, mejor_individual_2014_2017=mejor_ind,
               ll_V2_ensamble=ll(E1, V2), ll_V2_mejor_individual=ll(P[mejor_ind], V2),
               comparacion_V2=comparar(ll_por_partido(E1[V2], y[V2]), ll_por_partido(P[mejor_ind][V2], y[V2])))
print('Chequeo anidado (pesos con 2014-17, evaluados en 2018-21):', json.dumps(chequeo, indent=1, default=float))
w = ajusta(VAL); print('Pesos finales (2014-2021):', {k: round(v, 3) for k, v in w.items()})
P['ENSAMBLE'] = Ensamble.combinar({k: P[k] for k in POOL}, w)
# Regla de selección fijada ANTES de mirar la prueba: el ensamble solo se usa si en el chequeo
# anidado mejora al mejor modelo individual de forma significativa (p<0.05). Si no, el más simple.
c = chequeo['comparacion_V2']
SEL = 'ENSAMBLE' if (c['diff'] < 0 and c['p_valor'] < 0.05) else mejor_ind
print('MODELO SELECCIONADO:', SEL)
P['SELECCIONADO'] = P[SEL]

# ---------------- umbral de empate (solo validación), maximiza F1 macro
grid = np.round(np.arange(0.24, 0.36, 0.005), 3)
f1s = [metricas(P['SELECCIONADO'][VAL], y[VAL], u)['f1_macro'] for u in grid]
umbral = float(grid[int(np.argmax(f1s))]); print('Umbral de empate elegido en validación:', umbral)

# ---------------- PRUEBA FINAL
subsets = {'Prueba 2022-26 (todos)': TEST, 'Prueba oficiales (sin amistosos)': TEST & (base.imp.values >= 1),
           'Prueba torneos finales (Mundial/continentales)': TEST & (base.imp.values >= 4),
           'Mundial 2022': TEST & (base.tournament.values == 'FIFA World Cup') & (yr == 2022),
           'Mundial 2026': TEST & (base.tournament.values == 'FIFA World Cup') & (yr == 2026),
           'Validación 2014-21': VAL}
filas = []
for k in sorted(P):
    for s, m in subsets.items():
        ok = m & ~np.isnan(P[k]).any(1)
        filas.append(dict(modelo=k, conjunto=s, **metricas(P[k][ok], y[ok])))
T = pd.DataFrame(filas); T.to_csv('results/fase5_metricas.csv', index=False)
cols = ['n', 'acc', 'bal_acc', 'logloss', 'brier', 'rps', 'ece', 'f1_macro', 'rec_emp', 'f1_emp']
for s in subsets:
    print(f'\n=== {s} ===')
    print(T[T.conjunto == s].set_index('modelo')[cols].sort_values('logloss').round(4).to_string())
# regla con umbral de empate
reg = []
for s, m in subsets.items():
    reg.append(dict(conjunto=s, regla='argmax', **metricas(P['SELECCIONADO'][m], y[m])))
    reg.append(dict(conjunto=s, regla=f'umbral_empate_{umbral}', **metricas(P['SELECCIONADO'][m], y[m], umbral)))
Rg = pd.DataFrame(reg); Rg.to_csv('results/fase5_regla_empate.csv', index=False)
print('\n', Rg[['conjunto', 'regla'] + cols + ['prec_emp', 'pred_emp', 'real_emp']].round(3).to_string())
# comparaciones estadísticas (prueba, todos los partidos)
cmp = {}
for ref in ['elo_ordinal', 'v4_random_forest', 'v4_red_neuronal', 'ENSAMBLE', 'lgbm_red', 'poisson_dc_red', 'mlp_red', 'frecuencias']:
    if ref not in P: continue
    ok = TEST & ~np.isnan(P[ref]).any(1)
    cmp[f'SELECCIONADO vs {ref}'] = comparar(ll_por_partido(P['SELECCIONADO'][ok], y[ok]), ll_por_partido(P[ref][ok], y[ok]))
print('\nComparación de log-loss por partido en PRUEBA (negativo = seleccionado mejor):')
print(pd.DataFrame(cmp).T.round(5))
pd.DataFrame(cmp).T.to_csv('results/fase5_comparaciones.csv')
print('\nMatriz de confusión prueba (argmax):\n', matriz(P['SELECCIONADO'][TEST], y[TEST]))
print('\nMatriz de confusión prueba (umbral empate):\n', matriz(P['SELECCIONADO'][TEST], y[TEST], umbral))
cal = tabla_calibracion(P['SELECCIONADO'][TEST], y[TEST]); print('\nCalibración prueba:\n', cal.round(3)); cal.to_csv('results/fase5_calibracion.csv')
# calibración solo de la clase empate
pe = P['SELECCIONADO'][TEST][:, 1]; he = (y[TEST] == 1)
print('\nCalibración del EMPATE:\n', pd.DataFrame({'p': pe, 'h': he}).groupby(pd.cut(pe, [0, .15, .2, .25, .3, .35, 1])).agg(n=('h', 'size'), p=('p', 'mean'), real=('h', 'mean')).round(3))
json.dump(dict(seleccionado=SEL, pool=POOL, pesos=w, umbral_empate=umbral, chequeo_anidado=chequeo), open('results/fase5_config.json', 'w'), indent=1, default=float)

from sklearn.metrics import classification_report
for regla, u in (('argmax', None), ('umbral', umbral)):
    from futbol.evaluate import decidir
    print(f'\nReporte por clase PRUEBA ({regla}):')
    print(classification_report(y[TEST], decidir(P['SELECCIONADO'][TEST], u), target_names=['Local', 'Empate', 'Visitante'], digits=3))
for k in ['SELECCIONADO', 'v4_random_forest']:
    print(f'\nMatriz {k} (argmax), Mundial 2026:\n', matriz(P[k][subsets['Mundial 2026']], y[subsets['Mundial 2026']]))
