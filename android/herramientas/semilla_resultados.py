"""Junta los resultados posteriores al modelo, con tiros al arco, tiros totales y córners, en un solo archivo que va dentro de la app.

Así el primer pronóstico, antes de cualquier descarga, ya cuenta con lo que se jugó. No lleva cuotas.
Uso: python3 -I semilla_resultados.py --fd <carpeta con fd_*.csv>
"""
import argparse, csv, datetime, glob, io, os, re
from pathlib import Path

ap = argparse.ArgumentParser(); ap.add_argument('--fd', required=True); A = ap.parse_args()
RAIZ = Path(__file__).resolve().parent.parent / 'app/src/main'
extra = dict(re.findall(r'"([A-Za-z]+)" to "([A-Z]{3})"', re.search(r'val EXTRA = mapOf\((.*?)\)\n', (RAIZ / 'java/com/fuchibol/app/datos/Partidos.kt').read_text(), re.S)[1]))
filas = []
for f in sorted(glob.glob(os.path.join(A.fd, 'fd_[0-9n]*.csv'))):
    b = Path(f).read_bytes()
    try: t = b.decode('utf-8-sig')
    except UnicodeDecodeError: t = b.decode('latin-1').removeprefix('ï»¿')
    for r in csv.DictReader(io.StringIO(t)):
        r = {(k or '').strip(): (v or '').strip() if isinstance(v, str) else '' for k, v in r.items()}
        g = lambda *k: next((r[x] for x in k if r.get(x)), '')
        gl, gv = g('FTHG', 'HG'), g('FTAG', 'AG')
        if not g('Date') or not gl or not gv: continue
        d, m, a = map(int, g('Date').split('/')); dia = datetime.date(a + 2000 if a < 100 else a, m, d)
        if dia < datetime.date(2024, 12, 1): continue
        filas.append((dia, [g('Div') or extra[g('Country')], dia.strftime('%d/%m/%Y'), g('Time'), g('HomeTeam', 'Home'), g('AwayTeam', 'Away'), str(int(float(gl))), str(int(float(gv))), *(g(x) for x in ('HST', 'AST', 'HS', 'AS', 'HC', 'AC'))]))
filas.sort(key=lambda x: x[0]); s = io.StringIO(); w = csv.writer(s, lineterminator='\n')
w.writerow('Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,HST,AST,HS,AS,HC,AC'.split(',')); w.writerows(x for _, x in filas)
(RAIZ / 'assets/datos/semilla/resultados.csv').write_text(s.getvalue()); print(len(filas), 'partidos,', filas[0][0], 'a', filas[-1][0])
