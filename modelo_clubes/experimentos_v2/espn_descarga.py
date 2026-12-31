"""Descarga de ESPN (API pública del sitio): partidos y estadísticas por jugador. Guarda solo lo necesario."""
import json, subprocess, sys, os, time, gzip
from concurrent.futures import ThreadPoolExecutor
BASE = 'https://site.api.espn.com/apis/site/v2/sports/soccer/'
OUT = 'data/espn/'
def get(u, tries=3):
    for k in range(tries):
        o = subprocess.run(['curl', '-s', '-m', '40', u], capture_output=True)
        try: return json.loads(o.stdout)
        except Exception: time.sleep(2 + 3 * k)
    return None
def eventos(lg, y0=2012, y1=2026):
    ids = {}
    for y in range(y0, y1 + 1):
        for m in range(1, 13):
            sb = get(f'{BASE}{lg}/scoreboard?dates={y}{m:02d}&limit=500')
            for e in (sb or {}).get('events', []):
                if e.get('status', {}).get('type', {}).get('completed'): ids[e['id']] = e['date']
    return ids
def extraer(lg, eid):
    s = get(f'{BASE}{lg}/summary?event={eid}')
    if not s: return None
    try:
        comp = s['header']['competitions'][0]
        eq = {c['homeAway']: dict(id=c['team']['id'], name=c['team']['displayName'], score=c.get('score')) for c in comp['competitors']}
        ts = {}
        for t in s.get('boxscore', {}).get('teams', []):
            ts[t['team']['id']] = {x['name']: x.get('displayValue') for x in t.get('statistics', [])}
        ros = {}
        for r in s.get('rosters', []):
            ros[r['team']['id']] = [dict(id=p['athlete']['id'], n=p['athlete'].get('displayName'), st=p.get('starter'), si=p.get('subbedIn'),
                                         so=p.get('subbedOut'), pos=(p.get('position') or {}).get('abbreviation'),
                                         s={x['name']: x.get('value') for x in p.get('stats', [])}) for p in r.get('roster', [])]
        ke = [(k['type'].get('text'), k.get('clock', {}).get('value'), (k.get('team') or {}).get('id'),
               [p['athlete']['id'] for p in k.get('participants', [])]) for k in s.get('keyEvents', [])
              if k.get('type', {}).get('text') in ('Substitution', 'Red Card', 'Goal', 'Penalty - Scored', 'Own Goal', 'Goal - Header', 'Goal - Free-kick')]
        return dict(lg=lg, id=eid, date=comp.get('date'), eq=eq, ts=ts, ros=ros, ke=ke)
    except Exception as e:
        return dict(lg=lg, id=eid, err=str(e))
if __name__ == '__main__':
    lg = sys.argv[1]; y0 = int(sys.argv[2]) if len(sys.argv) > 2 else 2012
    f = f'{OUT}{lg}.jsonl.gz'
    lock = f'{OUT}{lg}.lock'
    if os.path.exists(lock) or (os.path.exists(f) and lg != 'esp.1'):
        print(lg, 'ya en curso o hecho', flush=True); sys.exit(0)
    open(lock, 'w').close()
    hechos = set()
    if os.path.exists(f):
        with gzip.open(f, 'rt') as h: hechos = {json.loads(l)['id'] for l in h}
    ids = eventos(lg, y0)
    pend = [i for i in ids if i not in hechos]
    print(lg, 'eventos', len(ids), 'pendientes', len(pend), flush=True)
    with gzip.open(f, 'at') as h, ThreadPoolExecutor(4) as ex:
        for r in ex.map(lambda i: extraer(lg, i), pend):
            if r: h.write(json.dumps(r) + '\n')
    print(lg, 'listo', flush=True)
