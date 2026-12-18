"""POST /predecir."""

from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException

from .. import catalogo
from ..dependencias import registro
from ..esquemas import Equipo, Prediccion, SolicitudPrediccion
from ..modelos import RegistroModelos
from ..prediccion import CacheLRU, ErrorPrediccion, confianza, predecir_club, predecir_seleccion, resumen

router = APIRouter()
Registro = Annotated[RegistroModelos, Depends(registro)]
cache = CacheLRU(maximo=512)
_TORNEOS = {c for c, _ in catalogo.TORNEOS}
_LADOS = ("local", "empate", "visitante")


def _equipo(reg: RegistroModelos, tipo: str, id_: str):
    f = reg.equipo(tipo, id_)
    if f is None:
        texto = id_.rsplit("|", maxsplit=1)[-1][:6]
        sugerencias = [x.id for x in reg.buscar(tipo=tipo, q=texto, solo_activos=False)[:3]]
        extra = f" ¿Quisiste decir: {', '.join(sugerencias)}?" if sugerencias else ""
        raise HTTPException(404, f"No se encontró el equipo '{id_}'.{extra}")
    return f


def calcular(reg: RegistroModelos, sol: SolicitudPrediccion) -> Prediccion:
    local = _equipo(reg, sol.tipo, sol.local)
    visitante = _equipo(reg, sol.tipo, sol.visitante)
    fecha = sol.fecha.isoformat() if sol.fecha else None
    try:
        if sol.tipo == "seleccion":
            if sol.torneo not in _TORNEOS:
                raise ErrorPrediccion(f"Torneo desconocido: '{sol.torneo}'. Consulta /torneos.")
            r = predecir_seleccion(reg, local, visitante, sol.sede or "neutral", sol.torneo, fecha)
        else:
            pais_l, pais_v = sol.local.split("|", 1)[0], sol.visitante.split("|", 1)[0]
            if pais_l != pais_v:
                raise ErrorPrediccion(
                    "Los dos clubes deben ser del mismo país: el modelo predice partidos de liga."
                )
            liga = sol.liga or local.liga
            if liga not in reg.ligas:
                raise ErrorPrediccion(f"Liga desconocida: '{liga}'. Consulta /ligas.")
            if reg.ligas[liga][0] != pais_l:
                raise ErrorPrediccion(f"La liga {liga} no es del país de estos clubes.")
            r = predecir_club(reg, local, visitante, liga, fecha, sol.cuotas)
    except ErrorPrediccion as e:
        raise HTTPException(e.estado, str(e)) from e

    p = r.pop("_p")
    poca_historia = r.pop("_poca_historia")
    lado = _LADOS[max(range(3), key=lambda i: p[i])]
    return Prediccion(
        tipo=sol.tipo,
        local=Equipo.model_validate(local),
        visitante=Equipo.model_validate(visitante),
        resultado_mas_probable=lado,
        resumen=resumen(local.nombre, visitante.nombre, p, r["alerta_empate"]),
        confianza=confianza(p, poca_historia),
        **r,
    )


@router.post("/predecir", response_model=Prediccion, summary="Predicción de un partido")
def predecir(sol: SolicitudPrediccion, reg: Registro) -> Prediccion:
    return cache.obtener(sol.model_dump_json(), lambda: calcular(reg, sol))
