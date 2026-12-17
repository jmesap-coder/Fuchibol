"""Métricas, backtesting walk-forward por temporadas y comparaciones estadísticas."""
import numpy as np
import pandas as pd
from sklearn.metrics import (accuracy_score, balanced_accuracy_score, precision_recall_fscore_support,
                             confusion_matrix, log_loss)

CLASES = ['Local', 'Empate', 'Visitante']
PCOLS = ['p_loc', 'p_emp', 'p_vis']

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
def apto(F, min_prev=10, min_liga=300):
    """Partidos evaluables: ambos equipos con >= min_prev partidos previos en el dataset y la liga
    con >= min_liga partidos previos (los ratings ya se han estabilizado)."""
    nliga = F.groupby('div').cumcount()
    return (F.nprev_h >= min_prev) & (F.nprev_a >= min_prev) & (nliga >= min_liga)


def pesos_tiempo(F, corte, vida_media):
    edad = (corte - F.date).dt.days / 365.25
    return np.power(0.5, edad / vida_media)


def walk_forward(F, fabrica, temporadas, inicio='2004-07-01', vida_media=6.0, devolver_modelos=False):
    """Para cada temporada T (julio T - junio T+1): entrena con partidos anteriores al 1-jul-T y
    predice toda la temporada T. Devuelve predicciones fuera de muestra."""
    ok = apto(F)
    out, mods = [], {}
    for T in temporadas:
        corte = pd.Timestamp(f'{T}-07-01'); fin = pd.Timestamp(f'{T + 1}-07-01')
        tr = F[ok & (F.date >= inicio) & (F.date < corte)]
        te = F[ok & (F.date >= corte) & (F.date < fin)]
        if len(te) == 0: continue
        w = pesos_tiempo(tr, corte, vida_media).values
        m = fabrica().fit(tr, w)
        o = te[['date', 'temporada', 'div', 'region', 'home', 'away', 'hg', 'ag', 'y',
                'mk_loc', 'mk_emp', 'mk_vis']].copy()
        o[PCOLS] = m.predict_proba(te)
        out.append(o)
        if devolver_modelos: mods[T] = m
    R = pd.concat(out)
    return (R, mods) if devolver_modelos else R


def P_de(R, cols=PCOLS):
    return R[cols].values
