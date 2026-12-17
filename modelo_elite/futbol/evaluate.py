"""Métricas, backtesting walk-forward y comparaciones estadísticas."""
import numpy as np
import pandas as pd
from sklearn.metrics import (accuracy_score, balanced_accuracy_score, precision_recall_fscore_support,
                             confusion_matrix, log_loss)

from .features import espejo

CLASES = ['Local', 'Empate', 'Visitante']


def brier(P, y):
    return np.mean(np.sum((P - np.eye(3)[y]) ** 2, 1))


def rps(P, y):
    Y = np.eye(3)[y]
    return np.mean(np.sum((np.cumsum(P, 1) - np.cumsum(Y, 1))[:, :2] ** 2, 1) / 2)


def ece(P, y, bins=10):
    """Error de calibración esperado (sobre las 3 clases)."""
    p = P.ravel(); h = np.eye(3)[y].ravel()
    b = np.minimum((p * bins).astype(int), bins - 1)
    return sum(abs(p[b == i].mean() - h[b == i].mean()) * (b == i).mean() for i in range(bins) if (b == i).any())


def ll_por_partido(P, y):
    return -np.log(np.clip(P[np.arange(len(y)), y], 1e-15, 1))


def decidir(P, umbral_empate=None):
    """Clase predicha. Por defecto argmax. Con umbral: se predice empate si P(empate) >= umbral
    (las probabilidades NO se tocan; solo cambia la regla de decisión)."""
    pred = P.argmax(1)
    if umbral_empate is not None:
        pred = np.where(P[:, 1] >= umbral_empate, 1, np.where(P[:, 0] >= P[:, 2], 0, 2))
    return pred


def metricas(P, y, umbral_empate=None):
    pred = decidir(P, umbral_empate)
    pr, rc, f1, _ = precision_recall_fscore_support(y, pred, labels=[0, 1, 2], zero_division=0)
    return dict(n=len(y), acc=accuracy_score(y, pred), bal_acc=balanced_accuracy_score(y, pred),
                logloss=log_loss(y, P, labels=[0, 1, 2]), brier=brier(P, y), rps=rps(P, y), ece=ece(P, y),
                f1_macro=f1.mean(), prec_emp=pr[1], rec_emp=rc[1], f1_emp=f1[1],
                f1_loc=f1[0], f1_vis=f1[2], pred_emp=(pred == 1).mean(), real_emp=(y == 1).mean())


def matriz(P, y, umbral_empate=None):
    return pd.DataFrame(confusion_matrix(y, decidir(P, umbral_empate), labels=[0, 1, 2]),
                        index=[f'real {c}' for c in CLASES], columns=[f'pred {c}' for c in CLASES])


def tabla_calibracion(P, y, bins=10):
    p = P.ravel(); h = np.eye(3)[y].ravel()
    b = pd.cut(p, np.linspace(0, 1, bins + 1), include_lowest=True)
    return pd.DataFrame({'p': p, 'h': h}).groupby(b, observed=True).agg(
        n=('h', 'size'), prob_predicha=('p', 'mean'), frecuencia_real=('h', 'mean'))


def comparar(ll_a, ll_b, n_boot=5000, seed=0):
    """Diferencia media de log-loss (A - B) por partido, IC 95% bootstrap pareado y
    p-valor tipo Diebold-Mariano (t con la diferencia por partido)."""
    d = np.asarray(ll_a) - np.asarray(ll_b)
    rng = np.random.RandomState(seed)
    bs = np.array([d[rng.randint(0, len(d), len(d))].mean() for _ in range(n_boot)])
    from scipy.stats import norm
    z = d.mean() / (d.std(ddof=1) / np.sqrt(len(d)))
    return dict(diff=d.mean(), ic_inf=np.percentile(bs, 2.5), ic_sup=np.percentile(bs, 97.5),
                p_valor=2 * (1 - norm.cdf(abs(z))))


# ---------------------------------------------------------------- backtesting
def pesos(F, fecha_ref, vida_media=8.0, w_amistoso=0.5):
    edad = (fecha_ref - F.date).dt.days / 365.25
    return np.power(0.5, edad / vida_media) * np.where(F.imp == 0, w_amistoso, 1.0)


def filtro_eval(F, min_prev=10):
    return (F.nprev_h >= min_prev) & (F.nprev_a >= min_prev)


def walk_forward(F, fabrica, anios, inicio_train='1985-01-01', vida_media=8.0, w_amistoso=0.5,
                 min_prev=10, espejar=True, devolver_modelos=False):
    """Para cada año Y: entrena con partidos < 1-ene-Y y predice todos los partidos de Y.
    Devuelve predicciones fuera de muestra (OOF)."""
    out, modelos = [], {}
    ok = filtro_eval(F, min_prev)
    for Y in anios:
        corte = pd.Timestamp(f'{Y}-01-01')
        tr = F[ok & (F.date >= inicio_train) & (F.date < corte)].copy()
        tr['w'] = pesos(tr, corte, vida_media, w_amistoso)
        if espejar: tr = espejo(tr)
        te = F[ok & (F.date.dt.year == Y)]
        if len(te) == 0: continue
        m = fabrica().fit(tr, tr.w.values)
        P = m.predict_proba(te)
        o = te[['date', 'home', 'away', 'tournament', 'imp', 'venue', 'hs', 'as_', 'y']].copy()
        o[['p_loc', 'p_emp', 'p_vis']] = P
        out.append(o)
        if devolver_modelos: modelos[Y] = m
    R = pd.concat(out)
    return (R, modelos) if devolver_modelos else R


def P_de(R):
    return R[['p_loc', 'p_emp', 'p_vis']].values
