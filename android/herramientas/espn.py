"""Relaciona los equipos de ESPN con los de la app y pone al día la Liga BetPlay.

    python espn.py --espn <carpeta con LIGA_AÑO.json> --red <carpeta con los archivos que baja la app>

Los nombres cambian de una fuente a otra, así que la relación sale de los partidos: el equipo de ESPN que jugó los mismos días y
con los mismos marcadores es el mismo equipo. Escribe assets/datos/espn.json y agrega los resultados de Colombia a semilla/historico.tsv.
"""
import argparse, csv, json, collections, datetime as dt, pathlib
ap = argparse.ArgumentParser(); ap.add_argument('--espn', required=True); ap.add_argument('--red', required=True); A = ap.parse_args()
D = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/assets/datos'; E = pathlib.Path(A.espn); R = pathlib.Path(A.red)
LIGAS = {'eng.1':'E0','eng.2':'E1','eng.3':'E2','eng.4':'E3','eng.5':'EC','sco.1':'SC0','sco.2':'SC1','sco.3':'SC2','sco.4':'SC3','ger.1':'D1','ger.2':'D2','ita.1':'I1','ita.2':'I2',
  'esp.1':'SP1','esp.2':'SP2','fra.1':'F1','fra.2':'F2','ned.1':'N1','bel.1':'B1','por.1':'P1','tur.1':'T1','gre.1':'G1','arg.1':'ARG','aut.1':'AUT','bra.1':'BRA','chn.1':'CHN','den.1':'DEN',
  'irl.1':'IRL','jpn.1':'JAP','mex.1':'MEX','nor.1':'NOR','rou.1':'ROM','rus.1':'RUS','swe.1':'SWE','sui.1':'SUI','usa.1':'USA','col.1':'COL'}
RENOMBRADOS = {'MEX|Tigres UANL':'MEX|U.A.N.L.- Tigres','MEX|UNAM Pumas':'MEX|U.N.A.M.- Pumas','ROU|Dinamo Bucuresti':'ROU|Din. Bucuresti'}
clubes = json.load(open(D/'clubes.json')); pais = {k: v['pais'] for k, v in clubes['ligas'].items()}
EXTRA = {'Argentina':'ARG','Brazil':'BRA','Austria':'AUT','China':'CHN','Denmark':'DEN','Finland':'FIN','Ireland':'IRL','Japan':'JAP','Mexico':'MEX','Norway':'NOR','Poland':'POL','Romania':'ROM','Russia':'RUS','Switzerland':'SUI','Sweden':'SWE','USA':'USA'}
nuestros = collections.defaultdict(list)   # (div, día, gl, gv) -> [(local, visita)]
def poner(div, f, h, a, gl, gv):
    p = pais[div]; h, a = (RENOMBRADOS.get(f'{p}|{x}', f'{p}|{x}') for x in (h, a)); nuestros[div, f, gl, gv].append((h, a))
for f in list(R.glob('fd_*.csv')):
    if 'proximos' in f.name: continue
    for r in csv.DictReader(open(f, encoding='utf-8-sig', errors='replace')):
        try:
            d = dt.datetime.strptime(r['Date'], '%d/%m/%Y').date()
            if d.year < 2025: continue
            poner(r['Div'] if 'Div' in r else EXTRA[r['Country']], d, r.get('HomeTeam') or r['Home'], r.get('AwayTeam') or r['Away'], int(float(r.get('FTHG') or r['HG'])), int(float(r.get('FTAG') or r['AG'])))
        except (ValueError, KeyError, TypeError): pass
hist = [l.rstrip('\n').split('\t') for l in open(D/'semilla/historico.tsv')]
hist = [r for r in hist if r[0] != 'COL' or r[1] <= '2025-05-04']
for r in hist:
    if r[0] == 'COL' and r[1] >= '2025': poner('COL', dt.date.fromisoformat(r[1]), r[3], r[4], int(r[5]), int(r[6]))
for r in csv.DictReader(open(R/'selecciones.csv')):
    if r['date'] >= '2025' and r['home_score'] not in ('', 'NA'):
        nuestros['SEL', dt.date.fromisoformat(r['date']), int(r['home_score']), int(r['away_score'])].append((r['home_team'], r['away_team']))
votos = collections.defaultdict(collections.Counter); nombre = {}; jugados = collections.Counter(); col = {}
for f in sorted(E.glob('*.json')):
    d = json.load(open(f)); slug = f.stem.rsplit('_', 1)[0]; div = LIGAS.get(slug, 'SEL')
    for e in d.get('events', []):
        c = e['competitions'][0]; s = e['status']['type']; q = {x['homeAway']: x for x in c['competitors']}
        if s['state'] != 'post' or not s['name'].startswith(('STATUS_FULL', 'STATUS_FINAL')): continue
        ids = [q[k]['team']['id'] for k in ('home', 'away')]; gl, gv = int(q['home']['score']), int(q['away']['score']); t = dt.datetime.strptime(e['date'], '%Y-%m-%dT%H:%MZ')
        for k, i in zip(('home', 'away'), ids): nombre[i] = q[k]['team']['displayName']; jugados[div, i] += 1
        if div == 'COL': col[e['id']] = (t - dt.timedelta(hours=5), *ids, gl, gv)
        for x in (-1, 0, 1):
            for h, a in nuestros.get((div, t.date() + dt.timedelta(days=x), gl, gv), []): votos[div, ids[0]][h] += 1; votos[div, ids[1]][a] += 1
mapa = {}; duda = []
for (div, i), n in jugados.items():
    v = votos[div, i].most_common(2)
    if v and v[0][1] >= 2 and (len(v) == 1 or v[0][1] >= 1.8 * v[1][1]): mapa.setdefault(i, v[0][0])
    else: duda.append((div, i, nombre[i], n, v))
inv = collections.defaultdict(list)
for i, k in mapa.items(): inv[k].append((i, nombre[i]))
if __name__ == '__main__':
    print('equipos', len(mapa)); print('repetidos', {k: v for k, v in inv.items() if len(v) > 1}); print('dudas', len(duda), *duda, sep='\n')
    import random; print(random.Random(1).sample([(nombre[i], k) for i, k in mapa.items()], 40)); print([(nombre[i], k) for i, k in mapa.items() if k.startswith('COL')])
    # selecciones con pocos partidos: basta con que el nombre sea idéntico
    sel = set(json.load(open(D/'selecciones.json'))['equipos'])
    for d_, i, n, *_ in duda:
        if d_ == 'SEL' and n in sel and n not in inv: mapa[i] = n
    # ascendidos a la liga colombiana, sin partidos en los datos anteriores
    for i, k in {'10309': 'COL|Jaguares', '6101': 'COL|Cucuta', '5479': 'COL|Real Cartagena', '5487': 'COL|Deportes Quindio'}.items(): mapa.setdefault(i, k)
    ligas = {json.load(open(E/f'{s}_2026.json'))['leagues'][0]['id']: [s, d] for s, d in LIGAS.items()
        if json.load(open(E/f'{s}_2026.json')).get('events')}  # solo las que la fuente sigue cubriendo
    # nombres como los muestra la app, para que los avisos no tengan que cargar los modelos
    visible = {x[0]: x[1] for x in json.load(open(D/'equipos.json'))} | {k: v[0] for k, v in json.load(open(D/'selecciones.json'))['equipos'].items()}
    json.dump({'ligas': ligas, 'nombres': {k: visible[k] for k in sorted(set(mapa.values())) if visible.get(k, k.split('|')[-1]) != k.split('|')[-1]}, 'equipos': dict(sorted(mapa.items(), key=lambda x: int(x[0])))}, open(D/'espn.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    nuevos = [['COL', f'{t:%Y-%m-%d}', f'{t:%H:%M}', mapa[h].split('|')[1], mapa[a].split('|')[1], str(gl), str(gv)] for t, h, a, gl, gv in sorted(col.values()) if f'{t:%Y-%m-%d}' > '2025-05-04']
    (D/'semilla/historico.tsv').write_text(''.join('\t'.join(r) + '\n' for r in hist + nuevos))
    print('Colombia: +', len(nuevos), nuevos[0], nuevos[-1])
    import difflib, unicodedata
    def n(x): return ''.join(c for c in unicodedata.normalize('NFD', x.lower()) if c.isalnum() or c == ' ')
    raros = [(nombre.get(i, k), k) for i, k in mapa.items() if not set(w[:4] for w in n(nombre.get(i, k)).split() if len(w) > 2) & set(w[:4] for w in n(k.split('|')[-1]).split() if len(w) > 2)]
    print('RAROS', raros)
