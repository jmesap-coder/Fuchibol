"""FASE 4e (validación): conjunto de variables reducido según la ablación + pesos ajustados."""
import sys; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from futbol.models import *
from futbol.evaluate import walk_forward, metricas, P_de
F = pd.read_pickle('results/F.pkl')
RED = [c for c in TODAS + DERIV if c not in EMPATE + CALENDARIO + H2H]
KW = dict(vida_media=16, w_amistoso=1.0)
cands = {
  'multinomial_red': lambda: Multinomial(RED, C=0.01),
  'multinomial_red_C0.003': lambda: Multinomial(RED, C=0.003),
  'dos_etapas_red': lambda: DosEtapas(RED, C=0.01),
  'ordinal_red': lambda: OrdinalLogit(RED, l2=1.0),
  'poisson_dc_red': lambda: PoissonDC(cols_lado=('ppg10','gd10','gf10','ga10','res10','exp','wc','conf_UEFA','conf_CONMEBOL','conf_CONCACAF','conf_CAF','conf_AFC','conf_OFC')),
  'lgbm_red': lambda: LGBM(RED, num_leaves=7, n_estimators=300),
  'extra_trees_red': lambda: Bosque(RED, extra=True, min_leaf=30),
  'mlp_red': lambda: MLP(RED, (64, 32), alpha=1e-2),
}
for k, fab in cands.items():
    if sys.argv[1:] and k not in sys.argv[1:]: continue
    R = walk_forward(F, fab, list(range(2014, 2027)), **KW); R.to_pickle(f'results/oof/{k}.pkl')
    v = R[R.date.dt.year <= 2021]; m = metricas(P_de(v), v.y.values)
    print(f"{k:<24} VAL logloss={m['logloss']:.4f} rps={m['rps']:.4f} brier={m['brier']:.4f}", flush=True)
