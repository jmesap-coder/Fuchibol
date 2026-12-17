"""Reproducción de las features y modelos de tu v4, para compararlos en igualdad de condiciones.

Se replica la lógica de `calcular_elo_dinamico`, `get_team_stats` y `head_to_head` de los
notebooks, en versión online. `h2h_fuga=True` reproduce el error original (head_to_head sin
filtro de fecha: incluye el propio partido)."""
from collections import defaultdict, deque
import numpy as np
import pandas as pd

V4_FEATURES = [
    'elo_local', 'elo_visitante', 'diferencia_elo', 'diferencia_elo_abs', 'elo_promedio',
    'victorias_ultimos_5_local', 'victorias_ultimos_10_local', 'promedio_goles_ultimos_5_local',
    'promedio_goles_ultimos_10_local', 'promedio_goles_recibidos_ultimos_5_local',
    'promedio_goles_recibidos_ultimos_10_local', 'empates_ultimos_5_local', 'empates_ultimos_5_visit',
    'victorias_ultimos_5_visit', 'victorias_ultimos_10_visit', 'promedio_goles_ultimos_5_visit',
    'promedio_goles_recibidos_ultimos_5_visit', 'diferencia_victorias_5', 'diferencia_goles_5',
    'head_to_head_ultimos_5', 'neutral', 'tipo_torneo_copa_mundo', 'tipo_torneo_eliminatoria',
    'experiencia_mundial', 'forma_ponderada_local', 'forma_ponderada_visit', 'racha_victorias_local',
    'racha_victorias_visit', 'goles_favor_vs_contra_local', 'goles_favor_vs_contra_visit']

TORNEOS_ELITE = ['FIFA World Cup', 'Copa América', 'UEFA Euro', 'African Cup of Nations', 'AFC Asian Cup',
                 'Confederations Cup', 'FIFA World Cup qualification', 'UEFA Euro qualification',
                 'African Cup of Nations qualification', 'AFC Asian Cup qualification',
                 'Copa América qualification']
PESOS_TORNEO = {'FIFA World Cup': 5.0, 'Confederations Cup': 4.0, 'Copa América': 3.0, 'UEFA Euro': 3.0,
                'African Cup of Nations': 2.0, 'AFC Asian Cup': 2.0, 'FIFA World Cup qualification': 1.5}


def _stats(q):
    if not q:
        return dict(w5=2.0, w10=4.0, gf5=1.3, gf10=1.3, ga5=1.2, ga10=1.2, d5=1.0, fp=0.4, racha=0.0, ratio=1.0)
    a = np.array(q, float); gf, ga = a[:, 0], a[:, 1]
    wins = (gf > ga).astype(float); draws = (gf == ga).astype(float)
    w = np.exp(np.linspace(-1, 0, len(wins)))
    racha = 0
    for x in wins[::-1]:
        if x == 1: racha += 1
        else: break
    return dict(w5=wins[-5:].mean(), w10=wins.mean(), gf5=gf[-5:].mean(), gf10=gf.mean(),
                ga5=ga[-5:].mean(), ga10=ga.mean(), d5=draws[-5:].mean(),
                fp=np.average(wins, weights=w), racha=float(racha), ratio=gf[-5:].sum() / (ga[-5:].sum() + 0.5))


def construir_v4(df, h2h_fuga=False):
    elo = defaultdict(lambda: 1500.0); hist = defaultdict(lambda: deque(maxlen=10))
    h2h = defaultdict(lambda: deque(maxlen=5)); nwc = defaultdict(int); n = defaultdict(int)
    filas = []
    for r in df.itertuples(index=False):
        h, a = r.home_team, r.away_team
        key = (h, a) if h < a else (a, h)
        gd = r.home_score - r.away_score
        q = list(h2h[key])
        if h2h_fuga: q = (q + [(h, gd)])[-5:]        # el propio partido entra en el h2h
        h2h_v = float(sum(1 for (hh, g) in q if (hh == h and g > 0) or (hh != h and g < 0))) if q else 2.5
        sh, sv = _stats(hist[h]), _stats(hist[a])
        eh, ea = elo[h], elo[a]
        neutral = 1 if r.tournament == 'FIFA World Cup' else int(r.neutral)
        filas.append({
            'elo_local': eh, 'elo_visitante': ea, 'diferencia_elo': eh - ea, 'diferencia_elo_abs': abs(eh - ea),
            'elo_promedio': (eh + ea) / 2, 'victorias_ultimos_5_local': sh['w5'],
            'victorias_ultimos_10_local': sh['w10'], 'promedio_goles_ultimos_5_local': sh['gf5'],
            'promedio_goles_ultimos_10_local': sh['gf10'], 'promedio_goles_recibidos_ultimos_5_local': sh['ga5'],
            'promedio_goles_recibidos_ultimos_10_local': sh['ga10'], 'empates_ultimos_5_local': sh['d5'],
            'empates_ultimos_5_visit': sv['d5'], 'victorias_ultimos_5_visit': sv['w5'],
            'victorias_ultimos_10_visit': sv['w10'], 'promedio_goles_ultimos_5_visit': sv['gf5'],
            'promedio_goles_recibidos_ultimos_5_visit': sv['ga5'], 'diferencia_victorias_5': sh['w5'] - sv['w5'],
            'diferencia_goles_5': sh['gf5'] - sv['gf5'], 'head_to_head_ultimos_5': h2h_v, 'neutral': neutral,
            'tipo_torneo_copa_mundo': int(r.tournament == 'FIFA World Cup'),
            'tipo_torneo_eliminatoria': int('qualif' in r.tournament.lower()), 'experiencia_mundial': nwc[h],
            'forma_ponderada_local': sh['fp'], 'forma_ponderada_visit': sv['fp'],
            'racha_victorias_local': sh['racha'], 'racha_victorias_visit': sv['racha'],
            'goles_favor_vs_contra_local': sh['ratio'], 'goles_favor_vs_contra_visit': sv['ratio'],
            'date': r.date, 'tournament': r.tournament, 'n_h': n[h], 'n_a': n[a],
            'y': 0 if gd > 0 else 1 if gd == 0 else 2,
            'sample_weight': PESOS_TORNEO.get(r.tournament, 1.0)})
        s = 1.0 if gd > 0 else 0.5 if gd == 0 else 0.0
        exp = 1 / (1 + 10 ** ((ea - eh) / 400))
        elo[h] = eh + 32 * (s - exp); elo[a] = ea + 32 * ((1 - s) - (1 - exp))
        hist[h].append((r.home_score, r.away_score)); hist[a].append((r.away_score, r.home_score))
        h2h[key].append((h, gd))
        if r.tournament == 'FIFA World Cup': nwc[h] += 1; nwc[a] += 1
        n[h] += 1; n[a] += 1
    return pd.DataFrame(filas)
