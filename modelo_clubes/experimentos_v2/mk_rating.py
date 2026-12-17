"""Rating implícito del mercado a partir de las cuotas de partidos ANTERIORES (causal).
Para cada partido se lee el rating (solo pasado) y después se actualiza con las cuotas de ese partido.
Las cuotas del propio partido nunca entran en sus variables."""
import numpy as np, pandas as pd
from collections import defaultdict

def construir(F, K=40.0, KH=4.0, reg=0.2, nuevo=-60.0):
    r = {}; H = defaultdict(lambda: 60.0); lgsum = defaultdict(list)
    tempo = {}
    out = np.full((len(F), 3), np.nan)
    cols = F[['div', 'home', 'away', 'temp_motor', 'date', 'mk_loc', 'mk_emp', 'mk_vis']].itertuples(index=False)
    lastdate = {}
    for i, (d, h, a, tp, date, pl, pe, pv) in enumerate(cols):
        for t in (h, a):
            if t not in r:
                eq = [r[x] for x in lgsum[d][-40:]] if lgsum[d] else []
                r[t] = (np.mean(eq) if eq else 0.0) + nuevo
                tempo[t] = tp; lastdate[t] = date
            else:
                # regresión hacia la media al cambiar de temporada (o tras >60 días sin jugar)
                if tempo[t] != tp or (tp == -1 and (date - lastdate[t]).days > 60):
                    eq = [r[x] for x in set(lgsum[d][-60:])]
                    m = np.mean(eq) if eq else 0.0
                    r[t] = m + (1 - reg) * (r[t] - m); tempo[t] = tp
                lastdate[t] = date
        diff = r[h] - r[a]
        out[i] = (diff / 400, (r[h] + r[a]) / 2, 1.0 if not np.isnan(pl) else 0.0)
        lgsum[d].extend([h, a]); lgsum[d] = lgsum[d][-80:]
        if not (np.isnan(pl) or np.isnan(pv)):
            Emk = pl + 0.5 * pe
            E = 1 / (1 + 10 ** (-(diff + H[d]) / 400))
            r[h] += K * (Emk - E); r[a] -= K * (Emk - E); H[d] += KH * (Emk - E)
    return pd.DataFrame(out, index=F.index, columns=['mkr_d', 'mkr_lvl', 'mkr_has'])

def clubelo(F, ruta='data/EloRatings.csv'):
    """ClubElo (incluye copas y torneos europeos): última instantánea con fecha ESTRICTAMENTE anterior al partido."""
    e = pd.read_csv(ruta); e['date'] = pd.to_datetime(e.date)
    e['team'] = e.country + '|' + e.club.str.strip()
    e = e.sort_values('date')
    res = {}
    for lado, col in (('h', 'home'), ('a', 'away')):
        q = F[['date', col]].reset_index().sort_values('date')
        m = pd.merge_asof(q, e[['date', 'team', 'elo']].rename(columns={'team': col}), on='date', by=col,
                          allow_exact_matches=False, tolerance=pd.Timedelta(days=45))
        res[lado] = m.set_index('index').elo.reindex(F.index)
    return pd.DataFrame({'ce_h': res['h'], 'ce_a': res['a']})
