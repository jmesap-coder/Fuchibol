"""Ajuste de hiperparámetros del motor de ratings (solo con temporadas de selección <= 2022/23).
Objetivo: log-loss fuera de muestra de una multinomial con todas las variables en 3 temporadas."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from clubes.data import cargar; from clubes.features import construir, DEFAULT
from clubes import models as M, evaluate as E

d = cargar()

def evaluar(hp):
    F, _ = construir(d, **hp)
    R = E.walk_forward(F, lambda: M.Multinomial(M.TODAS), [2013, 2016, 2019])
    return E.metricas(E.P_de(R), R.y.values)['logloss']

if __name__ == '__main__':
    base = json.load(open(sys.argv[1])) if len(sys.argv) > 1 else {}
    grid = json.load(open(sys.argv[2])) if len(sys.argv) > 2 else dict(elo_k=[14, 28], elo_reg=[0.1, 0.35], elo_new_delta=[60, 200], elo_cambio=[40, 140],
                elo_ha_eta=[0.005, 0.05], pois_eta=[0.02, 0.05], pois_reg=[0.1, 0.45],
                pois_cambio=[0.05, 0.2], sot_eta=[0.01, 0.04], pi_lam=[0.035, 0.1], forma_alpha=[0.07, 0.3],
                liga_alpha=[0.004, 0.03])
    cfgs = [dict(base)] + [{**base, k: v} for k, vs in grid.items() for v in vs]
    with Pool(4) as p:
        res = p.map(evaluar, cfgs)
    out = [dict(cfg=c, logloss=r) for c, r in zip(cfgs, res)]
    json.dump(out, open('results/fase3_tuning_motor.json', 'w'), indent=1)
    b = res[0]
    for o in out: print(round(o['logloss'] - b, 5), o['cfg'])
