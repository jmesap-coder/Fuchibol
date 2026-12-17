"""FASE 4d (solo validación 2014-2021): ablación de grupos de variables, pesos temporales
y regularización extra de LightGBM."""
import sys; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from futbol.models import *
from futbol.evaluate import walk_forward, metricas, P_de
VAL = list(range(2014, 2022))
F = pd.read_pickle('results/F.pkl'); X = TODAS + DERIV
res = []
def corre(tag, fab, **kw):
    R = walk_forward(F, fab, VAL, **kw); m = metricas(P_de(R), R.y.values)
    res.append(dict(prueba=tag, logloss=m['logloss'], rps=m['rps'], brier=m['brier'])); print(res[-1], flush=True)
    return R
corre('todas', lambda: Multinomial(X, C=0.01))
for g, cols in GRUPOS.items():
    if g == 'fuerza': continue
    corre(f'sin_{g}', lambda cols=cols: Multinomial([c for c in X if c not in cols], C=0.01))
corre('solo_fuerza+contexto', lambda: Multinomial(FUERZA + CONTEXTO + DERIV, C=0.01))
for vm in (4, 16, 1000):
    corre(f'vida_media_{vm}', lambda: Multinomial(X, C=0.01), vida_media=vm)
for wa in (0.25, 1.0):
    corre(f'w_amistoso_{wa}', lambda: Multinomial(X, C=0.01), w_amistoso=wa)
corre('inicio_2000', lambda: Multinomial(X, C=0.01), inicio_train='2000-01-01')
corre('sin_espejo', lambda: Multinomial(X, C=0.01), espejar=False)
corre('lgbm_l5_n200_reg', lambda: LGBM(X, num_leaves=5, n_estimators=200, min_child_samples=400, reg_lambda=20))
pd.DataFrame(res).to_csv('results/fase4d_ajustes.csv', index=False)
