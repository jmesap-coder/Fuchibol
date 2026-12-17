"""FASE 4c: tus modelos v4 (features y configuración originales, h2h corregido)
evaluados con el MISMO walk-forward anual, para comparar en igualdad de condiciones."""
import sys; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.neural_network import MLPClassifier
from sklearn.preprocessing import StandardScaler
from futbol.data import cargar
from futbol.legacy import construir_v4, V4_FEATURES, TORNEOS_ELITE

df = cargar('data/results.csv')
V = construir_v4(df, h2h_fuga=False)
V['home'] = df.home_team.values; V['away'] = df.away_team.values
for nombre in ['v4_random_forest', 'v4_red_neuronal']:
    out = []
    for Y in range(2014, 2027):
        tr = V[(V.date.dt.year >= 2010) & (V.date < f'{Y}-01-01') & V.tournament.isin(TORNEOS_ELITE) & (V.n_h >= 5) & (V.n_a >= 5)]
        te = V[V.date.dt.year == Y]
        if nombre == 'v4_random_forest':
            m = RandomForestClassifier(500, min_samples_leaf=2, class_weight='balanced', n_jobs=4, random_state=42)
            m.fit(tr[V4_FEATURES], tr.y, sample_weight=tr.sample_weight); P = m.predict_proba(te[V4_FEATURES])
        else:
            # aproximación en sklearn de tu MLP (192-160-96, dropout->L2, sin BatchNorm), 3 semillas.
            # Tu red usaba pesos de clase 'balanced' (empate x1.2): se replican por remuestreo.
            sc = StandardScaler().fit(tr[V4_FEATURES]); Xtr = sc.transform(tr[V4_FEATURES])
            cw = len(tr) / (3 * np.bincount(tr.y, minlength=3)); cw[1] *= 1.2
            p = cw[tr.y.values] * tr.sample_weight.values; p /= p.sum()
            idx = np.random.RandomState(42).choice(len(tr), len(tr), p=p)
            ms = [MLPClassifier((192, 160, 96), alpha=1e-3, early_stopping=True, max_iter=200,
                                random_state=s).fit(Xtr[idx], tr.y.values[idx]) for s in (42, 123, 777)]
            P = np.mean([mm.predict_proba(sc.transform(te[V4_FEATURES])) for mm in ms], 0)
        o = te[['date', 'home', 'away', 'y']].copy(); o[['p_loc', 'p_emp', 'p_vis']] = P; out.append(o)
        print(nombre, Y, flush=True)
    pd.concat(out).to_pickle(f'results/oof/{nombre}.pkl')
