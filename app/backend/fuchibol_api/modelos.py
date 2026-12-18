"""Carga única de los dos modelos y catálogo de equipos.

Los modelos se usan tal como están en el repositorio: solo se llama a `cargar` y se lee el
estado de sus motores (Elo, última fecha...). Aquí no se entrena ni se modifica nada.
"""

from __future__ import annotations

import logging
import sys
import time
import unicodedata
from dataclasses import dataclass
from datetime import date
from typing import Any

import pandas as pd

from . import catalogo
from .ajustes import Ajustes

log = logging.getLogger("fuchibol")

# Una selección se considera activa si jugó en los últimos 4 años de datos (un ciclo mundialista);
# un club, si jugó en los últimos ~13 meses de datos de su liga.
ACTIVA_SELECCION = pd.Timedelta(days=4 * 365)
ACTIVO_CLUB = pd.Timedelta(days=400)


def normalizar(texto: str) -> str:
    """Minúsculas y sin tildes, para buscar sin importar la escritura."""
    t = unicodedata.normalize("NFKD", texto.casefold())
    return "".join(c for c in t if not unicodedata.combining(c))


@dataclass(frozen=True)
class FichaEquipo:
    id: str
    tipo: str  # "seleccion" | "club"
    nombre: str
    nombre_modelo: str
    pais: str
    bandera: str | None
    confederacion: str | None
    liga: str | None
    liga_nombre: str | None
    elo: float
    ultimo_partido: date | None
    activo: bool
    fifa: bool | None
    clave_busqueda: str


def _fecha(valor: Any) -> date | None:
    if valor is None or (isinstance(valor, float) and pd.isna(valor)):
        return None
    return pd.Timestamp(valor).date()


class RegistroModelos:
    """Contiene el `Predictor` de selecciones y el `Sistema` de clubes ya cargados."""

    def __init__(self, ajustes: Ajustes):
        self.ajustes = ajustes
        self.elite: Any = None
        self.clubes: Any = None
        self.ligas: dict[str, tuple] = {}
        self.importancia: Any = None
        self.segundos_carga: dict[str, float] = {}
        self.equipos: list[FichaEquipo] = []
        self._por_id: dict[tuple[str, str], FichaEquipo] = {}
        self.historial: dict[str, Any] = {}

    # ------------------------------------------------------------------ carga
    def cargar(self) -> RegistroModelos:
        for d in (self.ajustes.dir_elite, self.ajustes.dir_clubes):
            if not d.is_dir():
                raise FileNotFoundError(f"No se encontró la carpeta del modelo: {d}")
            if str(d) not in sys.path:
                sys.path.insert(0, str(d))

        from clubes.data import LIGAS  # noqa: PLC0415  (rutas añadidas justo arriba)
        from clubes.sistema import Sistema  # noqa: PLC0415
        from futbol.data import importancia  # noqa: PLC0415
        from futbol.sistema import Predictor  # noqa: PLC0415

        t = time.perf_counter()
        self.elite = Predictor.cargar(str(self.ajustes.dir_elite / "modelos" / "predictor.joblib"))
        self.segundos_carga["selecciones"] = round(time.perf_counter() - t, 2)

        t = time.perf_counter()
        self.clubes = Sistema.cargar(str(self.ajustes.dir_clubes / "modelos" / "clubes.joblib"))
        self.segundos_carga["clubes"] = round(time.perf_counter() - t, 2)

        from .prediccion import instalar_captura  # noqa: PLC0415

        instalar_captura()
        self.ligas = dict(LIGAS)
        self.importancia = importancia
        self._construir_catalogo()
        self._cargar_historial()
        log.info("Modelos cargados en %s s", self.segundos_carga)
        return self

    def _construir_catalogo(self) -> None:
        equipos: list[FichaEquipo] = []

        motor = self.elite.motor
        fin = pd.Timestamp(motor.ultima_fecha)
        for nombre, e in motor.eq.items():
            if e.n <= 0:
                continue
            info = catalogo.seleccion(nombre)
            ultimo = pd.Timestamp(e.last) if e.last is not None else None
            equipos.append(
                FichaEquipo(
                    id=nombre,
                    tipo="seleccion",
                    nombre=info.nombre_es,
                    nombre_modelo=nombre,
                    pais=info.nombre_es,
                    bandera=info.bandera,
                    confederacion=motor.conf.get(nombre),
                    liga=None,
                    liga_nombre=None,
                    elo=round(float(e.elo), 1),
                    ultimo_partido=_fecha(ultimo),
                    activo=ultimo is not None and ultimo >= fin - ACTIVA_SELECCION,
                    fifa=info.fifa,
                    clave_busqueda=normalizar(f"{info.nombre_es} {nombre}"),
                )
            )

        mc = self.clubes.motor
        fin_liga = self.clubes.ultima_por_liga
        for clave, elo in mc.elo.items():
            pais_iso, nombre = clave.split("|", 1)
            liga = mc.div.get(clave, (None, None))[0]
            bandera, pais = catalogo.PAISES_CLUBES.get(pais_iso, (None, pais_iso))
            ultimo = mc.last.get(clave)
            fin = fin_liga.get(liga, self.clubes.ultima_fecha)
            equipos.append(
                FichaEquipo(
                    id=clave,
                    tipo="club",
                    nombre=nombre,
                    nombre_modelo=nombre,
                    pais=pais,
                    bandera=bandera,
                    confederacion=None,
                    liga=liga,
                    liga_nombre=self.ligas[liga][2] if liga in self.ligas else None,
                    elo=round(float(elo), 1),
                    ultimo_partido=_fecha(ultimo),
                    activo=ultimo is not None and pd.Timestamp(ultimo) >= fin - ACTIVO_CLUB,
                    fifa=None,
                    clave_busqueda=normalizar(f"{nombre} {pais}"),
                )
            )

        equipos.sort(key=lambda f: (f.tipo, -f.elo))
        self.equipos = equipos
        self._por_id = {(f.tipo, f.id): f for f in equipos}

    def _cargar_historial(self) -> None:
        from .historial import Historial  # noqa: PLC0415

        hasta = {"seleccion": self.datos_hasta()["selecciones"], "club": self.datos_hasta()["clubes"]}
        for tipo in ("seleccion", "club"):
            try:
                h = Historial.cargar(tipo)
            except FileNotFoundError as e:
                log.warning("%s", e)
                continue
            if h.datos_hasta != str(hasta[tipo]):
                log.warning(
                    "El historial de %s llega hasta %s y el modelo hasta %s: vuelve a precalcularlo.",
                    tipo,
                    h.datos_hasta,
                    hasta[tipo],
                )
            self.historial[tipo] = h

    # ------------------------------------------------------------- consultas
    @property
    def cargado(self) -> bool:
        return self.elite is not None and self.clubes is not None

    def equipo(self, tipo: str, id_: str) -> FichaEquipo | None:
        return self._por_id.get((tipo, id_))

    def buscar(
        self,
        tipo: str | None = None,
        liga: str | None = None,
        q: str | None = None,
        solo_activos: bool = True,
        pais: str | None = None,
    ) -> list[FichaEquipo]:
        """Filtra el catálogo. Con `q`, primero los que empiezan por el texto y luego por Elo."""
        res = [
            f
            for f in self.equipos
            if (tipo is None or f.tipo == tipo)
            and (liga is None or f.liga == liga)
            and (not solo_activos or f.activo)
            and (pais is None or f.id.startswith(f"{pais}|"))
        ]
        if q:
            nq = normalizar(q.strip())
            res = [f for f in res if nq in f.clave_busqueda]
            res.sort(
                key=lambda f: (
                    not (normalizar(f.nombre).startswith(nq) or normalizar(f.nombre_modelo).startswith(nq)),
                    -f.elo,
                )
            )
        return res

    def datos_hasta(self) -> dict[str, date]:
        return {
            "selecciones": pd.Timestamp(self.elite.motor.ultima_fecha).date(),
            "clubes": pd.Timestamp(self.clubes.ultima_fecha).date(),
        }
