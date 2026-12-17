"""Variables causales a partir de Transfermarkt (dcaribou/transfermarkt-datasets, snapshot 6-jul-2026).

Para un partido del día D solo se usa información con fecha < D:
- plantilla de cada club = jugadores cuya última aparición en una convocatoria (cualquier competición)
  antes de D fue con ese club, en los últimos 365 días;
- valor de cada jugador = su última tasación de Transfermarkt con fecha < D (máx. 2 años de antigüedad);
- valor del once titular del propio partido (solo para la variante "con alineación", que se conoce ~1 h antes);
- calendario en todas las competiciones (copas y torneos europeos) con partidos de fecha < D.
"""
import numpy as np, pandas as pd, pickle
from collections import defaultdict
from experimentos_v2.tm_map import TM2FD

TM = 'data/transfermarkt/'

def construir(F, mp):
    team2cid = {t: c for c, t in mp.items()}
    games = pd.read_csv(TM + 'games.csv.gz', usecols=['game_id','competition_id','date','home_club_id','away_club_id','home_club_goals','away_club_goals'])
    games['date'] = pd.to_datetime(games.date)
    lu = pd.read_csv(TM + 'game_lineups.csv.gz', usecols=['date','game_id','player_id','club_id','type'])
    lu['date'] = pd.to_datetime(lu.date)
    pv = pd.read_csv(TM + 'player_valuations.csv.gz', usecols=['player_id','date','market_value_in_eur'])
    pv['date'] = pd.to_datetime(pv.date)
    # partido fd -> game_id TM (para el once titular)
    g = games[games.competition_id.isin(TM2FD)].assign(div=lambda x: x.competition_id.map(TM2FD))
    key = {}
    for r in g.itertuples(index=False):
        key[(r.div, r.home_club_id, r.away_club_id, r.date)] = r.game_id
    starters = lu[lu.type == 'starting_lineup'].groupby('game_id').player_id.apply(list).to_dict()
    # calendario de todas las competiciones por club
    cal = defaultdict(list)
    for r in games.itertuples(index=False):
        cal[r.home_club_id].append(r.date); cal[r.away_club_id].append(r.date)
    cal = {c: np.array(sorted(set(v)), dtype='datetime64[ns]') for c, v in cal.items()}

    Q = F[['date','div','home','away']].copy()
    Q['ch'] = Q.home.map(team2cid); Q['ca'] = Q.away.map(team2cid)
    Q = Q[Q.ch.notna() & Q.ca.notna() & (Q.date >= '2012-07-01')]
    # flujo cronológico de eventos
    ev_l = lu[['date','player_id','club_id']].sort_values('date').values
    ev_v = pv[['date','player_id','market_value_in_eur']].sort_values('date').values
    il = iv = 0
    last = {}            # jugador -> (club, fecha)
    members = defaultdict(set)
    val = {}             # jugador -> (valor, fecha)
    out = {}
    def plantilla(c, D):
        lim = D - np.timedelta64(365, 'D'); lv = D - np.timedelta64(730, 'D')
        vs = [val[p][0] for p in members.get(c, ()) if last[p][1] >= lim and p in val and val[p][1] >= lv]
        vs.sort(reverse=True)
        return vs
    def valor_xi(ps, D):
        lv = D - np.timedelta64(730, 'D')
        vs = [val[p][0] for p in ps if p in val and val[p][1] >= lv]
        return vs
    for D, grp in Q.groupby('date', sort=True):
        D64 = np.datetime64(D)
        while il < len(ev_l) and ev_l[il][0] < D:
            _, p, c = ev_l[il]; o = last.get(p)
            if o is not None and o[0] != c: members[o[0]].discard(p)
            last[p] = (c, np.datetime64(ev_l[il][0])); members[c].add(p); il += 1
        while iv < len(ev_v) and ev_v[iv][0] < D:
            _, p, v = ev_v[iv]; val[p] = (v, np.datetime64(ev_v[iv][0])); iv += 1
        for r in grp.itertuples():
            res = {}
            for lado, c in (('h', int(r.ch)), ('a', int(r.ca))):
                vs = plantilla(c, D64)
                res[f'sq18_{lado}'] = sum(vs[:18]) if len(vs) >= 11 else np.nan
                res[f'sq11_{lado}'] = sum(vs[:11]) if len(vs) >= 11 else np.nan
                res[f'nsq_{lado}'] = len(vs)
                cd = cal.get(c)
                prev = cd[cd < D64] if cd is not None else []
                res[f'restall_{lado}'] = (D64 - prev[-1]) / np.timedelta64(1, 'D') if len(prev) else np.nan
                res[f'n14all_{lado}'] = int((prev >= D64 - np.timedelta64(14, 'D')).sum()) if len(prev) else 0
            gid = None
            for sh in (0, -1, 1):
                gid = key.get((r.div, int(r.ch), int(r.ca), D + pd.Timedelta(days=sh)))
                if gid is not None: break
            if gid is not None:
                xi = lu_xi = starters.get(gid)
                if xi:
                    # once titular de cada club en ese partido
                    pass
            res['gid'] = gid
            out[r.Index] = res
    X = pd.DataFrame.from_dict(out, orient='index')
    # once titular: valor con tasaciones < D (se calcula aparte con el mismo flujo)
    return X, starters, lu, pv

def valor_once(F, X, lu, pv):
    """Valor del once titular de cada club en el propio partido, con tasaciones de fecha < D."""
    st = lu[lu.type == 'starting_lineup'][['game_id','player_id','club_id']]
    q = X[['gid']].dropna().astype({'gid': int}).join(F[['date']])
    st = st.merge(q.reset_index().rename(columns={'index':'fidx','gid':'game_id'}), on='game_id')
    pv = pv.sort_values('date')
    st = st.sort_values('date')
    st = pd.merge_asof(st, pv.rename(columns={'date':'vdate'}), left_on='date', right_on='vdate', by='player_id',
                       allow_exact_matches=False)
    st.loc[(st.date - st.vdate).dt.days > 730, 'market_value_in_eur'] = np.nan
    agg = st.groupby(['fidx','club_id']).agg(xi=('market_value_in_eur','sum'), nxi=('player_id','size'),
                                             nval=('market_value_in_eur','count')).reset_index()
    return agg
