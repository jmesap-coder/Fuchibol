"""Edad media del once titular (Transfermarkt): fecha de nacimiento -> edad el día del partido."""
import numpy as np, pandas as pd
def construir(F, TMX):
    lu = pd.read_csv('data/transfermarkt/game_lineups.csv.gz', usecols=['game_id','player_id','club_id','type'])
    lu = lu[lu.type == 'starting_lineup']
    pl = pd.read_csv('data/transfermarkt/players.csv.gz', usecols=['player_id','date_of_birth']); pl['dob'] = pd.to_datetime(pl.date_of_birth, errors='coerce')
    lu = lu.merge(pl[['player_id','dob']], on='player_id', how='left')
    import pickle; mp = pickle.load(open('experimentos_v2/cache/map.pkl','rb')); t2c = {t: c for c, t in mp.items()}
    q = TMX[['gid']].dropna().astype(int).join(F[['date','home','away']])
    q['ch'] = q.home.map(t2c); q['ca'] = q.away.map(t2c)
    lu = lu.merge(q.reset_index().rename(columns={'index':'fidx','gid':'game_id'})[['fidx','game_id','date','ch','ca']], on='game_id')
    lu['edad'] = (lu.date - lu.dob).dt.days / 365.25
    lu['lado'] = np.where(lu.club_id == lu.ch, 'h', np.where(lu.club_id == lu.ca, 'a', None))
    lu = lu.dropna(subset=['lado'])
    g = lu.groupby(['fidx','lado']).edad.agg(['mean', lambda x: ((x - 27) ** 2).mean(), 'count']).unstack()
    g.columns = [f'{a}_{b}' for a, b in g.columns]
    X = pd.DataFrame(index=g.index)
    for s in 'ha':
        ok = g[f'count_{s}'] >= 10
        X[f'edad_{s}'] = g[f'mean_{s}'].where(ok); X[f'edad2_{s}'] = g[f'<lambda_0>_{s}'].where(ok)
    return X
