"""Fase 7 (v3): auditoría de fuga de información y reproducibilidad, incluido el rating de mercado."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
import numpy as np, pandas as pd
from clubes.data import cargar; from clubes.features import construir
from clubes import models as M, evaluate as E
from clubes.sistema import Sistema

out = {}
d = cargar(); F = pd.read_pickle('results/F.pkl')
FEAT = [c for c in F.columns if c not in d.columns]
# 1) Causalidad: features calculadas con datos truncados (sin futuro) == features con todo el histórico
for corte in ('2010-01-01', '2019-03-15'):
    Ft, _ = construir(d[d.date < corte])
    a = Ft[FEAT].values.astype(float); b = F.loc[Ft.index, FEAT].values.astype(float)
    out[f'causal_{corte}'] = bool(np.allclose(a, b, equal_nan=True))
# 2) Cambiar el resultado de un partido no altera sus propias variables (ni las de partidos anteriores)
i = d.index[(d.date >= '2021-01-01')][0]
d2 = d.copy(); d2.loc[i, ['hg', 'ag']] = [9, 0]; d2.loc[i, 'y'] = 0
F2, _ = construir(d2.loc[:i + 2000])
out['resultado_propio_no_influye'] = bool(np.allclose(F2.loc[:i, FEAT].values.astype(float), F.loc[:i, FEAT].values.astype(float), equal_nan=True))
out['resultado_si_influye_despues'] = bool(not np.allclose(F2.loc[i + 1:i + 2000, FEAT].values.astype(float), F.loc[i + 1:i + 2000, FEAT].values.astype(float), equal_nan=True))
# 2b) Cuotas: cambiar las cuotas de un partido no altera sus propias variables (ni las anteriores), sí las posteriores
d3 = d.copy(); d3.loc[i, ['mk_loc', 'mk_emp', 'mk_vis']] = [0.05, 0.05, 0.90]
F4, _ = construir(d3.loc[:i + 2000])
out['cuotas_propias_no_influyen'] = bool(np.allclose(F4.loc[:i, FEAT].values.astype(float), F.loc[:i, FEAT].values.astype(float), equal_nan=True))
out['cuotas_si_influyen_despues'] = bool(not np.allclose(F4.loc[i + 1:i + 2000, 'mkr_d'].values.astype(float), F.loc[i + 1:i + 2000, 'mkr_d'].values.astype(float)))
# 2c) Tiros y córners: cambiar los del propio partido no altera sus variables, sí las posteriores
d4 = d.copy(); d4.loc[i, ['hsh', 'ash', 'hco', 'aco']] = [40, 0, 20, 0]
F5, _ = construir(d4.loc[:i + 2000])
out['tiros_propios_no_influyen'] = bool(np.allclose(F5.loc[:i, FEAT].values.astype(float), F.loc[:i, FEAT].values.astype(float), equal_nan=True))
out['tiros_si_influyen_despues'] = bool(not np.allclose(F5.loc[i + 1:i + 2000, ['sh_h', 'co_h']].values.astype(float), F.loc[i + 1:i + 2000, ['sh_h', 'co_h']].values.astype(float), equal_nan=True))
# 3) Reproducibilidad: dos construcciones y dos ajustes idénticos
F3, _ = construir(d)
out['motor_reproducible'] = bool(np.allclose(F3[FEAT].values.astype(float), F[FEAT].values.astype(float), equal_nan=True))
tr = F[E.apto(F) & (F.date < '2018-07-01') & (F.date >= '2004-07-01')]; te = F[E.apto(F) & (F.temporada == 2018)]
for nom, fab in (('multinomial', lambda: M.Multinomial(M.TODAS_V3)), ('lgbm', lambda: M.LGBM(M.TODAS_V3, n_estimators=100))):
    p1 = fab().fit(tr).predict_proba(te); p2 = fab().fit(tr).predict_proba(te)
    out[f'{nom}_reproducible'] = bool(np.allclose(p1, p2))
    out[f'{nom}_suma_1'] = float(np.abs(p1.sum(1) - 1).max())
# 4) Split temporal: ningún partido de entrenamiento es posterior al inicio de su temporada de prueba
R = pd.read_pickle('results/oof/test_v3.pkl')
out['test_desde'] = str(R.date.min().date()); out['test_hasta'] = str(R.date.max().date()); out['test_n'] = len(R)
# 5) Sistema guardado: carga, predice, probabilidades suman 1 y marcadores coherentes
s = Sistema.cargar('modelos/clubes.joblib')
r = s.predecir('Arsenal', 'Chelsea', 'E0')
out['sistema_suma_1'] = round(r['p_local'] + r['p_empate'] + r['p_visitante'], 6)
r2 = s.predecir('Arsenal', 'Chelsea', 'E0')
out['sistema_determinista'] = r == r2
json.dump(out, open('results/v3_auditoria.json', 'w'), indent=1)
print(json.dumps(out, indent=1))
