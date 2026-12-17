"""(a) Rotación: cuántos del once titular son titulares habituales (top-11 en los 10 partidos previos del club, fecha < D).
(b) Rating de goles del mercado: goles totales implícitos en la cuota Over/Under 2.5 de partidos ANTERIORES."""
import numpy as np, pandas as pd, pickle
from collections import defaultdict, Counter
from scipy.stats import poisson
from scipy.optimize import brentq

def rotacion(F, TMX):
    lu = pd.read_csv('data/transfermarkt/game_lineups.csv.gz', usecols=['date','game_id','player_id','club_id','type'])
    lu = lu[lu.type == 'starting_lineup']; lu['date'] = pd.to_datetime(lu.date)
    st = lu.groupby(['club_id','game_id','date']).player_id.apply(frozenset).reset_index().sort_values('date')
    hist = defaultdict(list)   # club -> [(date, set)]
    for r in st.itertuples(index=False): hist[r.club_id].append((r.date, r.player_id))
    gxi = {(r.game_id, r.club_id): r.player_id for r in st.itertuples(index=False)}
    mp = pickle.load(open('experimentos_v2/cache/map.pkl','rb')); t2c = {t: c for c, t in mp.items()}
    out = {}
    import bisect
    fechas = {c: [d for d, _ in v] for c, v in hist.items()}
    for i, r in TMX[TMX.gid.notna()].iterrows():
        D = F.at[i, 'date']; res = {}
        for lado, col in (('h','home'), ('a','away')):
            c = t2c[F.at[i, col]]; xi = gxi.get((int(r.gid), c))
            if xi is None or c not in hist: res[lado] = np.nan; continue
            k = bisect.bisect_left(fechas[c], D)
            prev = hist[c][max(0, k-10):k]
            if len(prev) < 5: res[lado] = np.nan; continue
            cnt = Counter(p for _, s in prev for p in s)
            usual = {p for p, _ in cnt.most_common(11)}
            res[lado] = len(xi & usual) / 11
        out[i] = (res['h'], res['a'])
    return pd.DataFrame.from_dict(out, orient='index', columns=['usual_h','usual_a'])

def tot_implicito(po):
    """Goles totales esperados (Poisson) que hacen P(>2.5) = po."""
    return brentq(lambda l: 1 - poisson.cdf(2, l) - po, 0.2, 8)

def goles_mercado(F, raw, K=0.15):
    o = raw[['Over25','Under25']].where(raw[['Over25','Under25']] > 1)
    po = (1/o.Over25) / (1/o.Over25 + 1/o.Under25)
    cache = {}
    tot = np.array([np.nan if np.isnan(p) else cache.setdefault(round(p, 3), tot_implicito(round(p, 3))) for p in po.values])
    g = defaultdict(lambda: 0.0); lg = defaultdict(lambda: np.log(2.6))
    out = np.full(len(F), np.nan)
    for i, (d, h, a, t) in enumerate(zip(F['div'].values, F.home.values, F.away.values, tot)):
        pred = lg[d] + g[h] + g[a]
        out[i] = pred
        if not np.isnan(t):
            e = np.log(t) - pred
            g[h] += K * e; g[a] += K * e; lg[d] += 0.02 * e
    return pd.Series(out, index=F.index, name='mktot')
