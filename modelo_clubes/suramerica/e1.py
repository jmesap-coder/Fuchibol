from exp import *
F0,_=motor(G,False); F1,_=motor(G,True); x0,x1=X(F0),X(F1); S=range(2015,2023)
AB=['ARG','BRA']; T3=AB+['COL']
R=wf(F0,x0,None,T3,S); print(len(R)); mk=F0.loc[R.index]; ok=mk.mk_loc.notna(); print('mercado ARG/BRA',{d:-np.log(np.where(g.y==0,g.mk_loc,np.where(g.y==1,g.mk_emp,g.mk_vis))).mean() for d,g in mk[ok].groupby('div')})
cmp(F0,'base general sin tiros',R,R)
cmp(F1,'general con tiros (europa)',wf(F1,x1,None,T3,S),R)
col=wf(F0,x0,['elo_d','log_lam'],['COL'],S,l2=10,base='nada'); cmp(F0,'COL cabeza actual',col,R.loc[col.index])
TI=['log_sot','log_sh','log_co']; FU=['elo_d','log_lam','pi_gd']; VI=['sube','baja','ldist']
for nom,F,x,cols in (('recal',F0,x0,['ARG','BRA','COL']),('recal+fuerza',F0,x0,T3+FU),('tiros: recal',F1,x1,T3),('tiros: +TI',F1,x1,T3+TI),('tiros: +TI+FU',F1,x1,T3+TI+FU),('tiros+viaje',F1,x1,T3+TI+FU+VI),('sin tiros+viaje',F0,x0,T3+FU+VI),('todo V3',F1,x1,T3+M.TODAS_V3),('todo+viaje',F1,x1,T3+M.TODAS_V3+VI)):
    for l2 in (30,300): cmp(F,f'{nom} l2={l2}',wf(F,x,cols,T3,S,l2=l2),R)
