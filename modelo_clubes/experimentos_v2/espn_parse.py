"""Aplana las descargas de ESPN: tabla de partidos y tabla jugador-partido con minutos en cancha."""
import json, gzip, glob, numpy as np, pandas as pd
def f(x):
    try: return float(x)
    except Exception: return np.nan
def parse(path):
    M, P = [], []
    with gzip.open(path, 'rt') as h:
        for l in h:
            d = json.loads(l)
            if 'err' in d or 'eq' not in d: continue
            hm, aw = d['eq'].get('home'), d['eq'].get('away')
            if not hm or not aw: continue
            ts = d.get('ts', {})
            g = lambda t, k: f(ts.get(t, {}).get(k))
            M.append(dict(lg=d['lg'], eid=d['id'], date=d['date'][:10], h_id=hm['id'], a_id=aw['id'], h_n=hm['name'], a_n=aw['name'],
                          hg=f(hm['score']), ag=f(aw['score']), h_sh=g(hm['id'], 'totalShots'), a_sh=g(aw['id'], 'totalShots'),
                          h_sot=g(hm['id'], 'shotsOnTarget'), a_sot=g(aw['id'], 'shotsOnTarget')))
            ent, sal = {}, {}
            for tipo, clk, tid, ps in d.get('ke', []):
                m = min(max((clk or 0) / 60, 0), 90)
                if tipo == 'Substitution' and len(ps) >= 2: ent[ps[0]] = m; sal[ps[1]] = m
                elif tipo == 'Red Card' and ps: sal[ps[0]] = m
            for tid, ros in d.get('ros', {}).items():
                for p in ros:
                    st = bool(p.get('st'))
                    if not st and p['id'] not in ent: continue
                    t0 = 0.0 if st else ent[p['id']]; t1 = sal.get(p['id'], 90.0)
                    s = p.get('s', {})
                    P.append(dict(eid=d['id'], tid=tid, pid=p['id'], pos=p.get('pos'), st=st, t0=t0, t1=max(t1, t0),
                                  sh=f(s.get('totalShots')), sot=f(s.get('shotsOnTarget')), gl=f(s.get('totalGoals')), ast=f(s.get('goalAssists')),
                                  sv=f(s.get('saves')), sf=f(s.get('shotsFaced')), gc=f(s.get('goalsConceded'))))
    return pd.DataFrame(M), pd.DataFrame(P)
