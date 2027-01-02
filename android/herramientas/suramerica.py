"""Mejora de Suramérica (v4). Cambia solo la Liga BetPlay, el Brasileirão y las copas de la Conmebol; lo demás queda como estaba.

  python3 suramerica.py --modelo <carpeta modelo_clubes>

Lee modelo_clubes/data/suramerica.csv (partidos desde 2012 con tiros y córners de ESPN) y conmebol.csv (copas). Escribe sobre assets/datos:
 - clubes.json: estado de BRA y COL con tiros al arco, tiros totales y córners. COL pasa a usar el modelo general, que le gana a su regresión propia.
 - copas.json: nivel de países y clubes de la Conmebol, y la ventaja de jugar en altura.
 - semilla/ e historial_clubes.tsv: los mismos partidos, ahora con sus tiros.
Argentina no se toca: con tiros mejoró en 2015-2022 pero no en 2023-2026.
"""
import argparse, collections, copy, json, sys
from pathlib import Path
import numpy as np, pandas as pd
ap = argparse.ArgumentParser(); ap.add_argument('--modelo', required=True); A = ap.parse_args(); MOD = Path(A.modelo).resolve()
AQUI = Path(__file__).resolve().parent; sys.path[:0] = [str(MOD), str(AQUI)]
from clubes.sistema import Sistema
from clubes.features import Motor
import copas as CP
DATOS = AQUI.parent / 'app/src/main/assets/datos'; PRUEBAS = AQUI.parent / 'app/src/test/resources'
CIERRE = {'BRA': 20064, 'COL': 20088}   # los partidos posteriores se reproducen en el teléfono: así cuentan como examen del modelo
TIROS = ['hst', 'ast', 'hsh', 'ash', 'hco', 'aco']; EPOCA = pd.Timestamp('1970-01-01')
dia = lambda f: int((f - EPOCA).days)
leer = lambda r: json.loads(Path(r).read_text('utf8'))


def limpio(o):
    if isinstance(o, dict): return {str(k): limpio(v) for k, v in o.items()}
    if isinstance(o, (list, tuple, np.ndarray)): return [limpio(v) for v in o]
    if isinstance(o, np.integer): return int(o)
    if isinstance(o, (float, np.floating)): return None if np.isnan(o) else float(o)
    return o


def guardar(r, o): Path(r).write_text(json.dumps(limpio(o), ensure_ascii=False, separators=(',', ':')), 'utf8')


G = pd.read_csv(MOD / 'data/suramerica.csv', parse_dates=['date'], dtype={'hora': str}); G['hora'] = G.hora.fillna(''); G['dia'] = [dia(f) for f in G.date]
G = G[G['div'].isin(CIERRE)].sort_values(['dia', 'hora', 'div'], kind='stable')
temp = lambda d, f: f.year if d == 'BRA' else -1


def jugar(m, filas, elos=None):
    for r in filas.itertuples():
        x = m.features(r.date, r.div, 1, r.home, r.away, temp(r.div, r.date))
        if elos is not None: elos.append((r.div, r.dia, r.home, r.away, r.hg, r.ag, x['elo_h'], x['elo_a']))
        m.actualizar(r.date, r.div, r.home, r.away, r.hg, r.ag, r.hst, r.ast)
        m.tiros.actualizar(r.div, r.home, r.away, r.hsh, r.ash); m.corners.actualizar(r.div, r.home, r.away, r.hco, r.aco)


antes_cierre = G.dia <= G['div'].map(CIERRE)
m = Motor(); elos = []; jugar(m, G[antes_cierre], elos); base = copy.deepcopy(m); jugar(m, G[~antes_cierre], elos)

# ---------------------------------------------------------------- clubes.json
C = leer(DATOS / 'clubes.json'); previo = copy.deepcopy(C); vivos = {t for t, f in zip([*G.home, *G.away], [*G.date, *G.date]) if f.year >= 2023}; CT = [base.tiros, base.corners]
for d, cierre in CIERRE.items():
    C['ligas'][d].update(ha=base.ha[d], mu=base.mu[d], hadv=base.hadv[d], smu=base.smu[d], shadv=base.shadv[d], empates=base.lg_draw[d], locales=base.lg_home[d],
                         conteos=[[c.mu[d], c.ha[d]] for c in CT], ultima=cierre)
    C['equipos'] = {k: v for k, v in C['equipos'].items() if not k.startswith(d + '|')}
    for t in [t for t in base.elo if t.startswith(d + '|') and (d == 'BRA' or t in vivos)]:
        C['equipos'][t] = [base.elo[t], base.att[t], base.dfn[t], base.satt[t], base.sdfn[t], base.sn[t], base.piH[t], base.piA[t], base.forma[t], base.drawr[t], dia(base.last[t]), base.temp[t],
                           base.div[t][0], base.nprev[t], base.ntemp[t], base.pts_temp[t], list(base.gd5[t]), [dia(x) for x in base.recent[t]][-12:],
                           [[c.att[t], c.dfn[t], c.n[t], c.tp[t]] if c.tp.get(t) is not None else None for c in CT]]
    C['h2h'] = [x for x in C['h2h'] if not x[0].startswith(d + '|')]
    for (a, b), q in base.h2h.items():
        q = [[dia(x), g] for x, g in q if cierre - dia(x) < 7 * 365]
        if a.startswith(d + '|') and q and a in C['equipos'] and b in C['equipos']: C['h2h'].append([a, b, q])
    C['planteles'][d] = {t: dia(f) for t, f in base.div_last[d].items() if cierre - dia(f) < 400}
C['colombia'] = C['general']; guardar(DATOS / 'clubes.json', C)
fuera = [k for k in previo['ligas'] if k not in CIERRE]; pais = lambda k: k.split('|')[0]
assert all(C['ligas'][k] == previo['ligas'][k] and C['planteles'].get(k) == previo['planteles'].get(k) for k in fuera) and C['general'] == previo['general'] and C['goles'] == previo['goles']
assert all(C['equipos'][k] == v for k, v in previo['equipos'].items() if pais(k) not in CIERRE); print('clubes.json: las otras', len(fuera), 'ligas, idénticas')

# ---------------------------------------------------------------- partidos con tiros e historial
n = lambda v: '' if pd.isna(v) else str(int(v))
hist = [l for l in (DATOS / 'semilla/historico.tsv').read_text('utf8').splitlines() if l and not l.startswith('COL\t')]; co = G[(G['div'] == 'COL') & (G.date >= '2023-01-01')]
hist += ['\t'.join(['COL', f'{r.date:%Y-%m-%d}', r.hora[:5], r.home[4:], r.away[4:], str(r.hg), str(r.ag), *(n(getattr(r, k)) for k in TIROS)]) for r in co.itertuples()]
(DATOS / 'semilla/historico.tsv').write_text('\n'.join(hist) + '\n', 'utf8')
por = {(r.dia, r.home[4:], r.away[4:]): r for r in G[G['div'] == 'BRA'].itertuples()}; sal = []; puestos = faltan = 0
for l in (DATOS / 'semilla/resultados.csv').read_text('utf8').splitlines():
    c = l.split(',')
    if c[0] == 'BRA':
        r = por.get((dia(pd.to_datetime(c[1], format='%d/%m/%Y')), c[3], c[4]))
        if r is None or (r.hg, r.ag) != (int(c[5]), int(c[6])): faltan += 1
        else: c[7:13] = [n(getattr(r, k)) for k in TIROS]; puestos += 1
    sal.append(','.join(c))
(DATOS / 'semilla/resultados.csv').write_text('\n'.join(sal) + '\n', 'utf8'); print('BRA con tiros', puestos, 'sin pareja', faltan)
H = [l for l in (DATOS / 'historial_clubes.tsv').read_text('utf8').splitlines() if l and l.split('\t')[0] not in CIERRE]; d23 = dia(pd.Timestamp('2023-01-01'))
H += [f'{d}\t{f}\t{h}\t{a}\t{x}\t{y}\t{e:.0f}\t{g:.0f}' for d, f, h, a, x, y, e, g in elos if d23 <= f <= CIERRE[d]]
(DATOS / 'historial_clubes.tsv').write_text('\n'.join(sorted(H, key=lambda l: int(l.split('\t')[1]))) + '\n', 'utf8')

# ---------------------------------------------------------------- copas de la Conmebol, con altura
K = leer(DATOS / 'copas.json'); ids = leer(DATOS / 'espn.json')['equipos']; U = pd.read_csv(MOD / 'data/conmebol.csv', dtype={'h': str, 'a': str}).sort_values('dia', kind='stable')
serie = collections.defaultdict(list)
for d, f, h, a, _, _, e, g in elos: serie[h].append((f, e)); serie[a].append((f, g))
for r in pd.read_csv(MOD / 'data/suramerica_elo_arg.csv').itertuples(): serie[r.club].append((r.dia, r.elo))
E = CP.Elos.__new__(CP.Elos); E.s = {k: sorted(v) for k, v in serie.items()}; E.d = {k: [x[0] for x in v] for k, v in E.s.items()}
paises = {}; ms = []
for r in U.itertuples():
    q = dict(dia=r.dia, h=r.h, a=r.a, gh=r.gh, ga=r.ga, neutral=bool(r.neutral), sube=0. if r.neutral else max(0., r.alt_h - max(r.alt_a, 1.5)))
    for l in 'ha':
        t = q[l]; paises[t] = getattr(r, 'p' + l); e = E.en(ids[t], r.dia) if t in ids else None; q['e' + l] = None if e is None else (e - 1500) / 400
    ms.append(q)
from scipy.optimize import minimize


def ajustar(ms, hoy, vida=CP.HP['vida'], l_pais=CP.HP['l_pais'], l_club=CP.HP['l_club'], l_fuera=CP.HP['l_club_fuera'], l_alt=10.):
    """El mismo ajuste de copas.py, solo con la Conmebol, con la escala del Elo fija en la de copas.json y el efecto de la altura."""
    ms = [x for x in ms if x['dia'] < hoy]; T = {t: i for i, t in enumerate(sorted({x[l] for x in ms for l in 'ha'}))}; P = {p: i for i, p in enumerate(sorted({paises[t] for t in T}))}
    v = lambda f: np.array([f(x) for x in ms], float); i = lambda f: np.array([f(x) for x in ms])
    h, a = i(lambda x: T[x['h']]), i(lambda x: T[x['a']]); ph, pa = i(lambda x: P[paises[x['h']]]), i(lambda x: P[paises[x['a']]])
    casa, alt, ed = v(lambda x: not x['neutral']), v(lambda x: x['sube']), K['a'] * v(lambda x: (x['eh'] or 0) - (x['ea'] or 0)); gh, ga = v(lambda x: x['gh']), v(lambda x: x['ga'])
    w = .5 ** ((hoy - v(lambda x: x['dia'])) / vida); con = {x[l] for x in ms for l in 'ha' if x['e' + l] is not None}; lam = np.array([l_club if t in con else l_fuera for t in T]); nt, n_ = len(T), len(P)
    def f(z):
        B, H_, V, p, r = z[0], z[1], z[2], z[3:3 + n_], z[3 + n_:]; D = ed + p[ph] - p[pa] + r[h] - r[a] + H_ * casa + V * alt; lh, la = np.exp(B + D / 2), np.exp(B - D / 2)
        rh, ra = w * (lh - gh), w * (la - ga); g = (rh - ra) / 2
        return (w * (lh - gh * np.log(lh) + la - ga * np.log(la))).sum() + l_pais / 2 * p @ p + (lam * r * r).sum() / 2 + (H_ - .35) ** 2 + l_alt / 2 * V * V, \
            np.r_[(rh + ra).sum(), g @ casa + 2 * (H_ - .35), g @ alt + l_alt * V, np.bincount(ph, g, n_) - np.bincount(pa, g, n_) + l_pais * p, np.bincount(h, g, nt) - np.bincount(a, g, nt) + lam * r]
    z = minimize(f, np.r_[.1, .35, 0., np.zeros(n_ + nt)], jac=True, method='L-BFGS-B', options=dict(maxiter=800, maxfun=1200)).x
    return z[0], z[1], z[2], dict(zip(P, z[3:3 + n_])), dict(zip(T, z[3 + n_:]))


hoy = K['cierre'] + 1; B, HH, V, P, R = ajustar(ms, hoy); nombres = dict(zip([*U.h, *U.a], [*U.hn, *U.an])); clave = lambda t: ids.get(t) or f'x{t}|{nombres[t]}'
# el nivel medio de argentinos y brasileños, que son los que van al Mundial de Clubes, queda igual frente a las otras confederaciones
SA = {clave(t): t for t in R if clave(t) in K['clubes'] and paises[t] in K['paises']}; rec = collections.Counter(x[l] for x in ms if hoy - x['dia'] < 4 * 365 for l in 'ha')
viejo = lambda k: K['paises'][K['clubes'][k][0]] + K['clubes'][k][1]
anclas = [(k, t) for k, t in SA.items() if rec[t] and paises[t] in ('ARG', 'BRA')]; corr = np.average([viejo(k) - P[paises[t]] - R[t] for k, t in anclas], weights=[rec[t] for k, t in anclas])
nuevo = copy.deepcopy(K); nuevo['base']['SA'], nuevo['casa']['SA'] = round(float(B), 5), round(float(HH), 5)
sur = {'ARG', 'BRA', 'COL', *('x' + p for p in ('Argentina', 'Bolivia', 'Brazil', 'Chile', 'Colombia', 'Ecuador', 'Paraguay', 'Peru', 'Uruguay', 'Venezuela'))}
for p in sur & set(P) & set(K['paises']): nuevo['paises'][p] = round(float(P[p] + corr), 4)
for k, t in SA.items():
    if K['clubes'][k][0] in sur: nuevo['clubes'][k] = [K['clubes'][k][0], round(float(R[t]), 4)]
ult = {}
for r in U.itertuples(): ult[clave(r.h)] = r.alt_h_club; ult[clave(r.a)] = r.alt_a_club
for r in G[['home', 'alt_h', 'dia']].itertuples(): ult[r.home] = r.alt_h / 1000
nuevo['altura'] = dict(efecto=round(float(V), 4), desde=1.5, km={k: round(float(v), 2) for k, v in sorted(ult.items()) if v == v and v > .5 and (k in nuevo['clubes'] or k in C['equipos'])})
quedan = [k for k in K['viejos'] if pais(k) not in CIERRE]
nuevo['viejos'] = sorted(quedan + [k for k in nuevo['clubes'] if pais(k) in CIERRE and E.en(k, hoy) is None])
assert all(nuevo['clubes'][k] == v for k, v in K['clubes'].items() if v[0] not in sur) and all(nuevo['paises'][k] == v for k, v in K['paises'].items() if k not in sur) and {k: v for k, v in nuevo['base'].items() if k != 'SA'} == {k: v for k, v in K['base'].items() if k != 'SA'}
guardar(DATOS / 'copas.json', nuevo); print('altura', round(V, 3), 'corrección', round(float(corr), 3), 'casa', K['casa']['SA'], '->', nuevo['casa']['SA'], 'base', K['base']['SA'], '->', nuevo['base']['SA'])
print({k: (K['paises'][k], nuevo['paises'][k]) for k in sorted(sur) if k in K['paises']}); print('viejos', set(nuevo['viejos']) ^ set(K['viejos'])); print(nuevo['altura']['km'])

# ---------------------------------------------------------------- sistema de Python y casos de paridad
s = Sistema.cargar(MOD / 'modelos/clubes_v3.joblib')
def injertar(mo):
    """El motor de v3 con BRA y COL de [mo]."""
    o = copy.deepcopy(s.motor)
    for at in ('elo', 'ha', 'att', 'dfn', 'mu', 'hadv', 'satt', 'sdfn', 'smu', 'shadv', 'sn', 'piH', 'piA', 'forma', 'drawr', 'lg_draw', 'lg_home', 'last', 'recent', 'temp', 'div', 'nprev', 'ntemp', 'pts_temp', 'gd5', 'h2h', 'div_last'):
        for a, b in ((getattr(o, at), getattr(mo, at)),) + tuple((getattr(getattr(o, c), at), getattr(getattr(mo, c), at)) for c in ('tiros', 'corners') if hasattr(getattr(o, c), at)):
            for k in [k for k in a if (k[0] if isinstance(k, tuple) else k)[:3] in CIERRE]: del a[k]
            a.update({k: v for k, v in b.items()})
    for c in ('tiros', 'corners'): getattr(o, c).tp.update(getattr(mo, c).tp)
    return o
s.motor = injertar(m); s.cfg = {**s.cfg, 'version': 4}
for d in CIERRE: g = G[G['div'] == d]; s.ultima_por_liga[d] = g.date.max(); s.equipos[d] = sorted({*g.home, *g.away})
s.ultima_fecha = max(s.ultima_fecha, G.date.max()); s.guardar(MOD / 'modelos/clubes_v4.joblib')
def caso(mo, d, h, a, f):
    x = copy.deepcopy(mo).features(f, d, 1, h, a, temp(d, f)); q = pd.DataFrame([{**x, 'div': d, 'nivel': 1, 'region': 'SAM'}]); p = s.modelo.predict_proba(q)[0]; lh, la = s.goles.lambdas(q)
    return [d, h, a, dia(f), *p, lh[0], la[0], x['elo_h'], x['elo_a']]
import random; random.seed(7); f_ = lambda x: EPOCA + pd.Timedelta(days=x)
def cruces(mo, d, k, f): ts = sorted(t for t, u in mo.div_last[d].items() if (max(mo.div_last[d].values()) - u).days < 60); return [caso(mo, d, *random.sample(ts, 2), f) for _ in range(k)]
p = leer(PRUEBAS / 'paridad/clubes.json')
p['base'] = [x if x[0] not in CIERRE else caso(base, *x[:3], f_(x[3])) for x in p['base'] if x[0] != 'COL'] + cruces(base, 'COL', 2, f_(CIERRE['COL'] + 25)); p['luego'] = [x for x in p['luego'] if x[0] not in CIERRE]; guardar(PRUEBAS / 'paridad/clubes.json', p)
r = [x for x in leer(PRUEBAS / 'paridad/recientes.json') if x[0] not in CIERRE]; guardar(PRUEBAS / 'paridad/recientes.json', r + cruces(m, 'BRA', 6, f_(20824)) + cruces(m, 'COL', 8, f_(20835)))
# copas: la prueba usa el Elo con el que se carga la app, sin los resultados posteriores
ref = leer(PRUEBAS / 'copas/ref.json'); km = nuevo['altura']['km']; res = []
def fz(k): e = None if k in nuevo['viejos'] or k not in C['equipos'] else C['equipos'][k][0]; q = nuevo['clubes'][k]; return (0 if e is None else nuevo['a'] * (e - 1500) / 400) + nuevo['paises'].get(q[0], nuevo['otro']) + q[1]
def copa(h, a, c='SA'): D = fz(h) - fz(a) + nuevo['casa'][c] + (c == 'SA') * V * max(0, km.get(h, 0) - max(km.get(a, 0), 1.5)); z = nuevo['base'][c]; return CP.tres(np.exp(z + D / 2), np.exp(z - D / 2))
pares = [x[1:3] for x in ref if x[0] == 'SA'] + [['x2681|Bolívar', 'BRA|Flamengo RJ'], ['COL|Millonarios', 'BRA|Palmeiras'], ['BRA|Palmeiras', 'COL|Millonarios'], ['x4816|Liga de Quito', 'x2681|Bolívar']]
guardar(PRUEBAS / 'copas/ref.json', [[*x[:3], *(round(float(v), 5) for v in copa(x[1], x[2], x[0]))] if {pais(x[1]), pais(x[2])} & sur else x for x in ref if x[0] != 'SA'] + [['SA', h, a, *(round(float(v), 5) for v in copa(h, a))] for h, a in pares])
for h, a in pares[-4:]: print(h, a, copa(h, a).round(3))
# copas nacionales: el modelo no cambió, pero los casos de ejemplo parten del Elo de BRA y COL recién exportado
N = leer(DATOS / 'nacionales.json'); q = leer(PRUEBAS / 'copas/nacionales.json')
def fn(c, k): e = None if k in nuevo['viejos'] + N['viejos'] or k not in C['equipos'] else C['equipos'][k][0]; v = N['paises'][c]; return (v[3] if e is None else v[0] * (e - 1500) / 400) + N['clubes'].get(k, [0, 0.])[1]
for x in q:
    if x[0] in CIERRE: v = N['paises'][x[0]]; D = fn(x[0], x[1]) - fn(x[0], x[2]) + (0 if x[3] else v[2]); x[4:7] = [round(float(z), 5) for z in CP.tres(np.exp(v[1] + D / 2), np.exp(v[1] - D / 2))]
guardar(PRUEBAS / 'copas/nacionales.json', q)
