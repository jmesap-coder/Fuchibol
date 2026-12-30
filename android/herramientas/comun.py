"""Lectura de equipos.txt y de los calendarios de openfootball (dominio público)."""
import json, re, sys
from pathlib import Path
import numpy as np
import pandas as pd

RAIZ = Path(__file__).resolve().parents[2]
sys.path[:0] = [str(RAIZ / 'modelo_clubes'), str(RAIZ / 'modelo_elite'), str(RAIZ / 'app' / 'backend')]
AQUI = Path(__file__).resolve().parent

# archivo de openfootball/football.json -> (división del modelo, país)
OF = {'2026-27/en.1': 'E0', '2026-27/en.2': 'E1', '2026-27/es.1': 'SP1', '2026-27/it.1': 'I1',
      '2026-27/de.1': 'D1', '2026-27/fr.1': 'F1', '2026-27/nl.1': 'N1', '2026-27/pt.1': 'P1', '2026/br.1': 'BRA'}
OF_HISTORICO = {'2025/br.1': 'BRA', '2025/ar.1': 'ARG'}
PAIS = {'E0': 'ENG', 'E1': 'ENG', 'SP1': 'ESP', 'I1': 'ITA', 'D1': 'GER', 'F1': 'FRA', 'N1': 'NED', 'P1': 'POR',
        'BRA': 'BRA', 'ARG': 'ARG', 'COL': 'COL'}
EPOCA = pd.Timestamp('1970-01-01')


def dia(f):
    return int((pd.Timestamp(f) - EPOCA).days)


def leer_equipos():
    """-> [(pais, clave, nombre, abreviatura, patron, c1, c2, [alias])]"""
    pais, out = None, []
    for l in (AQUI / 'equipos.txt').read_text(encoding='utf8').splitlines():
        if not l or l[0] == '#': continue
        if l[0] == '@': pais = l[1:]; continue
        clave, nombre, abr, camisa, alias = l.split('|')
        pat, c1, c2 = camisa.split()
        out.append((pais, clave, nombre, abr, pat, c1, c2, [a for a in alias.split(';') if a]))
    return out


def alias():
    return {(p, a): clave for p, clave, *_, al in leer_equipos() for a in al}


def leer_json(ruta, div, al):
    filas = []
    for m in json.loads(Path(ruta).read_text(encoding='utf8'))['matches']:
        s = m.get('score')
        if m.get('status') and not s: continue
        # el marcador viene como {"ft": [2, 1], "ht": [1, 0]} o, sin dato del descanso, como [0, 0]
        ft = s.get('ft') if isinstance(s, dict) else s
        filas.append((div, m['date'], m.get('time', '')[:5], al[PAIS[div], m['team1']], al[PAIS[div], m['team2']],
                      ft[0] if ft else None, ft[1] if ft else None))
    return filas


def leer_txt_colombia(ruta, al):
    filas, fecha, anio, hora = [], None, None, ''
    for l in Path(ruta).read_text(encoding='utf8').splitlines():
        m = re.match(r'\s+(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\w{3}) (\d+)(?: (\d{4}))?\s*$', l)
        if m:
            anio = m[3] or anio; hora = ''
            fecha = pd.to_datetime(f'{m[2]} {m[1]} {anio}', format='%d %b %Y'); continue
        m = re.match(r'\s+(\d\d:\d\d)?\s*(\S.*?)\s+v\s+(\S.*?)(?:\s{2,}(\S.*))?$', l)
        if not m: continue
        hora = m[1] or hora
        r = m[4] or ''
        g = re.search(r'pen\. \((\d+)-(\d+)', r) or re.match(r'(\d+)-(\d+)', r)
        filas.append(('COL', str(fecha.date()), hora, al['COL', m[2]], al['COL', m[3]],
                      int(g[1]) if g else None, int(g[2]) if g else None))
    return filas


def partidos_extra(of_json, of_sur):
    """Resultados posteriores al cierre del modelo de clubes, más Colombia, ordenados."""
    al = alias(); F = []
    for y in (2023, 2024, 2025): F += leer_txt_colombia(Path(of_sur) / f'colombia/{y}_co1.txt', al)
    for f, d in {**OF_HISTORICO, **OF}.items(): F += leer_json(Path(of_json) / f'{f}.json', d, al)
    return pd.DataFrame(F, columns=['div', 'fecha', 'hora', 'local', 'visita', 'gl', 'gv'])
