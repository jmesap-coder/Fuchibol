"""Carga y limpieza de los partidos de clubes.

Fuente: xgabora/Club-Football-Match-Data-2000-2025 (resultados y cuotas de football-data.co.uk).
Solo se usan columnas conocidas ANTES del partido (equipos, fecha, liga, cuotas de cierre como
benchmark) y el resultado final como objetivo. Las estadísticas del propio partido (tiros, córners)
solo se usan para ACTUALIZAR ratings después del partido, nunca como variable del mismo partido.
"""
import numpy as np
import pandas as pd

# división -> (país, nivel, nombre, región)
LIGAS = {
    'E0': ('ENG', 1, 'Premier League', 'EUR'), 'E1': ('ENG', 2, 'Championship', 'EUR'),
    'E2': ('ENG', 3, 'League One', 'EUR'), 'E3': ('ENG', 4, 'League Two', 'EUR'),
    'EC': ('ENG', 5, 'National League', 'EUR'),
    'SC0': ('SCO', 1, 'Premiership', 'EUR'), 'SC1': ('SCO', 2, 'Championship', 'EUR'),
    'SC2': ('SCO', 3, 'League One', 'EUR'), 'SC3': ('SCO', 4, 'League Two', 'EUR'),
    'D1': ('GER', 1, 'Bundesliga', 'EUR'), 'D2': ('GER', 2, '2. Bundesliga', 'EUR'),
    'I1': ('ITA', 1, 'Serie A', 'EUR'), 'I2': ('ITA', 2, 'Serie B', 'EUR'),
    'SP1': ('ESP', 1, 'La Liga', 'EUR'), 'SP2': ('ESP', 2, 'Segunda', 'EUR'),
    'F1': ('FRA', 1, 'Ligue 1', 'EUR'), 'F2': ('FRA', 2, 'Ligue 2', 'EUR'),
    'N1': ('NED', 1, 'Eredivisie', 'EUR'), 'B1': ('BEL', 1, 'Pro League', 'EUR'),
    'P1': ('POR', 1, 'Primeira Liga', 'EUR'), 'T1': ('TUR', 1, 'Süper Lig', 'EUR'),
    'G1': ('GRE', 1, 'Super League', 'EUR'),
    'AUT': ('AUT', 1, 'Bundesliga', 'EUR'), 'DEN': ('DEN', 1, 'Superliga', 'EUR'),
    'FIN': ('FIN', 1, 'Veikkausliiga', 'EUR'), 'IRL': ('IRL', 1, 'Premier Division', 'EUR'),
    'NOR': ('NOR', 1, 'Eliteserien', 'EUR'), 'POL': ('POL', 1, 'Ekstraklasa', 'EUR'),
    'ROM': ('ROU', 1, 'Liga I', 'EUR'), 'RUS': ('RUS', 1, 'Premier League', 'EUR'),
    'SUI': ('SUI', 1, 'Super League', 'EUR'), 'SWE': ('SWE', 1, 'Allsvenskan', 'EUR'),
    'ARG': ('ARG', 1, 'Liga Profesional', 'SAM'), 'BRA': ('BRA', 1, 'Brasileirão', 'SAM'),
    'COL': ('COL', 1, 'Liga BetPlay', 'SAM'),   # v4: resultados, tiros y córners de ESPN (data/suramerica.csv)
    'MEX': ('MEX', 1, 'Liga MX', 'NAM'), 'USA': ('USA', 1, 'MLS', 'NAM'),
    'CHN': ('CHN', 1, 'Super League', 'ASI'), 'JAP': ('JPN', 1, 'J1 League', 'ASI'),
}
CALENDARIO = {'BRA', 'USA', 'CHN', 'JAP', 'NOR', 'SWE', 'FIN', 'IRL'}
RES = {'H': 0, 'D': 1, 'A': 2}


def cargar(ruta='data/Matches.csv', extra=None) -> pd.DataFrame:
    """Devuelve un DataFrame limpio y ordenado cronológicamente.
    extra: lista de CSV adicionales con el mismo formato (para actualizar con partidos nuevos)."""
    rutas = [ruta] + list(extra or [])
    d = pd.concat([pd.read_csv(r, low_memory=False) for r in rutas], ignore_index=True)
    d = d[d.Division.isin(LIGAS)].copy()
    d = d.dropna(subset=['FTHome', 'FTAway', 'HomeTeam', 'AwayTeam', 'MatchDate'])
    d['date'] = pd.to_datetime(d.MatchDate)
    d['time'] = d.MatchTime.fillna('12:00:00')
    info = pd.DataFrame(LIGAS, index=['pais', 'nivel', 'liga', 'region']).T
    d = d.join(info, on='Division'); d['nivel'] = d.nivel.astype(int)
    # clave de equipo = país + nombre (evita colisiones como "Rangers" o "Arsenal" en otros países)
    d['home'] = d.pais + '|' + d.HomeTeam.str.strip()
    d['away'] = d.pais + '|' + d.AwayTeam.str.strip()
    d['hg'] = d.FTHome.astype(int); d['ag'] = d.FTAway.astype(int)
    d['y'] = np.select([d.hg > d.ag, d.hg == d.ag], [0, 1], 2)
    # tiros a puerta (solo para actualizar ratings tras el partido)
    d['hst'] = d.HomeTarget; d['ast'] = d.AwayTarget
    # v3: tiros totales y córners (solo para actualizar ratings tras el partido)
    for c, s_ in (('HomeShots', 'hsh'), ('AwayShots', 'ash'), ('HomeCorners', 'hco'), ('AwayCorners', 'aco')):
        d[s_] = d[c] if c in d.columns else np.nan
    # cuotas Bet365 -> probabilidades implícitas normalizadas (benchmark de mercado)
    o = d[['OddHome', 'OddDraw', 'OddAway']].where(lambda x: x > 1.0)
    inv = 1.0 / o
    d['overround'] = inv.sum(1, min_count=3)
    for c, s in zip(['OddHome', 'OddDraw', 'OddAway'], ['mk_loc', 'mk_emp', 'mk_vis']):
        d[s] = inv[c] / d.overround
    d['div'] = d.Division
    # etiqueta de temporada para el motor de ratings: año calendario en ligas que juegan ene-dic;
    # en ARG y MEX (torneos cortos / formatos cambiantes) el cambio se detecta solo por la pausa.
    cal = d['div'].isin(CALENDARIO)
    d['temp_motor'] = np.where(cal, d.date.dt.year, np.where(d['div'].isin(['ARG', 'MEX']), -1,
                               np.where(d.date.dt.month >= 7, d.date.dt.year, d.date.dt.year - 1)))
    # temporada: julio-junio (para ligas de año calendario es solo una etiqueta de corte temporal)
    d['temporada'] = np.where(d.date.dt.month >= 7, d.date.dt.year, d.date.dt.year - 1)
    # duplicados exactos (mismo partido dos veces)
    d = d.drop_duplicates(subset=['date', 'home', 'away'])
    d = d.sort_values(['date', 'time', 'div']).reset_index(drop=True)
    cols = ['date', 'time', 'temporada', 'temp_motor', 'div', 'pais', 'nivel', 'liga', 'region', 'home', 'away',
            'hg', 'ag', 'y', 'hst', 'ast', 'hsh', 'ash', 'hco', 'aco', 'mk_loc', 'mk_emp', 'mk_vis', 'overround']
    return d[cols]
