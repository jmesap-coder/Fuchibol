"""Endpoints de catálogo: /salud, /equipos, /ligas y /torneos."""

from __future__ import annotations

from collections import Counter
from typing import Annotated

from fastapi import APIRouter, Depends, Query, Request

from .. import catalogo
from ..ajustes import VERSION
from ..dependencias import registro
from ..esquemas import Equipo, EstadoModelo, Liga, RespuestaEquipos, Salud, TipoEquipo, Torneo
from ..modelos import RegistroModelos

router = APIRouter()
Registro = Annotated[RegistroModelos, Depends(registro)]


@router.get("/salud", response_model=Salud, summary="Estado de la API y de los modelos")
def salud(request: Request) -> Salud:
    reg: RegistroModelos | None = getattr(request.app.state, "registro", None)
    if reg is None or not reg.cargado:
        vacio = EstadoModelo(cargado=False, datos_hasta=None, n_equipos=0, segundos_carga=None)
        return Salud(estado="cargando", version=VERSION, modelos={"selecciones": vacio, "clubes": vacio})
    hasta = reg.datos_hasta()
    n = Counter(f.tipo for f in reg.equipos)
    return Salud(
        estado="ok",
        version=VERSION,
        modelos={
            "selecciones": EstadoModelo(
                cargado=True,
                datos_hasta=hasta["selecciones"],
                n_equipos=n["seleccion"],
                segundos_carga=reg.segundos_carga.get("selecciones"),
            ),
            "clubes": EstadoModelo(
                cargado=True,
                datos_hasta=hasta["clubes"],
                n_equipos=n["club"],
                segundos_carga=reg.segundos_carga.get("clubes"),
            ),
        },
    )


@router.get("/equipos", response_model=RespuestaEquipos, summary="Selecciones y clubes")
def equipos(
    reg: Registro,
    tipo: Annotated[TipoEquipo | None, Query(description="seleccion o club")] = None,
    liga: Annotated[str | None, Query(description="Código de liga, p. ej. E0 (solo clubes)")] = None,
    q: Annotated[str | None, Query(max_length=60, description="Texto a buscar (sin importar tildes)")] = None,
    solo_activos: Annotated[bool, Query(description="Excluir equipos sin partidos recientes")] = True,
    pais: Annotated[
        str | None,
        Query(max_length=3, description="Solo clubes: código del país (prefijo del id, p. ej. ENG)"),
    ] = None,
    limite: Annotated[int, Query(ge=1, le=2000)] = 50,
) -> RespuestaEquipos:
    res = reg.buscar(tipo=tipo, liga=liga, q=q, solo_activos=solo_activos, pais=pais)
    return RespuestaEquipos(total=len(res), equipos=[Equipo.model_validate(f) for f in res[:limite]])


@router.get("/ligas", response_model=list[Liga], summary="Ligas de clubes disponibles")
def ligas(reg: Registro) -> list[Liga]:
    activos = Counter(f.liga for f in reg.equipos if f.tipo == "club" and f.activo)
    fin = reg.clubes.ultima_por_liga
    res = []
    for codigo, (pais_iso, nivel, nombre, region) in reg.ligas.items():
        bandera, pais = catalogo.PAISES_CLUBES.get(pais_iso, (None, pais_iso))
        res.append(
            Liga(
                codigo=codigo,
                nombre=nombre,
                pais=pais,
                bandera=bandera,
                nivel=nivel,
                region=region,
                region_nombre=catalogo.REGIONES.get(region, region),
                n_equipos=activos[codigo],
                datos_hasta=fin.get(codigo, reg.clubes.ultima_fecha).date(),
            )
        )
    orden_region = list(catalogo.REGIONES)
    res.sort(
        key=lambda l: (orden_region.index(l.region) if l.region in orden_region else 99, l.pais, l.nivel)
    )
    return res


@router.get("/torneos", response_model=list[Torneo], summary="Torneos de selecciones")
def torneos(reg: Registro) -> list[Torneo]:
    res = []
    for codigo, nombre in catalogo.TORNEOS:
        imp = int(reg.importancia(codigo))
        res.append(Torneo(codigo=codigo, nombre=nombre, importancia=imp, nivel=catalogo.NIVELES_TORNEO[imp]))
    return res
