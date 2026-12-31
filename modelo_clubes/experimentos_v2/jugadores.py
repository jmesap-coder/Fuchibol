"""Rating causal por jugador (tipo plus-minus ajustado, aprendido online).

Cada partido de Transfermarkt con alineaciones (liga, copas, Europa; 2012-2026) se parte en tramos en los que
los 22 jugadores en cancha no cambian (cambios y expulsiones de game_events). En cada tramo de L minutos:
    dif. de goles esperada = (L/90) * (ventaja local + suma ratings en cancha local - suma ratings en cancha visitante)
Tras el partido, cada jugador mueve su rating con el error de los tramos en los que estuvo (descenso de
gradiente con encogimiento hacia 0). Para un partido del día D solo se usan partidos de fecha < D."""
import numpy as np, pandas as pd
from collections import defaultdict, Counter
import bisect

TM = 'data/transfermarkt/'

def cargar():
    g = pd.read_csv(TM + 'games.csv.gz', usecols=['game_id','date','home_club_id','away_club_id','home_club_goals','away_club_goals','competition_type'])
    g['date'] = pd.to_datetime(g.date)
    lu = pd.read_csv(TM + 'game_lineups.csv.gz', usecols=['game_id','player_id','club_id','type'])
    ev = pd.read_csv(TM + 'game_events.csv.gz', usecols=['game_id','minute','type','club_id','player_id','description','player_in_id'])
    return g, lu, ev

def preparar(g, lu, ev):
    st = lu[lu.type == 'starting_lineup'].groupby(['game_id','club_id']).player_id.apply(list).to_dict()
    ev = ev[ev.game_id.isin(g.game_id)]
    subs = ev[ev.type == 'Substitutions'].dropna(subset=['player_in_id'])
    reds = ev[(ev.type == 'Cards') & ev.description.str.contains('Red card|Second yellow', na=False)]
    goals = ev[ev.type == 'Goals']
    S = defaultdict(list)
    for r in subs.itertuples(index=False): S[r.game_id].append((min(max(r.minute, 0), 90), 'sub', r.club_id, r.player_id, int(r.player_in_id)))
    for r in reds.itertuples(index=False): S[r.game_id].append((min(max(r.minute, 0), 90), 'red', r.club_id, r.player_id, None))
    for r in goals.itertuples(index=False): S[r.game_id].append((min(max(r.minute, 0), 90), 'gol', r.club_id, r.player_id, None))
    juegos = []
    for r in g.sort_values('date').itertuples(index=False):
        h, a = st.get((r.game_id, r.home_club_id)), st.get((r.game_id, r.away_club_id))
        if not h or not a or len(h) < 10 or len(a) < 10: continue
        e = sorted(S.get(r.game_id, []), key=lambda x: (x[0], x[1] != 'gol'))
        ng = Counter(x[2] for x in e if x[1] == 'gol')
        ok = ng.get(r.home_club_id, 0) == r.home_club_goals and ng.get(r.away_club_id, 0) == r.away_club_goals
        juegos.append((r.date, r.game_id, r.home_club_id, r.away_club_id, h, a, e if ok else None,
                       r.home_club_goals - r.away_club_goals, r.competition_type))
    return juegos

def tramos(j):
    """Lista de (L, set_local, set_visit, gd_tramo)."""
    _, _, hc, ac, h, a, e, gd, _ = j
    if e is None:
        return [(90.0, frozenset(h), frozenset(a), float(np.clip(gd, -4, 4)))]
    on = {hc: set(h), ac: set(a)}; t0 = 0; gdt = 0; out = []
    for (m, tipo, c, p, pin) in e + [(90, 'fin', None, None, None)]:
        if tipo == 'gol':
            gdt += 1 if c == hc else -1 if c == ac else 0; continue
        if m > t0:
            out.append((m - t0, frozenset(on[hc]), frozenset(on[ac]), gdt)); t0 = m; gdt = 0
        if tipo == 'sub' and c in on: on[c].discard(p); on[c].add(pin)
        elif tipo == 'red' and c in on: on[c].discard(p)
    if gdt and out: out[-1] = (*out[-1][:3], out[-1][3] + gdt)
    return out

class Ratings:
    def __init__(self, eta=0.02, lam=0.002, ha=0.3):
        self.r = defaultdict(float); self.eta, self.lam, self.ha = eta, lam, ha
    def suma(self, ps): return sum(self.r[p] for p in ps)
    def actualizar(self, j):
        grad = defaultdict(float); gha = 0.0
        neutral = j[8] in ('international_cup',) and False
        for L, H, A, gd in tramos(j):
            w = L / 90
            pred = w * (self.ha + self.suma(H) - self.suma(A))
            err = gd - pred
            for p in H: grad[p] += w * err
            for p in A: grad[p] -= w * err
            gha += w * err
        for p, gr in grad.items():
            self.r[p] = (1 - self.lam) * self.r[p] + self.eta * gr
        self.ha += 0.0005 * gha

def features(F, TMX, juegos, mp, eta=0.02, lam=0.002):
    t2c = {t: c for c, t in mp.items()}
    R = Ratings(eta, lam)
    starts = defaultdict(list)   # club -> [(date, lista titulares)]
    xi = {}
    for j in juegos:
        xi[(j[1], j[2])] = j[4]; xi[(j[1], j[3])] = j[5]
    Q = TMX[['gid']].join(F[['date','home','away']])
    Q = Q[Q.gid.notna()].sort_values('date')
    out = {}; ij = 0
    for D, grp in Q.groupby('date', sort=True):
        while ij < len(juegos) and juegos[ij][0] < D:
            j = juegos[ij]; R.actualizar(j)
            starts[j[2]].append((j[0], j[4])); starts[j[3]].append((j[0], j[5])); ij += 1
        for i, r in grp.iterrows():
            res = {}
            for lado, col in (('h','home'), ('a','away')):
                c = t2c[r[col]]; x = xi.get((int(r.gid), c))
                prev = starts[c][-10:]
                if x is None or len(prev) < 5:
                    res[f'rx_{lado}'] = res[f'ru_{lado}'] = np.nan; continue
                cnt = Counter(p for _, s in prev for p in s)
                usual = [p for p, _ in cnt.most_common(11)]
                res[f'rx_{lado}'] = R.suma(x); res[f'ru_{lado}'] = R.suma(usual)
            out[i] = res
    return pd.DataFrame.from_dict(out, orient='index'), R
