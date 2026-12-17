"""FASE 4b: backtesting walk-forward de todos los candidatos.
Cada año Y se reentrena con todo lo anterior a Y. 2014-2021 = validación (selección);
2022-2026 = prueba final: se calcula aquí pero NO se mira hasta la fase 5."""
import sys, time, pickle; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from futbol.data import cargar, confederaciones
from futbol.features import Motor
from futbol.models import *
from futbol.evaluate import walk_forward, metricas, P_de

ANIOS = list(range(2014, 2027))
df = cargar('data/results.csv'); conf = confederaciones(df)
F = derivadas(Motor(conf).procesar(df)); F.to_pickle('results/F.pkl')
X = TODAS + DERIV
cand = {
    'frecuencias': lambda: Frecuencias(),
    'elo_ordinal': lambda: OrdinalLogit(['elo_diff', 'abs_elo_diff'], l2=0.1),
    'elo_goles_ordinal': lambda: OrdinalLogit(['elo_diff', 'abs_elo_diff', 'log_xg_ratio', 'xg_total'], l2=0.1),
    'ordinal_todas': lambda: OrdinalLogit(X, l2=1.0),
    'multinomial_C0.01': lambda: Multinomial(X, C=0.01),
    'multinomial_C0.1': lambda: Multinomial(X, C=0.1),
    'multinomial_C1': lambda: Multinomial(X, C=1.0),
    'poisson_dc': lambda: PoissonDC(),
    'dos_etapas': lambda: DosEtapas(X, C=0.01),
    'lgbm_l7_n300': lambda: LGBM(X, num_leaves=7, n_estimators=300),
    'lgbm_l7_n600': lambda: LGBM(X, num_leaves=7, n_estimators=600),
    'lgbm_l15_n300': lambda: LGBM(X, num_leaves=15, n_estimators=300),
    'lgbm_l31_n300_lr02': lambda: LGBM(X, num_leaves=31, n_estimators=300, learning_rate=0.02, min_child_samples=400),
    'random_forest': lambda: Bosque(X, min_leaf=50),
    'extra_trees': lambda: Bosque(X, extra=True, min_leaf=30),
    'mlp_64_32': lambda: MLP(X, (64, 32), alpha=1e-2),
    'mlp_32': lambda: MLP(X, (32,), alpha=1e-1),
}
solo = sys.argv[1:]
for nombre, fab in cand.items():
    if solo and nombre not in solo: continue
    t = time.time()
    R = walk_forward(F, fab, ANIOS)
    R.to_pickle(f'results/oof/{nombre}.pkl')
    v = R[R.date.dt.year <= 2021]; m = metricas(P_de(v), v.y.values)
    print(f"{nombre:<22} VAL logloss={m['logloss']:.4f} rps={m['rps']:.4f} brier={m['brier']:.4f} acc={m['acc']:.3f}  ({time.time()-t:.0f}s)", flush=True)
