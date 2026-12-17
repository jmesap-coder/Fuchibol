"""Fase 5b: empates (calibración y regla de decisión) y relación con el mercado (Bet365).
Solo temporadas de selección. Umbral de empate elegido en 2010-17, verificado en 2018-22."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
import numpy as np, pandas as pd
from scipy.optimize import minimize
from clubes import evaluate as E
from clubes.models import combinar

R = pd.read_pickle('results/oof/multinomial_todas_C1.pkl')
y = R.y.values; P = E.P_de(R); A = (R.temporada <= 2017).values; B = ~A
out = {}
# --- calibración del empate
pe = P[:, 1]
cal = pd.DataFrame({'p': pe, 'h': (y == 1)}).groupby(pd.cut(pe, [0, .15, .2, .22, .24, .26, .28, .30, .32, .35, 1]),
      observed=True).agg(n=('h', 'size'), p_media=('p', 'mean'), frecuencia=('h', 'mean'))
print(cal.round(3).to_string()); cal.to_csv('results/fase5_calibracion_empate.csv')
print('rango p_emp: p1', np.percentile(pe, 1).round(3), 'p99', np.percentile(pe, 99).round(3), 'max', pe.max().round(3))
# --- regla de empate: elegir umbral que maximiza F1-macro en 2010-17
grid = np.round(np.arange(0.24, 0.34, 0.0025), 4)
f1 = [E.metricas(P[A], y[A], u)['f1_macro'] for u in grid]
u = float(grid[int(np.argmax(f1))]); out['umbral_empate'] = u
filas = []
for nom, uu in (('argmax', None), (f'alerta_empate_{u}', u)):
    m = E.metricas(P[B], y[B], uu); m['regla'] = nom; filas.append(m)
D = pd.DataFrame(filas); D.to_csv('results/fase5_regla_empate.csv', index=False)
print(D[['regla', 'acc', 'bal_acc', 'f1_macro', 'prec_emp', 'rec_emp', 'f1_emp', 'pred_emp', 'real_emp']].round(3).to_string())
print(E.matriz(P[B], y[B]).to_string()); print(E.matriz(P[B], y[B], u).to_string())
# --- mercado
mk = R[['mk_loc', 'mk_emp', 'mk_vis']].notna().all(1).values
Pm = R[['mk_loc', 'mk_emp', 'mk_vis']].values
for per, m in (('2010-17', A & mk), ('2018-22', B & mk)):
    a = E.metricas(P[m], y[m]); b = E.metricas(Pm[m], y[m])
    out[f'mercado_{per}'] = dict(n=int(m.sum()), ll_modelo=a['logloss'], ll_mercado=b['logloss'],
                                 brier_modelo=a['brier'], brier_mercado=b['brier'], acc_modelo=a['acc'], acc_mercado=b['acc'],
                                 ece_mercado=b['ece'])
# ¿Aporta el modelo información que el mercado no tiene? mezcla log-lineal mercado+modelo
def f(th, m):
    Pc = combinar({'mk': Pm[m], 'mod': P[m]}, {'mk': np.exp(th[0]), 'mod': np.exp(th[1])})
    return E.metricas.__globals__['log_loss'](y[m], Pc, labels=[0, 1, 2])
th = minimize(f, [0, -1], args=(A & mk,), method='Nelder-Mead').x
w = {'mk': float(np.exp(th[0])), 'mod': float(np.exp(th[1]))}
Pc = combinar({'mk': Pm, 'mod': P}, w)
m = B & mk
c = E.comparar(E.ll_por_partido(Pc[m], y[m]), E.ll_por_partido(Pm[m], y[m]))
out['mezcla_mercado_modelo'] = dict(pesos=w, ll_mezcla_2018_22=E.metricas(Pc[m], y[m])['logloss'], vs_mercado=c)
# por región y liga
R['ll_mod'] = E.ll_por_partido(P, y); R['ll_mk'] = np.where(mk, E.ll_por_partido(np.nan_to_num(Pm, nan=1/3), y), np.nan)
L = R[B].groupby('div').agg(n=('y', 'size'), ll_modelo=('ll_mod', 'mean'), ll_mercado=('ll_mk', 'mean'))
L['brecha'] = L.ll_modelo - L.ll_mercado
L.round(4).to_csv('results/fase5_por_liga.csv'); print(L.round(4).sort_values('brecha').to_string())
json.dump(out, open('results/fase5_empate_mercado.json', 'w'), indent=1, default=float)
print(json.dumps(out, indent=1, default=float))
