"""FASE 4a: calibrar los parámetros del motor (Elo y ratings de goles) SOLO con validación 2014-2021."""
import sys, itertools, json; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from futbol.data import cargar, confederaciones
from futbol.features import Motor
from futbol.models import OrdinalLogit, derivadas
from futbol.evaluate import walk_forward, metricas, P_de
VAL = list(range(2014, 2022))
df = cargar('data/results.csv'); conf = confederaciones(df)
res = []
def evalua(params, cols):
    F = derivadas(Motor(conf, **params).procesar(df))
    R = walk_forward(F, lambda: OrdinalLogit(cols, l2=0.1), VAL)
    m = metricas(P_de(R), R.y.values); return m
for k, ha in itertools.product([0.6, 1.0, 1.4], [70, 100, 130]):
    m = evalua(dict(k_scale=k, home_adv=ha), ['elo_diff', 'abs_elo_diff'])
    res.append(dict(tipo='elo', k_scale=k, home_adv=ha, logloss=m['logloss'], rps=m['rps'])); print(res[-1], flush=True)
for lr in [0.03, 0.06, 0.10]:
    m = evalua(dict(goal_lr=lr), ['log_xg_ratio', 'xg_total'])
    res.append(dict(tipo='goles', goal_lr=lr, logloss=m['logloss'], rps=m['rps'])); print(res[-1], flush=True)
pd.DataFrame(res).to_csv('results/fase4a_motor.csv', index=False)
