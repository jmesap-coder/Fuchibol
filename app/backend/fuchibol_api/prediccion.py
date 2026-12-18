"""Adaptadores de predicción sobre `Predictor.predecir` (selecciones) y `Sistema.predecir` (clubes).

Todo sale de las funciones públicas de los modelos. Para explicar la predicción se leen las
variables que el propio modelo calculó en esa llamada: se envuelve `Motor.features` (clubes) y
`Motor.features_partido` (selecciones) para guardar una copia de lo que devuelven, sin alterar
ni el resultado ni el estado. Así la explicación usa exactamente los números que vio el modelo.
"""

from __future__ import annotations

import math
import threading
from collections import OrderedDict
from collections.abc import Callable
from typing import Any

import numpy as np

from . import catalogo
from .modelos import FichaEquipo, RegistroModelos

TAM_MATRIZ = 6  # marcadores 0-0 a 5-5
_captura = threading.local()


class ErrorPrediccion(ValueError):
    """Solicitud imposible de predecir (equipo desconocido, liga incoherente...)."""

    def __init__(self, mensaje: str, estado: int = 422):
        super().__init__(mensaje)
        self.estado = estado


# --------------------------------------------------------------------- captura de variables
def _envolver(clase: type, metodo: str, convertir: Callable[[Any], dict]) -> None:
    original = getattr(clase, metodo)
    if getattr(original, "_fuchibol_captura", False):
        return

    def envuelta(self, *args, **kwargs):
        res = original(self, *args, **kwargs)
        _captura.variables = convertir(res)
        return res

    envuelta._fuchibol_captura = True  # type: ignore[attr-defined]
    envuelta.__wrapped__ = original  # type: ignore[attr-defined]
    envuelta.__doc__ = original.__doc__
    setattr(clase, metodo, envuelta)


def instalar_captura() -> None:
    from clubes.features import Motor as MotorClubes  # noqa: PLC0415
    from futbol.features import Motor as MotorElite  # noqa: PLC0415

    _envolver(MotorClubes, "features", lambda r: {k: float(v) for k, v in r.items()})
    _envolver(MotorElite, "features_partido", lambda df: {k: float(v) for k, v in df.iloc[0].items()})


def _variables() -> dict[str, float]:
    v = getattr(_captura, "variables", None)
    _captura.variables = None
    return v or {}


# ------------------------------------------------------------------------------- caché LRU
class CacheLRU:
    def __init__(self, maximo: int = 512):
        self.maximo = maximo
        self._datos: OrderedDict[Any, Any] = OrderedDict()
        self._lock = threading.Lock()
        self.aciertos = 0
        self.fallos = 0

    def obtener(self, clave: Any, calcular: Callable[[], Any]) -> Any:
        with self._lock:
            if clave in self._datos:
                self._datos.move_to_end(clave)
                self.aciertos += 1
                return self._datos[clave]
        valor = calcular()
        with self._lock:
            self.fallos += 1
            self._datos[clave] = valor
            self._datos.move_to_end(clave)
            while len(self._datos) > self.maximo:
                self._datos.popitem(last=False)
        return valor


# ------------------------------------------------------------------------------ utilidades
def _matriz(m: np.ndarray) -> tuple[list[list[float]], float]:
    sub = np.asarray(m, float)[:TAM_MATRIZ, :TAM_MATRIZ]
    return [[round(float(x), 5) for x in fila] for fila in sub], round(float(max(0.0, 1 - sub.sum())), 5)


def _top(m: np.ndarray, n: int = 5) -> list[dict]:
    m = np.asarray(m, float)
    orden = np.dstack(np.unravel_index(np.argsort(-m.ravel()), m.shape))[0][:n]
    return [
        {
            "marcador": f"{i}-{j}",
            "local": int(i),
            "visitante": int(j),
            "probabilidad": round(float(m[i, j]), 4),
        }
        for i, j in orden
    ]


def confianza(p: list[float], poca_historia: bool = False) -> dict:
    """Confianza a partir de lo concentradas que están las probabilidades 1X2.

    puntuacion = 1 - entropía / log(3): 0 si las tres opciones valen 1/3, 1 si una vale 100%.
    El fútbol es muy incierto: incluso los favoritos claros rara vez pasan del 75%.
    Con poco historial de alguno de los equipos, la confianza nunca pasa de media.
    """
    ps = [max(x, 1e-12) for x in p]
    h = -sum(x * math.log(x) for x in ps)
    punt = 1 - h / math.log(3)
    orden = sorted(p, reverse=True)
    margen = orden[0] - orden[1]
    if orden[0] >= 0.60:
        nivel = "alta"
    elif orden[0] >= 0.45 and margen >= 0.12:
        nivel = "media"
    else:
        nivel = "baja"
    if poca_historia and nivel == "alta":
        nivel = "media"
    textos = {
        "alta": "El modelo ve un favorito claro.",
        "media": "Hay un favorito, pero la sorpresa es bastante posible.",
        "baja": "Partido muy abierto: ninguna opción destaca.",
    }
    return {
        "nivel": nivel,
        "puntuacion": round(punt, 3),
        "margen": round(margen, 4),
        "descripcion": textos[nivel],
    }


def _factor(clave: str, titulo: str, texto: str, diferencia: float, escala: float) -> dict:
    """diferencia > 0 favorece al local; la intensidad va de 0 a 1."""
    intensidad = min(1.0, abs(diferencia) / escala) if escala else 0.0
    favorece = "ninguno" if intensidad < 0.08 else ("local" if diferencia > 0 else "visitante")
    return {
        "clave": clave,
        "titulo": titulo,
        "texto": texto,
        "favorece": favorece,
        "intensidad": round(intensidad, 3),
    }


def _pct(x: float) -> str:
    return f"{x:.0%}".replace("%", " %")


def _euros(log_valor: float) -> str:
    v = math.exp(log_valor)
    return f"{_num(v / 1e9, '.2f')} mil millones de €" if v >= 1e9 else f"{v / 1e6:.0f} millones de €"


def _num(x: float, formato: str) -> str:
    """Número con coma decimal (formato español)."""
    return format(x, formato).replace(".", ",")


def _puntos(x: float) -> str:
    return f"{_num(x, '+.2f')} puntos"


def _forma_texto(ppg: float, gd: float) -> str:
    return f"{_num(ppg, '.1f')} puntos por partido y {_num(gd, '+.1f')} goles de diferencia"


# ---------------------------------------------------------------------- selecciones
def predecir_seleccion(
    reg: RegistroModelos,
    local: FichaEquipo,
    visitante: FichaEquipo,
    sede: str,
    torneo: str,
    fecha: str | None,
) -> dict:
    from futbol.valor_mercado import valores_partido  # noqa: PLC0415

    pr = reg.elite
    kw: dict[str, Any] = {"torneo": torneo, "fecha": fecha, "top_marcadores": 5}
    if sede == "local":
        kw["pais_sede"] = local.nombre_modelo
    elif sede == "visitante":
        kw["pais_sede"] = visitante.nombre_modelo
    else:
        kw["neutral"] = True
    try:
        r = pr.predecir(local.nombre_modelo, visitante.nombre_modelo, **kw)
    except ValueError as e:
        raise ErrorPrediccion(str(e), 404) from e
    x = _variables()
    import pandas as pd  # noqa: PLC0415

    fv = pd.Timestamp(fecha) if fecha else pr.motor.ultima_fecha + pd.Timedelta(days=1)
    x.update(valores_partido(pr.valor, local.nombre_modelo, visitante.nombre_modelo, fv))

    p = [r["p_local"], r["p_empate"], r["p_visitante"]]
    M = r["matriz_marcadores"]
    matriz, resto = _matriz(M)
    avisos = []
    if x.get("nprev_h", 99) < 10 or x.get("nprev_a", 99) < 10:
        avisos.append("Uno de los equipos tiene pocos partidos en el histórico: predicción menos fiable.")
    if not (x.get("svok_h") and x.get("svok_a")):
        avisos.append("No hay valor de mercado fiable de alguna de las plantillas; se estimó.")
    return {
        "probabilidades": {"local": p[0], "empate": p[1], "visitante": p[2]},
        "goles_esperados": {"local": r["goles_esperados"][0], "visitante": r["goles_esperados"][1]},
        "matriz_marcadores": matriz,
        "prob_fuera_matriz": resto,
        "top_marcadores": _top(M),
        "alerta_empate": r["alerta_empate"],
        "umbral_empate": 0.28,
        "elo": {"local": round(r["elo"][0], 1), "visitante": round(r["elo"][1], 1)},
        "sede": sede,
        "contexto": dict(catalogo.TORNEOS).get(torneo, torneo),
        "avisos": avisos,
        "datos_hasta": r["datos_hasta"],
        "p_modelo_sin_cuotas": None,
        "factores": _factores_seleccion(x, local, visitante, sede),
        "_poca_historia": x.get("nprev_h", 99) < 10 or x.get("nprev_a", 99) < 10,
        "_p": p,
    }


def _factores_seleccion(x: dict, local: FichaEquipo, visitante: FichaEquipo, sede: str) -> list[dict]:
    L, V = local.nombre, visitante.nombre
    f = []
    # elo_diff incluye la localía (+100 por venue); aquí se separa para no contarla dos veces
    d = x.get("elo_diff", 0.0) - 100.0 * x.get("venue", 0.0)
    mejor, peor = (L, V) if d >= 0 else (V, L)
    f.append(
        _factor(
            "elo",
            "Fuerza (Elo)",
            f"{mejor} tiene {abs(d):.0f} puntos de Elo más que {peor}. "
            "El Elo resume todos sus resultados, ponderando la fuerza de cada rival.",
            d,
            300,
        )
    )
    ph, pa = x.get("ppg5_h", 0.0), x.get("ppg5_a", 0.0)
    gh, ga = x.get("gd5_h", 0.0), x.get("gd5_a", 0.0)
    f.append(
        _factor(
            "forma",
            "Forma reciente",
            f"Últimos 5 partidos: {L} suma {_forma_texto(ph, gh)}; {V}, {_forma_texto(pa, ga)}.",
            (ph - pa) + 0.3 * (gh - ga),
            1.5,
        )
    )
    if x.get("svok_h") and x.get("svok_a"):
        dv = x["lsv_h"] - x["lsv_a"]
        f.append(
            _factor(
                "valor",
                "Valor de mercado",
                f"Las 23 figuras más valiosas de {L} suman {_euros(x['lsv_h'])}; "
                f"las de {V}, {_euros(x['lsv_a'])} (Transfermarkt).",
                dv,
                1.5,
            )
        )
    textos_sede = {
        "local": f"{L} juega en casa, lo que el modelo valora en unos 100 puntos de Elo.",
        "visitante": f"{V} juega en su país aunque figure como visitante: la localía es suya.",
        "neutral": "Se juega en cancha neutral: ninguno tiene ventaja de localía.",
    }
    f.append(
        _factor(
            "localia",
            "Localía",
            textos_sede[sede],
            {"local": 1.0, "visitante": -1.0}.get(sede, 0.0),
            1.6,
        )
    )
    n = int(x.get("h2h_n", 0))
    if n:
        g = x.get("h2h_gd", 0.0)
        f.append(
            _factor(
                "h2h",
                "Cara a cara",
                f"En sus últimos {n} enfrentamientos, {L} promedia {_num(g, '+.1f')} goles de diferencia.",
                g,
                3,
            )
        )
    return sorted(f, key=lambda z: -z["intensidad"])


# ---------------------------------------------------------------------------- clubes
def predecir_club(
    reg: RegistroModelos,
    local: FichaEquipo,
    visitante: FichaEquipo,
    liga: str,
    fecha: str | None,
    cuotas: tuple[float, float, float] | None,
) -> dict:
    s = reg.clubes
    try:
        # top_marcadores=121 devuelve la matriz completa (11×11) ya coherente con el 1X2 final
        r = s.predecir(
            local.nombre_modelo, visitante.nombre_modelo, liga, fecha=fecha, cuotas=cuotas, top_marcadores=121
        )
    except KeyError as e:
        raise ErrorPrediccion(str(e.args[0]) if e.args else str(e), 404) from e
    x = _variables()
    M = np.zeros((11, 11))
    for marcador, prob in r["marcadores"]:
        i, j = (int(v) for v in marcador.split("-"))
        M[i, j] = prob
    matriz, resto = _matriz(M)
    p = [r["p_local"], r["p_empate"], r["p_visitante"]]
    # El modelo nombra la liga por su código (E0); para el usuario, mejor su nombre
    nombre_liga = reg.ligas[liga][2] if liga in reg.ligas else liga
    avisos = [a.replace(f"de {liga} ", f"de {nombre_liga} ") for a in r["avisos"]]
    avisos = [a[0].upper() + a[1:] + ("" if a.endswith(".") else ".") for a in avisos]
    return {
        "probabilidades": {"local": p[0], "empate": p[1], "visitante": p[2]},
        "goles_esperados": {"local": r["goles_esperados"][0], "visitante": r["goles_esperados"][1]},
        "matriz_marcadores": matriz,
        "prob_fuera_matriz": resto,
        "top_marcadores": _top(M),
        "alerta_empate": r["alerta_empate"],
        "umbral_empate": float(s.cfg.get("umbral_empate", 1.0)),
        "elo": {"local": float(r["elo"][0]), "visitante": float(r["elo"][1])},
        "sede": "local",
        "contexto": f"{reg.ligas[liga][2]} ({catalogo.PAISES_CLUBES.get(reg.ligas[liga][0], ('', liga))[1]})",
        "avisos": avisos,
        "datos_hasta": str(s.ultima_por_liga.get(liga, s.ultima_fecha).date()),
        "p_modelo_sin_cuotas": (
            {
                "local": r["p_modelo_sin_cuotas"][0],
                "empate": r["p_modelo_sin_cuotas"][1],
                "visitante": r["p_modelo_sin_cuotas"][2],
            }
            if cuotas
            else None
        ),
        "factores": _factores_club(x, local, visitante, cuotas is not None),
        "_poca_historia": x.get("nprev_h", 99) < 10 or x.get("nprev_a", 99) < 10,
        "_p": p,
    }


def _factores_club(x: dict, local: FichaEquipo, visitante: FichaEquipo, con_cuotas: bool) -> list[dict]:
    L, V = local.nombre, visitante.nombre
    f = []
    d = x.get("elo_h", 0.0) - x.get("elo_a", 0.0)
    mejor, peor = (L, V) if d >= 0 else (V, L)
    f.append(
        _factor(
            "elo",
            "Fuerza (Elo)",
            f"{mejor} tiene {abs(d):.0f} puntos de Elo más que {peor}. "
            "El Elo resume sus resultados de las últimas temporadas, ponderando a los rivales.",
            d,
            250,
        )
    )
    fh, fa = x.get("forma_h", 0.0), x.get("forma_a", 0.0)
    gh, ga = x.get("gd5_h", 0.0), x.get("gd5_a", 0.0)
    f.append(
        _factor(
            "forma",
            "Forma reciente",
            f"Frente a lo que esperaba su Elo, {L} suma {_puntos(fh)} por partido y {V}, {_puntos(fa)}. "
            f"En los últimos 5 partidos: {_num(gh, '+.1f')} y {_num(ga, '+.1f')} goles de diferencia.",
            (fh - fa) + 0.25 * (gh - ga),
            1.2,
        )
    )
    mk = x.get("mkr_d", 0.0)
    if mk:
        fav = L if mk >= 0 else V
        f.append(
            _factor(
                "mercado",
                "Rating de mercado",
                f"En sus partidos anteriores, las casas de apuestas valoraban más a {fav} "
                f"(unos {abs(mk) * 400:.0f} puntos de diferencia en escala Elo). "
                "Esto recoge lesiones, fichajes o cambios de entrenador que los resultados aún no muestran.",
                mk,
                0.5,
            )
        )
    ha = x.get("ha", 0.0)
    f.append(
        _factor(
            "localia",
            "Localía",
            f"{L} juega en su estadio. En esta liga la localía vale unos {ha:.0f} puntos de Elo "
            f"y el local gana el {_pct(x.get('lg_home', 0.45))} de los partidos.",
            ha,
            150,
        )
    )
    n = int(x.get("h2h_n", 0))
    if n:
        g = x.get("h2h_gd", 0.0)
        f.append(
            _factor(
                "h2h",
                "Cara a cara",
                f"En sus últimos {n} enfrentamientos, {L} promedia {_num(g, '+.1f')} goles de diferencia.",
                g,
                3,
            )
        )
    if con_cuotas:
        f.append(
            {
                "clave": "cuotas",
                "titulo": "Cuotas del partido",
                "texto": "Diste cuotas: las probabilidades finales salen del mercado, afinado como en el "
                "reporte. En «Mercado frente al modelo» puedes compararlas con las del modelo solo.",
                "favorece": "ninguno",
                "intensidad": 0.0,
            }
        )
    return sorted(f, key=lambda z: -z["intensidad"])


def resumen(local: str, visitante: str, p: list[float], alerta: bool) -> str:
    """Frase corta en lenguaje simple."""
    k = int(np.argmax(p))
    if k == 1:
        return f"El empate es el resultado más probable ({_pct(p[1])})."
    fav, prob = (local, p[0]) if k == 0 else (visitante, p[2])
    fuerza = "favorito claro" if prob >= 0.6 else "favorito" if prob >= 0.45 else "ligero favorito"
    texto = f"{fav} es {fuerza}: gana en el {_pct(prob)} de los escenarios."
    if alerta:
        texto += f" Ojo: el empate ({_pct(p[1])}) es más probable de lo habitual."
    return texto
