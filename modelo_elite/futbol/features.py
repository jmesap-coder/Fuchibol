"""Motor de características causal (online).

Recorre los partidos en orden cronológico. Para cada partido:
  1) calcula las características usando SOLO el estado acumulado (información previa),
  2) después actualiza el estado con el resultado.
La misma función `_features()` se usa para entrenar y para predecir partidos futuros,
así no hay diferencias entre entrenamiento y producción, y el sistema se actualiza
con `motor.procesar(nuevos_partidos)` sin reconstruir nada.
"""
import math
from collections import defaultdict, deque
import numpy as np
import pandas as pd

from .data import importancia, CONFS

DEFAULT_PARAMS = dict(
    k_scale=1.0,      # multiplicador del K de Elo
    home_adv=100.0,   # ventaja de localía en puntos Elo
    goal_lr=0.03,     # tasa de aprendizaje del rating ofensivo/defensivo (Poisson online)
)


def k_base(imp: int) -> float:
    # estilo eloratings.net
    return {5: 60, 4: 50, 3: 40, 2: 40, 1: 30, 0: 20}[imp]


def mov_mult(gd: int) -> float:
    g = abs(gd)
    if g <= 1: return 1.0
    if g == 2: return 1.5
    return 1.75 + (g - 3) / 8


class _Equipo:
    __slots__ = ('elo', 'att', 'dfn', 'hist', 'n', 'nwc', 'last', 'fechas', 'gd_rol',
                 'res_fuerte', 'torneo_act', 'torneo_n', 'torneo_last')

    def __init__(self):
        self.elo = 1500.0; self.att = 0.0; self.dfn = 0.0
        self.hist = deque(maxlen=20)   # (gf, ga, pts, draw, residuo_elo, elo_rival)
        self.n = 0; self.nwc = 0; self.last = None
        self.fechas = deque(maxlen=40)
        self.gd_rol = {1: 0.0, 0: 0.0, -1: 0.0}   # EWMA dif. goles como local / neutral / visitante
        self.res_fuerte = 0.0                      # EWMA residuo vs rivales más fuertes
        self.torneo_act = None; self.torneo_n = 0; self.torneo_last = None


def _dq5():
    return deque(maxlen=5)


class Motor:
    def __init__(self, conf: dict, **params):
        self.p = {**DEFAULT_PARAMS, **params}
        self.conf = conf
        self.eq = defaultdict(_Equipo)
        self.h2h = defaultdict(_dq5)
        self.vistos = set()            # partidos ya procesados (idempotencia al actualizar)
        self.mu = math.log(1.35)       # tasa media de goles (log), se aprende online
        self.hg = 0.25                 # efecto localía en goles (log), se aprende online
        self.ultima_fecha = None

    # ------------------------------------------------------------------ features
    def _forma(self, e: _Equipo, n: int):
        h = list(e.hist)[-n:]
        if not h: return None
        a = np.asarray(h, dtype=float)
        return a

    def _features(self, h, a, fecha, venue, torneo):
        p = self.p; E, A = self.eq[h], self.eq[a]
        imp = importancia(torneo)
        elo_diff = E.elo - A.elo + p['home_adv'] * venue
        lam_h = math.exp(self.mu + E.att - A.dfn + self.hg * venue)
        lam_a = math.exp(self.mu + A.att - E.dfn - self.hg * venue)
        f = dict(elo_diff=elo_diff, elo_mean=(E.elo + A.elo) / 2,
                 xg_h=lam_h, xg_a=lam_a, venue=venue, imp=imp,
                 same_conf=int(self.conf.get(h, 'OTRA') == self.conf.get(a, 'OTRA')))
        for suf, T, rival, rol in (('h', E, A, venue), ('a', A, E, -venue)):
            for w in (3, 5, 10):
                x = self._forma(T, w)
                f[f'ppg{w}_{suf}'] = x[:, 2].mean() if x is not None else np.nan
                f[f'gd{w}_{suf}'] = (x[:, 0] - x[:, 1]).mean() if x is not None else np.nan
            x = self._forma(T, 10)
            f[f'gf10_{suf}'] = x[:, 0].mean() if x is not None else np.nan
            f[f'ga10_{suf}'] = x[:, 1].mean() if x is not None else np.nan
            f[f'res10_{suf}'] = x[:, 4].mean() if x is not None else np.nan   # forma ajustada por rival
            f[f'oppelo10_{suf}'] = x[:, 5].mean() if x is not None else np.nan
            x = self._forma(T, 20)
            f[f'draw20_{suf}'] = x[:, 3].mean() if x is not None else np.nan
            f[f'gdrol_{suf}'] = T.gd_rol[rol]
            f[f'resfuerte_{suf}'] = T.res_fuerte
            f[f'rest_{suf}'] = min((fecha - T.last).days, 400) if T.last is not None else 400
            f[f'n30_{suf}'] = sum(1 for d in T.fechas if (fecha - d).days <= 30)
            f[f'n365_{suf}'] = sum(1 for d in T.fechas if (fecha - d).days <= 365)
            f[f'exp_{suf}'] = math.log1p(T.n)
            f[f'wc_{suf}'] = T.nwc
            f[f'nprev_{suf}'] = T.n
            same_t = (T.torneo_act == torneo and T.torneo_last is not None
                      and (fecha - T.torneo_last).days <= 45 and imp >= 3)
            f[f'tn_{suf}'] = T.torneo_n + 1 if same_t else 1     # nº de partido en el torneo (proxy de fase)
            c = self.conf.get(h if suf == 'h' else a, 'OTRA')
            for cc in CONFS: f[f'conf_{cc}_{suf}'] = int(c == cc)
        key = (h, a) if h < a else (a, h); s = 1 if h < a else -1
        q = [g for d, g in self.h2h[key] if (fecha - d).days <= 365 * 15]
        f['h2h_gd'] = s * float(np.mean(q)) if q else 0.0
        f['h2h_n'] = len(q)
        f['fase_ko'] = int(imp >= 4 and max(f['tn_h'], f['tn_a']) >= 4)
        return f

    # ------------------------------------------------------------------ update
    def _actualizar(self, h, a, fecha, venue, torneo, gh, ga):
        p = self.p; E, A = self.eq[h], self.eq[a]
        imp = importancia(torneo)
        gd = gh - ga
        dr = E.elo - A.elo + p['home_adv'] * venue
        we = 1 / (1 + 10 ** (-dr / 400))
        s = 1.0 if gd > 0 else 0.5 if gd == 0 else 0.0
        delta = p['k_scale'] * k_base(imp) * mov_mult(gd) * (s - we)
        elo_h0, elo_a0 = E.elo, A.elo
        # goles: gradiente de la log-verosimilitud Poisson
        lam_h = math.exp(self.mu + E.att - A.dfn + self.hg * venue)
        lam_a = math.exp(self.mu + A.att - E.dfn - self.hg * venue)
        lr = p['goal_lr'] * (0.6 if imp == 0 else 1.0)
        eh_, ea_ = min(gh, 8) - lam_h, min(ga, 8) - lam_a
        E.att += lr * eh_; A.dfn -= lr * eh_
        A.att += lr * ea_; E.dfn -= lr * ea_
        self.mu += 0.002 * (eh_ + ea_)
        self.hg += 0.002 * venue * (eh_ - ea_)
        for T, gf, gc, sc, exp_, opp, rol in ((E, gh, ga, s, we, elo_a0, venue),
                                             (A, ga, gh, 1 - s, 1 - we, elo_h0, -venue)):
            T.hist.append((gf, gc, 3 * sc if sc != 0.5 else 1, float(gf == gc), sc - exp_, opp))
            T.gd_rol[rol] = 0.85 * T.gd_rol[rol] + 0.15 * (gf - gc)
            if exp_ < 0.4: T.res_fuerte = 0.85 * T.res_fuerte + 0.15 * (sc - exp_)
            T.n += 1; T.nwc += int(torneo == 'FIFA World Cup')
            if T.torneo_act == torneo and T.torneo_last is not None and (fecha - T.torneo_last).days <= 45:
                T.torneo_n += 1
            else:
                T.torneo_act, T.torneo_n = torneo, 1
            T.torneo_last = fecha; T.last = fecha; T.fechas.append(fecha)
        E.elo += delta; A.elo -= delta
        key = (h, a) if h < a else (a, h)
        self.h2h[key].append((fecha, gd if h < a else -gd))
        self.ultima_fecha = fecha

    # ------------------------------------------------------------------ API
    def procesar(self, df: pd.DataFrame) -> pd.DataFrame:
        """Procesa partidos jugados (en orden) y devuelve sus features PRE-partido."""
        filas = []
        for r in df.itertuples(index=False):
            k = (r.date, r.home_team, r.away_team, r.home_score, r.away_score, r.tournament)
            if k in self.vistos: continue                 # idempotente: no procesa dos veces
            self.vistos.add(k)
            f = self._features(r.home_team, r.away_team, r.date, r.venue, r.tournament)
            f.update(date=r.date, home=r.home_team, away=r.away_team, tournament=r.tournament,
                     hs=r.home_score, as_=r.away_score)
            filas.append(f)
            self._actualizar(r.home_team, r.away_team, r.date, r.venue, r.tournament,
                             r.home_score, r.away_score)
        out = pd.DataFrame(filas)
        if out.empty: return out
        out['y'] = np.where(out.hs > out.as_, 0, np.where(out.hs == out.as_, 1, 2))
        return out

    def features_partido(self, local, visitante, fecha=None, venue=0, torneo='FIFA World Cup'):
        """Features de un partido futuro con la información disponible hoy (no modifica el estado)."""
        fecha = pd.Timestamp(fecha) if fecha is not None else self.ultima_fecha + pd.Timedelta(days=1)
        return pd.DataFrame([self._features(local, visitante, fecha, venue, torneo)])

    def conoce(self, equipo):
        return equipo in self.eq and self.eq[equipo].n > 0


# ---------------------------------------------------------------------- utilidades
def columnas_espejo(cols):
    """Mapa para invertir local/visitante."""
    m = {}
    for c in cols:
        if c.endswith('_h'): m[c] = c[:-2] + '_a'
        elif c.endswith('_a'): m[c] = c[:-2] + '_h'
    return m


NEGAR = ['elo_diff', 'venue', 'h2h_gd', 'log_xg_ratio']   # variables antisimétricas


def espejo(F: pd.DataFrame, solo_neutrales=False) -> pd.DataFrame:
    """Duplica cada partido invirtiendo el orden de los equipos (y el signo de la localía).
    Así "local" deja de ser una etiqueta con significado propio: la ventaja real de jugar en casa
    la recoge solo `venue`, y en cancha neutral P(A gana | A,B) = P(A gana | B,A)."""
    base = F[F.venue == 0] if solo_neutrales else F
    m = base.rename(columns=columnas_espejo(base.columns)).copy()
    m = m[F.columns]
    for c in NEGAR:
        if c in m: m[c] = -m[c]
    m['hs'], m['as_'] = base['as_'].values, base['hs'].values
    m['home'], m['away'] = base['away'].values, base['home'].values
    m['y'] = 2 - base['y'].values
    return pd.concat([F, m], ignore_index=True)
