from cop import *; from exp import *
import clubes.features as ff
# fuerza en tiros (ataque+defensa) antes de cada partido de liga
m=Motor(); S={}
import collections
S=collections.defaultdict(list)
for r in G[['date','div','nivel','home','away','temp_motor','hg','ag']+Q].itertuples(index=False):
    m.features(*r[:6]); d=(r[0]-pd.Timestamp('1970-01-01')).days
    for t in r[3:5]: S[t].append((d,m.satt[t]+m.sdfn[t] if m.sn[t]>=8 else 0., m.tiros.att[t]+m.tiros.dfn[t] if m.tiros.n[t]>=8 else 0.))
    q=r[8:]; m.actualizar(r[0],r[1],r[3],r[4],r[6],r[7],q[0],q[1]); m.tiros.actualizar(r[1],r[3],r[4],q[2],q[3]); m.corners.actualizar(r[1],r[3],r[4],q[4],q[5])
F0,_=motor(G,False); ms,pais,mp,el,nom=partidos(F0)
def fz(t,dia):
    v=S.get(mp.get(t),[]); i=bisect.bisect_right([x[0] for x in v],dia)
    if i<len(v) and v[i][0]-dia<40: return v[i][1:]
    return v[i-1][1:] if i and dia-v[i-1][0]<200 else (0.,0.)
for x in ms:
    a,b=fz(x['h'],x['dia']),fz(x['a'],x['dia']); x['sot'],x['sh']=a[0]-b[0],a[1]-b[1]
    x['sube3']=max(x['alta']-0,0) if x['sube']==0 else min(x['sube'],x['alta'])
    x['sube3']=min(x['sube'],x['alta'])
c=[dia(f'{y}-{m}-01') for y in range(2015,2024) for m in ('01','07')][:-1]
b,_=recorrer(ms,pais,c)
for ex in (['sube3'],['sot'],['sh'],['sot','sh'],['sube3','sot'],['sube3','baja','sot'],['alta','sot']):
    p,mo=recorrer(ms,pais,c,ex=ex,l_ex=10.); d=p-b; print(ex,mo.V.round(3),f'{p.mean():.4f} {d.mean()*1e4:+.1f} (z {d.mean()/d.std()*len(d)**.5:+.1f})')
