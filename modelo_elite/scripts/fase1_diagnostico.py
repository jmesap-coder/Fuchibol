"""FASE 1: diagnóstico cuantitativo de la v4 (Random Forest) con sus propias features."""
import sys, json; sys.path.insert(0, '.')
import numpy as np, pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.model_selection import train_test_split
from sklearn.inspection import permutation_importance
from futbol.data import cargar
from futbol.legacy import construir_v4, V4_FEATURES, TORNEOS_ELITE
from futbol.evaluate import metricas

df = cargar('data/results.csv')
out = {}
for fuga in (True, False):
    V = construir_v4(df, h2h_fuga=fuga)
    E = V[(V.date.dt.year >= 2010) & V.tournament.isin(TORNEOS_ELITE) & (V.n_h >= 5) & (V.n_a >= 5)]
    pre26 = E[E.date < '2026-06-11']
    q22 = E[(E.tournament == 'FIFA World Cup') & (E.date.dt.year == 2022)]
    w26 = E[(E.tournament == 'FIFA World Cup') & (E.date >= '2026-06-11')]
    rf = lambda: RandomForestClassifier(500, min_samples_leaf=2, class_weight='balanced', n_jobs=4, random_state=42)
    # (a) esquema original: split aleatorio estratificado 72/13/15
    tr, te = train_test_split(pre26, test_size=0.15, random_state=42, stratify=pre26.y)
    tr, va = train_test_split(tr, test_size=0.15, random_state=42, stratify=tr.y)
    m = rf().fit(tr[V4_FEATURES], tr.y, sample_weight=tr.sample_weight)
    tag = 'h2h_con_fuga' if fuga else 'h2h_limpio'
    out[f'split_aleatorio_{tag}'] = {
        'test_aleatorio': metricas(m.predict_proba(te[V4_FEATURES]), te.y.values),
        'qatar22': metricas(m.predict_proba(q22[V4_FEATURES]), q22.y.values),
        'mundial26': metricas(m.predict_proba(w26[V4_FEATURES]), w26.y.values),
        'train_logloss': metricas(m.predict_proba(tr[V4_FEATURES]), tr.y.values)['logloss']}
    if not fuga:
        # (b) temporal honesto: entrenar < 2018, validar 2018-2021 -> importancia por permutación
        trt = E[E.date < '2018-01-01']; vat = E[(E.date >= '2018-01-01') & (E.date < '2022-01-01')]
        m2 = rf().fit(trt[V4_FEATURES], trt.y, sample_weight=trt.sample_weight)
        out['temporal_val_2018_2021'] = metricas(m2.predict_proba(vat[V4_FEATURES]), vat.y.values)
        pi = permutation_importance(m2, vat[V4_FEATURES], vat.y, scoring='neg_log_loss', n_repeats=5,
                                    random_state=0, n_jobs=4)
        imp = pd.Series(pi.importances_mean, V4_FEATURES).sort_values(ascending=False)
        imp_mdi = pd.Series(m2.feature_importances_, V4_FEATURES)
        pd.DataFrame({'perm_logloss': imp, 'mdi_rf': imp_mdi}).sort_values('perm_logloss', ascending=False)\
          .to_csv('results/fase1_importancia_v4.csv')
        print(pd.DataFrame({'perm_logloss': imp, 'mdi_rf': imp_mdi}).sort_values('perm_logloss', ascending=False).round(4))
        # correlaciones altas entre features (redundancia)
        C = trt[V4_FEATURES].corr().abs(); pares = [(a, b, C.loc[a, b]) for i, a in enumerate(V4_FEATURES)
                                                   for b in V4_FEATURES[i + 1:] if C.loc[a, b] > 0.85]
        out['pares_redundantes_corr>0.85'] = [(a, b, round(c, 3)) for a, b, c in pares]
        # asimetría: misma pareja invertida en partidos neutrales
        neu = vat[vat.neutral == 1]
        out['n_validacion'] = len(vat)
json.dump(out, open('results/fase1_v4.json', 'w'), indent=1, default=float)
for k, v in out.items():
    print(k); print(v if not isinstance(v, dict) else pd.DataFrame(v).T[['n','acc','logloss','brier','ece','rec_emp']].round(3) if 'qatar22' in v else v)
