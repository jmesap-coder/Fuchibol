"""Pronósticos de partidos que ya estaban dentro del entrenamiento, hechos como si no se hubieran jugado.

La app calcula sola el pronóstico previo de todo lo posterior al entrenamiento. De lo anterior no puede: el modelo ya conoce esos
resultados. Aquí se reconstruyen: las variables de cada partido salen de lo jugado antes y los pesos se ajustan, periodo por periodo,
solo con partidos anteriores al periodo. La app los muestra avisando que se calcularon después; no cuentan en los aciertos.

  python3 -I herramientas/previos.py        (después de exportar.py, suramerica.py, copas.py y nacionales.py; tarda un par de minutos)

Escribe previos.tsv: competición, día, local, visitante, probabilidad de local y de empate en milésimas, y el marcador.
"""
import json, os, sys, warnings
from pathlib import Path
import numpy as np, pandas as pd
warnings.filterwarnings('ignore')
AQUI = Path(__file__).resolve().parent; RAIZ = AQUI.parents[1]; DATOS = AQUI.parent / 'app/src/main/assets/datos'
sys.path[:0] = [str(AQUI), str(RAIZ / 'modelo_clubes'), str(RAIZ / 'modelo_elite')]
DESDE = '2024-07-01'; CORTES = pd.to_datetime(['2024-07-01', '2025-01-01', '2025-07-01', '2026-01-01', '2026-07-01', '2100-01-01'])
EPOCA = pd.Timestamp('1970-01-01'); dia = lambda f: int((pd.Timestamp(f) - EPOCA).days)
filas = []; I, J = np.indices((11, 11)); SIGNO = np.where(I > J, 0, np.where(I == J, 1, 2))


def marcador(M, p):
    """El más probable entre los del resultado más probable, como en la app."""
    return np.unravel_index(np.where(SIGNO == int(np.argmax(p)), M, -1).argmax(), M.shape)


def anotar(comp, d, h, a, p, M, y): i, j = marcador(M, p); filas.append((comp, d, h, a, p, f'{i}-{j}', y))


def examen(nombre, desde):
    l = filas[desde:]; P = np.array([f[4] for f in l]); y = np.array([f[6] for f in l]); fr = np.bincount(y, minlength=3) / len(y)
    print(f'{nombre}: {len(l)} partidos, acierto {(P.argmax(1) == y).mean():.3f}, log-loss {-np.log(P[np.arange(len(y)), y]).mean():.4f} (frecuencias {-np.log(fr[y]).mean():.4f})', flush=True)


# ------------------------------------------------------------ ligas
def ligas():
    from clubes import models as M
    from clubes.data import cargar
    from clubes.evaluate import apto, pesos_tiempo
    from clubes.features import Motor, construir
    F, _ = construir(cargar(str(RAIZ / 'modelo_clubes/data/Matches.csv')))
    # Brasil y Colombia se recorren con sus tiros y córners, igual que en suramerica.py
    G = pd.read_csv(RAIZ / 'modelo_clubes/data/suramerica.csv', parse_dates=['date'], dtype={'hora': str}); G['hora'] = G.hora.fillna('')
    G = G[G['div'].isin(['BRA', 'COL'])].sort_values(['date', 'hora', 'div'], kind='stable').reset_index(drop=True)
    G = G.assign(nivel=1, region='SAM', temp_motor=np.where(G['div'] == 'BRA', G.date.dt.year, -1), y=np.select([G.hg > G.ag, G.hg == G.ag], [0, 1], 2))
    for c in ('mk_loc', 'mk_emp', 'mk_vis'): G[c] = np.nan
    S, _ = construir(G, Motor())
    ok = F[apto(F) & (F.date >= '2004-07-01')]
    for a, b in zip(CORTES, CORTES[1:]):
        tr = ok[ok.date < a]; w = pesos_tiempo(tr, a, 6.0).values; m = M.Multinomial(M.TODAS_V3, C=1.0).fit(tr, w); g = M.GolesDC().fit(tr, w)
        for T in (F[~F['div'].isin(['BRA', 'COL'])], S):
            te = T[(T.date >= a) & (T.date < b)]
            if te.empty: continue
            P = m.predict_proba(te); Q = g.marcadores(te)
            for r, p, q in zip(te[['div', 'date', 'home', 'away', 'y']].itertuples(index=False), P, Q): anotar(r.div, dia(r.date), r.home, r.away, p, q * p_sobre(q, p), r.y)


def p_sobre(q, p):
    s = np.bincount(SIGNO.ravel(), q.ravel(), 3); return (p / s)[SIGNO]


# ------------------------------------------------------------ copas
def copas(nacional):
    import copas as CP, nacionales as NA
    txt = (DATOS / ('nacionales.tsv' if nacional else 'copas.tsv')).read_text('utf8').splitlines(); J_ = json.loads((DATOS / 'copas.json').read_text('utf8')); K = json.loads((DATOS / 'nacionales.json').read_text('utf8'))
    slug = {v[0]: k for k, v in NA.COPAS.items()}; conf = {k: v[2] for k, v in J_['copas'].items()}; ms = []
    for l in txt:
        c = l.split('\t')
        if not c[8]: continue
        e = [None if x == '' else (float(x) - 1500) / 400 for x in c[11:13]]; d = int(c[5]) // 86400; cod, et = c[1], c[3]
        m = dict(copa=cod, dia=d, h=c[6], a=c[7], gh=int(c[8]), ga=int(c[9]), eh=e[0], ea=e[1])
        if nacional: m.update(pais=NA.COPAS[slug[cod]][2], neutral=NA.neutral(slug[cod], et), ch=(c[6], e[0] is None), ca=(c[7], e[1] is None))
        else: m.update(conf=conf[cod], neutral=cod in ('CWC', 'INT', 'USC') or (et == 'final' and cod in ('UCL', 'UEL', 'UECL', 'LIB', 'SUD', 'ACL')) or (cod == 'ACL' and 'final' in et))
        ms.append(m)
    ms.sort(key=lambda m: m['dia']); hasta = ms[-1]['dia'] + 1
    # hace falta un año de partidos para empezar: antes de eso la app dice que no hay pronóstico
    cortes = [dia(x) for x in pd.date_range('2025-07-01' if nacional else '2024-07-01', '2027-07-01', freq='QS')]; cortes = [c for c in cortes if c < hasta] + [hasta]
    k = np.arange(11); fac = np.cumprod(np.r_[1, k[1:]])
    def mete(m, lh, la):
        M = np.outer(lh ** k / fac, la ** k / fac); M /= M.sum(); p = np.bincount(SIGNO.ravel(), M.ravel(), 3)
        anotar(m['copa'], m['dia'], m['h'], m['a'], p, M, 0 if m['gh'] > m['ga'] else 1 if m['gh'] == m['ga'] else 2)
    paises = {t: v[0] for t, v in J_['clubes'].items()}
    for m in ms:
        for t in (m['h'], m['a']): paises.setdefault(t, t.split('|')[0])
    for a, b in zip(cortes, cortes[1:]):
        if nacional:
            con = {m['pais'] for m in ms if m['dia'] < a}; mo = NA.Modelo(ms, a, **NA.HP); eta = NA.APRENDE
        else:
            con = {m['conf'] for m in ms if m['dia'] < a}; mo = CP.Modelo(ms, paises, a, **CP.HP); eta = CP.APRENDE
        # los del mismo día no se conocen entre sí
        per = [m for m in ms if a <= m['dia'] < b and m['pais' if nacional else 'conf'] in con]
        for d in sorted({m['dia'] for m in per}):
            hoy = [m for m in per if m['dia'] == d]
            for m in hoy: mete(m, *mo.lams(m))
            for m in hoy: mo.aprender(m, eta)


# ------------------------------------------------------------ selecciones
def selecciones():
    os.chdir(RAIZ / 'modelo_elite')
    from futbol import config as C
    from futbol.data import cargar, confederaciones
    from futbol.evaluate import filtro_eval, pesos
    from futbol.features import Motor, espejo
    from futbol.models import Ensamble, derivadas, matriz_dc
    from futbol.valor_mercado import cargar_tabla, unir
    df = cargar('data/results.csv'); F = unir(derivadas(Motor(confederaciones(df), **C.PARAMS_MOTOR).procesar(df)), cargar_tabla())
    ok = F[filtro_eval(F, C.MIN_PREV) & (F.date >= C.INICIO_TRAIN)]
    for a, b in zip(CORTES, CORTES[1:]):
        te = F[(F.date >= a) & (F.date < b)]
        if te.empty: continue
        tr = ok[ok.date < a].copy(); tr['w'] = pesos(tr, a, C.VIDA_MEDIA, C.W_AMISTOSO); tr = espejo(tr)
        m = Ensamble(C.miembros(), C.PESOS_ENSAMBLE).fit(tr, tr.w.values); P = m.predict_proba(te); po = m.miembros['poisson_dc_red']; lh, la = po.lambdas(te)
        for r, p, x, z in zip(te[['tournament', 'date', 'home', 'away', 'y']].itertuples(index=False), P, lh, la):
            p = p / p.sum(); q = matriz_dc(x, z, po.rho); anotar(r.tournament, dia(r.date), r.home, r.away, p, q * p_sobre(q, p), r.y)


def milesimas(p):
    """Redondea sin que dos resultados queden empatados en el primer puesto."""
    a, b = round(1000 * p[0]), round(1000 * p[1]); k = int(np.argmax(p)); q = [a, b, 1000 - a - b]
    if q[k] <= max(q[i] for i in range(3) if i != k): i = max((i for i in range(3) if i != k), key=lambda i: q[i]); q[k] += 1; q[i] -= 1
    return q[:2]


if __name__ == '__main__':
    for nombre, f in (('ligas', ligas), ('copas internacionales', lambda: copas(False)), ('copas nacionales', lambda: copas(True)), ('selecciones', selecciones)):
        n = len(filas); f(); examen(nombre, n)
    filas.sort(key=lambda f: (f[1], f[0], f[2]))
    (DATOS / 'previos.tsv').write_text(''.join(f'{c}\t{d}\t{h}\t{a}\t{x[0]}\t{x[1]}\t{m}\n' for c, d, h, a, p, m, _ in filas for x in [milesimas(p)]), 'utf8')
    print(len(filas), 'filas,', (DATOS / 'previos.tsv').stat().st_size // 1024, 'KB')
