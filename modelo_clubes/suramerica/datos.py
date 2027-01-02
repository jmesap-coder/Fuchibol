import sys,collections; sys.path.insert(0,'/home/user/fuchibol/modelo_clubes')
import pandas as pd,numpy as np
from clubes.actualizar import convertir_football_data
# ciudad: lat, lon, altura (m)
C=dict(ba=(-34.6,-58.45,20),laplata=(-34.9,-57.95,15),junin=(-34.6,-60.95,80),parana=(-31.7,-60.5,70),santafe=(-31.6,-60.7,20),rosario=(-32.9,-60.7,25),cordoba=(-31.4,-64.2,390),rioc=(-33.1,-64.35,440),
 mendoza=(-32.9,-68.85,770),sanjuan=(-31.5,-68.5,640),santiago=(-27.8,-64.25,190),tucuman=(-26.8,-65.2,430),bahia=(-38.7,-62.3,20),mardel=(-38,-57.6,20),rafaela=(-31.25,-61.5,100),garupa=(-27.5,-55.85,130),
 rio=(-22.9,-43.2,10),sp=(-23.55,-46.63,760),santos=(-23.95,-46.33,5),bh=(-19.9,-43.95,850),poa=(-30,-51.2,10),caxias=(-29.2,-51.2,780),curitiba=(-25.45,-49.25,930),goiania=(-16.7,-49.25,750),salvador=(-12.95,-38.5,10),
 recife=(-8.05,-34.9,5),fortaleza=(-3.75,-38.5,15),floripa=(-27.6,-48.55,5),joinville=(-26.3,-48.85,5),cuiaba=(-15.6,-56.1,165),campinas=(-22.9,-47.05,680),belem=(-1.45,-48.5,10),braganca=(-22.95,-46.55,820),maceio=(-9.65,-35.7,10),
 mirassol=(-20.8,-49.5,590),chapeco=(-27.1,-52.6,670),criciuma=(-28.7,-49.4,45),
 monteria=(8.75,-75.9,18),bquilla=(10.95,-74.8,20),smarta=(11.24,-74.2,6),cali=(3.43,-76.54,1000),medellin=(6.25,-75.59,1500),manizales=(5.06,-75.49,2150),bogota=(4.65,-74.08,2560),cartagena=(10.4,-75.5,5),tunja=(5.54,-73.35,2780),
 neiva=(2.93,-75.28,440),pasto=(1.2,-77.28,2530),pereira=(4.8,-75.75,1350),armenia=(4.5,-75.7,1480),ibague=(4.43,-75.2,1200),cucuta=(7.9,-72.5,320),bmanga=(7.13,-73.12,950),villavo=(4.14,-73.63,460),bbermeja=(7.06,-73.86,80),
 vupar=(10.46,-73.25,180),rionegro=(6.15,-75.4,2120),tulua=(4.09,-76.2,970))
S={'ba':'Huracan;Barracas Central;Temperley;Independiente;Lanus;Racing Club;River Plate;Dep. Riestra;San Lorenzo;Velez Sarsfield;Banfield;Nueva Chicago;Arsenal Sarandi;Quilmes;Argentinos Jrs;Boca Juniors;Chacarita Juniors;Platense;Tigre;Defensa y Justicia;All Boys;Almirante Brown',
 'junin':'Sarmiento Junin','parana':'Patronato','garupa':'Crucero del Norte','mendoza':'Gimnasia Mendoza;Godoy Cruz;Ind. Rivadavia','santiago':'Central Cordoba','rosario':'Newells Old Boys;Rosario Central','tucuman':'San Martin T.;Atl. Tucuman','cordoba':'Talleres Cordoba;Instituto;Belgrano','rioc':'Estudiantes Rio Cuarto','santafe':'Union de Santa Fe;Colon Santa Fe','bahia':'Olimpo Bahia Blanca','sanjuan':'San Martin S.J.','laplata':'Estudiantes L.P.;Gimnasia L.P.','mardel':'Aldosivi','rafaela':'Atl. Rafaela'}
S2={'goiania':'Atletico GO;Goias','joinville':'Joinville','cuiaba':'Cuiaba','poa':'Internacional;Gremio','bh':'Cruzeiro;America MG;Atletico-MG','sp':'Sao Paulo;Palmeiras;Portuguesa;Corinthians','santos':'Santos','rio':'Fluminense;Vasco;Botafogo RJ;Flamengo RJ','curitiba':'Parana;Coritiba;Athletico-PR','salvador':'Vitoria;Bahia','campinas':'Ponte Preta','floripa':'Figueirense;Avai','recife':'Santa Cruz;Sport Recife;Nautico','belem':'Remo','braganca':'Bragantino','caxias':'Juventude','fortaleza':'Fortaleza;Ceara','maceio':'CSA','mirassol':'Mirassol','chapeco':'Chapecoense-SC','criciuma':'Criciuma'}
S3={'monteria':'Jaguares','bquilla':'Uniautonoma;Junior','smarta':'Union Magdalena','cali':'Deportivo Cali;America de Cali','medellin':'Medellin;Atletico Nacional;Envigado;Itagui Leones','manizales':'Once Caldas','bogota':'Fortaleza CEIF;Millonarios;Santa Fe;La Equidad;Tigres FC','cartagena':'Real Cartagena','tunja':'Boyaca Chico;Patriotas','neiva':'Atletico Huila','pasto':'Pasto','pereira':'Pereira','armenia':'Deportes Quindio','ibague':'Tolima','cucuta':'Cucuta','bmanga':'Bucaramanga','villavo':'Llaneros','tulua':'Cortulua'}
SEDE={f'{p}|{t}':c for p,s in (('ARG',S),('BRA',S2),('COL',S3)) for c,l in s.items() for t in l.split(';')}
def sede(k,f):
    if k=='COL|Alianza FC': return 'bbermeja' if f<pd.Timestamp('2024-01-01') else 'vupar'
    if k=='COL|Aguilas Doradas': return 'medellin' if f<pd.Timestamp('2014-07-01') else 'pereira' if f<pd.Timestamp('2015-07-01') else 'rionegro' if f<pd.Timestamp('2026-01-01') else 'medellin'
    return SEDE.get(k)
def dist(a,b):
    (x,y,_),(u,v,_)=C[a],C[b]; r=np.radians; h=np.sin(r(u-x)/2)**2+np.cos(r(x))*np.cos(r(u))*np.sin(r(v-y)/2)**2
    return 12742*np.arcsin(np.sqrt(h))
NOM={'9773':'Patriotas','5482':'Atletico Huila','9767':'Cortulua','17080':'Uniautonoma','9770':'Tigres FC','9769':'Itagui Leones'}
Z={'ARG':'America/Argentina/Buenos_Aires','BRA':'America/Sao_Paulo','COL':'America/Bogota'}
def cargar():
    E=pd.read_pickle('/tmp/w/espn.pkl'); E=E[E.st.isin(['STATUS_FULL_TIME'])|(E.st.eq('STATUS_FINAL_PEN')&E.lg.eq('col.1'))].copy(); E['div']=E.lg.map({'arg.1':'ARG','arg.copa_lpf':'ARG','bra.1':'BRA','col.1':'COL'})
    L=E[E['div'].notna()].copy(); L['dia']=pd.NaT
    L['dia']=[t.tz_convert(Z[d]).tz_localize(None).normalize() for t,d in zip(L.t,L['div'])]
    X=[]
    for d in ('ARG','BRA'):
        r=pd.read_csv(f'/tmp/w/fd_{d}.csv').dropna(how='all'); o=convertir_football_data(f'/tmp/w/fd_{d}.csv'); r=r.loc[o.index]
        for a,b in (('OddHome','H'),('OddDraw','D'),('OddAway','A')): o[a]=pd.to_numeric(r['PSC'+b],errors='coerce').fillna(pd.to_numeric(o[a],errors='coerce')).fillna(pd.to_numeric(r['AvgC'+b],errors='coerce'))
        o=o[o.Division==d]; o['dia']=pd.to_datetime(o.MatchDate); o['div']=d; X.append(o)
    F=pd.concat(X)
    F['home']=F['div']+'|'+F.HomeTeam.str.strip(); F['away']=F['div']+'|'+F.AwayTeam.str.strip()
    F=F.replace({'home':{'ARG|Colon Santa FE':'ARG|Colon Santa Fe'},'away':{'ARG|Colon Santa FE':'ARG|Colon Santa Fe'}})
    F=F.rename(columns=dict(FTHome='hg',FTAway='ag')).drop_duplicates(['dia','home','away'])
    idx=collections.defaultdict(list)
    for i,r in enumerate(F[['div','dia','hg','ag','home','away']].itertuples(index=False)): idx[r[0],r[1],r[2],r[3]].append((r[4],r[5]))
    V=collections.defaultdict(collections.Counter)
    for r in L[L['div']!='COL'].itertuples():
        for k in (-1,0,1):
            for h,a in idx.get((r.div,r.dia+pd.Timedelta(days=k),r.hg,r.ag),[]): V[r.div,r.h][h]+=1; V[r.div,r.a][a]+=1
    M={k:v.most_common(1)[0][0] for k,v in V.items() if v.most_common(1)[0][1]>=5}
    def cl(d,i,k): return (k or 'COL|'+NOM.get(i,'?')) if d=='COL' else M.get((d,i))
    k0=lambda x: x if isinstance(x,str) else None
    L['home']=[cl(d,i,k0(k)) for d,i,k in zip(L['div'],L.h,L.hk)]; L['away']=[cl(d,i,k0(k)) for d,i,k in zip(L['div'],L.a,L.ak)]
    L=L[L.home.notna()&L.away.notna()]
    pos=collections.defaultdict(list)
    for r in L[L['div']!='COL'].itertuples(): pos[r.home,r.away].append(r)
    Q=['hsot','asot','hsh','ash','hco','aco']; out=[]
    for r in F.itertuples():
        c=[x for x in pos.get((r.home,r.away),[]) if abs((x.dia-r.dia).days)<=3 ]
        out.append([getattr(c[0],q) for q in Q]+[c[0].t] if c else [np.nan]*6+[pd.NaT])
    F[Q+['t']]=pd.DataFrame(out,index=F.index)
    inv=lambda s: 1/pd.to_numeric(s).where(lambda x:x>1)
    F['ov']=inv(F.OddHome)+inv(F.OddDraw)+inv(F.OddAway)
    for a,b in (('mk_loc','OddHome'),('mk_emp','OddDraw'),('mk_vis','OddAway')): F[a]=inv(F[b])/F.ov
    G=pd.concat([F[['div','dia','home','away','hg','ag','t','mk_loc','mk_emp','mk_vis']+Q].assign(tk=F.MatchTime),L[L['div']=='COL'][['div','dia','home','away','hg','ag','t']+Q]],ignore_index=True)
    G=G.rename(columns=dict(dia='date',hsot='hst',asot='ast')); G['tk']=G.tk.fillna(G.t.astype(str).str[11:19]); G=G.drop_duplicates(['date','home','away']).sort_values(['date','tk','div']).reset_index(drop=True)
    G['hg']=G.hg.astype(int);G['ag']=G.ag.astype(int);G['y']=np.select([G.hg>G.ag,G.hg==G.ag],[0,1],2)
    G['nivel']=1;G['region']='SAM';G['pais']=G['div'];G['temp_motor']=np.where(G['div']=='BRA',G.date.dt.year,-1); G['temporada']=np.where(G.date.dt.month>=7,G.date.dt.year,G.date.dt.year-1)
    sh=[sede(k,f) for k,f in zip(G.home,G.date)]; sa=[sede(k,f) for k,f in zip(G.away,G.date)]
    print('sin sede',sorted({k for k,s in zip(list(G.home)+list(G.away),sh+sa) if s is None}))
    G['alt_h']=[C[s][2] if s else np.nan for s in sh]; G['alt_a']=[C[s][2] if s else np.nan for s in sa]; G['dist']=[dist(x,y) if x and y else np.nan for x,y in zip(sh,sa)]
    # partidos de cualquier competición (liga+copas) para descanso
    E['home']=E.hk;E['away']=E.ak
    return G,E
if __name__=='__main__':
    G,E=cargar(); G.to_pickle('/tmp/w/G.pkl')
    print(G.groupby(['div',G.date.dt.year]).agg(n=('hg','size'),sot=('hst','count'),mk=('mk_loc','count')).unstack(0).to_string())
