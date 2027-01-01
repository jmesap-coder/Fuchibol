from exp import *
F0,_=motor(G,False); F1,_=motor(G,True); x0,x1=X(F0),X(F1); S=range(2015,2023); T3=['ARG','BRA','COL']
for x in (x0,x1):
    x['subeC']=x.sube*x.COL; x['bajaC']=x.baja*x.COL
    x['descL']=0
R=wf(F0,x0,None,T3,S); G1=wf(F1,x1,None,T3,S); g=F0.loc[R.index]; ok=g.mk_loc.notna(); mk=g[ok][['mk_loc','mk_emp','mk_vis']]; r2=R[ok]; print(ok.groupby(g['div']).sum()); cmp(F0,'mercado vs base',mk.set_axis([0,1,2],axis=1),r2); cmp(F0,'mercado vs gen+tiros',mk.set_axis([0,1,2],axis=1),G1[ok])
cmp(F1,'gen+tiros',G1,R)
col=wf(F0,x0,['elo_d','log_lam'],['COL'],S,l2=10,base='nada'); cmp(F0,'COL cabeza actual',col,G1.loc[col.index])
print('--- contra gen+tiros')
for nom,cols in (('sube',['sube']),('sube,baja',['sube','baja']),('ldist',['ldist']),('dist',['dist']),('clasico',['clasico']),('sube,ldist',['sube','ldist']),('sube baja ldist',['sube','baja','ldist']),('sube ldist clasico',['sube','ldist','clasico'])):
    for l2 in (100,1000): 
        cmp(F1,f'{nom} l2={l2} juntas',wf(F1,x1,cols,T3,S,l2=l2),G1)
    a=pd.concat([wf(F1,x1,cols,[d],S,l2=100) for d in T3]); cmp(F1,f'{nom} por liga',a.loc[G1.index],G1)
