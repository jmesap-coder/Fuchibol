"""Fase 4: backtesting walk-forward de los candidatos en las temporadas de SELECCIÓN 2010/11-2022/23.
La prueba final (2023/24 en adelante) NO se toca aquí."""
import sys, os, warnings, time; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from clubes.data import cargar; from clubes.features import construir
from clubes import models as M, evaluate as E

SEL = list(range(2010, 2023))
os.makedirs('results/oof', exist_ok=True)
if not os.path.exists('results/F.pkl'):
    F, _ = construir(cargar()); F.to_pickle('results/F.pkl')
F = pd.read_pickle('results/F.pkl')
SIN_SOT = [c for c in M.TODAS if c not in ('sot_ok', 'log_sot')]
CAND = {
    'mayoritaria': M.Mayoritaria, 'frecuencias_liga': M.Frecuencias,
    'elo_ordinal': lambda: M.OrdinalLogit(M.ELO),
    'ordinal_todas': lambda: M.OrdinalLogit(M.TODAS),
    'multinomial_nucleo': lambda: M.Multinomial(M.NUCLEO),
    'multinomial_todas_C1': lambda: M.Multinomial(M.TODAS, C=1.0),
    'multinomial_todas_C0.01': lambda: M.Multinomial(M.TODAS, C=0.01),
    'multinomial_sin_sot': lambda: M.Multinomial(SIN_SOT),
    'goles_dc': M.GolesDC, 'goles_dc_sin_sot': lambda: M.GolesDC(usar_sot=False),
    'lgbm_l15': lambda: M.LGBM(M.TODAS, n_jobs=1),
    'lgbm_l7_lento': lambda: M.LGBM(M.TODAS, n_jobs=1, num_leaves=7, learning_rate=0.02, n_estimators=600),
}

def correr(nom):
    t = time.time()
    R = E.walk_forward(F, CAND[nom], SEL)
    R.to_pickle(f'results/oof/{nom}.pkl')
    return nom, time.time() - t

if __name__ == '__main__':
    noms = [n for n in CAND if len(sys.argv) < 2 or n in sys.argv[1:]]
    with Pool(4) as p:
        for nom, s in p.imap_unordered(correr, sorted(noms, key=lambda n: 'lgbm' not in n)):
            R = pd.read_pickle(f'results/oof/{nom}.pkl')
            mt = E.metricas(E.P_de(R), R.y.values)
            print(f"{nom:24s} ll={mt['logloss']:.4f} brier={mt['brier']:.4f} acc={mt['acc']:.4f} ece={mt['ece']:.4f} ({s:.0f}s)", flush=True)
