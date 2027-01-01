import sys,types; sys.path.insert(0,'/home/user/fuchibol/android/herramientas')
import numpy as np,pandas as pd,collections,bisect,datetime as dt
from scipy.optimize import minimize
import copas as CP
ALT={'Cochabamba':2570,'El Alto, La Paz.':4090,'La Paz':3640,'Oruro':3700,'Potosí':3900,'Sucre':2800,'Tarija':1870,'Calama':2260,'El Salvador':2400,'Ambato':2580,'Cuenca':2560,'Loja':2060,'Quito':2850,'Riobamba':2750,'Sangolqui':2500,
 'Bogota':2560,'Bogotá':2560,'Manizales':2150,'Pasto':2530,'Rionegro':2120,'Medellin':1500,'Medellín':1500,'Envigado':1570,'Itagui':1550,'Tunja':2780,'Ibague':1200,'Ibagué':1200,'Pereira':1350,'Cali':1000,'Bucaramanga':950,
 'Arequipa':2335,'Cajamarca':2720,'Cusco':3400,'Cuzco':3400,'Huancayo':3260,'Huánuco':1900,'Juliaca':3825,'Mérida':1600,'Caracas':900,'San Cristóbal':825,'Valera':550,'Mexico City':2240,'Toluca':2660,'Puebla':2135,'Morelia':1920,'León de los Aldamas':1815,'Guadalajara':1560,'Torreón':1120,
 'Belo Horizonte':850,'Sao Paulo':760,'São Paulo':760,'Curitiba':930,'Bragança Paulista':820,'Goiãnia':750,'Goiania':750,'Campinas':680,'Ponte Preta':680,'Mendoza':770,'Santiago':550,'Córdoba':390,'Chapecó':670}
# estadios que la fuente ubica en otra ciudad (los de Guayaquil salen en Quito, el de Sucre en Cochabamba)
VEN={'Estadio George Capwell Banco del Austro':0,'Estadio Banco Pichincha':0,'Estadio Christian Benítez Betancourt':0,'Estadio Alberto Spencer':0,'Estadio Olímpico Patria':2800}
def partidos(F,crudo=False):
    ms,nom,_=CP.partidos('/tmp/w/cmb'); sede=_
    D=pd.read_pickle('/tmp/w/espn.pkl').set_index('id'); ids=D
    s=collections.defaultdict(list)
    for r in F.itertuples(): d=(r.date-pd.Timestamp('1970-01-01')).days; s[r.home].append((d,r.elo_h)); s[r.away].append((d,r.elo_a))
    import json; mp=json.load(open('/home/user/fuchibol/android/app/src/main/assets/datos/espn.json'))['equipos']
    mp={k:v for k,v in mp.items() if v[:3] in('ARG','BRA','COL')}
    import datos; mp.update({k:'COL|'+v for k,v in datos.NOM.items()})
    el=CP.Elos.__new__(CP.Elos); el.s={k:sorted(v) for k,v in s.items()}; el.d={k:[x[0] for x in v] for k,v in el.s.items()}
    pais=CP.preparar(ms,sede,el,mp)
    # ciudad habitual del club hasta la fecha (todas las competiciones), causal
    casa=collections.defaultdict(list)
    for r in D.sort_values('t').itertuples():
        if r.st!='STATUS_SCHEDULED' and isinstance(r.ciudad,str) and r.etapa!='final' and r.ciudad!='Buenos Aires' or (r.pv=='Argentina'): casa[r.h].append(((r.t.tz_localize(None)-pd.Timestamp('1970-01-01')).days,VEN.get(r.vn,ALT.get(r.ciudad,0))))
    def alt(t,dia):
        v=[a for d,a in casa[t] if d<dia][-15:]; return collections.Counter(v).most_common(1)[0][0] if v else np.nan
    for m in ms:
        h,a=alt(m['h'],m['dia']),alt(m['a'],m['dia']); x=0 if m['neutral'] or h!=h or a!=a else (h-a)/1000
        m['sube'],m['baja']=max(x,0),max(-x,0); m['sube2']=max(x-1,0); m['alta']=0 if m['neutral'] or h!=h else max(h/1000-1.5,0)
    if crudo:
        for m in ms:
            h,a=alt(m['h'],m['dia']),alt(m['a'],m['dia']); ok=h==h and a==a; m['kh'],m['ka']=(h/1000,a/1000) if ok else (0,0); m['uh'],m['ua']=alt(m['h'],10**6)/1000,alt(m['a'],10**6)/1000
    return ms,pais,mp,el,nom
class Mod(CP.Modelo):
    def __init__(s,ms,paises,hoy,vida=900,l_pais=2.,l_club=12.,l_club_fuera=3.,ex=(),l_ex=5.,a_fija=None):
        s.ex=list(ex); ms=[m for m in ms if m['dia']<hoy]; s.t={t:i for i,t in enumerate(sorted({m[l] for m in ms for l in 'ha'}))}; s.p={p:i for i,p in enumerate(sorted({paises[t] for t in s.t}))}; s.paises=paises
        s.c={'SA':0}; nt,np_=len(s.t),len(s.p); k=len(s.ex)
        h=np.array([s.t[m['h']] for m in ms]);a=np.array([s.t[m['a']] for m in ms]);ph=np.array([s.p[paises[m['h']]] for m in ms]);pa=np.array([s.p[paises[m['a']]] for m in ms])
        casa=np.array([0. if m['neutral'] else 1. for m in ms]); ed=np.array([(m['eh'] or 0.)-(m['ea'] or 0.) for m in ms]); gh=np.array([m['gh'] for m in ms],float);ga=np.array([m['ga'] for m in ms],float)
        w=.5**((hoy-np.array([m['dia'] for m in ms]))/vida); con={m[l] for m in ms for l in 'ha' if m['e'+l] is not None}; lam=np.array([l_club if t in con else l_club_fuera for t in s.t]); Z=np.array([[m[e] for e in s.ex] for m in ms]).reshape(len(ms),k)
        def f(x):
            A,B,H,V,P,R=x[0],x[1],x[2],x[3:3+k],x[3+k:3+k+np_],x[3+k+np_:]
            D=A*ed+P[ph]-P[pa]+R[h]-R[a]+H*casa+Z@V; lh,la=np.exp(np.clip(B+D/2,-6,3)),np.exp(np.clip(B-D/2,-6,3))
            wa=100. if a_fija else 1.; a0=a_fija or 1.5; wa=1e5 if a_fija else 1.
            v=np.sum(w*(lh-gh*np.log(lh)+la-ga*np.log(la)))+l_pais/2*P@P+np.sum(lam*R*R)/2+(H-.35)**2+wa*(A-a0)**2+l_ex/2*V@V
            rh,ra=w*(lh-gh),w*(la-ga);gd=(rh-ra)/2
            return v,np.r_[gd@ed+2*wa*(A-a0),(rh+ra).sum(),gd@casa+2*(H-.35),Z.T@gd+l_ex*V,np.bincount(ph,gd,np_)-np.bincount(pa,gd,np_)+l_pais*P,np.bincount(h,gd,nt)-np.bincount(a,gd,nt)+lam*R]
        x0=np.zeros(3+k+np_+nt); x0[:3]=(a_fija or 1.5),.25,.35; x=minimize(f,x0,jac=True,method='L-BFGS-B',options=dict(maxiter=800,maxfun=1200)).x
        s.A=x[0];s.B=x[1:2];s.H=x[2:3];s.V=x[3:3+k];s.P=x[3+k:3+k+np_];s.R=x[3+k+np_:].copy();s.extra={}
    def d(s,m): return super().d(m)+sum(v*m[e] for v,e in zip(s.V,s.ex))
def recorrer(ms,pais,cortes,**kw):
    out=[]
    for i in range(len(cortes)-1):
        mo=Mod(ms,pais,cortes[i],**kw)
        for m in ms:
            if cortes[i]<=m['dia']<cortes[i+1]: d=mo.d(m); lh,la=mo.lams(m,d); out.append(-np.log(CP.tres(lh,la)[CP.y(m)])); mo.aprender(m,CP.APRENDE)
    return np.array(out),mo
dia=lambda s:(pd.Timestamp(s)-pd.Timestamp('1970-01-01')).days
if __name__=='__main__':
    from exp import *
    F0,_=motor(G,False); ms,pais,mp,el,nom=partidos(F0); print(len(ms),sum(m['sube']>1 for m in ms),sum(m['baja']>1 for m in ms))
    c=[dia(f'{y}-{m}-01') for y in range(2015,2024) for m in ('01','07')][:-1]
    b,_=recorrer(ms,pais,c); te=[m for m in ms if c[0]<=m['dia']<c[-1]]; al=np.array([m['sube']>1 or m['baja']>1 for m in te]); print('base',len(b),b.mean().round(4),'altura',al.sum(),b[al].mean().round(4))
    for ex in (['sube'],['baja'],['sube','baja'],['alta'],['sube2'],['sube','baja','sube2']):
        for l in (3.,30.):
            p,mo=recorrer(ms,pais,c,ex=ex,l_ex=l); d=p-b; print(ex,l,mo.V.round(3),f'{p.mean():.4f} {d.mean()*1e4:+.1f} (z {d.mean()/d.std()*len(d)**.5:+.1f}) altura {d[al].mean()*1e4:+.1f}')
