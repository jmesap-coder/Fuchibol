"""Exporta los dos modelos entrenados y su estado a archivos que la app lee en el teléfono.

    python exportar.py --of <clon de openfootball/football.json> --sur <clon de openfootball/south-america>

Escribe app/src/main/assets/datos/ y, para las pruebas de paridad con Python, app/src/test/resources/paridad/.
"""
import argparse, copy, gzip, json, math, random, shutil
import numpy as np
import pandas as pd
from comun import *
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler
from clubes.sistema import Sistema
from clubes.data import LIGAS, CALENDARIO
from clubes.models import derivadas as deriv_clubes, TODAS_V3
from futbol.sistema import Predictor
from futbol import config as CE
from fuchibol_api import catalogo

ap = argparse.ArgumentParser(); ap.add_argument('--of', required=True); ap.add_argument('--sur', required=True)
A = ap.parse_args()
APP = AQUI.parent / 'app' / 'src'
OUT = APP / 'main' / 'assets' / 'datos'; PAR = APP / 'test' / 'resources' / 'paridad'
for d in (OUT, OUT / 'semilla', PAR): d.mkdir(parents=True, exist_ok=True)
LIGAS['COL'] = ('COL', 1, 'Liga BetPlay', 'SAM')
SIN_TEMPORADA = {'ARG', 'MEX', 'COL'}
random.seed(42)


def limpio(o):
    if isinstance(o, dict): return {str(k): limpio(v) for k, v in o.items()}
    if isinstance(o, (list, tuple)): return [limpio(v) for v in o]
    if isinstance(o, np.ndarray): return limpio(o.tolist())
    if isinstance(o, (np.integer,)): return int(o)
    if isinstance(o, (float, np.floating)):
        o = float(o); return None if math.isnan(o) else o
    return o


def guardar(ruta, o):
    ruta.write_text(json.dumps(limpio(o), ensure_ascii=False, separators=(',', ':')), encoding='utf8')
    print(ruta.name, ruta.stat().st_size // 1024, 'KB')


def temporada(div, f):
    if div in SIN_TEMPORADA: return -1
    return f.year if div in CALENDARIO or f.month >= 7 else f.year - 1


# ============================================================ clubes
s = Sistema.cargar(RAIZ / 'modelo_clubes/modelos/clubes_v3.joblib'); m = s.motor   # v3: sin cuotas de apuestas
assert s.modelo.miembros['multinomial'].cols == TODAS_V3
CONTEOS = [m.tiros, m.corners]; assert all(vars(c)[k] == vars(m.tiros)[k] for c in CONTEOS for k in ('eta', 'eta_l', 'reg', 'nmin'))
base = copy.deepcopy(m)
mult = s.modelo.miembros['multinomial'].m
esc, reg = mult[0], mult[-1]
assert s.modelo.T == 1.0 and list(reg.classes_) == [0, 1, 2]

ligas = {}
for d, (pais, niv, nom, region) in LIGAS.items():
    ligas[d] = dict(pais=pais, nivel=niv, nombre=nom, region=region, calendario=d in CALENDARIO, ha=m.ha[d],
                    mu=m.mu.get(d, 0.25), hadv=m.hadv[d], smu=m.smu.get(d), shadv=m.shadv[d],
                    empates=m.lg_draw[d], locales=m.lg_home[d], conteos=[[c.mu[d], c.ha[d]] if d in c.mu else None for c in CONTEOS],
                    ultima=dia(s.ultima_por_liga[d]) if d in s.ultima_por_liga else None)
eq = {}
for t in m.elo:
    eq[t] = [m.elo[t], m.att[t], m.dfn[t], m.satt[t], m.sdfn[t], m.sn[t], m.piH[t], m.piA[t], m.forma[t], m.drawr[t],
             dia(m.last[t]), m.temp[t], m.div[t][0], m.nprev[t], m.ntemp[t], m.pts_temp[t], list(m.gd5[t]),
             [dia(x) for x in m.recent[t]][-12:],
             [[c.att[t], c.dfn[t], c.n[t], c.tp[t]] if c.tp.get(t) is not None else None for c in CONTEOS]]
corte = s.ultima_fecha - pd.Timedelta(days=7 * 365)   # el modelo mira 5 años; algunas ligas cierran en 2024
h2h = [[a, b, [[dia(x), g] for x, g in q if x > corte]] for (a, b), q in m.h2h.items() if any(x > corte for x, _ in q)]
# plantel de cada liga: quién jugó en ella y cuándo por última vez (solo lo que aún puede contar: < 400 días)
planteles = {d: {t: dia(f) for t, f in q.items() if (s.ultima_por_liga[d] - f).days < 400} for d, q in m.div_last.items()}

# --- Colombia: no está en la fuente del modelo de clubes. Mismo motor, regresión propia (elo y goles).
D = partidos_extra(A.of, A.sur)
J = D.dropna(subset=['gl']).sort_values(['fecha', 'hora', 'div'], kind='stable')
filas = []
for r in J.itertuples():
    pais, niv, _, region = LIGAS[r.div]; f = pd.Timestamp(r.fecha)
    if r.div != 'COL' and f <= s.ultima_por_liga[r.div]: continue
    h, a = f'{pais}|{r.local}', f'{pais}|{r.visita}'
    x = m.features(f, r.div, niv, h, a, temporada(r.div, f))
    m.actualizar(f, r.div, h, a, int(r.gl), int(r.gv))
    filas.append({**x, 'div': r.div, 'nivel': niv, 'region': region, 'home': h, 'away': a, 'date': f,
                  'y': 0 if r.gl > r.gv else 1 if r.gl == r.gv else 2})
F = pd.DataFrame(filas)
COLS_CO = ['elo_d', 'log_lam']
ajuste = lambda C: make_pipeline(StandardScaler(), LogisticRegression(C=0.1)).fit(deriv_clubes(C)[COLS_CO], C.y)
C = F[(F['div'] == 'COL') & (F.date >= '2023-04-01')]
tr, te = C[C.date < '2024-07-01'], C[C.date >= '2024-07-01']
ll = lambda P, y: float(-np.log(P[np.arange(len(y)), y]).mean())
P = ajuste(tr).predict_proba(deriv_clubes(te)[COLS_CO]); fr = np.bincount(tr.y, minlength=3) / len(tr)
prueba_col = dict(n=len(te), log_loss=ll(P, te.y.values), log_loss_frecuencias=float(-np.log(fr[te.y.values]).mean()),
                  acierto=float((P.argmax(1) == te.y).mean()))
print('Colombia, prueba jul 2024 – may 2025:', prueba_col)
col = ajuste(C)


def lineal(cols, escalador, r): return dict(cols=cols, media=escalador.mean_, escala=escalador.scale_, coef=r.coef_, b=r.intercept_)


guardar(OUT / 'clubes.json', dict(
    hp=base.hp, umbralEmpate=s.cfg['umbral_empate'], conteo={k: vars(m.tiros)[k] for k in ('eta', 'eta_l', 'reg', 'nmin')}, general=lineal(TODAS_V3, esc, reg),
    colombia=lineal(COLS_CO, col[0], col[-1]), goles=s.goles.th, rho=s.goles.rho, ligas=ligas, equipos=eq, h2h=h2h,
    planteles=planteles))

# --- presentación de equipos
guardar(OUT / 'equipos.json', [[f'{p}|{c}', n, ab, pt, c1, c2, al] for p, c, n, ab, pt, c1, c2, al in leer_equipos()])
guardar(OUT / 'paises.json', {k: list(v) for k, v in {**catalogo.PAISES_CLUBES, 'COL': ('co', 'Colombia')}.items()})

# --- resultados posteriores al cierre del modelo (la app los vuelve a procesar al abrir)
fijo = J[J['div'].isin(['COL', 'ARG']) | ((J['div'] == 'BRA') & (J.fecha < '2026'))]
(OUT / 'semilla' / 'historico.tsv').write_text(''.join(
    f'{r.div}\t{r.fecha}\t{r.hora}\t{r.local}\t{r.visita}\t{int(r.gl)}\t{int(r.gv)}\n' for r in fijo.itertuples()), encoding='utf8')
for f in OF: shutil.copy(f'{A.of}/{f}.json', OUT / 'semilla' / (f.replace('/', '_') + '.json'))

# los resultados posteriores al modelo, con tiros al arco, los arma semilla_resultados.py

# --- historial para fichas de equipo: división, día, local, visitante, goles, Elo previo
H = pd.read_csv(RAIZ / 'app/backend/datos/historial_clubes.csv.gz'); H.columns = [*H.columns]
H = H[H.iloc[:, 0] >= '2023-01-01']
(OUT / 'historial_clubes.tsv').write_text(''.join(
    f'{r[1]}\t{dia(r[0])}\t{r[3]}\t{r[4]}\t{r[5]}\t{r[6]}\t{r[7]:.0f}\t{r[8]:.0f}\n' for r in H.itertuples(index=False)), encoding='utf8')

# --- paridad: estado base y estado después de reproducir los resultados extra
def caso_club(motor, d, h, a, f):
    pais, niv, _, region = LIGAS[d]; mm = copy.copy(motor); mm = copy.deepcopy(motor)
    x = mm.features(f, d, niv, h, a, temporada(d, f))
    fila = pd.DataFrame([{**x, 'div': d, 'nivel': niv, 'region': region}])
    p = (col.predict_proba(deriv_clubes(fila)[COLS_CO]) if d == 'COL' else s.modelo.predict_proba(fila))[0]
    lh, la = s.goles.lambdas(fila)
    return [d, h, a, dia(f), *p, float(lh[0]), float(la[0]), x['elo_h'], x['elo_a']]


def casos(motor, dvs, n, f0):
    out = []
    for d in dvs:
        ult = max(motor.div_last[d].values())
        ts = sorted(t for t, f in motor.div_last[d].items() if (ult - f).days < 60)
        for _ in range(n):
            h, a = random.sample(ts, 2); out.append(caso_club(motor, d, h, a, f0 or ult + pd.Timedelta(days=random.choice([1, 9, 80]))))
    return out


guardar(PAR / 'clubes.json', dict(base=casos(base, s.ultima_por_liga, 2, None),
                                  luego=casos(m, ['COL', 'BRA', 'ARG', 'E0', 'SP1', 'I1', 'D1', 'F1', 'N1', 'P1', 'E1'], 6, None)))

# --- paridad con los resultados incluidos en la app (goles, tiros al arco, tiros totales y córners)
R = pd.read_csv(OUT / 'semilla/resultados.csv', dtype={'Time': str}); R = R[R.HS.notna() | R.HST.notna()]
R['f'] = pd.to_datetime(R.Date, format='%d/%m/%Y'); R['Time'] = R.Time.fillna('')
R = R.sort_values(['f', 'Time', 'Div'], kind='stable'); mr = copy.deepcopy(base); ultimos = {}
for r in R.itertuples():
    pais, niv, _, region = LIGAS[r.Div]
    if r.f <= s.ultima_por_liga[r.Div]: continue
    h, a = f'{pais}|{r.HomeTeam}', f'{pais}|{r.AwayTeam}'
    mr.features(r.f, r.Div, niv, h, a, temporada(r.Div, r.f)); mr.actualizar(r.f, r.Div, h, a, r.FTHG, r.FTAG, r.HST, r.AST)
    mr.tiros.actualizar(r.Div, h, a, r.HS, r.AS); mr.corners.actualizar(r.Div, h, a, r.HC, r.AC)
rec = [caso_club(mr, 'E0', 'ENG|Leeds', 'ENG|Everton', pd.Timestamp('2027-01-01'))]
for d in sorted(set(R.Div)): rec += casos(mr, [d], 3, pd.Timestamp('2027-01-05'))
guardar(PAR / 'recientes.json', rec); print('Leeds - Everton:', rec[0][4:7])

# ============================================================ selecciones
pr = Predictor.cargar(RAIZ / 'modelo_elite/modelos/predictor.joblib'); me = pr.motor
mm = pr.modelo.miembros['multinomial_red']; po = pr.modelo.miembros['poisson_dc_red']
usa = {}
imp, esc, reg = mm.m[0], mm.m[1], mm.m[2]
assert len(imp.statistics_) == len(mm.cols) and not np.isnan(imp.statistics_).any()
D1 = dict(lineal(mm.cols, esc, reg), relleno=imp.statistics_)
A_, _ = __import__('futbol.models', fromlist=['_lados'])._lados(
    __import__('futbol.models', fromlist=['derivadas']).derivadas(me.features_partido('Colombia', 'Brazil')), po.cols_lado)
G1 = dict(cols=list(A_.columns), relleno=po.prep[0].statistics_, media=po.prep[1].mean_, escala=po.prep[1].scale_,
          coef=po.m.coef_, b=po.m.intercept_, rho=po.rho)
val = pr.valor.sort_values('mes').groupby('team').last()
val = {t: [dia(r.mes), math.log(r.sv)] for t, r in val.iterrows() if r.nj >= 11}
eqs = {}
for t, e in me.eq.items():
    if e.n == 0: continue
    info = catalogo.seleccion(t)
    eqs[t] = [info.nombre_es, info.bandera, info.fifa, me.conf.get(t, 'OTRA'), e.elo, e.att, e.dfn, [list(x) for x in e.hist], e.n, e.nwc,
              dia(e.last), [e.gd_rol[1], e.gd_rol[0], e.gd_rol[-1]], e.res_fuerte, e.torneo_act, e.torneo_n, dia(e.torneo_last)]
c15 = me.ultima_fecha - pd.Timedelta(days=15 * 365)
guardar(OUT / 'selecciones.json', dict(
    homeAdv=me.p['home_adv'], goalLr=me.p['goal_lr'], kScale=me.p['k_scale'], mu=me.mu, hg=me.hg, ultima=dia(me.ultima_fecha),
    umbralEmpate=CE.UMBRAL_EMPATE, modelo=D1, goles=G1, valor=val, equipos=eqs,
    h2h=[[a, b, [[dia(x), g] for x, g in q if x > c15]] for (a, b), q in me.h2h.items() if any(x > c15 for x, _ in q)],
    vistos=[[dia(k[0]), k[1], k[2]] for k in me.vistos if (me.ultima_fecha - k[0]).days <= 30],
    torneos=catalogo.TORNEOS))
H = pd.read_csv(RAIZ / 'app/backend/datos/historial_selecciones.csv.gz'); H = H[H.iloc[:, 0] >= '2014-01-01']
(OUT / 'historial_selecciones.tsv').write_text(''.join(
    f'{r[5]}\t{dia(r[0])}\t{r[1]}\t{r[2]}\t{r[3]}\t{r[4]}\t{r[7]:.0f}\t{r[8]:.0f}\n' for r in H.itertuples(index=False)), encoding='utf8')


def caso_sel(h, a, v, t, f=None):
    kw = dict(neutral=True) if v == 0 else dict(pais_sede=h if v == 1 else a)
    r = pr.predecir(h, a, torneo=t, fecha=f, **kw)
    return [h, a, v, t, r['p_local'], r['p_empate'], r['p_visitante'], *r['goles_esperados'], *r['elo'], float(r['matriz_marcadores'][1, 1])]


act = sorted(t for t, e in me.eq.items() if (me.ultima_fecha - e.last).days < 500)
tor = [t for t, _ in catalogo.TORNEOS]
pares = [(*random.sample(act, 2), random.choice([1, 0, -1]), random.choice(tor), '2026-12-15') for _ in range(150)]
antes = [caso_sel(*p) for p in pares]
nuevos = [('2027-03-25', 'Colombia', 'Brazil', 2, 1, 'Friendly', False), ('2027-03-29', 'Colombia', 'Argentina', 0, 3, 'FIFA Series', True),
          ('2027-06-12', 'Spain', 'Italy', 1, 1, 'UEFA Nations League', False), ('2027-06-16', 'Spain', 'Colombia', 2, 2, 'Friendly', False),
          ('2027-06-20', 'Brazil', 'Spain', 0, 1, 'Copa América', True)]
N = pd.DataFrame([dict(date=pd.Timestamp(d), home_team=h, away_team=a, home_score=x, away_score=y, tournament=t, venue=0 if n else 1)
                  for d, h, a, x, y, t, n in nuevos])
me.procesar(N)
pares2 = [(*random.sample(['Colombia', 'Brazil', 'Argentina', 'Spain', 'Italy', 'France'], 2), random.choice([1, 0, -1]), random.choice(tor), '2026-12-15') for _ in range(40)]
guardar(PAR / 'selecciones.json', dict(antes=antes, nuevos=[[dia(d), h, a, x, y, t, 0 if n else 1] for d, h, a, x, y, t, n in nuevos],
                                      luego=[caso_sel(*p) for p in pares2]))
guardar(OUT / 'info.json', dict(colombia=prueba_col))
print(mm.cols); print(G1['cols'])
