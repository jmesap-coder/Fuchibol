"""Modelo de copas nacionales (Copa del Rey, FA Cup, Copa de Alemania...).

Los clubes de las ligas de la app entran con el Elo de su liga, que ya es común a todas las divisiones del país. Los demás
(cuarta división, aficionados) parten del nivel típico de un club así en su país. Encima va un ajuste propio de cada club.

  python3 -I nacionales.py --espn /tmp/espn/nac2 --elo /tmp/elo.tsv [--ref casos.json]
"""
import argparse, collections, datetime as dt, glob, json, os, sys
import numpy as np
from scipy.optimize import minimize
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from copas import CERO, FINAL, DATOS, Elos, telas, tres, y

NEUTRAL, FINAL_N, SEMIS_N = 'todo', 'final', 'semis'
COPAS = {  # slug: código, nombre, país, cuándo es en cancha neutral
    'eng.fa': ('FAC', 'FA Cup', 'ENG', SEMIS_N), 'eng.league_cup': ('EFL', 'Carabao Cup', 'ENG', FINAL_N), 'eng.charity': ('ECS', 'Community Shield', 'ENG', NEUTRAL),
    'esp.copa_del_rey': ('CDR', 'Copa del Rey', 'ESP', FINAL_N), 'esp.super_cup': ('SES', 'Supercopa de España', 'ESP', NEUTRAL),
    'ger.dfb_pokal': ('DFB', 'Copa de Alemania', 'GER', FINAL_N), 'ger.super_cup': ('SAL', 'Supercopa de Alemania', 'GER', ''),
    'ita.coppa_italia': ('CIT', 'Coppa Italia', 'ITA', FINAL_N), 'ita.super_cup': ('SIT', 'Supercopa de Italia', 'ITA', NEUTRAL),
    'fra.coupe_de_france': ('CDF', 'Copa de Francia', 'FRA', FINAL_N), 'fra.super_cup': ('SFR', 'Supercopa de Francia', 'FRA', NEUTRAL),
    'ned.cup': ('KNV', 'Copa de Países Bajos', 'NED', FINAL_N), 'ned.supercup': ('SNE', 'Supercopa de Países Bajos', 'NED', ''),
    'por.taca.portugal': ('TDP', 'Copa de Portugal', 'POR', FINAL_N), 'sco.tennents': ('SCC', 'Copa de Escocia', 'SCO', SEMIS_N), 'sco.cis': ('SLC', 'Copa de la Liga de Escocia', 'SCO', SEMIS_N),
    'usa.open': ('USO', 'US Open Cup', 'USA', ''), 'bra.copa_do_brazil': ('CDB', 'Copa do Brasil', 'BRA', FINAL_N), 'bra.supercopa_do_brazil': ('SBR', 'Supercopa de Brasil', 'BRA', NEUTRAL),
    'arg.copa': ('CAR', 'Copa Argentina', 'ARG', NEUTRAL), 'arg.supercopa': ('SAR', 'Supercopa Argentina', 'ARG', NEUTRAL), 'arg.trofeo_de_la_campeones': ('TCA', 'Trofeo de Campeones', 'ARG', NEUTRAL),
    'arg.supercopa.internacional': ('SIN', 'Supercopa Internacional', 'ARG', NEUTRAL), 'col.copa': ('CCO', 'Copa Colombia', 'COL', ''), 'col.superliga': ('SLG', 'Superliga Colombiana', 'COL', ''),
    'mex.campeon': ('CMX', 'Campeón de Campeones', 'MEX', NEUTRAL)}


def neutral(slug, etapa):
    n = COPAS[slug][3]
    return n == NEUTRAL or (n in (FINAL_N, SEMIS_N) and etapa == 'final') or (n == SEMIS_N and etapa == 'semifinals')


def eventos(carpeta):
    vistos = set()
    for f in sorted(glob.glob(carpeta + '/*.json')):
        slug = os.path.basename(f)[:-5].rsplit('_', 1)[0]
        if slug not in COPAS: continue
        for ev in json.load(open(f)).get('events', []):
            k = ev['competitions'][0]; h, a = sorted(k['competitors'], key=lambda x: x['homeAway'] != 'home')
            if ev['id'] in vistos or 'TBD' in h['team']['displayName'] + a['team']['displayName']: continue
            vistos.add(ev['id']); yield slug, ev, k, h, a


def partidos(carpeta):
    out = []
    for slug, ev, k, h, a in eventos(carpeta):
        if k['status']['type']['name'] not in FINAL: continue
        gh, ga = int(h['score']), int(a['score'])
        if k['status'].get('period', 2) > 2:
            for q in k.get('details', []):
                if q.get('scoringPlay') and not q.get('shootout') and q['clock']['value'] > 5400:
                    if q['team']['id'] == h['id']: gh -= 1
                    else: ga -= 1
            if min(gh, ga) < 0: continue
        et = ev['season']['slug']
        out.append(dict(id=ev['id'], slug=slug, pais=COPAS[slug][2], etapa=et, dia=(dt.date.fromisoformat(ev['date'][:10]) - CERO).days, h=h['id'], a=a['id'], gh=gh, ga=ga, neutral=neutral(slug, et),
                        largo=k['status'].get('period', 2) > 2, det=len(k.get('details', []))))
    cruces = collections.Counter((m['slug'], m['etapa'], m['dia'] // 366, frozenset((m['h'], m['a']))) for m in out)
    for m in out:   # a partido único, si hubo alargue los 90 minutos terminaron iguales aunque la fuente no traiga los minutos de los goles
        if m['largo'] and m['gh'] != m['ga'] and not dos_partidos(m['slug'], m['etapa']) and cruces[m['slug'], m['etapa'], m['dia'] // 366, frozenset((m['h'], m['a']))] == 1: m['gh'] = m['ga'] = min(m['gh'], m['ga'])
    return sorted(out, key=lambda m: (m['dia'], m['id']))


def dos_partidos(slug, etapa): return slug in ('bra.copa_do_brazil', 'col.copa', 'col.superliga') or etapa == 'semifinals'


def con_elo(ms, elos, ids):
    """Pone el Elo de liga de cada club ese día. Se descartan los partidos de clubes que la app sí sigue, pero cuyos datos empiezan después."""
    def antes(m, t): return t in ids and ids[t] in elos.d and m['dia'] < elos.d[ids[t]][0] - 40 and m['pais'] in ('COL', 'ARG', 'BRA', 'USA', 'MEX')
    ms[:] = [m for m in ms if not antes(m, m['h']) and not antes(m, m['a'])]
    for m in ms:   # el ajuste de un club dentro de una liga seguida y el de cuando no estaba en ella son cosas distintas: van por separado
        for l in 'ha':
            e = elos.en(ids[m[l]], m['dia']) if m[l] in ids and ids[m[l]].startswith(m['pais'] + '|') else None
            m['e' + l] = None if e is None else (e - 1500) / 400; m['c' + l] = (m[l], e is None)


class Modelo:
    """goles ~ Poisson(exp(b ± d/2)), d = f(local) - f(visita) + casa; f = a·elo + ajuste, o nivel del país + ajuste sin liga."""
    def __init__(self, ms, hoy, vida=1500, l_club=12., l_fuera=4., l_pais=20.):
        ms = [m for m in ms if m['dia'] < hoy]; self.c = {p: i for i, p in enumerate(sorted({m['pais'] for m in ms}))}; nc = len(self.c)
        self.t = {t: i for i, t in enumerate(sorted({m['c' + l] for m in ms for l in 'ha'}))}; nt = len(self.t)
        c = np.array([self.c[m['pais']] for m in ms]); h = np.array([self.t[m['ch']] for m in ms]); a = np.array([self.t[m['ca']] for m in ms])
        casa = np.array([0. if m['neutral'] else 1. for m in ms]); nh = np.array([m['eh'] is None for m in ms], float); na = np.array([m['ea'] is None for m in ms], float)
        ed = np.array([(m['eh'] or 0.) - (m['ea'] or 0.) for m in ms]); gh = np.array([m['gh'] for m in ms], float); ga = np.array([m['ga'] for m in ms], float)
        w = .5 ** ((hoy - np.array([m['dia'] for m in ms])) / vida)
        lam = np.array([l_fuera if t[1] else l_club for t in self.t])
        def f(x):   # a, media b, media casa, media nivel, y por país: a, b, casa, nivel
            g0 = x[:4]; Q = x[4:4 + 4 * nc].reshape(4, nc); R = x[4 + 4 * nc:]
            A, B, H, N = (g0[i] + Q[i] for i in range(4))
            D = A[c] * ed + N[c] * (nh - na) + H[c] * casa + R[h] - R[a]; lh, la = np.exp(np.clip(B[c] + D / 2, -6, 3)), np.exp(np.clip(B[c] - D / 2, -6, 3))
            v = np.sum(w * (lh - gh * np.log(lh) + la - ga * np.log(la))) + l_pais / 2 * np.sum(Q ** 2) + np.sum(lam * R * R) / 2
            rh, ra = w * (lh - gh), w * (la - ga); d = (rh - ra) / 2
            q = np.stack([np.bincount(c, z, nc) for z in (d * ed, rh + ra, d * casa, d * (nh - na))])
            return v, np.concatenate([q.sum(1), (q + l_pais * Q).ravel(), np.bincount(h, d, nt) - np.bincount(a, d, nt) + lam * R])
        x0 = np.zeros(4 + 4 * nc + nt); x0[:4] = 1.5, .25, .3, -1.
        x = minimize(f, x0, jac=True, method='L-BFGS-B', options=dict(maxiter=600, maxfun=900)).x
        self.q = x[:4, None] + x[4:4 + 4 * nc].reshape(4, nc); self.R = dict(zip(self.t, x[4 + 4 * nc:]))

    def fuerza(self, t, e, i): return (self.q[0, i] * e if e is not None else self.q[3, i]) + self.R.get((t, e is None), 0.)

    def lams(self, m):
        i = self.c[m['pais']]; d = self.fuerza(m['h'], m['eh'], i) - self.fuerza(m['a'], m['ea'], i) + (0 if m['neutral'] else self.q[2, i])
        return np.exp(self.q[1, i] + d / 2), np.exp(self.q[1, i] - d / 2)

    def aprender(self, m, eta):
        lh, la = self.lams(m); g = eta * ((m['gh'] - lh) - (m['ga'] - la)) / 2
        self.R[m['ch']] = self.R.get(m['ch'], 0.) + g; self.R[m['ca']] = self.R.get(m['ca'], 0.) - g


def recorrer(ms, cortes, eta, **kw):
    out = []
    for i in range(len(cortes) - 1):
        mo = Modelo(ms, cortes[i], **kw)
        for m in ms:
            if cortes[i] <= m['dia'] < cortes[i + 1]: out.append((m, tres(*mo.lams(m)))); mo.aprender(m, eta)
    return out


def ll(r): return -np.mean([np.log(p[y(m)]) for m, p in r])
def ac(r): return np.mean([p.argmax() == y(m) for m, p in r])


HP = dict(vida=1200, l_club=25., l_fuera=2.5); APRENDE = 0.05
# rondas en las que un cruce entre dos clubes sin liga seguida no se muestra: son cientos de partidos de aficionados
PREVIAS = ('first', 'second', 'seventh', 'eighth', 'qualifying', '1st', '2nd', 'preliminary', 'sixth')


def exportar(a):
    ids = json.load(open(DATOS + '/espn.json'))['equipos']; intl = {i: v[0] for i, v in json.load(open(DATOS + '/copas.json'))['equipos'].items()}
    ms = partidos(a.espn); elos = Elos(a.elo); con_elo(ms, elos, ids); hoy = json.load(open(DATOS + '/copas.json'))['cierre'] + 1; mo = Modelo(ms, hoy, **HP)
    ficha = {f[0] for f in json.load(open(DATOS + '/equipos.json'))}; por = {m['id']: m for m in ms}; filas, equipo, usados = [], {}, {}
    def clave(t): return ids.get(t) or intl.get(t) or 'x%s|%s' % (t, equipo[t]['displayName'])
    for slug, ev, k, h, v in eventos(a.espn):
        pais = COPAS[slug][2]
        for c in (h, v): equipo[c['id']] = c['team']
        if ev['date'] < '2024-07-01': continue
        st = k['status']['type']; m = por.get(ev['id']); et = ev['season']['slug']; nota = k.get('altGameNote') or ''
        if m is None and st['state'] != 'pre' or st['name'] in ('STATUS_CANCELED', 'STATUS_POSTPONED', 'STATUS_ABANDONED'): continue
        grupo = 'Group ' + nota[-1] if nota[-7:-1] == 'Group ' else ''
        if not grupo and et.startswith(PREVIAS) and not any(c['id'] in ids for c in (h, v)): continue
        for c in (h, v): usados[c['id']] = pais
        t = dt.datetime.fromisoformat(ev['date'].replace('Z', '+00:00')); extra = ''
        if m and st['name'] != 'STATUS_FULL_TIME': extra = h['score'] + '-' + v['score'] + (':%s-%s' % (h.get('shootoutScore', 0), v.get('shootoutScore', 0)) if st['name'].endswith('PEN') else '')
        dia = int(t.timestamp()) // 86400; el = [elos.en(ids[c['id']], dia) if c['id'] in ids else None for c in (h, v)]
        filas.append([ev['id'], COPAS[slug][0], ev['season']['year'], et, grupo, int(t.timestamp()), clave(h['id']), clave(v['id']), m['gh'] if m else '', m['ga'] if m else '', extra] + ['' if x is None else round(x) for x in el])
    filas.sort(key=lambda f: f[5])
    # del resto de clubes solo se guarda el ajuste si han jugado hace poco
    vivos = {m[l]: m['pais'] for m in ms for l in 'ha' if hoy - m['dia'] < 3 * 365}; vivos.update(usados)
    orden = sorted(vivos, key=int); clubes = {clave(t): [vivos[t], round(float(mo.R.get((t, t not in ids or elos.en(ids[t], hoy) is None), 0.)), 4)] for t in orden}
    o = dict(aprende=APRENDE, paises={p: [round(float(v), 5) for v in mo.q[:, i]] for p, i in mo.c.items()}, clubes=clubes,
             viejos=sorted(ids[t] for t in orden if t in ids and elos.en(ids[t], hoy) is None),
             equipos={t: [clave(t), equipo[t].get('abbreviation') or '', *telas(equipo[t])] for t in orden if t not in ids and t not in intl},
             fichas={ids[t]: [equipo[t]['displayName'], equipo[t].get('abbreviation') or '', *telas(equipo[t])] for t in orden if t in ids and ids[t] not in ficha},
             copas={v[0]: [v[1], v[2], k, v[3]] for k, v in COPAS.items()})
    json.dump(o, open(a.salida + '/nacionales.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    open(a.salida + '/nacionales.tsv', 'w').write(''.join('\t'.join(map(str, f)) + '\n' for f in filas))
    if a.ref:
        import random; random.seed(4); casos = []; el = {k: v[0] for k, v in json.load(open(DATOS + '/clubes.json'))['equipos'].items()}
        for m in random.sample([m for m in ms if m['dia'] > hoy - 900], 250):
            x = dict(m)
            for l in 'ha':
                e = el.get(ids[m[l]]) if m[l] in ids and ids[m[l]] not in o['viejos'] else None; x['e' + l] = None if e is None else (e - 1500) / 400
            if any(m[l] in ids and x['e' + l] is None and ids[m[l]] not in o['viejos'] for l in 'ha'): continue   # aún sin Elo hasta sumar los resultados nuevos
            casos.append([m['pais'], clave(m['h']), clave(m['a']), int(m['neutral'])] + [round(float(v), 5) for v in tres(*mo.lams(x))])
        json.dump(casos, open(a.ref, 'w'), ensure_ascii=False)
    print(len(ms), 'partidos de ajuste,', len(filas), 'en la app,', len(clubes), 'clubes,', len(o['equipos']), 'sin liga,', collections.Counter(f[1] for f in filas))


if __name__ == '__main__':
    p = argparse.ArgumentParser(); p.add_argument('--espn', required=True); p.add_argument('--elo', required=True); p.add_argument('--ref'); p.add_argument('--salida', default=DATOS)
    exportar(p.parse_args())
