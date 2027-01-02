"""Motor de variables causal.

Recorre los partidos en orden cronológico. Para cada partido:
  1) lee el estado (ratings, forma, calendario) -> variables del partido (solo pasado),
  2) después actualiza el estado con el resultado.
Así ninguna variable puede contener el resultado del propio partido ni partidos futuros.
Un equipo juega como mucho un partido por día, de modo que el orden dentro del mismo día
no permite fuga entre partidos.

Componentes de estado:
  * Elo con ventaja de localía por liga (aprendida online), multiplicador por margen de goles,
    regresión a la media entre temporadas y valor inicial para recién llegados.
  * Ratings ofensivo/defensivo Poisson online (goles), con media y localía por liga.
  * Ratings ofensivo/defensivo Poisson online de TIROS A PUERTA (cuando la liga los publica):
    los tiros son menos ruidosos que los goles y anticipan la regresión de equipos con suerte.
  * Pi-ratings (Constantinou y Fenton, 2013): rating de local y de visitante por equipo.
  * Forma: residuo de puntos frente a lo esperado por Elo (forma ajustada por rival), EWMA.
  * Calendario: días de descanso y partidos en 30 días (solo partidos de liga del dataset).
  * Liga: tasa de empates y de victorias locales recientes (EWMA).
  * Enfrentamientos directos: diferencia de goles media de los últimos 6 cruces (5 años).
  * Rating de mercado (v2): Elo que sigue a las cuotas de cierre de los partidos ANTERIORES de cada
    equipo (ver RatingMercado). Las cuotas del propio partido nunca entran en sus variables.
"""
import math
from collections import defaultdict, deque

import numpy as np
import pandas as pd

# Valores ajustados en scripts/fase3_tuning_motor.py (solo temporadas <= 2022/23).
DEFAULT = dict(
    elo_k=14.0, elo_ha0=60.0, elo_ha_eta=0.02, elo_reg=0.10, elo_new_delta=120.0,
    elo_cambio=80.0,               # ajuste al subir (-) o bajar (+) de categoría
    pois_eta=0.02, pois_eta_liga=0.004, pois_reg=0.25, pois_cambio=0.12,
    sot_eta=0.06, sot_reg=0.25,
    pi_lam=0.02, pi_gam=0.7, pi_cambio=0.3,
    forma_alpha=0.07, liga_alpha=0.004, gap_temporada=45,
)


class _Const:
    """Valor por defecto serializable (las lambdas no se pueden guardar con joblib)."""
    def __init__(self, v): self.v = v
    def __call__(self): return self.v


def _sgn(x):
    return (x > 0) - (x < 0)


class RatingMercado:
    """Rating implícito del mercado. Tras cada partido con cuotas, el rating de cada equipo se mueve
    hacia lo que el mercado esperaba de ese partido (P(local) + P(empate)/2), con la misma escala que
    un Elo. Resume información que el mercado conocía y los resultados no (lesiones, fichajes,
    alineaciones previstas). Hiperparámetros fijados en la selección 2010-2022 (ext/exp1)."""
    def __init__(self, K=200.0, KH=4.0, reg=0.2, nuevo=-60.0):
        self.K, self.KH, self.reg, self.nuevo = K, KH, reg, nuevo
        self.r = {}; self.H = defaultdict(_Const(60.0)); self.lg = defaultdict(list)
        self.tempo = {}; self.last = {}

    def _alta(self, t, d, tp, date):
        if t not in self.r:
            eq = [self.r[x] for x in self.lg[d][-40:]]
            self.r[t] = (np.mean(eq) if eq else 0.0) + self.nuevo
            self.tempo[t] = tp
        elif self.tempo[t] != tp or (tp == -1 and (date - self.last[t]).days > 60):
            eq = [self.r[x] for x in set(self.lg[d][-60:])]
            m = np.mean(eq) if eq else 0.0
            self.r[t] = m + (1 - self.reg) * (self.r[t] - m); self.tempo[t] = tp
        self.last[t] = date

    def leer(self, d, home, away, tp, date):
        self._alta(home, d, tp, date); self._alta(away, d, tp, date)
        self.lg[d].extend([home, away]); self.lg[d] = self.lg[d][-80:]
        return (self.r[home] - self.r[away]) / 400

    def actualizar(self, d, home, away, p_loc, p_emp, p_vis):
        if p_loc is None or np.isnan(p_loc) or np.isnan(p_vis):
            return
        e_mk = p_loc + 0.5 * p_emp
        e = 1 / (1 + 10 ** (-(self.r[home] - self.r[away] + self.H[d]) / 400))
        self.r[home] += self.K * (e_mk - e); self.r[away] -= self.K * (e_mk - e)
        self.H[d] += self.KH * (e_mk - e)


class RatingConteo:
    """v3: rating Poisson online de un conteo del partido (tiros totales o córners). Para cada partido se lee
    lambda_local = exp(mu_liga + ha_liga + att_local - def_visitante) y lambda_visitante = exp(mu_liga + att_visitante - def_local)
    (solo si ambos equipos llevan >= 8 partidos con el dato) y DESPUÉS se actualiza con el conteo observado:
        e = (obs - lambda) / max(lambda, 1);  att += eta*e (atacante), def -= eta*e (defensor)
        mu += eta_l*(e_loc + e_vis)/2;  ha += eta_l*(e_loc - e_vis)/2
    Al cambiar de temporada (temp_motor) att y def se multiplican por (1 - reg). mu de la liga arranca en
    log(max(media del primer partido, 1)); ha arranca en 0.1. Validado en ext/exp11 (selección 2010-2022)."""
    def __init__(self, eta=0.06, eta_l=0.004, reg=0.25, nmin=8):
        self.eta, self.eta_l, self.reg, self.nmin = eta, eta_l, reg, nmin
        self.att = defaultdict(float); self.dfn = defaultdict(float); self.mu = {}
        self.ha = defaultdict(_Const(0.1)); self.n = defaultdict(int); self.tp = {}

    def leer(self, d, h, a, t):
        for x in (h, a):
            if self.tp.get(x) is not None and self.tp[x] != t:
                self.att[x] *= (1 - self.reg); self.dfn[x] *= (1 - self.reg)
            self.tp[x] = t
        if d in self.mu and self.n[h] >= self.nmin and self.n[a] >= self.nmin:
            return (math.exp(self.mu[d] + self.ha[d] + self.att[h] - self.dfn[a]), math.exp(self.mu[d] + self.att[a] - self.dfn[h]))
        return (np.nan, np.nan)

    def actualizar(self, d, h, a, vh, va):
        if vh is None or va is None or np.isnan(vh) or np.isnan(va):
            return
        if d not in self.mu: self.mu[d] = math.log(max((vh + va) / 2, 1))
        lh = math.exp(self.mu[d] + self.ha[d] + self.att[h] - self.dfn[a]); la = math.exp(self.mu[d] + self.att[a] - self.dfn[h])
        eh = (vh - lh) / max(lh, 1); ea = (va - la) / max(la, 1)
        self.att[h] += self.eta * eh; self.dfn[a] -= self.eta * eh; self.att[a] += self.eta * ea; self.dfn[h] -= self.eta * ea
        self.mu[d] += self.eta_l * (eh + ea) / 2; self.ha[d] += self.eta_l * (eh - ea) / 2
        self.n[h] += 1; self.n[a] += 1


class Motor:
    """Estado de todos los ratings. Se puede guardar y seguir actualizando con partidos nuevos."""

    def __init__(self, **hp):
        self.hp = {**DEFAULT, **hp}
        h = self.hp
        self.elo = {}; self.ha = defaultdict(_Const(h['elo_ha0']))
        self.att = defaultdict(float); self.dfn = defaultdict(float)
        self.mu = {}; self.hadv = defaultdict(_Const(0.25))
        self.satt = defaultdict(float); self.sdfn = defaultdict(float); self.smu = {}
        self.shadv = defaultdict(_Const(0.2)); self.sn = defaultdict(int)
        self.piH = defaultdict(float); self.piA = defaultdict(float)
        self.mrk = RatingMercado()
        self.tiros = RatingConteo(); self.corners = RatingConteo()
        self.forma = defaultdict(float); self.drawr = defaultdict(_Const(0.26))
        self.lg_draw = defaultdict(_Const(0.26)); self.lg_home = defaultdict(_Const(0.45))
        self.last = {}; self.recent = defaultdict(deque); self.temp = {}; self.div = {}
        self.nprev = defaultdict(int); self.ntemp = defaultdict(int); self.pts_temp = defaultdict(float)
        self.gd5 = defaultdict(deque)
        self.h2h = defaultdict(deque)
        self.div_last = defaultdict(dict)   # div -> {equipo: fecha último partido}

    # ------------------------------------------------------------------ helpers
    def _div_mean(self, d, date):
        eq = [t for t, f in self.div_last[d].items() if (date - f).days < 400 and t in self.elo]
        return (np.mean([self.elo[t] for t in eq]), len(eq)) if eq else (None, 0)

    def _llega(self, t, d, nivel, temp, date):
        """Gestiona: equipo nuevo, cambio de temporada (regresión) y cambio de división."""
        h = self.hp
        nuevo_div = False
        if t not in self.elo:
            m, n = self._div_mean(d, date)
            self.elo[t] = (m - h['elo_new_delta']) if n >= 6 else 1500.0 - 100 * (nivel - 1)
            self.att[t] = -h['pois_cambio']; self.dfn[t] = -h['pois_cambio']
            self.piH[t] = -h['pi_cambio']; self.piA[t] = -h['pi_cambio']
            self.div[t] = (d, nivel); self.temp[t] = temp
            return 1
        gap = (date - self.last[t]).days if t in self.last else 999
        if (temp == -1 or self.temp.get(t) != temp) and gap >= h['gap_temporada']:
            m, n = self._div_mean(d, date)
            if n >= 6:
                self.elo[t] = m + (self.elo[t] - m) * (1 - h['elo_reg'])
            self.att[t] *= 1 - h['pois_reg']; self.dfn[t] *= 1 - h['pois_reg']
            self.satt[t] *= 1 - h['sot_reg']; self.sdfn[t] *= 1 - h['sot_reg']
            self.ntemp[t] = 0; self.pts_temp[t] = 0.0
        self.temp[t] = temp
        d0, n0 = self.div[t]
        if d0 != d:
            nuevo_div = True
            s = 1 if nivel < n0 else -1          # +1 ascendido (nivel menor = mejor liga)
            self.elo[t] -= s * h['elo_cambio']
            c = h['pois_cambio']
            self.att[t] = -s * c; self.dfn[t] = -s * c
            self.piH[t] = -s * h['pi_cambio']; self.piA[t] = -s * h['pi_cambio']
            self.satt[t] = 0.0; self.sdfn[t] = 0.0; self.sn[t] = 0
            self.div[t] = (d, nivel)
            return 2 if s == 1 else 3
        return 0

    @staticmethod
    def _pi_gd(r, b=10.0, c=3.0):
        return _sgn(r) * (b ** (abs(r) / c) - 1)

    # ------------------------------------------------------------------ un partido
    def features(self, date, d, nivel, home, away, temp):
        """Variables PREVIAS al partido. Modifica el estado solo para altas/cambios de temporada."""
        h = self.hp
        mkr_d = self.mrk.leer(d, home, away, temp, date)
        sh_h, sh_a = self.tiros.leer(d, home, away, temp)
        co_h, co_a = self.corners.leer(d, home, away, temp)
        st_h = self._llega(home, d, nivel, temp, date)
        st_a = self._llega(away, d, nivel, temp, date)
        eh, ea, ha = self.elo[home], self.elo[away], self.ha[d]
        mu = self.mu.get(d, 0.25)
        lh = math.exp(mu + self.hadv[d] + self.att[home] - self.dfn[away])
        la = math.exp(mu + self.att[away] - self.dfn[home])
        if d in self.smu and self.sn[home] >= 8 and self.sn[away] >= 8:
            smu = self.smu[d]
            sh = math.exp(smu + self.shadv[d] + self.satt[home] - self.sdfn[away])
            sa = math.exp(smu + self.satt[away] - self.sdfn[home])
        else:
            sh = sa = np.nan
        pi = self._pi_gd(self.piH[home]) - self._pi_gd(self.piA[away])
        rest = lambda t: min((date - self.last[t]).days, 30) if t in self.last else 30
        def n30(t):
            q = self.recent[t]
            while q and (date - q[0]).days > 30: q.popleft()
            return len(q)
        key = (home, away) if home < away else (away, home)
        sg = 1 if home < away else -1
        hq = [x for x in self.h2h[key] if (date - x[0]).days < 5 * 365]
        h2h_gd = sg * np.mean([x[1] for x in hq]) if hq else 0.0
        g5 = lambda t: np.mean(self.gd5[t]) if self.gd5[t] else 0.0
        ppg = lambda t: self.pts_temp[t] / self.ntemp[t] if self.ntemp[t] else np.nan
        return dict(
            elo_h=eh, elo_a=ea, ha=ha, elo_diff=eh - ea + ha,
            lam_h=lh, lam_a=la, sot_h=sh, sot_a=sa, pi_gd=pi,
            forma_h=self.forma[home], forma_a=self.forma[away],
            gd5_h=g5(home), gd5_a=g5(away), ppg_h=ppg(home), ppg_a=ppg(away),
            drawr_h=self.drawr[home], drawr_a=self.drawr[away],
            rest_h=rest(home), rest_a=rest(away), n30_h=n30(home), n30_a=n30(away),
            ntemp_h=self.ntemp[home], ntemp_a=self.ntemp[away],
            lg_draw=self.lg_draw[d], lg_home=self.lg_home[d], lg_goles=2 * math.exp(mu),
            h2h_gd=h2h_gd, h2h_n=len(hq),
            nprev_h=self.nprev[home], nprev_a=self.nprev[away],
            mkr_d=mkr_d, sh_h=sh_h, sh_a=sh_a, co_h=co_h, co_a=co_a,
            asc_h=int(st_h == 2), asc_a=int(st_a == 2), desc_h=int(st_h == 3), desc_a=int(st_a == 3),
        )

    def actualizar(self, date, d, home, away, hg, ag, hst=np.nan, ast=np.nan):
        h = self.hp
        # --- Elo
        eh, ea, ha = self.elo[home], self.elo[away], self.ha[d]
        E = 1 / (1 + 10 ** (-(eh + ha - ea) / 400))
        S = 1.0 if hg > ag else 0.5 if hg == ag else 0.0
        mult = math.log1p(abs(hg - ag)) + 1 if hg != ag else 1.0
        delta = h['elo_k'] * mult * (S - E)
        self.elo[home] = eh + delta; self.elo[away] = ea - delta
        self.ha[d] = ha + h['elo_ha_eta'] * h['elo_k'] * (S - E)
        # --- Poisson goles
        mu = self.mu.get(d, 0.25)
        lh = math.exp(mu + self.hadv[d] + self.att[home] - self.dfn[away])
        la = math.exp(mu + self.att[away] - self.dfn[home])
        e = h['pois_eta']
        rh, ra = hg - lh, ag - la
        self.att[home] += e * rh; self.dfn[away] -= e * rh
        self.att[away] += e * ra; self.dfn[home] -= e * ra
        el = h['pois_eta_liga']
        self.mu[d] = mu + el * (rh + ra) / 2; self.hadv[d] += el * (rh - ra) / 2
        # --- Poisson tiros a puerta
        if not (np.isnan(hst) or np.isnan(ast)):
            smu = self.smu.get(d, math.log(4.0))
            sh = math.exp(smu + self.shadv[d] + self.satt[home] - self.sdfn[away])
            sa = math.exp(smu + self.satt[away] - self.sdfn[home])
            e = h['sot_eta'] / 4.0      # escala: hay ~4x más tiros a puerta que goles
            rh, ra = hst - sh, ast - sa
            self.satt[home] += e * rh; self.sdfn[away] -= e * rh
            self.satt[away] += e * ra; self.sdfn[home] -= e * ra
            self.smu[d] = smu + el / 4 * (rh + ra) / 2; self.shadv[d] += el / 4 * (rh - ra) / 2
            self.sn[home] += 1; self.sn[away] += 1
        # --- Pi-ratings
        gd = hg - ag
        pred = self._pi_gd(self.piH[home]) - self._pi_gd(self.piA[away])
        err = abs(gd - pred); psi = 3 * math.log10(1 + err)
        sgn = _sgn(gd - pred)
        dh = h['pi_lam'] * psi * sgn
        self.piH[home] += dh; self.piA[home] += h['pi_gam'] * dh
        self.piA[away] -= dh; self.piH[away] -= h['pi_gam'] * dh
        # --- forma ajustada por rival (puntos reales - esperados)
        pe_h = 3 * E - 0.0  # aproximación: E en escala 0-1 -> puntos esperados ~ 3*E con empate=1.5
        pts_h = 3 if hg > ag else 1 if hg == ag else 0
        pts_a = 3 if ag > hg else 1 if hg == ag else 0
        a = h['forma_alpha']
        self.forma[home] = (1 - a) * self.forma[home] + a * (pts_h - pe_h)
        self.forma[away] = (1 - a) * self.forma[away] + a * (pts_a - (3 - pe_h))
        dr = 1.0 if hg == ag else 0.0
        self.drawr[home] = 0.95 * self.drawr[home] + 0.05 * dr
        self.drawr[away] = 0.95 * self.drawr[away] + 0.05 * dr
        la_ = h['liga_alpha']
        self.lg_draw[d] = (1 - la_) * self.lg_draw[d] + la_ * dr
        self.lg_home[d] = (1 - la_) * self.lg_home[d] + la_ * (1.0 if hg > ag else 0.0)
        for t, g, p in ((home, gd, pts_h), (away, -gd, pts_a)):
            self.last[t] = date; self.recent[t].append(date); self.nprev[t] += 1
            self.ntemp[t] += 1; self.pts_temp[t] += p
            q = self.gd5[t]; q.append(g)
            if len(q) > 5: q.popleft()
            self.div_last[d][t] = date
        key = (home, away) if home < away else (away, home)
        sg = 1 if home < away else -1
        q = self.h2h[key]; q.append((date, sg * gd))
        if len(q) > 6: q.popleft()

    def eloE(self, d, home, away):
        return 1 / (1 + 10 ** (-(self.elo[home] + self.ha[d] - self.elo[away]) / 400))


def construir(df: pd.DataFrame, motor: Motor = None, **hp):
    """Recorre df (ordenado) y devuelve (features, motor). Si se pasa un motor ya entrenado,
    continúa desde su estado (actualización incremental con partidos nuevos)."""
    m = motor or Motor(**hp)
    filas = []
    for c in ('hsh', 'ash', 'hco', 'aco'):
        if c not in df: df = df.assign(**{c: np.nan})
    cols = ['date', 'div', 'nivel', 'home', 'away', 'temp_motor', 'hg', 'ag', 'hst', 'ast', 'mk_loc', 'mk_emp', 'mk_vis',
            'hsh', 'ash', 'hco', 'aco']
    for date, d, niv, ho, aw, tp, hg, ag, hst, ast, pl, pe, pv, hsh, ash, hco, aco in df[cols].itertuples(index=False):
        filas.append(m.features(date, d, niv, ho, aw, tp))
        m.actualizar(date, d, ho, aw, hg, ag, hst, ast)
        m.tiros.actualizar(d, ho, aw, hsh, ash); m.corners.actualizar(d, ho, aw, hco, aco)
        m.mrk.actualizar(d, ho, aw, pl, pe, pv)   # cuotas del partido: solo después de leer sus variables
    F = pd.DataFrame(filas, index=df.index)
    return pd.concat([df, F], axis=1), m
