"""Valor de mercado de cada selección (Transfermarkt), causal: el día 1 de cada mes se suma el valor de los
23 jugadores más caros con esa nacionalidad, usando su última tasación con fecha ANTERIOR a ese día
(y de menos de 12 meses, para excluir retirados). Un partido usa la instantánea del mes en que se juega."""
import numpy as np, pandas as pd, difflib
TM = 'data/transfermarkt/'   # players.csv.gz y player_valuations.csv.gz (dcaribou/transfermarkt-datasets)
ALIAS = {'Korea, South': 'South Korea', 'Korea, North': 'North Korea', 'Türkiye': 'Turkey', "Cote d'Ivoire": 'Ivory Coast',
         'Bosnia-Herzegovina': 'Bosnia and Herzegovina', 'Chinese Taipei (Taiwan)': 'Taiwan', 'DR Congo': 'DR Congo',
         'Cape Verde': 'Cape Verde', 'Curacao': 'Curaçao', 'The Gambia': 'Gambia', 'Kyrgyzstan': 'Kyrgyzstan',
         'Czech Republic': 'Czech Republic', 'Ireland': 'Republic of Ireland', 'Macedonia': 'North Macedonia',
         'North Macedonia': 'North Macedonia', 'St. Kitts & Nevis': 'Saint Kitts and Nevis', 'St. Lucia': 'Saint Lucia',
         'St. Vincent & Grenadinen': 'Saint Vincent and the Grenadines', 'Antigua and Barbuda': 'Antigua and Barbuda',
         'Trinidad and Tobago': 'Trinidad and Tobago', 'Brunei Darussalam': 'Brunei', 'Southern Sudan': 'South Sudan',
         'Eswatini': 'Eswatini', 'Timor-Leste': 'East Timor', 'Hongkong': 'Hong Kong', 'Neukaledonien': 'New Caledonia',
         'Sao Tome and Principe': 'São Tomé and Príncipe', 'Central African Republic': 'Central African Republic'}

def construir(equipos, tm=TM):
    p = pd.read_csv(tm + 'players.csv.gz', usecols=['player_id', 'country_of_citizenship']).dropna()
    v = pd.read_csv(tm + 'player_valuations.csv.gz', usecols=['player_id', 'date', 'market_value_in_eur'])
    v['date'] = pd.to_datetime(v.date)
    eq = set(equipos)
    def mapa(c):
        c2 = ALIAS.get(c, c)
        if c2 in eq: return c2
        m = difflib.get_close_matches(c2, eq, n=1, cutoff=0.9)
        return m[0] if m else None
    paises = {c: mapa(c) for c in p.country_of_citizenship.unique()}
    p['team'] = p.country_of_citizenship.map(paises); p = p.dropna()
    v = v.merge(p[['player_id', 'team']], on='player_id').sort_values('date')
    meses = pd.date_range('2005-01-01', '2026-12-01', freq='MS')
    filas = []
    for t, g in v.groupby('team'):
        for M in meses:
            h = g[(g.date < M) & (g.date >= M - pd.DateOffset(months=12))]
            if h.empty: continue
            last = h.groupby('player_id').market_value_in_eur.last().sort_values(ascending=False)
            filas.append((t, M, last.iloc[:23].sum(), len(last)))
    S = pd.DataFrame(filas, columns=['team', 'mes', 'sv', 'nj'])
    sin = sorted(c for c, m in paises.items() if m is None)
    return S, sin

def unir(F, S):
    F = F.copy(); F['mes'] = F.date.values.astype('datetime64[M]')
    for lado, col in (('h', 'home'), ('a', 'away')):
        k = S.rename(columns={'team': col, 'sv': f'sv_{lado}', 'nj': f'nj_{lado}'})
        F = F.merge(k[[col, 'mes', f'sv_{lado}', f'nj_{lado}']], on=[col, 'mes'], how='left')
        ok = (F[f'nj_{lado}'] >= 11)
        F[f'svok_{lado}'] = ok.astype(float)
        F[f'lsv_{lado}'] = np.where(ok, np.log(F[f'sv_{lado}'].where(ok, 1)), np.nan)
    return F.drop(columns=['mes'])


def cargar_tabla(ruta='data/valor_selecciones.csv'):
    S = pd.read_csv(ruta, parse_dates=['mes']); return S


def valores_partido(S, local, visitante, fecha):
    """Variables de valor para un partido nuevo (instantánea del mes de la fecha o la última anterior)."""
    mes = pd.Timestamp(fecha).to_period('M').to_timestamp()
    out = {}
    for lado, t in (('h', local), ('a', visitante)):
        g = S[(S.team == t) & (S.mes <= mes)]
        r = g.iloc[-1] if len(g) else None
        ok = r is not None and r.nj >= 11 and (mes - r.mes).days <= 62
        out[f'svok_{lado}'] = float(ok); out[f'lsv_{lado}'] = float(np.log(r.sv)) if ok else np.nan
    return out
