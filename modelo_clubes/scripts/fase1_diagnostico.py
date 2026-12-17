"""Fase 1: diagnóstico de los datos de clubes."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
import numpy as np, pandas as pd
from sklearn.metrics import log_loss
from clubes.data import cargar, LIGAS

raw = pd.read_csv('data/Matches.csv', low_memory=False)
d = cargar()
out = {}
out['filas_crudas'] = len(raw); out['filas_limpias'] = len(d)
out['sin_resultado'] = int(raw.FTResult.isna().sum())
out['duplicados'] = int(raw.duplicated(['MatchDate', 'HomeTeam', 'AwayTeam']).sum())
g = d.groupby('div').agg(n=('y', 'size'), desde=('date', 'min'), hasta=('date', 'max'),
                          local=('y', lambda s: (s == 0).mean()), empate=('y', lambda s: (s == 1).mean()),
                          visit=('y', lambda s: (s == 2).mean()), goles=('hg', 'mean'),
                          cuotas=('mk_loc', lambda s: s.notna().mean()), tiros=('hst', lambda s: s.notna().mean()),
                          margen=('overround', 'mean'))
g['goles'] = g.goles + d.groupby('div').ag.mean()
g.to_csv('results/fase1_ligas.csv')
print(g.round(3).to_string())
# localía por año (efecto COVID: estadios vacíos 2020/21)
eu = d[d.region == 'EUR']
hy = eu.groupby('temporada').y.apply(lambda s: pd.Series({'local': (s == 0).mean(), 'empate': (s == 1).mean()})).unstack()
print(hy.round(3).T.to_string()); hy.to_csv('results/fase1_localia_por_temporada.csv')
# ¿Las columnas Form3Home / HomeElo del dataset incluyen el propio partido? Comparamos con el
# cálculo causal: puntos de los 3 partidos ANTERIORES del local.
r = raw[raw.Division == 'E0'].copy(); r['date'] = pd.to_datetime(r.MatchDate)
long = pd.concat([r.assign(t=r.HomeTeam, p=np.select([r.FTHome > r.FTAway, r.FTHome == r.FTAway], [3, 1], 0)),
                  r.assign(t=r.AwayTeam, p=np.select([r.FTAway > r.FTHome, r.FTHome == r.FTAway], [3, 1], 0))])
long = long.sort_values('date')
long['prev3'] = long.groupby('t').p.transform(lambda s: s.shift(1).rolling(3, min_periods=3).sum())
long['incl3'] = long.groupby('t').p.transform(lambda s: s.rolling(3, min_periods=3).sum())
h = long[long.t == long.HomeTeam].dropna(subset=['prev3', 'Form3Home'])
out['form3_igual_previo'] = float((h.Form3Home == h.prev3).mean())
out['form3_igual_incluyendo_partido'] = float((h.Form3Home == h.incl3).mean())
# ClubElo: rendimiento del Elo publicado frente a nuestro propio motor (pistas de fuga)
json.dump(out, open('results/fase1_datos.json', 'w'), indent=1, default=str)
print(out)
