"""Historial de partidos y evolución del Elo, a partir de los archivos precalculados.

Los archivos los genera `scripts/precalcular_historial.py` recorriendo los CSV con el motor de cada
modelo (el script comprueba que el Elo final coincide con el del modelo guardado).
"""

from __future__ import annotations

import json
import logging
from collections import defaultdict
from pathlib import Path

import numpy as np
import pandas as pd

from . import catalogo

log = logging.getLogger("fuchibol")
DATOS = Path(__file__).resolve().parents[1] / "datos"
MAX_PUNTOS_SERIE = 400


class Historial:
    def __init__(self, tipo: str, df: pd.DataFrame, datos_hasta: str | None):
        self.tipo = tipo
        self.df = df.reset_index(drop=True)
        self.datos_hasta = datos_hasta
        idx: dict[str, list[int]] = defaultdict(list)
        for i, (a, b) in enumerate(zip(self.df.local, self.df.visitante, strict=True)):
            idx[a].append(i)
            idx[b].append(i)
        self._indice = {k: np.asarray(v) for k, v in idx.items()}

    @classmethod
    def cargar(cls, tipo: str, carpeta: Path = DATOS) -> Historial:
        archivo = carpeta / f"historial_{'selecciones' if tipo == 'seleccion' else 'clubes'}.csv.gz"
        if not archivo.exists():
            raise FileNotFoundError(f"Falta {archivo}. Ejecuta: python scripts/precalcular_historial.py")
        df = pd.read_csv(archivo, dtype={"local": "category", "visitante": "category"})
        for c in ("torneo", "liga"):
            if c in df:
                df[c] = df[c].astype("category")
        meta_f = carpeta / "historial_meta.json"
        meta = json.loads(meta_f.read_text(encoding="utf-8")) if meta_f.exists() else {}
        hasta = meta.get("selecciones" if tipo == "seleccion" else "clubes", {}).get("datos_hasta")
        return cls(tipo, df, hasta)

    # ------------------------------------------------------------------ consultas
    def filas(self, equipo: str) -> pd.DataFrame:
        i = self._indice.get(equipo)
        return self.df.iloc[i] if i is not None else self.df.iloc[0:0]

    def partidos(self, equipo: str, limite: int | None = None) -> list[dict]:
        """Partidos del equipo, del más reciente al más antiguo, desde su punto de vista."""
        f = self.filas(equipo)
        if limite:
            f = f.iloc[-limite:]
        return [self._desde(equipo, r) for r in f.iloc[::-1].itertuples(index=False)]

    def entre(self, a: str, b: str, limite: int | None = None) -> list[dict]:
        ia, ib = self._indice.get(a), self._indice.get(b)
        if ia is None or ib is None:
            return []
        comunes = np.intersect1d(ia, ib)
        f = self.df.iloc[comunes]
        if limite:
            f = f.iloc[-limite:]
        return [self._desde(a, r) for r in f.iloc[::-1].itertuples(index=False)]

    def serie_elo(self, equipo: str, elo_actual: float, desde: str | None = None) -> list[dict]:
        f = self.filas(equipo)
        if desde:
            f = f[f.fecha >= desde]
        es_local = (f.local == equipo).to_numpy()
        elo = np.where(es_local, f.elo_l.to_numpy(), f.elo_v.to_numpy())
        fechas = f.fecha.to_numpy()
        if len(elo) > MAX_PUNTOS_SERIE:
            sel = np.unique(np.linspace(0, len(elo) - 1, MAX_PUNTOS_SERIE).astype(int))
            elo, fechas = elo[sel], fechas[sel]
        serie = [{"fecha": str(d), "elo": round(float(e), 1)} for d, e in zip(fechas, elo, strict=True)]
        # último punto: el Elo actual (tras el último partido), en la fecha final de los datos
        if self.datos_hasta:
            if serie and serie[-1]["fecha"] == self.datos_hasta:
                serie.pop()
            serie.append({"fecha": self.datos_hasta, "elo": round(float(elo_actual), 1)})
        return serie

    def mejor_elo(self, equipo: str) -> dict | None:
        f = self.filas(equipo)
        if f.empty:
            return None
        es_local = (f.local == equipo).to_numpy()
        elo = np.where(es_local, f.elo_l.to_numpy(), f.elo_v.to_numpy())
        i = int(np.argmax(elo))
        return {"fecha": str(f.fecha.iloc[i]), "elo": round(float(elo[i]), 1)}

    # ------------------------------------------------------------------ formato
    def _desde(self, equipo: str, r) -> dict:
        local = r.local == equipo
        gf, gc = (r.gl, r.gv) if local else (r.gv, r.gl)
        if self.tipo == "seleccion":
            if r.sede == 0:
                condicion = "neutral"
            else:
                # sede = 1: el local juega en casa; -1: el visitante juega en su país
                condicion = "local" if (r.sede == 1) == local else "visitante"
            competicion = dict(catalogo.TORNEOS).get(r.torneo, r.torneo)
        else:
            condicion = "local" if local else "visitante"
            competicion = str(r.liga)
        return {
            "fecha": r.fecha,
            "rival": r.visitante if local else r.local,
            "condicion": condicion,
            "goles_favor": int(gf),
            "goles_contra": int(gc),
            "resultado": "G" if gf > gc else "E" if gf == gc else "P",
            "competicion": competicion,
            "elo_antes": float(r.elo_l if local else r.elo_v),
            "elo_rival_antes": float(r.elo_v if local else r.elo_l),
        }


def resumen(partidos: list[dict]) -> dict:
    return {
        "partidos": len(partidos),
        "ganados": sum(p["resultado"] == "G" for p in partidos),
        "empatados": sum(p["resultado"] == "E" for p in partidos),
        "perdidos": sum(p["resultado"] == "P" for p in partidos),
        "goles_favor": sum(p["goles_favor"] for p in partidos),
        "goles_contra": sum(p["goles_contra"] for p in partidos),
    }


def puntos_por_partido(partidos: list[dict]) -> float:
    if not partidos:
        return 0.0
    pts = {"G": 3, "E": 1, "P": 0}
    return round(sum(pts[p["resultado"]] for p in partidos) / len(partidos), 2)
