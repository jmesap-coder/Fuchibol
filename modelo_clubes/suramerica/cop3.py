from cop import *; from exp import *
F0,_=motor(G,False); ms,pais,mp,el,nom=partidos(F0)
for m in ms: m['sube3']=min(m['sube'],m['alta'])
for n,a,b in (('seleccion',2015,2023),('prueba',2023,2027)):
    c=[dia(f'{y}-{m}-01') for y in range(a,b+1) for m in ('01','07')]; c=c[:-1] if a==2015 else c[1:]
    r={ }
    for k,kw in (('base',{}),('altura',dict(ex=['sube3'],l_ex=10.)),('base a fija',dict(a_fija=.94536)),('altura a fija',dict(ex=['sube3'],l_ex=10.,a_fija=.94536))): r[k],mo=recorrer(ms,pais,c,**kw); print(n,k,len(r[k]),round(r[k].mean(),4),getattr(mo,'V',''),mo.A)
    d=r['altura a fija']-r['base a fija']; rng=np.random.default_rng(0); bs=[d[rng.integers(0,len(d),len(d))].mean() for _ in range(3000)]; print('  dif',d.mean().round(4),np.percentile(bs,[2.5,97.5]).round(4))
