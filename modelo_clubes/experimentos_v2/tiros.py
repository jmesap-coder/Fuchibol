"""Ratings Poisson online de TIROS TOTALES y CÓRNERS (football-data: HomeShots/AwayShots, HomeCorners/AwayCorners).
Mismo esquema que los tiros a puerta del motor: se leen antes del partido y se actualizan después."""
import numpy as np, pandas as pd, math
from collections import defaultdict
from clubes.data import LIGAS
def columnas(F):
    raw = pd.read_csv('data/Matches.csv', low_memory=False)
    raw = raw[raw.Division.isin(LIGAS)].dropna(subset=['FTHome','FTAway','HomeTeam','AwayTeam','MatchDate'])
    pais = raw.Division.map({k: v[0] for k, v in LIGAS.items()})
    raw['date'] = pd.to_datetime(raw.MatchDate); raw['home'] = pais + '|' + raw.HomeTeam.str.strip(); raw['away'] = pais + '|' + raw.AwayTeam.str.strip()
    raw = raw.drop_duplicates(subset=['date','home','away']).set_index(['date','home','away'])
    k = pd.MultiIndex.from_frame(F[['date','home','away']])
    return raw.reindex(k)[['HomeShots','AwayShots','HomeCorners','AwayCorners']].set_index(F.index)
def rating(F, xh, xa, eta=0.06, eta_l=0.004, reg=0.25, nmin=8, nombre='sh'):
    att = defaultdict(float); dfn = defaultdict(float); mu = {}; ha = defaultdict(lambda: 0.1); n = defaultdict(int); tp = {}
    out = np.full((len(F), 2), np.nan)
    for i, (d, h, a, t, vh, va) in enumerate(zip(F['div'].values, F.home.values, F.away.values, F.temp_motor.values, xh, xa)):
        for x in (h, a):
            if tp.get(x) is not None and tp[x] != t: att[x] *= (1 - reg); dfn[x] *= (1 - reg)
            tp[x] = t
        if d in mu and n[h] >= nmin and n[a] >= nmin:
            out[i] = (math.exp(mu[d] + ha[d] + att[h] - dfn[a]), math.exp(mu[d] + att[a] - dfn[h]))
        if not (np.isnan(vh) or np.isnan(va)):
            if d not in mu: mu[d] = math.log(max((vh + va) / 2, 1))
            lh = math.exp(mu[d] + ha[d] + att[h] - dfn[a]); la = math.exp(mu[d] + att[a] - dfn[h])
            eh = (vh - lh) / max(lh, 1); ea = (va - la) / max(la, 1)
            att[h] += eta * eh; dfn[a] -= eta * eh; att[a] += eta * ea; dfn[h] -= eta * ea
            mu[d] += eta_l * (eh + ea) / 2; ha[d] += eta_l * (eh - ea) / 2
            n[h] += 1; n[a] += 1
    return pd.DataFrame(out, index=F.index, columns=[f'{nombre}_h', f'{nombre}_a'])
