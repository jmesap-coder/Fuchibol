"""Experimento 9: tiros al arco por equipo de ESPN para ligas sin ese dato en football-data (ARG, BRA, MEX, ...).
Se rellenan hst/ast (solo se usan para ACTUALIZAR ratings tras el partido) y se reconstruye el motor."""
import sys, warnings, glob, os; sys.path.insert(0,'.'); warnings.filterwarnings('ignore')
from multiprocessing import Pool
import numpy as np, pandas as pd
from clubes.data import cargar; from clubes.features import construir
from clubes import evaluate as E, models as M
from experimentos_v2.espn_parse import parse; from ext.espn_feat import mapear
LIGAS = sys.argv[1].split(',')
SEL = list(range(2014, 2023))
def armar():
    d = cargar(); F0 = pd.read_pickle('results/F.pkl'); n0 = d.hst.notna().sum()
    for lg in LIGAS:
        Mx, _ = parse(f'data/espn/{lg}.jsonl.gz'); mp, ev = mapear(Mx, F0)
        m = Mx.set_index('eid')
        for i, e in ev.items():
            if np.isnan(d.at[i, 'hst']) and e in m.index and not np.isnan(m.at[e, 'h_sot']):
                d.at[i, 'hst'] = m.at[e, 'h_sot']; d.at[i, 'ast'] = m.at[e, 'a_sot']
    print('tiros al arco añadidos:', d.hst.notna().sum() - n0, flush=True)
    F, _ = construir(d); F.to_pickle('experimentos_v2/cache/F_sotam.pkl')
if __name__ == '__main__':
    if not os.path.exists('experimentos_v2/cache/F_sotam.pkl'): armar()
    F = pd.read_pickle('experimentos_v2/cache/F_sotam.pkl')
    R = E.walk_forward(F, lambda: M.Multinomial(M.TODAS_MK), SEL); R.to_pickle('results/oof/x9_sotam.pkl')
    B = pd.read_pickle('results/oof/x4_v2.pkl')
    from clubes.data import LIGAS as L
    divs = {'arg.1':'ARG','bra.1':'BRA','mex.1':'MEX','usa.1':'USA','jpn.1':'JAP','chn.1':'CHN','rus.1':'RUS','pol.1':'POL','nor.1':'NOR','swe.1':'SWE','sui.1':'SUI','den.1':'DEN','aut.1':'AUT','rou.1':'ROM'}
    obj = [divs[l] for l in LIGAS]
    j = B.join(R[['p_loc','p_emp','p_vis']], rsuffix='_n', how='inner')
    for nom, m in [('ligas con tiros nuevos', j['div'].isin(obj).values)] + [(o, (j['div'] == o).values) for o in obj] + [('resto', ~j['div'].isin(obj).values)]:
        y = j.y.values[m]
        a = E.ll_por_partido(j[['p_loc','p_emp','p_vis']].values[m], y); b = E.ll_por_partido(j[['p_loc_n','p_emp_n','p_vis_n']].values[m], y)
        c = E.comparar(b, a, n_boot=1000); print(f"{nom:24s} n={m.sum()} v2={a.mean():.4f} nuevo={b.mean():.4f} d={c['diff']:+.4f} [{c['ic_inf']:+.4f},{c['ic_sup']:+.4f}] p={c['p_valor']:.3g}")
