"""Modelos candidatos. Todos exponen fit(F, w) y predict_proba(F) -> (n,3) con orden
[gana local, empate, gana visitante]."""
import numpy as np
import pandas as pd
from scipy.optimize import minimize
from scipy.special import expit
from scipy.stats import poisson
from sklearn.linear_model import LogisticRegression
from sklearn.preprocessing import StandardScaler
from sklearn.pipeline import make_pipeline
import lightgbm as lgb

SEED = 42


# ---------------------------------------------------------------- variables derivadas
def derivadas(F: pd.DataFrame) -> pd.DataFrame:
    """Transformaciones simétricas (local - visitante) y variables específicas de empate.
    Los faltantes se tratan explícitamente: tiros a puerta -> 0 + indicador de disponibilidad."""
    X = pd.DataFrame(index=F.index)
    X['elo_d'] = F.elo_diff / 400
    X['abs_elo_d'] = X.elo_d.abs()
    X['log_lam'] = np.log(F.lam_h / F.lam_a)
    X['lam_tot'] = F.lam_h + F.lam_a
    X['abs_log_lam'] = X.log_lam.abs()
    sot = np.log(F.sot_h / F.sot_a)
    X['sot_ok'] = sot.notna().astype(float)
    X['log_sot'] = sot.fillna(0.0)
    X['pi_gd'] = F.pi_gd
    X['forma_d'] = F.forma_h - F.forma_a
    X['gd5_d'] = F.gd5_h - F.gd5_a
    X['ppg_d'] = (F.ppg_h - F.ppg_a).where(F[['ntemp_h', 'ntemp_a']].min(1) >= 3, 0.0).fillna(0.0)
    X['drawr'] = (F.drawr_h + F.drawr_a) / 2
    X['rest_d'] = np.log1p(F.rest_h) - np.log1p(F.rest_a)
    X['n30_d'] = F.n30_h - F.n30_a
    X['lg_draw'] = F.lg_draw
    X['lg_home'] = F.lg_home
    X['lg_goles'] = F.lg_goles
    X['h2h_gd'] = F.h2h_gd.clip(-3, 3) * np.minimum(F.h2h_n, 6) / 6
    X['inicio_temp'] = (F[['ntemp_h', 'ntemp_a']].min(1) < 5).astype(float)
    X['asc_d'] = (F.asc_h - F.asc_a) + (F.desc_a - F.desc_h)
    X['nivel'] = F.nivel.astype(float)
    X['sam'] = (F.region == 'SAM').astype(float)
    if 'mkr_d' in F: X['mkr_d'] = F.mkr_d.fillna(0.0)
    if 'sh_h' in F:   # v3: tiros totales y córners (faltante -> 0 + indicador)
        ok = F[['sh_h', 'sh_a']].notna().all(1); X['sh_ok'] = ok.astype(float); X['log_sh'] = np.log(F.sh_h / F.sh_a).where(ok, 0.0)
        ok = F[['co_h', 'co_a']].notna().all(1); X['co_ok'] = ok.astype(float); X['log_co'] = np.log(F.co_h / F.co_a).where(ok, 0.0)
    return X


ELO = ['elo_d']
NUCLEO = ['elo_d', 'abs_elo_d', 'log_lam', 'lam_tot', 'abs_log_lam', 'pi_gd', 'lg_draw', 'lg_home']
TODAS = NUCLEO + ['sot_ok', 'log_sot', 'forma_d', 'gd5_d', 'ppg_d', 'drawr', 'rest_d', 'n30_d',
                  'lg_goles', 'h2h_gd', 'inicio_temp', 'asc_d', 'nivel', 'sam']
# v2: + rating de mercado de partidos anteriores (prueba final: -0,0085 de log-loss frente a TODAS)
TODAS_MK = TODAS + ['mkr_d']
# v3 (SIN cuotas): v1 + ratings de tiros totales y córners. Selección 2010-2022: -0,0011 de log-loss frente a v1
TODAS_V3 = TODAS + ['sh_ok', 'log_sh', 'co_ok', 'log_co']


# ---------------------------------------------------------------- baselines
class Frecuencias:
    """Frecuencia de cada resultado por liga en entrenamiento (incluye la localía de cada liga)."""
    def fit(self, F, w=None):
        self.t = {d: np.bincount(g.y, minlength=3) / len(g) for d, g in F.groupby('div')}
        self.glob = np.bincount(F.y, minlength=3) / len(F); return self

    def predict_proba(self, F):
        return np.vstack([self.t.get(d, self.glob) for d in F['div']])


class Mayoritaria:
    def fit(self, F, w=None):
        self.c = np.bincount(F.y, minlength=3).argmax(); return self

    def predict_proba(self, F):
        P = np.full((len(F), 3), 0.0); P[:, self.c] = 1.0; return P


class OrdinalLogit:
    """Logit ordinal (visitante < empate < local): un índice de fuerza y dos umbrales.
    Con solo elo_d es el benchmark 'Elo puro'."""
    def __init__(self, cols, l2=1.0):
        self.cols, self.l2 = cols, l2

    def fit(self, F, w=None):
        X0 = derivadas(F)[self.cols].values
        self.sc = StandardScaler().fit(X0); X = self.sc.transform(X0)
        y = 2 - F.y.values
        w = np.ones(len(y)) if w is None else np.asarray(w, float); w = w / w.mean()
        k = X.shape[1]

        def nll(th):
            b, c1, d = th[:k], th[k], th[k + 1]
            z = X @ b; p1 = expit(c1 - z); p2 = expit(c1 + np.exp(d) - z)
            P = np.c_[p1, p2 - p1, 1 - p2].clip(1e-12)
            return -(w * np.log(P[np.arange(len(y)), y])).mean() + self.l2 * (b @ b) / len(y)
        self.th = minimize(nll, np.r_[np.zeros(k), -0.5, 0.0], method='L-BFGS-B').x
        return self

    def predict_proba(self, F):
        X = self.sc.transform(derivadas(F)[self.cols].values); k = X.shape[1]
        b, c1, d = self.th[:k], self.th[k], self.th[k + 1]
        z = X @ b; p1 = expit(c1 - z); p2 = expit(c1 + np.exp(d) - z)
        return np.c_[1 - p2, p2 - p1, p1]


class Multinomial:
    def __init__(self, cols, C=1.0):
        self.cols, self.C = cols, C

    def fit(self, F, w=None):
        self.m = make_pipeline(StandardScaler(), LogisticRegression(C=self.C, max_iter=2000))
        self.m.fit(derivadas(F)[self.cols], F.y, logisticregression__sample_weight=w); return self

    def predict_proba(self, F): return self.m.predict_proba(derivadas(F)[self.cols])


class LGBM:
    def __init__(self, cols, **kw):
        self.cols = cols
        self.kw = dict(objective='multiclass', num_class=3, learning_rate=0.03, n_estimators=400,
                       num_leaves=15, min_child_samples=300, subsample=0.8, subsample_freq=1,
                       colsample_bytree=0.7, reg_lambda=5.0, random_state=SEED, verbose=-1, n_jobs=4)
        self.kw.update(kw)

    def fit(self, F, w=None):
        self.m = lgb.LGBMClassifier(**self.kw).fit(derivadas(F)[self.cols], F.y, sample_weight=w)
        return self

    def predict_proba(self, F): return self.m.predict_proba(derivadas(F)[self.cols])


# ---------------------------------------------------------------- modelo de goles
def probs_dc(lh, la, rho, maxg=10):
    G = np.arange(maxg + 1)
    M = poisson.pmf(G[None, :, None], lh[:, None, None]) * poisson.pmf(G[None, None, :], la[:, None, None])
    M[:, 0, 0] *= np.maximum(1 - lh * la * rho, 1e-6); M[:, 0, 1] *= 1 + lh * rho
    M[:, 1, 0] *= 1 + la * rho; M[:, 1, 1] *= max(1 - rho, 1e-6)
    M /= M.sum((1, 2), keepdims=True)
    return M


def a_1x2(M):
    n = M.shape[1]; tri = np.tril(np.ones((n, n)), -1).astype(bool)
    return np.c_[M[:, tri].sum(1), np.einsum('nii->n', M), M[:, tri.T].sum(1)]


class GolesDC:
    """Goles esperados a partir de los ratings Poisson online (log lambda local/visitante),
    recalibrados con una regresión de Poisson (más tiros a puerta si existen) y corrección
    Dixon-Coles (rho) por máxima verosimilitud. Da la matriz de marcadores exactos."""
    def __init__(self, usar_sot=True, maxg=10):
        self.usar_sot, self.maxg = usar_sot, maxg

    def _X(self, F):
        X = derivadas(F)
        base = np.c_[np.log(F.lam_h), np.log(F.lam_a), X.elo_d, X.pi_gd]
        if self.usar_sot:
            base = np.c_[base, X.log_sot, X.sot_ok]
        return base

    def fit(self, F, w=None):
        X = np.c_[np.ones(len(F)), self._X(F)]; k = X.shape[1]
        hg = F.hg.clip(upper=self.maxg).values; ag = F.ag.clip(upper=self.maxg).values
        w = np.ones(len(F)) if w is None else np.asarray(w, float); w = w / w.mean()
        # parámetros separados para goles del local y del visitante
        def nll(th):
            bh, ba = th[:k], th[k:]
            lh = X @ bh; la = X @ ba
            return -(w * (hg * lh - np.exp(lh) + ag * la - np.exp(la))).mean() + 1e-4 * (th @ th)
        th0 = np.zeros(2 * k); th0[1] = 1.0; th0[k + 2] = 1.0
        self.th = minimize(nll, th0, method='L-BFGS-B').x
        lh, la = self.lambdas(F)
        y = F.y.values; best = (np.inf, 0.0)
        for rho in np.linspace(-0.2, 0.1, 13):
            P = a_1x2(probs_dc(lh, la, rho, self.maxg)).clip(1e-12)
            ll = -np.average(np.log(P[np.arange(len(y)), y]), weights=w)
            best = min(best, (ll, rho))
        self.rho = best[1]; return self

    def lambdas(self, F):
        X = np.c_[np.ones(len(F)), self._X(F)]; k = X.shape[1]
        return np.exp(X @ self.th[:k]), np.exp(X @ self.th[k:])

    def marcadores(self, F):
        lh, la = self.lambdas(F); return probs_dc(lh, la, self.rho, self.maxg)

    def predict_proba(self, F):
        return a_1x2(self.marcadores(F))


# ---------------------------------------------------------------- ensamble
def combinar(Ps, pesos, T=1.0):
    """Promedio log-lineal (geométrico) ponderado con temperatura."""
    L = sum(pesos[k] * np.log(np.clip(Ps[k], 1e-12, 1)) for k in pesos) / T
    L -= L.max(1, keepdims=True); E = np.exp(L)
    return E / E.sum(1, keepdims=True)


class Ensamble:
    def __init__(self, miembros: dict, pesos: dict, T=1.0):
        self.miembros, self.pesos, self.T = miembros, pesos, T

    def fit(self, F, w=None):
        for m in self.miembros.values(): m.fit(F, w)
        return self

    def predict_proba(self, F):
        return combinar({k: m.predict_proba(F) for k, m in self.miembros.items()}, self.pesos, self.T)
