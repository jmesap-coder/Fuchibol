"""Conversión de CSV descargados de football-data.co.uk al formato interno, para añadir partidos
nuevos sin reconstruir nada a mano.

Formatos soportados:
  * Ligas principales (https://www.football-data.co.uk/mmz4281/2627/E0.csv):
    Div, Date (dd/mm/yy o dd/mm/yyyy), Time, HomeTeam, AwayTeam, FTHG, FTAG, HST, AST, B365H/D/A
  * Ligas "extra" (https://www.football-data.co.uk/new/ARG.csv, BRA.csv, ...):
    Country, League, Season, Date, Time, Home, Away, HG, AG, Res, B365CH/... o AvgCH/... o PSCH/...
Los nombres de equipos de football-data coinciden en su gran mayoría con los del dataset base
(que también viene de football-data); los que no coincidan se reportan para revisarlos.
"""
import pandas as pd

NEW_DIV = {'Argentina': 'ARG', 'Brazil': 'BRA', 'Austria': 'AUT', 'China': 'CHN', 'Denmark': 'DEN',
           'Finland': 'FIN', 'Ireland': 'IRL', 'Japan': 'JAP', 'Mexico': 'MEX', 'Norway': 'NOR',
           'Poland': 'POL', 'Romania': 'ROM', 'Russia': 'RUS', 'Switzerland': 'SUI', 'Sweden': 'SWE',
           'USA': 'USA'}


def _primera(df, cols):
    for c in cols:
        if c in df.columns:
            return df[c]
    return pd.Series([float('nan')] * len(df), index=df.index)


def convertir_football_data(ruta: str) -> pd.DataFrame:
    r = pd.read_csv(ruta, encoding='latin-1')
    r = r.dropna(how='all')
    if 'Div' in r.columns:                         # formato de ligas principales
        out = pd.DataFrame({'Division': r.Div, 'HomeTeam': r.HomeTeam, 'AwayTeam': r.AwayTeam,
                            'FTHome': r.FTHG, 'FTAway': r.FTAG,
                            'HomeTarget': _primera(r, ['HST']), 'AwayTarget': _primera(r, ['AST']),
                            'HomeShots': _primera(r, ['HS']), 'AwayShots': _primera(r, ['AS']),
                            'HomeCorners': _primera(r, ['HC']), 'AwayCorners': _primera(r, ['AC']),
                            'OddHome': _primera(r, ['B365H', 'AvgH', 'PSH']),
                            'OddDraw': _primera(r, ['B365D', 'AvgD', 'PSD']),
                            'OddAway': _primera(r, ['B365A', 'AvgA', 'PSA'])})
    else:                                          # formato "new" (ligas extra)
        out = pd.DataFrame({'Division': r.Country.map(NEW_DIV), 'HomeTeam': r.Home, 'AwayTeam': r.Away,
                            'FTHome': r.HG, 'FTAway': r.AG,
                            'OddHome': _primera(r, ['B365CH', 'PSCH', 'AvgCH', 'B365H', 'AvgH']),
                            'OddDraw': _primera(r, ['B365CD', 'PSCD', 'AvgCD', 'B365D', 'AvgD']),
                            'OddAway': _primera(r, ['B365CA', 'PSCA', 'AvgCA', 'B365A', 'AvgA'])})
    out['MatchDate'] = pd.to_datetime(r.Date, dayfirst=True).dt.strftime('%Y-%m-%d')
    out['MatchTime'] = (r['Time'].astype(str).str.slice(0, 5) + ':00') if 'Time' in r.columns else None
    out['FTResult'] = r.get('FTR', r.get('Res'))
    return out.dropna(subset=['FTHome', 'FTAway'])


def nombres_desconocidos(nuevos: pd.DataFrame, base: pd.DataFrame):
    """Equipos del CSV nuevo que no aparecen en el histórico de su misma división/país:
    pueden ser ascendidos legítimos o nombres escritos de otra forma."""
    conocidos = set(base.HomeTeam) | set(base.AwayTeam)
    nuevos_eq = set(nuevos.HomeTeam) | set(nuevos.AwayTeam)
    return sorted(nuevos_eq - conocidos)
