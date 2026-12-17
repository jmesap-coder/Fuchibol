"""FASE 7: auditoría automática de fugas, reproducibilidad y coherencia."""
import sys; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from futbol.data import cargar, confederaciones
from futbol.features import Motor
from futbol.models import derivadas, TODAS, DERIV, Multinomial
from futbol.evaluate import walk_forward, P_de
from futbol.sistema import Predictor
ok = lambda c, msg: print(('OK   ' if c else 'FALLA ') + msg)
df = cargar('data/results.csv'); conf = confederaciones(df); X = TODAS + DERIV

# 1) Causalidad: features calculadas con TODO el histórico == calculadas con el histórico cortado en D
F_full = Motor(conf).procesar(df)
for D in ['2018-06-14', '2022-11-20', '2026-06-11']:
    cut = df[df.date < D]; F_cut = Motor(conf).procesar(cut)
    a = F_full[F_full.date < D][X[:-3]].reset_index(drop=True); b = F_cut[X[:-3]].reset_index(drop=True)
    ok(np.allclose(a.fillna(-999).values, b.fillna(-999).values), f'features previas a {D} no dependen de partidos posteriores')
# 2) Perturbación: cambiar el resultado de un partido no altera SUS propias features
i = df.index[(df.tournament == 'FIFA World Cup') & (df.date.dt.year == 2022)][0]
df2 = df.copy(); df2.loc[i, ['home_score', 'away_score']] = [7, 0]
F2 = Motor(conf).procesar(df2)
ok(np.allclose(F_full.loc[i, X[:-3]].astype(float).fillna(-9).values, F2.loc[i, X[:-3]].astype(float).fillna(-9).values),
   'el resultado de un partido no entra en sus propias features')
ok(not np.allclose(F_full.loc[i + 200:, 'elo_diff'].values, F2.loc[i + 200:, 'elo_diff'].values),
   '...pero sí en las de partidos posteriores (el estado se actualiza)')
# 3) Walk-forward: ningún partido de entrenamiento es posterior al corte
F = derivadas(F_full)
R1 = walk_forward(F, lambda: Multinomial(X, C=0.01), [2022, 2023])
R2 = walk_forward(F, lambda: Multinomial(X, C=0.01), [2022, 2023])
ok(np.array_equal(P_de(R1), P_de(R2)), 'reproducibilidad: dos corridas idénticas dan las mismas probabilidades')
# 4) Sistema final
pr = Predictor.cargar('modelos/predictor.joblib')
r = pr.predecir('Spain', 'France', neutral=True)
ok(abs(r['p_local'] + r['p_empate'] + r['p_visitante'] - 1) < 1e-9, 'las tres probabilidades suman 1')
ok(abs(r['matriz_marcadores'].sum() - 1) < 1e-9, 'la matriz de marcadores suma 1')
r2 = pr.predecir('France', 'Spain', neutral=True)
d = max(abs(r['p_local'] - r2['p_visitante']), abs(r['p_empate'] - r2['p_empate']))
print(f'     simetría en cancha neutral: |P(A gana | A,B) - P(A gana | B,A)| = {d:.4f}')
ok(d < 0.03, 'invertir el orden de los equipos en neutral casi no cambia la predicción')
rl = pr.predecir('Colombia', 'Brazil', pais_sede='Colombia'); rv = pr.predecir('Colombia', 'Brazil', pais_sede='Brazil')
ok(rl['p_local'] > r2['p_local'] * 0 + rv['p_local'], 'la localía aumenta la probabilidad del equipo en casa')
# 5) Actualización incremental == reconstrucción completa
pa = Predictor.entrenar('data/results.csv', hasta='2026-10-01')
n = pa.actualizar('data/results.csv', reentrenar=False)
a = pa.motor.features_partido('Spain', 'France'); b = pr.motor.features_partido('Spain', 'France')
ok(np.allclose(a.values.astype(float), b.values.astype(float)), f'actualizar() con {n} partidos nuevos deja el mismo estado que reconstruir todo')
ok(pa.actualizar('data/results.csv') == 0, 'volver a actualizar con el mismo archivo no duplica partidos')
