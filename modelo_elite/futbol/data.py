"""Carga y limpieza de datos (dataset martj42/international_results)."""
from collections import Counter, defaultdict
import pandas as pd

URL = "https://raw.githubusercontent.com/martj42/international_results/master/results.csv"

CONMEBOL = {'Argentina', 'Bolivia', 'Brazil', 'Chile', 'Colombia', 'Ecuador',
            'Paraguay', 'Peru', 'Uruguay', 'Venezuela'}
# torneos que identifican la confederación de forma inequívoca (anfitriones invitados aparte)
CONF_TORNEOS = {
    'UEFA Euro qualification': 'UEFA', 'UEFA Nations League': 'UEFA',
    'African Cup of Nations qualification': 'CAF', 'COSAFA Cup': 'CAF', 'CECAFA Cup': 'CAF',
    'AFC Asian Cup qualification': 'AFC', 'Gulf Cup': 'AFC', 'AFF Championship': 'AFC',
    'SAFF Cup': 'AFC', 'EAFF Championship': 'AFC',
    'CONCACAF Nations League': 'CONCACAF', 'Gold Cup qualification': 'CONCACAF',
    'CFU Caribbean Cup qualification': 'CONCACAF', 'CONCACAF Championship qualification': 'CONCACAF',
    'UNCAF Cup': 'CONCACAF',
    'Oceania Nations Cup qualification': 'OFC', 'Oceania Nations Cup': 'OFC', 'South Pacific Games': 'OFC',
}
CONFS = ['UEFA', 'CONMEBOL', 'CONCACAF', 'CAF', 'AFC', 'OFC', 'OTRA']

FINALES_CONTINENTALES = {'Copa América', 'UEFA Euro', 'African Cup of Nations', 'AFC Asian Cup',
                         'Gold Cup', 'CONCACAF Championship', 'Oceania Nations Cup', 'Confederations Cup'}


def cargar(ruta_csv: str) -> pd.DataFrame:
    df = pd.read_csv(ruta_csv, parse_dates=['date'])
    df = df[df.home_score.notna() & df.away_score.notna()].copy()
    df[['home_score', 'away_score']] = df[['home_score', 'away_score']].astype(int)
    df['neutral'] = df['neutral'].astype(str).str.upper().isin(['TRUE', '1'])
    # orden estable: fecha y luego orden original del archivo
    df = df.reset_index(drop=True).reset_index().rename(columns={'index': 'orden'})
    df = df.sort_values(['date', 'orden'], kind='stable').reset_index(drop=True)
    # localía real: +1 local juega en casa, -1 el visitante juega en su país, 0 neutral
    df['venue'] = 0
    df.loc[~df.neutral, 'venue'] = 1
    df.loc[df.neutral & (df.country == df.away_team), 'venue'] = -1
    df.loc[df.neutral & (df.country == df.home_team), 'venue'] = 1
    return df


def confederaciones(df: pd.DataFrame) -> dict:
    """Confederación de cada selección por voto mayoritario en torneos regionales.
    Es un atributo estático de la selección (no usa resultados), por lo que no genera fuga."""
    votos, recientes = defaultdict(Counter), defaultdict(Counter)
    for r in df[df.tournament.isin(CONF_TORNEOS)].itertuples():
        c = CONF_TORNEOS[r.tournament]
        for t in (r.home_team, r.away_team):
            votos[t][c] += 1
            if r.date.year >= 2007: recientes[t][c] += 1   # p.ej. Australia pasó de OFC a AFC en 2006
    conf = {t: (recientes[t] or v).most_common(1)[0][0] for t, v in votos.items()}
    for t in CONMEBOL: conf[t] = 'CONMEBOL'
    return conf


def importancia(torneo: str) -> int:
    """0 amistoso, 1 torneo menor, 2 clasificatoria, 3 Nations League, 4 final continental, 5 Mundial."""
    if torneo == 'FIFA World Cup': return 5
    if torneo in FINALES_CONTINENTALES: return 4
    if 'Nations League' in torneo: return 3
    if 'qualification' in torneo: return 2
    if torneo == 'Friendly': return 0
    return 1
