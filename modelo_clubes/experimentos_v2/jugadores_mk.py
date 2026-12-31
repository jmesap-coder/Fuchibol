"""Rating de mercado POR JUGADOR: como RatingMercado, pero repartido entre los 11 titulares.
Tras cada partido de liga con cuotas, cada titular se mueve hacia lo que el mercado esperaba con ese once
(P(local)+P(empate)/2). Así, si el mercado baja a un equipo cuando falta un jugador, ese jugador queda valorado.
Causal: para un partido del día D solo se usan cuotas y onces de partidos de fecha < D."""
import numpy as np, pandas as pd
from collections import defaultdict, Counter

def features(F, TMX, juegos, mp, K=20.0, lam=0.0, H0=60.0):
    t2c = {t: c for c, t in mp.items()}
    q = TMX[['gid']].join(F[['date','div','home','away','mk_loc','mk_emp','mk_vis']]).dropna(subset=['gid'])
    odds = {int(r.gid): (r.div, r.mk_loc + 0.5 * r.mk_emp) for r in q.itertuples() if not np.isnan(r.mk_loc)}
    r = defaultdict(float); H = defaultdict(lambda: H0)
    starts = defaultdict(list); xi = {}
    for j in juegos: xi[(j[1], j[2])] = j[4]; xi[(j[1], j[3])] = j[5]
    Q = q.sort_values('date'); out = {}; ij = 0
    for D, grp in Q.groupby('date', sort=True):
        while ij < len(juegos) and juegos[ij][0] < D:
            j = juegos[ij]; ij += 1
            starts[j[2]].append(j[4]); starts[j[3]].append(j[5])
            o = odds.get(j[1])
            if o is None: continue
            d, emk = o
            sh = sum(r[p] for p in j[4]); sa = sum(r[p] for p in j[5])
            e = 1 / (1 + 10 ** (-(sh - sa + H[d]) / 400)); err = emk - e
            for p in j[4]: r[p] = (1 - lam) * r[p] + K * err
            for p in j[5]: r[p] = (1 - lam) * r[p] - K * err
            H[d] += 2.0 * err
        for i, row in grp.iterrows():
            res = {}
            for lado, col in (('h','home'), ('a','away')):
                c = t2c[row[col]]; x = xi.get((int(row.gid), c)); prev = starts[c][-10:]
                if x is None or len(prev) < 5:
                    res[f'rx_{lado}'] = res[f'ru_{lado}'] = np.nan; continue
                usual = [p for p, _ in Counter(p for s in prev for p in s).most_common(11)]
                res[f'rx_{lado}'] = sum(r[p] for p in x) / 400; res[f'ru_{lado}'] = sum(r[p] for p in usual) / 400
            out[i] = res
    return pd.DataFrame.from_dict(out, orient='index')
