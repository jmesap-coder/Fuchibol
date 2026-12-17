"""Mapeo de clubes Transfermarkt -> equipos football-data por coincidencia de partidos (liga, fecha, marcador)."""
import pandas as pd, numpy as np
TM2FD = {'GB1':'E0','L1':'D1','IT1':'I1','ES1':'SP1','FR1':'F1','NL1':'N1','PO1':'P1','TR1':'T1',
         'BE1':'B1','GR1':'G1','SC1':'SC0','RU1':'RUS','DK1':'DEN','A1':'AUT','C1':'SUI','PL1':'POL','RO1':'ROM',
         'SE1':'SWE','NO1':'NOR','BRA1':'BRA','ARG1':'ARG','MLS1':'USA','MEX1':'MEX','JAP1':'JAP'}
def mapear(F, games):
    g = games[games.competition_id.isin(TM2FD)].copy()
    g['div'] = g.competition_id.map(TM2FD); g['date'] = pd.to_datetime(g.date)
    f = F[['div','date','home','away','hg','ag']]
    rows = []
    for sh in (0, -1, 1):   # tolerancia de un día por zonas horarias
        gg = g.assign(date=g.date + pd.Timedelta(days=sh))
        m = gg.merge(f, left_on=['div','date','home_club_goals','away_club_goals'], right_on=['div','date','hg','ag'])
        rows.append(m[['home_club_id','away_club_id','home','away']].assign(w=1.0 if sh == 0 else 0.3))
    m = pd.concat(rows)
    v = pd.concat([m[['home_club_id','home','w']].set_axis(['cid','team','w'],axis=1),
                   m[['away_club_id','away','w']].set_axis(['cid','team','w'],axis=1)])
    c = v.groupby(['cid','team']).w.sum().reset_index()
    tot = c.groupby('cid').w.transform('sum')
    c['share'] = c.w / tot
    best = c.sort_values('w').groupby('cid').tail(1)
    best = best[(best.share > 0.5) & (best.w >= 5)]
    # un equipo fd -> un club (el de más votos)
    best = best.sort_values('w').groupby('team').tail(1)
    return dict(zip(best.cid, best.team)), best
