"""Sistema de predicción: entrenar, guardar, actualizar con partidos nuevos y predecir."""
import json
import joblib
import numpy as np
import pandas as pd

from .data import cargar, confederaciones
from .features import Motor, espejo
from .models import derivadas, matriz_dc, Ensamble, PoissonDC
from .evaluate import pesos, filtro_eval
from . import config as C
from .valor_mercado import cargar_tabla, unir, valores_partido


class Predictor:
    def __init__(self):
        self.motor = None; self.modelo = None; self.cfg = None; self.entrenado_hasta = None

    # ------------------------------------------------------------ entrenamiento
    @classmethod
    def entrenar(cls, ruta_csv: str, hasta=None):
        """Construye el estado del motor con todos los partidos y entrena el ensamble final."""
        self = cls(); df = cargar(ruta_csv)
        if hasta is not None: df = df[df.date < pd.Timestamp(hasta)]
        self.motor = Motor(confederaciones(df), **C.PARAMS_MOTOR)
        self.valor = cargar_tabla()
        F = unir(derivadas(self.motor.procesar(df)), self.valor)
        self._ajustar_modelos(F)
        return self

    def _ajustar_modelos(self, F):
        ref = F.date.max() + pd.Timedelta(days=1)
        tr = F[filtro_eval(F, C.MIN_PREV) & (F.date >= C.INICIO_TRAIN)].copy()
        tr['w'] = pesos(tr, ref, C.VIDA_MEDIA, C.W_AMISTOSO)
        tr = espejo(tr)
        self.modelo = Ensamble(C.miembros(), C.PESOS_ENSAMBLE).fit(tr, tr.w.values)
        self.entrenado_hasta = F.date.max()
        self._F_cache_fecha = F.date.max()

    # ------------------------------------------------------------ actualización
    def actualizar(self, ruta_csv: str, reentrenar=False):
        """Incorpora partidos nuevos (los ya vistos se ignoran). Por defecto solo actualiza el
        estado (Elo, forma, ratings...), que es lo que cambia partido a partido; con
        reentrenar=True vuelve a ajustar los modelos con todo el histórico (recomendado ~1 vez al mes)."""
        df = cargar(ruta_csv)
        nuevos = df[df.date >= self.motor.ultima_fecha - pd.Timedelta(days=3)]
        antes = len(self.motor.vistos)
        self.motor.procesar(nuevos)
        n = len(self.motor.vistos) - antes
        if reentrenar:
            motor = Motor(self.motor.conf, **C.PARAMS_MOTOR)
            F = unir(derivadas(motor.procesar(df)), self.valor); self.motor = motor; self._ajustar_modelos(F)
        return n

    # ------------------------------------------------------------ predicción
    def predecir(self, local, visitante, pais_sede=None, neutral=None, torneo='FIFA World Cup',
                 fecha=None, top_marcadores=5):
        """Devuelve probabilidades 1X2 (suman 1), resultado más probable y marcadores exactos.
        Sede: pasa `pais_sede` (p.ej. 'Colombia') o `neutral=True/False` (False = el local juega en casa)."""
        for t in (local, visitante):
            if not self.motor.conoce(t):
                raise ValueError(f'"{t}" no aparece en el histórico. Revisa el nombre (en inglés, como en results.csv).')
        if pais_sede is not None:
            venue = 1 if pais_sede == local else -1 if pais_sede == visitante else 0
        else:
            venue = 0 if (neutral is None or neutral) else 1
        X = derivadas(self.motor.features_partido(local, visitante, fecha, venue, torneo))
        fv = pd.Timestamp(fecha) if fecha is not None else self.motor.ultima_fecha + pd.Timedelta(days=1)
        for k, v in valores_partido(self.valor, local, visitante, fv).items(): X[k] = v
        p = self.modelo.predict_proba(X)[0]
        p = p / p.sum()
        # marcadores: Poisson + Dixon-Coles, reescalado para que su 1X2 coincida con el ensamble
        po: PoissonDC = self.modelo.miembros['poisson_dc_red']
        lh, la = po.lambdas(X); M = matriz_dc(lh[0], la[0], po.rho)
        i, j = np.indices(M.shape)
        for zona, pz in ((i > j, p[0]), (i == j, p[1]), (i < j, p[2])):
            M[zona] *= pz / M[zona].sum()
        orden = np.dstack(np.unravel_index(np.argsort(-M.ravel()), M.shape))[0][:top_marcadores]
        etiquetas = [f'Gana {local}', 'Empate', f'Gana {visitante}']
        return dict(
            local=local, visitante=visitante,
            sede='neutral' if venue == 0 else (local if venue == 1 else visitante),
            p_local=float(p[0]), p_empate=float(p[1]), p_visitante=float(p[2]),
            resultado_mas_probable=etiquetas[int(np.argmax(p))],
            alerta_empate=bool(p[1] >= C.UMBRAL_EMPATE),
            goles_esperados=(float((M.sum(1) * np.arange(M.shape[0])).sum()), float((M.sum(0) * np.arange(M.shape[1])).sum())),
            marcadores=[(f'{a}-{b}', float(M[a, b])) for a, b in orden],
            matriz_marcadores=M,
            elo=(float(self.motor.eq[local].elo), float(self.motor.eq[visitante].elo)),
            datos_hasta=str(self.motor.ultima_fecha.date()))

    # ------------------------------------------------------------ persistencia
    def guardar(self, ruta):
        joblib.dump(dict(motor=self.motor, modelo=self.modelo, entrenado_hasta=self.entrenado_hasta, valor=self.valor), ruta, compress=3)

    @classmethod
    def cargar(cls, ruta):
        d = joblib.load(ruta); self = cls()
        self.motor, self.modelo, self.entrenado_hasta = d['motor'], d['modelo'], d['entrenado_hasta']
        self.valor = d.get('valor') if d.get('valor') is not None else cargar_tabla()
        return self


def imprimir(r):
    print(f"{r['local']} vs {r['visitante']}  (sede: {r['sede']}; datos hasta {r['datos_hasta']})")
    print(f"  1: {r['p_local']:.1%}   X: {r['p_empate']:.1%}   2: {r['p_visitante']:.1%}"
          f"   -> {r['resultado_mas_probable']}{'  [empate probable]' if r['alerta_empate'] else ''}")
    print(f"  Goles esperados: {r['goles_esperados'][0]:.2f} - {r['goles_esperados'][1]:.2f}")
    print('  Marcadores: ' + ', '.join(f'{s} ({v:.1%})' for s, v in r['marcadores']))
