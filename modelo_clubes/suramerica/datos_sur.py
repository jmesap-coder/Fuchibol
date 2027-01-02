# arma modelo_clubes/data/{suramerica,conmebol,suramerica_elo_arg}.csv
from cop import *; from exp import *
import os; D='/tmp/mod/data'; os.makedirs(D,exist_ok=True)
G['hora']=G.tk.fillna('').astype(str).str[:8]
co=G['div']=='COL'; G.loc[co,'hora']=[t.tz_convert('America/Bogota').strftime('%H:%M:%S') for t in G.t[co]]
G[['date','hora','div','home','away','hg','ag']+Q+['alt_h','alt_a','dist','mk_loc','mk_emp','mk_vis']].round(5).to_csv(D+'/suramerica.csv',index=False)
F,_=motor(G[G['div']=='ARG'],False); d=[(x-pd.Timestamp('1970-01-01')).days for x in F.date]
pd.DataFrame(dict(club=[*F.home,*F.away],dia=d+d,elo=[*F.elo_h,*F.elo_a])).round(2).to_csv(D+'/suramerica_elo_arg.csv',index=False)
F0,_=motor(G,False); import cop
ms,pais,mp,el,nom=partidos(F0,True)
pd.DataFrame([dict(id=m['id'],copa=m['copa'],etapa=m['etapa'],dia=m['dia'],h=m['h'],a=m['a'],hn=nom[m['h']],an=nom[m['a']],ph=pais[m['h']],pa=pais[m['a']],gh=m['gh'],ga=m['ga'],neutral=int(m['neutral']),alt_h=m['kh'],alt_a=m['ka'],alt_h_club=m['uh'],alt_a_club=m['ua']) for m in ms]).to_csv(D+'/conmebol.csv',index=False)
