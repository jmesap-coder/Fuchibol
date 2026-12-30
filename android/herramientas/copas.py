"""Modelo de copas internacionales: pone en una misma escala la fuerza de clubes de ligas distintas.

Fuerza de copa = a * (Elo de liga - 1500) / 400 + nivel del país + ajuste propio del club.
El nivel de cada país y el ajuste de cada club salen solo de partidos de copa (Poisson con penalización y olvido).

  python3 -I copas.py --espn /tmp/espn/cop --elo /tmp/elo.tsv [--examen | --salida ../app/src/main/assets/datos]
"""
import argparse, bisect, collections, csv, datetime as dt, glob, gzip, json, os
import numpy as np
from scipy.optimize import minimize

AQUI = os.path.dirname(os.path.abspath(__file__))
DATOS = os.path.join(AQUI, '../app/src/main/assets/datos')
CONF = {'uefa': 'EU', 'conmebol': 'SA', 'concacaf': 'NA', 'afc': 'AS', 'caf': 'AF', 'fifa': 'FI'}
OMITIR = ('global.champs_cup',)
COPAS = {  # slug de la fuente: código, nombre, región
    'uefa.champions': ('UCL', 'Champions League', 'Europa'), 'uefa.europa': ('UEL', 'Europa League', 'Europa'), 'uefa.europa.conf': ('UECL', 'Conference League', 'Europa'),
    'uefa.super_cup': ('USC', 'Supercopa de Europa', 'Europa'), 'conmebol.libertadores': ('LIB', 'Copa Libertadores', 'Sudamérica'), 'conmebol.sudamericana': ('SUD', 'Copa Sudamericana', 'Sudamérica'),
    'conmebol.recopa': ('REC', 'Recopa Sudamericana', 'Sudamérica'), 'concacaf.champions': ('CCC', 'Concachampions', 'Concacaf'), 'concacaf.leagues.cup': ('LGC', 'Leagues Cup', 'Concacaf'),
    'afc.champions': ('ACL', 'Champions de Asia', 'Asia'), 'afc.cup': ('AC2', 'Champions de Asia 2', 'Asia'), 'caf.champions': ('CAF', 'Champions de África', 'África'),
    'fifa.cwc': ('CWC', 'Mundial de Clubes', 'Mundo'), 'fifa.intercontinental_cup': ('INT', 'Copa Intercontinental', 'Mundo')}
FINAL_NEUTRAL = {'uefa.champions', 'uefa.europa', 'uefa.europa.conf', 'conmebol.libertadores', 'conmebol.sudamericana', 'afc.champions'}
CERO = dt.date(1970, 1, 1)
FINAL = {'STATUS_FULL_TIME', 'STATUS_FINAL_AET', 'STATUS_FINAL_PEN'}


def partidos(carpeta):
    futuros = set(); out, nombres, colores, sede = {}, {}, {}, collections.defaultdict(collections.Counter)
    for f in sorted(glob.glob(carpeta + '/*.json')):
        slug = os.path.basename(f)[:-5].rsplit('_', 1)[0]
        if slug.startswith(OMITIR): continue
        for ev in json.load(open(f)).get('events', []):
            k = ev['competitions'][0]; h, a = sorted(k['competitors'], key=lambda x: x['homeAway'] != 'home')
            if 'TBD' in h['team']['displayName'] + a['team']['displayName']: continue
            etapa = ev['season']['slug']; copa = slug.replace('_qual', '')
            nombres[h['id']] = h['team']['displayName']; nombres[a['id']] = a['team']['displayName']
            pais = ((k.get('venue') or {}).get('address') or {}).get('country')
            neutral = copa in ('fifa.cwc', 'fifa.intercontinental_cup', 'uefa.super_cup')
            if pais and not neutral and etapa != 'final': sede[h['id']][pais] += 1
            colores.setdefault(h['id'], h['team']); colores.setdefault(a['id'], a['team'])
            st = k['status']['type']['name']
            if k['status']['type']['state'] == 'pre': futuros |= {h['id'], a['id']}
            if st not in FINAL: continue
            gh, ga = int(h['score']), int(a['score'])
            if k['status'].get('period', 2) > 2:      # lo que vale para el pronóstico son los 90 minutos
                for q in k.get('details', []):
                    if q.get('scoringPlay') and not q.get('shootout') and q['clock']['value'] > 5400:
                        if q['team']['id'] == h['id']: gh -= 1
                        else: ga -= 1
                if min(gh, ga) < 0: continue
            dia = (dt.date.fromisoformat(ev['date'][:10]) - CERO).days
            out[ev['id']] = dict(id=ev['id'], copa=copa, etapa=etapa, dia=dia, h=h['id'], a=a['id'], gh=gh, ga=ga, neutral=neutral, conf=CONF[copa.split('.')[0]])
    ms = sorted(out.values(), key=lambda m: m['dia'])
    for m in ms:   # final a partido único, o fase final en sede fija
        if m['copa'] in FINAL_NEUTRAL and 'final' in m['etapa'].split('--') + [m['etapa']] or m['copa'] == 'afc.champions' and m['dia'] > 20150 and 'final' in m['etapa']: m['neutral'] = True
    partidos.colores = colores; partidos.futuros = futuros
    return ms, nombres, {t: c.most_common(1)[0][0] for t, c in sede.items()}


class Elos:
    """Elo de liga de cada club en una fecha: el que tenía antes de su siguiente partido, o el último conocido."""
    def __init__(self, volcado):
        s = collections.defaultdict(list)
        for f in csv.reader(gzip.open(os.path.join(AQUI, '../../app/backend/datos/historial_clubes.csv.gz'), 'rt')):
            if f[0] == 'fecha' or f[0] < '2015': continue
            d = (dt.date.fromisoformat(f[0]) - CERO).days
            s[f[3]].append((d, float(f[7]))); s[f[4]].append((d, float(f[8])))
        for l in open(volcado):
            c = l.rstrip('\n').split('\t'); d = int(c[1])
            s[c[2]].append((d, float(c[6]))); s[c[3]].append((d, float(c[7])))
        for k in list(s):   # clubes que los dos archivos escriben distinto
            v = {"ESP|Cultural Leonesa": "ESP|Leonesa", "GER|M'gladbach": "GER|MGladbach"}.get(k, k.replace("'", ""))
            if v != k and v in s: s[k] = s.pop(v) + s[k]
        self.s = {k: sorted(set(v)) for k, v in s.items()}; self.d = {k: [x[0] for x in v] for k, v in self.s.items()}

    def en(self, k, dia):
        if k not in self.s: return None
        v, d = self.s[k], self.d[k]; i = bisect.bisect_right(d, dia)
        if i < len(v) and v[i][0] - dia < 40: return v[i][1]
        if i > 0 and dia - v[i - 1][0] < 500: return v[i - 1][1]
        return None


def preparar(ms, sede, elos, ids):
    paises = {t: (ids[t].split('|')[0] if t in ids else 'x' + sede.get(t, '?')) for m in ms for t in (m['h'], m['a'])}
    for m in ms:
        for l in 'ha':
            t = m[l]; e = elos.en(ids[t], m['dia']) if t in ids else None
            m['e' + l] = None if e is None else (e - 1500) / 400
            # un club de liga cubierta pero sin Elo ese día (segunda de otro país, etc.) entra solo por país y ajuste
    return paises


class Modelo:
    def __init__(self, ms, paises, hoy, vida=900, l_pais=2.0, l_club=6.0, l_club_fuera=3.0, con_elo=True):
        ms = [m for m in ms if m['dia'] < hoy]
        self.t = {t: i for i, t in enumerate(sorted({m[l] for m in ms for l in 'ha'}))}
        self.p = {p: i for i, p in enumerate(sorted({paises[t] for t in self.t}))}; self.paises = paises
        self.c = {c: i for i, c in enumerate(sorted({m['conf'] for m in ms}))}
        nt, np_, nc = len(self.t), len(self.p), len(self.c); self.n = (nt, np_, nc)
        h = np.array([self.t[m['h']] for m in ms]); a = np.array([self.t[m['a']] for m in ms])
        ph = np.array([self.p[paises[m['h']]] for m in ms]); pa = np.array([self.p[paises[m['a']]] for m in ms])
        c = np.array([self.c[m['conf']] for m in ms]); casa = np.array([0. if m['neutral'] else 1. for m in ms])
        eh = np.array([m['eh'] or 0. if con_elo else 0. for m in ms]); ea = np.array([m['ea'] or 0. if con_elo else 0. for m in ms]); ed = eh - ea
        gh = np.array([m['gh'] for m in ms], float); ga = np.array([m['ga'] for m in ms], float)
        w = 0.5 ** ((hoy - np.array([m['dia'] for m in ms])) / vida)
        con = {m[l] for m in ms for l in 'ha' if m['e' + l] is not None}
        lam = np.array([l_club if t in con else l_club_fuera for t in self.t])
        # x = [a, base_c.., casa_c.., pais.., club..]
        def f(x):
            A, B, H, P, R = x[0], x[1:1 + nc], x[1 + nc:1 + 2 * nc], x[1 + 2 * nc:1 + 2 * nc + np_], x[1 + 2 * nc + np_:]
            D = A * ed + P[ph] - P[pa] + R[h] - R[a] + H[c] * casa
            lh, la = np.exp(np.clip(B[c] + D / 2, -6, 3)), np.exp(np.clip(B[c] - D / 2, -6, 3))
            v = np.sum(w * (lh - gh * np.log(lh) + la - ga * np.log(la))) + l_pais / 2 * P @ P + np.sum(lam * R * R) / 2 + 1.0 * np.sum((H - .35) ** 2) + (A - 1.5) ** 2
            rh, ra = w * (lh - gh), w * (la - ga); gd = (rh - ra) / 2; g = np.empty_like(x)
            g[0] = gd @ ed + 2 * (A - 1.5); g[1:1 + nc] = np.bincount(c, rh + ra, nc); g[1 + nc:1 + 2 * nc] = np.bincount(c, gd * casa, nc) + 2 * (H - .35)
            g[1 + 2 * nc:1 + 2 * nc + np_] = np.bincount(ph, gd, np_) - np.bincount(pa, gd, np_) + l_pais * P
            g[1 + 2 * nc + np_:] = np.bincount(h, gd, nt) - np.bincount(a, gd, nt) + lam * R
            return v, g
        x0 = np.zeros(1 + 2 * nc + np_ + nt); x0[0] = 1.5; x0[1:1 + nc] = .25; x0[1 + nc:1 + 2 * nc] = .35
        s = minimize(f, x0, jac=True, method='L-BFGS-B', options=dict(maxiter=800, maxfun=1200)); x = s.x
        self.A = x[0] if con_elo else 0.; self.B = x[1:1 + nc]; self.H = x[1 + nc:1 + 2 * nc]; self.P = x[1 + 2 * nc:1 + 2 * nc + np_]; self.R = x[1 + 2 * nc + np_:].copy()
        self.extra = {}

    def fuerza(self, t, e):
        p = self.paises[t]; r = self.R[self.t[t]] if t in self.t else self.extra.get(t, 0.)
        return self.A * (e or 0.) + (self.P[self.p[p]] if p in self.p else -.8) + r

    def d(self, m):
        c = self.c.get(m['conf'], 0)
        return self.fuerza(m['h'], m['eh']) - self.fuerza(m['a'], m['ea']) + (0 if m['neutral'] else self.H[c])

    def lams(self, m, d=None):
        d = self.d(m) if d is None else d; b = self.B[self.c.get(m['conf'], 0)]
        return np.exp(b + d / 2), np.exp(b - d / 2)

    def aprender(self, m, eta):
        lh, la = self.lams(m); g = eta * ((m['gh'] - lh) - (m['ga'] - la)) / 2
        for t, s in ((m['h'], 1), (m['a'], -1)):
            if t in self.t: self.R[self.t[t]] += s * g
            else: self.extra[t] = self.extra.get(t, 0.) + s * g


def y(m): return 0 if m['gh'] > m['ga'] else 1 if m['gh'] == m['ga'] else 2


def tres(lh, la):
    k = np.arange(11); fac = np.cumprod(np.r_[1, k[1:]]); M = np.outer(lh ** k / fac, la ** k / fac); M /= M.sum()
    return np.array([np.tril(M, -1).sum(), np.trace(M), np.triu(M, 1).sum()])


def rasgos(d): return np.array([d, abs(d), d * abs(d) / 4])


def cargar(a):
    ms, nombres, sede = partidos(a.espn); ids = json.load(open(DATOS + '/espn.json'))['equipos']
    return ms, nombres, sede, ids, preparar(ms, sede, Elos(a.elo), ids)


def recorrer(ms, paises, cortes, eta, **kw):
    """Predice cada periodo con un modelo que solo vio lo anterior; dentro del periodo solo hace el ajuste ligero del teléfono."""
    out = []
    for i in range(len(cortes) - 1):
        mo = Modelo(ms, paises, cortes[i], **kw)
        for m in ms:
            if cortes[i] <= m['dia'] < cortes[i + 1]:
                d = mo.d(m); lh, la = mo.lams(m, d); out.append((m, d, lh, la)); mo.aprender(m, eta)
    return out


PAISES = {'Albania': 'Albania', 'Algeria': 'Argelia', 'Andorra': 'Andorra', 'Angola': 'Angola', 'Armenia': 'Armenia', 'Australia': 'Australia', 'Austria': 'Austria', 'Azerbaijan': 'Azerbaiyán',
    'Bahrain': 'Baréin', 'Bangladesh': 'Bangladés', 'Belarus': 'Bielorrusia', 'Belgium': 'Bélgica', 'Bolivia': 'Bolivia', 'Bosnia and Herzegovina': 'Bosnia', 'Bosnia-Herzegovina': 'Bosnia', 'Brazil': 'Brasil', 'Bulgaria': 'Bulgaria',
    'Cambodia': 'Camboya', 'Chile': 'Chile', 'China': 'China', 'Costa Rica': 'Costa Rica', 'Croatia': 'Croacia', 'Cyprus': 'Chipre', 'Czechia': 'Chequia', 'Czech Republic': 'Chequia', 'DR Congo': 'RD Congo', 'Congo DR': 'RD Congo',
    'Dominican Republic': 'República Dominicana', 'Ecuador': 'Ecuador', 'Egypt': 'Egipto', 'El Salvador': 'El Salvador', 'Estonia': 'Estonia', 'Faroe Islands': 'Islas Feroe', 'Finland': 'Finlandia', 'France': 'Francia',
    'Georgia': 'Georgia', 'Ghana': 'Ghana', 'Gibraltar': 'Gibraltar', 'Guatemala': 'Guatemala', 'Haiti': 'Haití', 'Honduras': 'Honduras', 'Hong Kong': 'Hong Kong', 'Hungary': 'Hungría', 'Iceland': 'Islandia', 'India': 'India',
    'Indonesia': 'Indonesia', 'Iran': 'Irán', 'Iraq': 'Irak', 'Ireland': 'Irlanda', 'Israel': 'Israel', 'Ivory Coast': 'Costa de Marfil', "Cote d'Ivoire": 'Costa de Marfil', 'Jamaica': 'Jamaica', 'Jordan': 'Jordania', 'Kazakhstan': 'Kazajistán',
    'Kosovo': 'Kosovo', 'Kuwait': 'Kuwait', 'Latvia': 'Letonia', 'Lebanon': 'Líbano', 'Libya': 'Libia', 'Lithuania': 'Lituania', 'Luxembourg': 'Luxemburgo', 'Malaysia': 'Malasia', 'Mali': 'Malí', 'Malta': 'Malta', 'Mauritania': 'Mauritania',
    'Mexico': 'México', 'Moldova': 'Moldavia', 'Montenegro': 'Montenegro', 'Morocco': 'Marruecos', 'New Zealand': 'Nueva Zelanda', 'Nicaragua': 'Nicaragua', 'Nigeria': 'Nigeria', 'North Macedonia': 'Macedonia del Norte', 'Macedonia': 'Macedonia del Norte',
    'Northern Ireland': 'Irlanda del Norte', 'Norway': 'Noruega', 'Oman': 'Omán', 'Panama': 'Panamá', 'Paraguay': 'Paraguay', 'Peru': 'Perú', 'Philippines': 'Filipinas', 'Poland': 'Polonia', 'Portugal': 'Portugal', 'Qatar': 'Catar',
    'Republic of Ireland': 'Irlanda', 'Romania': 'Rumania', 'Russia': 'Rusia', 'San Marino': 'San Marino', 'Saudi Arabia': 'Arabia Saudita', 'Senegal': 'Senegal', 'Serbia': 'Serbia', 'Singapore': 'Singapur', 'Slovakia': 'Eslovaquia',
    'Slovenia': 'Eslovenia', 'South Africa': 'Sudáfrica', 'South Korea': 'Corea del Sur', 'Korea Republic': 'Corea del Sur', 'Sudan': 'Sudán', 'Sweden': 'Suecia', 'Switzerland': 'Suiza', 'Tajikistan': 'Tayikistán', 'Tanzania': 'Tanzania', 'Thailand': 'Tailandia',
    'Trinidad and Tobago': 'Trinidad y Tobago', 'Tunisia': 'Túnez', 'Turkey': 'Turquía', 'Turkiye': 'Turquía', 'Türkiye': 'Turquía', 'Turkmenistan': 'Turkmenistán', 'Ukraine': 'Ucrania', 'United Arab Emirates': 'Emiratos Árabes', 'Uruguay': 'Uruguay',
    'USA': 'Estados Unidos', 'United States': 'Estados Unidos', 'Uzbekistan': 'Uzbekistán', 'Venezuela': 'Venezuela', 'Vietnam': 'Vietnam', 'Wales': 'Gales', 'Zambia': 'Zambia', 'Zimbabwe': 'Zimbabue', 'Botswana': 'Botsuana', 'Mozambique': 'Mozambique',
    'Uganda': 'Uganda', 'Kenya': 'Kenia', 'Rwanda': 'Ruanda', 'Cameroon': 'Camerún', 'Ethiopia': 'Etiopía', 'Suriname': 'Surinam', 'Myanmar': 'Birmania', 'Kyrgyzstan': 'Kirguistán', 'Syria': 'Siria', 'Scotland': 'Escocia', 'England': 'Inglaterra', 'Spain': 'España', 'Japan': 'Japón', 'Denmark': 'Dinamarca', 'Argentina': 'Argentina', 'Canada': 'Canadá', 'Liechtenstein': 'Liechtenstein',
    'Kyrgyz Republic': 'Kirguistán', 'Malawi': 'Malaui', 'Togo': 'Togo', 'South Sudan': 'Sudán del Sur', 'Gabon': 'Gabón', 'Burkina Faso': 'Burkina Faso', 'Mongolia': 'Mongolia', 'Sierra Leone': 'Sierra Leona', 'Comoros Islands': 'Comoras',
    'Gambia': 'Gambia', 'Mauritius': 'Mauricio', 'Burundi': 'Burundi', 'Chinese Taipei': 'Taiwán', 'Congo': 'Congo', 'Guinea-Bissau': 'Guinea-Bisáu', 'Guinea': 'Guinea', 'Chad': 'Chad', 'Maldives': 'Maldivas', 'Macao': 'Macao', 'Niger': 'Níger', 'Eswatini': 'Esuatini'}
FINALES = ('STATUS_FULL_TIME', 'STATUS_FINAL_AET', 'STATUS_FINAL_PEN')
HP = dict(vida=900, l_pais=2.0, l_club=12.0, l_club_fuera=3.0)
APRENDE = 0.05


def telas(c):
    """Colores de la camiseta. La fuente pone negro cuando no los sabe: en ese caso es mejor una camiseta neutra."""
    c1, c2 = (c.get('color') or '').lower(), (c.get('alternateColor') or '').lower()
    if c1 in ('', '000000'): return '', ''
    return '#' + c1, '#' + c2 if c2 and c2 != c1 else ''


def colores_de_ligas(a, ids):
    """Clubes de las ligas de la app que no tienen ficha propia en equipos.txt."""
    con = {f[0] for f in json.load(open(DATOS + '/equipos.json'))}; out = {}; t = dict(partidos.colores)
    for f in glob.glob((a.ligas or '/nada') + '/*.json'):
        for ev in json.load(open(f)).get('events', []):
            for x in ev['competitions'][0]['competitors']: t[x['id']] = x['team']
    for i, c in t.items():
        if i in ids and ids[i] not in con and telas(c)[0]: out[ids[i]] = [c.get('abbreviation') or '', *telas(c)]
    return dict(sorted(out.items()))


def exportar(a):
    ms, nombres, sede, ids, paises = cargar(a); elos = Elos(a.elo); hoy = max(m['dia'] for m in ms) + 1
    mo = Modelo(ms, paises, hoy, **HP); colores = partidos.colores
    def clave(t): return ids.get(t) or 'x%s|%s' % (t, nombres[t])
    clubes, equipos, faltan = {}, {}, set()
    # los que jugaron hace poco y los que tienen partido en el calendario, aunque nunca hayan jugado una copa
    vivos = {m[l] for m in ms for l in 'ha' if hoy - m['dia'] < 4 * 365} | partidos.futuros
    for t in sorted(set(mo.t) | partidos.futuros):
        ajuste = round(float(mo.R[mo.t[t]]), 4) if t in mo.t else 0.0
        paises.setdefault(t, ids[t].split('|')[0] if t in ids else 'x' + sede.get(t, '?'))
        if t in ids: clubes[clave(t)] = [paises[t], ajuste]
        elif t in vivos:
            clubes[clave(t)] = [paises[t], ajuste]; c = colores[t]; p = paises[t][1:]
            if p != '?' and p not in PAISES: faltan.add(p)
            equipos[t] = [clave(t), c.get('abbreviation') or '', *telas(c), PAISES.get(p, '')]
    print('países sin traducir', faltan); clubes_con_id = [t for t in set(mo.t) | partidos.futuros if t in ids]   # los que ya no juegan en una liga seguida entran sin Elo
    o = dict(a=round(float(mo.A), 5), aprende=APRENDE, cierre=int(hoy - 1), otro=-0.8,
             base={c: round(float(mo.B[i]), 5) for c, i in mo.c.items()}, casa={c: round(float(mo.H[i]), 5) for c, i in mo.c.items()},
             paises={p: round(float(mo.P[i]), 4) for p, i in mo.p.items()}, clubes=clubes, equipos=equipos, colores=colores_de_ligas(a, ids),
             viejos=sorted(ids[t] for t in clubes_con_id if elos.en(ids[t], hoy) is None),
             copas={v[0]: [v[1], v[2], CONF[k.split('.')[0]], k] for k, v in COPAS.items()})
    if a.ref:
        import random; random.seed(4); casos = []; el = {k: v[0] for k, v in json.load(open(DATOS + '/clubes.json'))['equipos'].items()}
        for m in random.sample([m for m in ms if m['dia'] > hoy - 500 and clave(m['h']) in clubes and clave(m['a']) in clubes], 128):
            x = dict(m, neutral=False, eh=None, ea=None)
            for l in 'ha':
                e = el.get(ids[m[l]]) if m[l] in ids and ids[m[l]] not in o['viejos'] else None; x['e' + l] = None if e is None else (e - 1500) / 400
            lh, la = mo.lams(x); casos.append([m['conf'], clave(m['h']), clave(m['a'])] + [round(float(v), 5) for v in tres(lh, la)])
        json.dump(casos, open(a.ref, 'w'), ensure_ascii=False)
    json.dump(o, open(a.salida + '/copas.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    vistos, filas = set(), []
    porid = {m['id']: m for m in ms}
    for f in sorted(glob.glob(a.espn + '/*.json')):
        slug = os.path.basename(f)[:-5].rsplit('_', 1)[0].replace('_qual', '')
        if slug not in COPAS: continue
        for ev in json.load(open(f)).get('events', []):
            if ev['id'] in vistos or ev['date'] < '2023-07-01': continue
            k = ev['competitions'][0]; h, v = sorted(k['competitors'], key=lambda x: x['homeAway'] != 'home'); st = k['status']['type']
            if 'TBD' in h['team']['displayName'] + v['team']['displayName']: continue
            m = porid.get(ev['id'])
            if m is None and st['state'] != 'pre': continue
            t = dt.datetime.fromisoformat(ev['date'].replace('Z', '+00:00')); nota = k.get('altGameNote') or ''
            vistos.add(ev['id']); dia = int(t.timestamp()) // 86400
            grupo = next((x for x in ('Group ' + c for c in 'ABCDEFGHIJKL') if nota.endswith(x)), nota.split(', ')[-1] if ', ' in nota else '')
            extra = ''
            if m and st['name'] != 'STATUS_FULL_TIME':
                extra = h['score'] + '-' + v['score'] + (':%s-%s' % (h.get('shootoutScore', 0), v.get('shootoutScore', 0)) if st['name'].endswith('PEN') else '')
            el = [elos.en(ids[x], dia) if x in ids else None for x in (h['id'], v['id'])]
            filas.append([ev['id'], COPAS[slug][0], ev['season']['year'], ev['season']['slug'], grupo, int(t.timestamp()), clave(h['id']), clave(v['id']), m['gh'] if m else '', m['ga'] if m else '', extra] + ['' if x is None else round(x) for x in el])
    filas.sort(key=lambda f: f[5])
    open(a.salida + '/copas.tsv', 'w').write(''.join('\t'.join(map(str, f)) + '\n' for f in filas)); print(len(filas), 'partidos,', len(clubes), 'clubes,', len(equipos), 'nuevos')


if __name__ == '__main__':
    p = argparse.ArgumentParser(); p.add_argument('--espn', required=True); p.add_argument('--elo', required=True); p.add_argument('--ligas', help='marcadores de las ligas, para los colores'); p.add_argument('--salida', default=DATOS); p.add_argument('--ref', help='dónde guardar los casos para la prueba de paridad')
    exportar(p.parse_args())
