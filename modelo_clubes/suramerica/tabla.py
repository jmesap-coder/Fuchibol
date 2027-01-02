import json,glob,os,collections,pandas as pd,numpy as np
ids=json.load(open('/home/user/fuchibol/android/app/src/main/assets/datos/espn.json'))['equipos']
Z={'arg.1':'America/Argentina/Buenos_Aires','bra.1':'America/Sao_Paulo','col.1':'America/Bogota'}
filas={}
def n(x):
    try: return float(x)
    except Exception: return np.nan
for f in sorted(glob.glob('/tmp/w/espn/*.json')):
    lg=os.path.basename(f)[:-5].rsplit('_',1)[0]
    for e in json.load(open(f))['events']:
        c=e['competitions'][0]; h,a=sorted(c['competitors'],key=lambda x:x['homeAway']!='home')
        st=c['status']['type']; 
        S=[{s['name']:n(s.get('displayValue')) for s in (x['statistics'] or [])} for x in (h,a)]
        r=dict(id=e['id'],lg=lg,t=pd.Timestamp(e['date']),etapa=(e.get('season') or {}).get('slug'),st=st['name'],h=h['id'],a=a['id'],hn=h['team']['displayName'],an=a['team']['displayName'],
          hg=n(h['score']),ag=n(a['score']),neu=c.get('neutralSite'),ven=(c.get('venue') or {}).get('id'),vn=(c.get('venue') or {}).get('fullName'),ciudad=((c.get('venue') or {}).get('address') or {}).get('city'),pv=((c.get('venue') or {}).get('address') or {}).get('country'))
        for k,q in (('sot','shotsOnTarget'),('sh','totalShots'),('co','wonCorners')):
            x,y=S[0].get(q,np.nan),S[1].get(q,np.nan)
            if not x+y>0: x=y=np.nan
            r['h'+k],r['a'+k]=x,y
        filas[e['id']]=r
D=pd.DataFrame(filas.values()); D['hk']=D.h.map(ids); D['ak']=D.a.map(ids); D.to_pickle('espn.pkl')
