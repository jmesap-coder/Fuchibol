"""Fantasy Premier League (histórico de vaastav/Fantasy-Premier-League): rating por jugador según su posición.
GK: atajadas e influencia; DEF: bps (incluye quites, despejes, intercepciones) e influencia; MID: creatividad;
FWD: amenaza (threat). Todo por 90 minutos, con decaimiento y encogimiento hacia la media de la posición."""
import numpy as np, pandas as pd, unicodedata, re
from collections import defaultdict
FPL = 'data/fpl/'
TEMPS = ['2016-17','2017-18','2018-19','2019-20','2020-21','2021-22','2022-23','2023-24','2024-25','2025-26']
POS = {1: 'G', 2: 'D', 3: 'M', 4: 'F'}
def norm(s):
    s = unicodedata.normalize('NFKD', str(s)).encode('ascii', 'ignore').decode().lower()
    return re.sub(r'[^a-z ]', ' ', re.sub(r'_\d+$', '', s)).strip()
def cargar():
    out = []
    for t in TEMPS:
        g = pd.read_csv(FPL + f'{t}.csv', encoding='latin-1', low_memory=False)
        raw = pd.read_csv(FPL + f'raw_{t}.csv', encoding='latin-1', low_memory=False)
        raw['nom'] = (raw.first_name + ' ' + raw.second_name).map(norm)
        g = g.merge(raw[['id', 'element_type', 'nom', 'team']].rename(columns={'id': 'element', 'team': 'team_id'}), on='element', how='left')
        g['temp'] = t
        cols = ['temp', 'nom', 'element_type', 'team_id', 'fixture', 'kickoff_time', 'was_home', 'minutes', 'threat', 'creativity',
                'influence', 'bps', 'saves', 'team_h_score', 'team_a_score', 'opponent_team']
        out.append(g[cols])
    d = pd.concat(out); d['date'] = pd.to_datetime(d.kickoff_time).dt.tz_localize(None).dt.normalize()
    d['pos'] = d.element_type.map(POS)
    return d[d.minutes > 0]

def metrica(d):
    """Métrica por posición (por partido)."""
    return np.select([d.pos == 'F', d.pos == 'M', d.pos == 'D', d.pos == 'G'],
                     [d.threat, d.creativity + 0.5 * d.threat, d.bps + 0.2 * d.influence, d.bps + 0.2 * d.influence], 0.0)

def construir(F, espn_xi, k=3.0, decay=0.97):
    """espn_xi: dict índice fd -> {'h': [nombres], 'a': [nombres]} (once confirmado de ESPN)."""
    from collections import Counter
    import difflib
    d = cargar(); d['m'] = metrica(d); d['min90'] = d.minutes / 90
    # fixture -> partido fd (fecha +-1 y marcador) y equipo FPL -> equipo fd por votos
    fx = d.groupby(['temp', 'fixture']).agg(date=('date', 'first'), hs=('team_h_score', 'first'), as_=('team_a_score', 'first')).reset_index()
    home = d[d.was_home].groupby(['temp', 'fixture']).team_id.agg(lambda x: x.mode().iat[0]).rename('th')
    away = d[~d.was_home].groupby(['temp', 'fixture']).team_id.agg(lambda x: x.mode().iat[0]).rename('ta')
    fx = fx.join(home, on=['temp', 'fixture']).join(away, on=['temp', 'fixture'])
    E0 = F[F['div'] == 'E0'][['date', 'home', 'away', 'hg', 'ag']].reset_index()
    rows = []
    for sh in (0, -1, 1):
        m = fx.assign(date=fx.date + pd.Timedelta(days=sh)).merge(E0, on='date')
        m = m[(m.hs == m.hg) & (m.as_ == m.ag)]
        rows += [m[['temp', 'th', 'home']].set_axis(['temp', 't', 'team'], axis=1), m[['temp', 'ta', 'away']].set_axis(['temp', 't', 'team'], axis=1)]
    v = pd.concat(rows).value_counts().reset_index(name='n').sort_values('n').groupby(['temp', 't']).tail(1)
    tmap = {(r.temp, r.t): r.team for r in v.itertuples()}
    fx['home'] = [tmap.get((a, b)) for a, b in zip(fx.temp, fx.th)]; fx['away'] = [tmap.get((a, b)) for a, b in zip(fx.temp, fx.ta)]
    f2i = {}
    for sh in (0, -1, 1):
        m = fx.assign(date=fx.date + pd.Timedelta(days=sh)).merge(E0, on=['date', 'home', 'away'])
        for r in m.itertuples(): f2i.setdefault((r.temp, r.fixture), r.index)
    # medias y desviaciones por posición para estandarizar (por 90 minutos, solo jugadores con >=60 min)
    q = d[d.minutes >= 60]; st = q.groupby('pos').m.agg(['mean', 'std'])
    d['z'] = (d.m / d.min90.clip(lower=0.33) - d.pos.map(st['mean'])) / d.pos.map(st['std'])
    acc = defaultdict(lambda: np.zeros(2)); pos_de = {}
    hist = defaultdict(list)   # equipo fd -> listas (nombres con minutos) por partido
    out = {}
    d = d.sort_values('date'); fechas = sorted(d.date.unique())
    G = {k: g for k, g in d.groupby('date')}
    q_by_date = defaultdict(list)
    for (temp, fxid), i in f2i.items(): q_by_date[F.at[i, 'date']].append((temp, fxid, i))
    def rating(n): a = acc.get(n); return 0.0 if a is None else a[0] / (a[1] + k)
    todas = sorted(set(fechas) | set(q_by_date))
    for D in todas:
        for temp, fxid, i in q_by_date.get(D, []):
            res = {}
            for lado, col in (('h', 'home'), ('a', 'away')):
                team = F.at[i, col]; prev = hist[team][-5:]
                xi = espn_xi.get(i, {}).get(lado)
                if len(prev) < 3: break
                cnt = Counter(); [cnt.update(dict(p)) for p in prev]
                usual = [n for n, _ in cnt.most_common(11)]
                res[f'fu_{lado}'] = sum(rating(n) for n in usual)
                if xi:
                    noms = list(cnt) + [n for n in acc]  # candidatos: plantilla reciente primero
                    xs = []
                    for nm in xi:
                        c = difflib.get_close_matches(norm(nm), list(cnt), n=1, cutoff=0.6)
                        xs.append(rating(c[0]) if c else 0.0)
                    res[f'fx_{lado}'] = sum(xs)
            if len(res) >= 2: out[i] = res
        g = G.get(D)
        if g is None: continue
        for r in g.itertuples():
            a = acc[r.nom]; a *= decay; a[0] += r.z * r.min90; a[1] += r.min90
        for (temp, fxid), gg in g.groupby(['temp', 'fixture']):
            i = f2i.get((temp, fxid))
            if i is None: continue
            for lado, col in ((True, 'home'), (False, 'away')):
                hist[F.at[i, col]].append(list(zip(gg[gg.was_home == lado].nom, gg[gg.was_home == lado].minutes)))
    return pd.DataFrame.from_dict(out, orient='index')
