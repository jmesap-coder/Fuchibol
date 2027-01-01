import json,subprocess,time,os,sys
from concurrent.futures import ThreadPoolExecutor
B='https://site.api.espn.com/apis/site/v2/sports/soccer/'
def una(t):
    lg,y,m=t; f=f'/tmp/w/espn/{lg}_{y}{m:02d}.json'
    if os.path.exists(f): return
    for k in range(4):
        o=subprocess.run(['curl','-s','-m','60',f'{B}{lg}/scoreboard?dates={y}{m:02d}&limit=500'],capture_output=True)
        try: d=json.loads(o.stdout); d['events']; break
        except Exception: d=None; time.sleep(2+3*k)
    if d is None: print('falla',t); return
    out=[]
    for e in d['events']:
        c=e['competitions'][0]
        out.append(dict(id=e['id'],date=e['date'],season=e.get('season'),status=e['status'],competitions=[dict(venue=c.get('venue'),status=c['status'],neutralSite=c.get('neutralSite'),altGameNote=c.get('altGameNote'),details=c.get('details'),
          competitors=[dict(id=x['id'],homeAway=x['homeAway'],score=x.get('score'),shootoutScore=x.get('shootoutScore',0),team={k:v for k,v in x['team'].items() if k in('id','displayName','abbreviation','color','alternateColor')},statistics=x.get('statistics')) for x in c['competitors']])]))
    json.dump(dict(leagues=[{'id':d['leagues'][0]['id']}] if d.get('leagues') else [],events=out),open(f,'w'))
T=[(l,y,m) for l in sys.argv[1:] for y in range(2019,2025) for m in range(1,13)]
with ThreadPoolExecutor(6) as ex: list(ex.map(una,T))
