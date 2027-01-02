"""Sistema final: entrenar, guardar, actualizar con partidos nuevos y predecir.

Uso:
    from clubes.sistema import Sistema
    s = Sistema.cargar('modelos/clubes.joblib')
    s.predecir('Arsenal', 'Chelsea', liga='E0')
    s.actualizar(['nuevos/E0.csv'])          # CSV de football-data.co.uk
"""
import copy
import difflib
import warnings

import joblib
import numpy as np
import pandas as pd

from .data import cargar, LIGAS
from .features import construir, Motor
from . import models as M
from .evaluate import apto, pesos_tiempo
from .actualizar import convertir_football_data, nombres_desconocidos

warnings.filterwarnings('ignore', category=FutureWarning)


def modelo_final(cfg):
    """Construye el modelo elegido en la Fase 5 a partir de su configuración (results/fase5_config.json)."""
    miembros = {}
    for nom, spec in cfg['miembros'].items():
        tipo, kw = spec['tipo'], spec.get('kw', {})
        cols = getattr(M, spec['cols']) if 'cols' in spec else None
        if tipo == 'Multinomial': miembros[nom] = M.Multinomial(cols, **kw)
        elif tipo == 'GolesDC': miembros[nom] = M.GolesDC(**kw)
        elif tipo == 'LGBM': miembros[nom] = M.LGBM(cols, **kw)
        elif tipo == 'OrdinalLogit': miembros[nom] = M.OrdinalLogit(cols, **kw)
    return M.Ensamble(miembros, cfg['pesos'], cfg.get('T', 1.0))


class Sistema:
    def __init__(self, cfg, vida_media=6.0, inicio='2004-07-01'):
        self.cfg, self.vida_media, self.inicio = cfg, vida_media, inicio

    # ------------------------------------------------------------ entrenamiento
    def entrenar(self, ruta='data/Matches.csv', extra=None):
        self.ruta, self.extra = ruta, list(extra or [])
        d = cargar(ruta, self.extra)
        F, self.motor = construir(d)
        self._ajustar(F)
        return self

    def _ajustar(self, F):
        ok = apto(F) & (F.date >= self.inicio)
        tr = F[ok]
        corte = F.date.max() + pd.Timedelta(days=1)
        self.modelo = modelo_final(self.cfg).fit(tr, pesos_tiempo(tr, corte, self.vida_media).values)
        self.goles = M.GolesDC().fit(tr, pesos_tiempo(tr, corte, self.vida_media).values)
        self.ultima_fecha = F.date.max()
        self.ultima_por_liga = F.groupby('div').date.max().to_dict()
        self.equipos = {}
        for dv, g in F.groupby('div'):
            self.equipos[dv] = sorted(set(g.home) | set(g.away))
        self.n_partidos = len(F)

    def actualizar(self, csvs, reentrenar=True):
        """Añade partidos nuevos (CSV de football-data.co.uk o en formato Matches.csv).
        Reconstruye el motor de forma determinista con todo el histórico (≈30 s) y reajusta el modelo."""
        conv = []
        base = pd.read_csv(self.ruta, low_memory=False, usecols=['HomeTeam', 'AwayTeam'])
        for c in csvs:
            head = pd.read_csv(c, nrows=1, encoding='latin-1')
            df = convertir_football_data(c) if ('FTHG' in head.columns or 'HG' in head.columns) \
                else pd.read_csv(c, low_memory=False)
            desc = nombres_desconocidos(df, base)
            if desc:
                print(f'[aviso] {c}: equipos sin historial (ascendidos o nombre distinto): {desc}')
            p = c + '.convertido.csv'; df.to_csv(p, index=False); conv.append(p)
        self.extra += conv
        d = cargar(self.ruta, self.extra)          # elimina duplicados con el histórico
        F, self.motor = construir(d)
        if reentrenar:
            self._ajustar(F)
        else:
            self.ultima_fecha = F.date.max()
        return self

    # ------------------------------------------------------------ predicción
    def _clave(self, equipo, liga):
        pais = LIGAS[liga][0]
        k = f'{pais}|{equipo}'
        if k in self.motor.elo:
            return k
        todos = [t.split('|', 1)[1] for t in self.motor.elo if t.startswith(pais + '|')]
        sug = difflib.get_close_matches(equipo, todos, n=3, cutoff=0.5)
        raise KeyError(f"Equipo '{equipo}' no encontrado en {pais}. ¿Quisiste decir: {sug}?")

    def predecir(self, local, visitante, liga, fecha=None, cuotas=None, top_marcadores=5):
        """Probabilidades 1X2 para un partido de liga (el local juega en su estadio).
        fecha: fecha del partido (por defecto, el día siguiente al último partido conocido).
        cuotas: opcional (local, empate, visitante) en formato decimal; si se dan, las probabilidades
        finales salen del mercado y se devuelve también la del modelo para comparar."""
        if liga not in LIGAS:
            raise KeyError(f'Liga {liga} desconocida. Opciones: {sorted(LIGAS)}')
        h, a = self._clave(local, liga), self._clave(visitante, liga)
        pais, nivel, nombre, region = LIGAS[liga]
        fecha = pd.Timestamp(fecha) if fecha else self.ultima_por_liga.get(liga, self.ultima_fecha) + pd.Timedelta(days=1)
        if fecha.month >= 7: temp = fecha.year
        else: temp = fecha.year - 1
        from .data import CALENDARIO
        if liga in CALENDARIO: temp = fecha.year
        if liga in ('ARG', 'MEX', 'COL'): temp = -1
        m = copy.deepcopy(self.motor)               # no se altera el estado real
        f = m.features(fecha, liga, nivel, h, a, temp)
        row = pd.DataFrame([{**f, 'div': liga, 'nivel': nivel, 'region': region, 'home': h, 'away': a,
                             'date': fecha}])
        P = self.modelo.predict_proba(row)[0]
        P = P / P.sum()
        P_modelo = P.copy()
        if cuotas is not None:
            inv = 1 / np.asarray(cuotas, float); pm = inv / inv.sum()
            pm = pm ** self.cfg.get('potencia_mercado', 1.0); P = pm / pm.sum()
        Mx = self.goles.marcadores(row)[0]
        lh, la = self.goles.lambdas(row)
        # coherencia: se reescala la matriz de marcadores para que sus sumas por resultado
        # (local / empate / visitante) coincidan exactamente con las probabilidades 1X2 finales
        n = Mx.shape[0]; low = np.tril(np.ones((n, n)), -1).astype(bool); dia = np.eye(n, dtype=bool)
        Mx = Mx.copy()
        for zona, p in ((low, P[0]), (dia, P[1]), (low.T, P[2])):
            Mx[zona] *= p / Mx[zona].sum()
        idx = np.dstack(np.unravel_index(np.argsort(-Mx.ravel()), Mx.shape))[0][:top_marcadores]
        res = ['Local', 'Empate', 'Visitante'][int(P.argmax())]
        aviso = []
        if f['nprev_h'] < 10 or f['nprev_a'] < 10:
            aviso.append('equipo con pocos partidos en el histórico: predicción menos fiable')
        ult = self.ultima_por_liga.get(liga, self.ultima_fecha)
        if (max(fecha, pd.Timestamp.today().normalize()) - ult).days > 30:
            aviso.append(f'los datos de {liga} terminan el {ult.date()}: actualiza con partidos recientes '
                         '(los ratings no conocen fichajes ni resultados posteriores)')
        return {
            'local': local, 'visitante': visitante, 'liga': f'{liga} ({nombre})',
            'p_local': round(float(P[0]), 4), 'p_empate': round(float(P[1]), 4),
            'p_visitante': round(float(P[2]), 4), 'resultado_mas_probable': res,
            'goles_esperados': (round(float(lh[0]), 2), round(float(la[0]), 2)),
            'marcadores': [(f'{i}-{j}', round(float(Mx[i, j]), 4)) for i, j in idx],
            'p_modelo_sin_cuotas': [round(float(x), 4) for x in P_modelo],
            'alerta_empate': bool(P[1] >= self.cfg.get('umbral_empate', 1.0)),
            'elo': (round(f['elo_h']), round(f['elo_a'])), 'avisos': aviso,
        }

    # ------------------------------------------------------------ persistencia
    def guardar(self, ruta='modelos/clubes.joblib'):
        joblib.dump(self, ruta, compress=3)

    @staticmethod
    def cargar(ruta='modelos/clubes.joblib'):
        return joblib.load(ruta)
