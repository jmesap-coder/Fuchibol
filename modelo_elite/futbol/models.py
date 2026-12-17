"""Modelos candidatos. Todos exponen fit(F, w) y predict_proba(F) -> (n,3) en orden
[local gana, empate, visitante gana]."""
import numpy as np
import pandas as pd
from scipy.optimize import minimize
from scipy.special import expit
from scipy.stats import poisson
from sklearn.linear_model import LogisticRegression, PoissonRegressor
from sklearn.preprocessing import StandardScaler
from sklearn.impute import SimpleImputer
from sklearn.pipeline import make_pipeline
from sklearn.ensemble import RandomForestClassifier, ExtraTreesClassifier
from sklearn.neural_network import MLPClassifier
import lightgbm as lgb

SEED = 42

# ---------------------------------------------------------------- conjuntos de variables
CONTEXTO = ['venue', 'imp', 'same_conf', 'fase_ko']
FUERZA = ['elo_diff', 'elo_mean', 'xg_h', 'xg_a']
FORMA = [f'{k}{w}_{s}' for s in 'ha' for k in ('ppg', 'gd') for w in (3, 5, 10)] + \
        [f'{k}_{s}' for s in 'ha' for k in ('gf10', 'ga10', 'res10', 'oppelo10', 'gdrol', 'resfuerte')]
EMPATE = ['draw20_h', 'draw20_a']
CALENDARIO = [f'{k}_{s}' for s in 'ha' for k in ('rest', 'n30', 'n365')]
EXPERIENCIA = [f'{k}_{s}' for s in 'ha' for k in ('exp', 'wc', 'tn')]
H2H = ['h2h_gd', 'h2h_n']
CONF = [f'conf_{c}_{s}' for s in 'ha' for c in ('UEFA', 'CONMEBOL', 'CONCACAF', 'CAF', 'AFC', 'OFC')]
GRUPOS = dict(contexto=CONTEXTO, fuerza=FUERZA, forma=FORMA, empate=EMPATE, calendario=CALENDARIO,
              experiencia=EXPERIENCIA, h2h=H2H, conf=CONF)
TODAS = sum(GRUPOS.values(), [])


def derivadas(F: pd.DataFrame) -> pd.DataFrame:
    """Variables derivadas simétricas útiles para modelos lineales."""
    F = F.copy()
    F['log_xg_ratio'] = np.log(F.xg_h / F.xg_a)
    F['xg_total'] = F.xg_h + F.xg_a
    F['abs_elo_diff'] = F.elo_diff.abs()
    return F


DERIV = ['log_xg_ratio', 'xg_total', 'abs_elo_diff']


# ---------------------------------------------------------------- baselines
class Frecuencias:
    """Probabilidades = frecuencias de cada resultado en entrenamiento según localía."""
    def fit(self, F, w=None):
        self.t = {v: np.bincount(g.y, minlength=3) / len(g) for v, g in F.groupby('venue')}
        self.glob = np.bincount(F.y, minlength=3) / len(F); return self

    def predict_proba(self, F):
        return np.vstack([self.t.get(v, self.glob) for v in F.venue])


class OrdinalLogit:
    """Logit ordinal (visitante < empate < local): un único índice de fuerza z y dos umbrales.
    El empate es la zona entre umbrales, por lo que su probabilidad crece cuando los equipos
    están parejos: estructura natural para las 3 clases."""
    def __init__(self, cols, l2=1.0):
        self.cols, self.l2 = cols, l2

    def fit(self, F, w=None):
        self.prep = make_pipeline(SimpleImputer(strategy='median'), StandardScaler())
        X = self.prep.fit_transform(F[self.cols]); y = 2 - F.y.values   # 0 vis,1 emp,2 loc
        w = np.ones(len(y)) if w is None else np.asarray(w, float); w = w / w.mean()
        k = X.shape[1]

        def nll(th):
            b, c1, d = th[:k], th[k], th[k + 1]
            c2 = c1 + np.exp(d); z = X @ b
            p1 = expit(c1 - z); p2 = expit(c2 - z)
            P = np.c_[p1, p2 - p1, 1 - p2].clip(1e-12)
            ll = np.log(P[np.arange(len(y)), y])
            return -(w * ll).mean() + self.l2 * (b @ b) / len(y)
        th0 = np.r_[np.zeros(k), -0.5, np.log(1.0)]
        self.th = minimize(nll, th0, method='L-BFGS-B').x
        return self

    def predict_proba(self, F):
        X = self.prep.transform(F[self.cols]); k = X.shape[1]
        b, c1, d = self.th[:k], self.th[k], self.th[k + 1]
        z = X @ b; p1 = expit(c1 - z); p2 = expit(c1 + np.exp(d) - z)
        return np.c_[1 - p2, p2 - p1, p1]          # [local, empate, visitante]


class Multinomial:
    def __init__(self, cols, C=0.1):
        self.cols, self.C = cols, C

    def fit(self, F, w=None):
        self.m = make_pipeline(SimpleImputer(strategy='median'), StandardScaler(),
                               LogisticRegression(C=self.C, max_iter=3000))
        self.m.fit(F[self.cols], F.y, logisticregression__sample_weight=w); return self

    def predict_proba(self, F): return self.m.predict_proba(F[self.cols])


class LGBM:
    def __init__(self, cols, **kw):
        self.cols = cols
        self.kw = dict(objective='multiclass', num_class=3, learning_rate=0.03, n_estimators=400,
                       num_leaves=15, min_child_samples=200, subsample=0.8, subsample_freq=1,
                       colsample_bytree=0.7, reg_lambda=5.0, random_state=SEED, verbose=-1, n_jobs=4)
        self.kw.update(kw)

    def fit(self, F, w=None):
        self.m = lgb.LGBMClassifier(**self.kw).fit(F[self.cols], F.y, sample_weight=w); return self

    def predict_proba(self, F): return self.m.predict_proba(F[self.cols])


class Bosque:
    """RF / Extra Trees (estilo de tu v4 pero con hojas mínimas razonables)."""
    def __init__(self, cols, extra=False, min_leaf=50, n=300):
        self.cols, self.extra, self.min_leaf, self.n = cols, extra, min_leaf, n

    def fit(self, F, w=None):
        M = ExtraTreesClassifier if self.extra else RandomForestClassifier
        self.imp = SimpleImputer(strategy='median').fit(F[self.cols])
        self.m = M(self.n, min_samples_leaf=self.min_leaf, max_features=0.4, n_jobs=4,
                   random_state=SEED).fit(self.imp.transform(F[self.cols]), F.y, sample_weight=w)
        return self

    def predict_proba(self, F): return self.m.predict_proba(self.imp.transform(F[self.cols]))


class MLP:
    def __init__(self, cols, hidden=(64, 32), alpha=1e-3, n_seeds=3):
        self.cols, self.hidden, self.alpha, self.n_seeds = cols, hidden, alpha, n_seeds

    def fit(self, F, w=None):
        self.prep = make_pipeline(SimpleImputer(strategy='median'), StandardScaler()).fit(F[self.cols])
        X = self.prep.transform(F[self.cols])
        self.ms = [MLPClassifier(self.hidden, alpha=self.alpha, early_stopping=True, validation_fraction=0.1,
                                 n_iter_no_change=10, max_iter=200, learning_rate_init=1e-3, random_state=SEED + s
                                 ).fit(X, F.y.values, sample_weight=w) for s in range(self.n_seeds)]
        return self

    def predict_proba(self, F):
        X = self.prep.transform(F[self.cols])
        return np.mean([m.predict_proba(X) for m in self.ms], axis=0)


# ---------------------------------------------------------------- modelo de goles
def _lados(F, cols_lado):
    """Una fila por equipo y partido: goles que marca X en función de (X ataca, Y defiende)."""
    def lado(s, o, sign):
        D = pd.DataFrame({'log_xg': np.log(F[f'xg_{s}']), 'elo_d': sign * F.elo_diff / 400,
                          'venue': sign * F.venue, 'imp': F.imp, 'fase_ko': F.fase_ko})
        for c in cols_lado:
            D[f'{c}_own'] = F[f'{c}_{s}'].values; D[f'{c}_opp'] = F[f'{c}_{o}'].values
        return D
    return lado('h', 'a', 1), lado('a', 'h', -1)


def matriz_dc(lh, la, rho, maxg=10):
    G = np.arange(maxg + 1)
    M = np.outer(poisson.pmf(G, lh), poisson.pmf(G, la))
    M[0, 0] *= max(1 - lh * la * rho, 1e-6); M[0, 1] *= 1 + lh * rho
    M[1, 0] *= 1 + la * rho; M[1, 1] *= max(1 - rho, 1e-6)
    return M / M.sum()


def probs_dc(lh, la, rho):
    """Probabilidades 1X2 analíticas para vectores de lambdas (rápido)."""
    G = np.arange(11)
    ph = poisson.pmf(G[None, :], lh[:, None]); pa = poisson.pmf(G[None, :], la[:, None])
    M = ph[:, :, None] * pa[:, None, :]
    M[:, 0, 0] *= np.maximum(1 - lh * la * rho, 1e-6); M[:, 0, 1] *= 1 + lh * rho
    M[:, 1, 0] *= 1 + la * rho; M[:, 1, 1] *= max(1 - rho, 1e-6)
    M /= M.sum((1, 2), keepdims=True)
    tri = np.tril(np.ones((11, 11)), -1).astype(bool)
    return np.c_[M[:, tri].sum(1), np.einsum('nii->n', M), M[:, tri.T].sum(1)]


class PoissonDC:
    """Dos regresiones de Poisson (goles de cada equipo) + corrección Dixon-Coles (rho)
    estimada por máxima verosimilitud en entrenamiento. Da marcadores exactos."""
    def __init__(self, cols_lado=('ppg10', 'gd10', 'gf10', 'ga10', 'res10'), alpha=1e-3):
        self.cols_lado, self.alpha = list(cols_lado), alpha

    def fit(self, F, w=None):
        A, B = _lados(F, self.cols_lado)
        X = pd.concat([A, B]); g = np.r_[F.hs.clip(upper=10), F.as_.clip(upper=10)]
        ww = None if w is None else np.r_[w, w]
        self.prep = make_pipeline(SimpleImputer(strategy='median'), StandardScaler()).fit(X)
        self.m = PoissonRegressor(alpha=self.alpha, max_iter=1000).fit(self.prep.transform(X), g, sample_weight=ww)
        lh, la = self.lambdas(F)
        y = F.y.values; best = (np.inf, 0)
        for rho in np.linspace(-0.25, 0.15, 17):
            P = probs_dc(lh, la, rho).clip(1e-12)
            ll = -np.average(np.log(P[np.arange(len(y)), y]), weights=w)
            best = min(best, (ll, rho))
        self.rho = best[1]; return self

    def lambdas(self, F):
        A, B = _lados(F, self.cols_lado)
        return self.m.predict(self.prep.transform(A)), self.m.predict(self.prep.transform(B))

    def predict_proba(self, F):
        lh, la = self.lambdas(F); return probs_dc(lh, la, self.rho)


# ---------------------------------------------------------------- ensamble
class Ensamble:
    """Promedio log-lineal (geométrico) ponderado + temperatura. Pesos y T se
    optimizan SOLO con predicciones fuera de muestra del periodo de validación."""
    def __init__(self, miembros: dict, pesos: dict, T=1.0):
        self.miembros, self.pesos, self.T = miembros, pesos, T

    @staticmethod
    def combinar(Ps, pesos, T=1.0):
        L = sum(pesos[k] * np.log(np.clip(Ps[k], 1e-12, 1)) for k in pesos) / T
        L -= L.max(1, keepdims=True); E = np.exp(L)
        return E / E.sum(1, keepdims=True)

    def fit(self, F, w=None):
        for m in self.miembros.values(): m.fit(F, w)
        return self

    def predict_proba(self, F):
        return self.combinar({k: m.predict_proba(F) for k, m in self.miembros.items()}, self.pesos, self.T)


class DosEtapas:
    """Modelo de dos etapas: (1) ¿empate? (2) si no hay empate, ¿quién gana?
    P(local) = (1-P(emp))·P(local | no emp)."""
    def __init__(self, cols, C=0.01):
        self.cols, self.C = cols, C

    def fit(self, F, w=None):
        w = np.ones(len(F)) if w is None else np.asarray(w)
        mk = lambda: make_pipeline(SimpleImputer(strategy='median'), StandardScaler(),
                                   LogisticRegression(C=self.C, max_iter=3000))
        self.m1 = mk().fit(F[self.cols], (F.y == 1).astype(int), logisticregression__sample_weight=w)
        nd = (F.y != 1).values
        self.m2 = mk().fit(F[self.cols][nd], (F.y[nd] == 0).astype(int), logisticregression__sample_weight=w[nd])
        return self

    def predict_proba(self, F):
        pe = self.m1.predict_proba(F[self.cols])[:, 1]; pl = self.m2.predict_proba(F[self.cols])[:, 1]
        return np.c_[(1 - pe) * pl, pe, (1 - pe) * (1 - pl)]
