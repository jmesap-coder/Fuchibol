"""Precalcula el historial de partidos con el Elo previo de cada equipo.

Recorre results.csv y Matches.csv con el motor de cada modelo, con los mismos parámetros con que
se entrenaron (no se entrena nada), y guarda dos archivos compactos en app/backend/datos/.
Así la API no tiene que reconstruir el histórico al arrancar, lo que llevaría ~50 s y ~700 MB.

Al final comprueba que el Elo final de la reconstrucción coincide con el del modelo guardado.

Ejecutar desde app/backend (tarda ~1 minuto):
    python scripts/precalcular_historial.py
Volver a ejecutarlo cada vez que se actualicen los datos o los .joblib.
"""

from __future__ import annotations

import json
import sys
import time
import warnings
from pathlib import Path

import numpy as np
import pandas as pd

warnings.filterwarnings("ignore")
BACKEND = Path(__file__).resolve().parents[1]
RAIZ = BACKEND.parents[1]
SALIDA = BACKEND / "datos"
for d in ("modelo_elite", "modelo_clubes"):
    sys.path.insert(0, str(RAIZ / d))


def selecciones() -> dict:
    from futbol import config as C
    from futbol.data import cargar, confederaciones
    from futbol.features import Motor
    from futbol.sistema import Predictor

    df = cargar(str(RAIZ / "modelo_elite" / "data" / "results.csv"))
    motor = Motor(confederaciones(df), **C.PARAMS_MOTOR)
    F = motor.procesar(df)
    # elo_diff = elo_local - elo_visitante + home_adv * venue
    dif = F.elo_diff - C.PARAMS_MOTOR["home_adv"] * F.venue
    H = pd.DataFrame(
        {
            "fecha": F.date.dt.strftime("%Y-%m-%d"),
            "local": F.home,
            "visitante": F.away,
            "gl": F.hs.astype(int),
            "gv": F.as_.astype(int),
            "torneo": F.tournament,
            "sede": F.venue.astype(int),
            "elo_l": (F.elo_mean + dif / 2).round(1),
            "elo_v": (F.elo_mean - dif / 2).round(1),
        }
    )
    H.to_csv(SALIDA / "historial_selecciones.csv.gz", index=False, compression="gzip")

    guardado = Predictor.cargar(str(RAIZ / "modelo_elite" / "modelos" / "predictor.joblib")).motor
    errores = [abs(motor.eq[t].elo - e.elo) for t, e in guardado.eq.items() if e.n > 0]
    assert max(errores) < 1e-6, f"El Elo reconstruido no coincide con el modelo ({max(errores)})"
    return {"partidos": len(H), "datos_hasta": str(F.date.max().date()), "max_error_elo": max(errores)}


def clubes() -> dict:
    from clubes.data import cargar
    from clubes.features import construir
    from clubes.sistema import Sistema

    d = cargar(str(RAIZ / "modelo_clubes" / "data" / "Matches.csv"))
    F, motor = construir(d)
    H = pd.DataFrame(
        {
            "fecha": F.date.dt.strftime("%Y-%m-%d"),
            "liga": F["div"],
            "temporada": F.temporada,
            "local": F.home,
            "visitante": F.away,
            "gl": F.hg.astype(int),
            "gv": F.ag.astype(int),
            "elo_l": F.elo_h.round(1),
            "elo_v": F.elo_a.round(1),
        }
    )
    H.to_csv(SALIDA / "historial_clubes.csv.gz", index=False, compression="gzip")

    guardado = Sistema.cargar(str(RAIZ / "modelo_clubes" / "modelos" / "clubes.joblib")).motor
    errores = [abs(motor.elo[k] - v) for k, v in guardado.elo.items()]
    assert max(errores) < 1e-6, f"El Elo reconstruido no coincide con el modelo ({max(errores)})"
    return {
        "partidos": len(H),
        "datos_hasta": str(F.date.max().date()),
        "max_error_elo": float(np.max(errores)),
    }


if __name__ == "__main__":
    SALIDA.mkdir(exist_ok=True)
    meta = {}
    for nombre, fn in (("selecciones", selecciones), ("clubes", clubes)):
        t = time.perf_counter()
        meta[nombre] = fn()
        meta[nombre]["segundos"] = round(time.perf_counter() - t, 1)
        print(nombre, meta[nombre])
    (SALIDA / "historial_meta.json").write_text(json.dumps(meta, indent=1), encoding="utf-8")
