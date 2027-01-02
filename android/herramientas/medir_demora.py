# mide, en partidos en juego, cuándo publica un gol cada ruta de ESPN: python3 medir.py FECHA MINUTOS [ligas]
import json,time,sys,datetime as D,urllib.request,gzip,concurrent.futures as F
B='https://site.api.espn.com/apis/site/v2/sports/soccer/all/'
def g(u):
    try:
        r=urllib.request.urlopen(urllib.request.Request(B+u,headers={'User-Agent':'Fuchibol/1.6','Accept-Encoding':'gzip'}),timeout=9); b=r.read()
        return json.loads(gzip.decompress(b) if r.headers.get('Content-Encoding')=='gzip' else b)
    except Exception: return None
fecha,mins=sys.argv[1],float(sys.argv[2]); ligas=set(sys.argv[3].split(',')) if len(sys.argv)>3 else None
dia=g(f'scoreboard?dates={fecha}&limit=500'); I=[e['id'] for e in dia['events'] if e['status']['type']['state']=='in' and (not ligas or e['uid'].split('~')[1][2:] in ligas)][:8]
print('en juego',I,flush=True); vis={}; t0=time.time()
def nota(ruta,i,c,gol):
    k=(i,sum(int(t.get('score') or 0) for t in c['competitors'])); d=vis.setdefault(k,{})
    if ruta not in d: d[ruta]=time.time(); (time.time()-t0>15) and print(D.datetime.utcnow().strftime('%T'),ruta,k,gol,flush=True)
with F.ThreadPoolExecutor(16) as ex:
    while time.time()-t0<mins*60:
        t=time.time(); a=ex.map(lambda i:g('scoreboard/'+i),I); b=ex.map(lambda i:g('summary?event='+i),I)
        for i,x in zip(I,a):
            if x: nota('liviana',i,x['competitions'][0],'')
        for i,x in zip(I,b):
            if x:
                w=[k.get('wallclock') for k in x.get('keyEvents',[]) if k.get('scoringPlay')]; lag=round(time.time()-D.datetime.fromisoformat(w[-1].replace('Z','+00:00')).timestamp()) if w and w[-1] else None
                nota('detalle',i,x['header']['competitions'][0],f'desde el gol: {lag} s')
        time.sleep(max(0,5-(time.time()-t)))
for k,d in vis.items():
    if len(d)==2 and min(d.values())-t0>15: print('DIF liviana-detalle',k,round(d['liviana']-d['detalle'],1))
