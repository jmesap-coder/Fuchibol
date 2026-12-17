"""Multinomial con variables externas adicionales (mismo pipeline que el modelo final)."""
import numpy as np, pandas as pd
from sklearn.linear_model import LogisticRegression
from sklearn.preprocessing import StandardScaler
from sklearn.pipeline import make_pipeline
from clubes import models as M

def extra(F):
    X = pd.DataFrame(index=F.index)
    if 'mkr_d' in F: X['mkr_d'] = F.mkr_d.fillna(0); X['abs_mkr_d'] = X.mkr_d.abs()
    if 'ce_h' in F:
        ce = (F.ce_h - F.ce_a) / 400
        X['ce_ok'] = ce.notna().astype(float); X['ce_d'] = ce.fillna(0)
    if 'sq18_h' in F:
        mv = np.log(F.sq18_h / F.sq18_a)
        X['mv_ok'] = mv.notna().astype(float); X['mv_d'] = mv.fillna(0).clip(-4, 4)
        X['abs_mv_d'] = X.mv_d.abs()
    if 'xi_h' in F:
        # once titular relativo a la plantilla (rotaciones / bajas) y diferencia de valor del once
        rh = np.log(F.xi_h / F.sq11_h); ra = np.log(F.xi_a / F.sq11_a)
        ok = (rh.notna() & ra.notna())
        X['xi_ok'] = ok.astype(float)
        X['xi_rot_d'] = (rh - ra).where(ok, 0).clip(-3, 3)
        xd = np.log(F.xi_h / F.xi_a)
        X['xi_d'] = xd.where(ok, 0).clip(-4, 4)
    if 'restall_h' in F:
        ok = F.restall_h.notna() & F.restall_a.notna()
        X['rall_ok'] = ok.astype(float)
        X['restall_d'] = (np.log1p(F.restall_h.clip(upper=30)) - np.log1p(F.restall_a.clip(upper=30))).where(ok, 0)
        X['n14all_d'] = (F.n14all_h - F.n14all_a).where(ok, 0)
    if 'usual_h' in F:
        ok = F.usual_h.notna() & F.usual_a.notna()
        X['us_ok'] = ok.astype(float)
        X['usual_d'] = (F.usual_h - F.usual_a).where(ok, 0)
        X['usual_m'] = ((F.usual_h + F.usual_a) / 2 - 0.69).where(ok, 0)
    if 'mktot' in F:
        X['mktot'] = F.mktot
    return X

class MultiX:
    def __init__(self, extras, base=M.TODAS, C=1.0):
        self.extras, self.base, self.C = extras, base, C
    def _X(self, F):
        return pd.concat([M.derivadas(F)[self.base], extra(F)[self.extras]], axis=1)
    def fit(self, F, w=None):
        self.m = make_pipeline(StandardScaler(), LogisticRegression(C=self.C, max_iter=3000))
        self.m.fit(self._X(F), F.y, logisticregression__sample_weight=w); return self
    def predict_proba(self, F): return self.m.predict_proba(self._X(F))
