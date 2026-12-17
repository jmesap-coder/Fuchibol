"""v2: valor de mercado de las selecciones (Transfermarkt). Se decide con validación 2014-2021; la prueba 2022-2026 solo se mira al final.
Requiere data/transfermarkt/players.csv.gz y player_valuations.csv.gz (https://github.com/dcaribou/transfermarkt-datasets)."""
import sys, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
import numpy as np, pandas as pd
from multiprocessing import Pool
from futbol.data import cargar, confederaciones
from futbol.features import Motor
from futbol.models import Multinomial, derivadas
from futbol import config as C
from futbol.evaluate import walk_forward, metricas, P_de, ll_por_partido, comparar
from futbol.valor_mercado import construir, unir
df = cargar('data/results.csv'); conf = confederaciones(df)
F0 = derivadas(Motor(conf, **C.PARAMS_MOTOR).procesar(df))
S, sin = construir(set(F0.home) | set(F0.away)); S.to_csv('data/valor_selecciones.csv', index=False); print('sin mapear:', sin[:40], len(sin))
F = unir(F0, S); F.to_pickle('results/F_v2.pkl')
print('cobertura 2014+:', F[F.date >= '2014-01-01'][['svok_h', 'svok_a']].mean().round(3).to_dict())
KW = dict(vida_media=C.VIDA_MEDIA, w_amistoso=C.W_AMISTOSO)
V = C.VARIABLES; SV = C.VALOR
CAND = {'final': lambda: Multinomial(V, C=0.01), 'final_sv': lambda: Multinomial(V + SV, C=0.01)}
def correr(n): R = walk_forward(F, CAND[n], list(range(2014, 2027)), **KW); R.to_pickle(f'results/oof/v2_sv_{n}.pkl'); return n
if __name__ == '__main__':
    with Pool(2) as p: list(p.map(correr, CAND))
    R = {n: pd.read_pickle(f'results/oof/v2_sv_{n}.pkl') for n in CAND}
    yr = R['final'].date.dt.year.values; y = R['final'].y.values
    filas = []
    for nom, m in (('validacion 2014-21', yr <= 2021), ('prueba 2022-26', yr >= 2022), ('prueba oficiales', (yr >= 2022) & (R['final'].imp.values >= 1))):
        ll = {n: ll_por_partido(P_de(R[n])[m], y[m]) for n in R}
        for n in R:
            mt = metricas(P_de(R[n])[m], y[m]); c = comparar(ll[n], ll['final'], n_boot=1000)
            filas.append(dict(conjunto=nom, modelo=n, **mt, d_vs_final=c['diff'], ic_inf=c['ic_inf'], ic_sup=c['ic_sup'], p=c['p_valor']))
            print(f"{nom:20s} {n:9s} n={m.sum()} ll={mt['logloss']:.4f} brier={mt['brier']:.4f} acc={mt['acc']:.4f} ece={mt['ece']:.4f} d={c['diff']:+.4f} [{c['ic_inf']:+.4f},{c['ic_sup']:+.4f}] p={c['p_valor']:.3g}")
    pd.DataFrame(filas).to_csv('results/v2_valor_mercado.csv', index=False)
