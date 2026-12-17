"""GET /historial/{equipo} y GET /h2h."""

from __future__ import annotations

from datetime import date, timedelta
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Query

from ..dependencias import registro
from ..esquemas import CaraACara, Comparacion, Equipo, HistorialEquipo, TipoEquipo
from ..historial import Historial, puntos_por_partido, resumen
from ..modelos import FichaEquipo, RegistroModelos

router = APIRouter()
Registro = Annotated[RegistroModelos, Depends(registro)]


def _tipo_de(id_: str, tipo: str | None) -> str:
    return tipo or ("club" if "|" in id_ else "seleccion")


def _ficha(reg: RegistroModelos, tipo: str, id_: str) -> FichaEquipo:
    f = reg.equipo(tipo, id_)
    if f is None:
        raise HTTPException(404, f"No se encontró el equipo '{id_}'.")
    return f


def _historial(reg: RegistroModelos, tipo: str) -> Historial:
    h = reg.historial.get(tipo)
    if h is None:
        raise HTTPException(503, "El historial no está disponible: falta precalcularlo.")
    return h


def _enriquecer(reg: RegistroModelos, tipo: str, partidos: list[dict]) -> list[dict]:
    for p in partidos:
        f = reg.equipo(tipo, p["rival"])
        p["rival"] = {
            "id": p["rival"],
            "nombre": f.nombre if f else p["rival"].split("|")[-1],
            "bandera": f.bandera if f else None,
        }
        if tipo == "club" and p["competicion"] in reg.ligas:
            p["competicion"] = reg.ligas[p["competicion"]][2]
    return partidos


def _desde(anios: int | None, hasta: str | None) -> str | None:
    if not anios or not hasta:
        return None
    return (date.fromisoformat(hasta) - timedelta(days=int(anios * 365.25))).isoformat()


@router.get(
    "/historial/{equipo}", response_model=HistorialEquipo, summary="Últimos partidos y evolución del Elo"
)
def historial(
    reg: Registro,
    equipo: str,
    tipo: Annotated[TipoEquipo | None, Query(description="Se deduce del id si no se indica")] = None,
    limite: Annotated[int, Query(ge=1, le=200)] = 20,
    anios: Annotated[
        int | None, Query(ge=1, le=160, description="Años de la serie de Elo (todo si se omite)")
    ] = 10,
) -> HistorialEquipo:
    tipo = _tipo_de(equipo, tipo)
    f = _ficha(reg, tipo, equipo)
    h = _historial(reg, tipo)
    partidos = _enriquecer(reg, tipo, h.partidos(equipo, limite))
    return HistorialEquipo(
        equipo=Equipo.model_validate(f),
        elo_actual=f.elo,
        mejor_elo=h.mejor_elo(equipo),
        forma=[p["resultado"] for p in partidos[:5]],
        resumen=resumen(partidos),
        partidos=partidos,
        serie_elo=h.serie_elo(equipo, f.elo, _desde(anios, h.datos_hasta)),
        total_partidos=len(h.filas(equipo)),
    )


def _comparar(clave, metrica, a, b, formato, mayor_es_mejor=True) -> Comparacion:
    if abs(a - b) < 1e-9:
        mejor = "igual"
    else:
        mejor = "local" if (a > b) == mayor_es_mejor else "visitante"
    return Comparacion(clave=clave, metrica=metrica, local=a, visitante=b, mejor=mejor, formato=formato)


@router.get("/h2h", response_model=CaraACara, summary="Comparación e historial directo de dos equipos")
def h2h(
    reg: Registro,
    local: str,
    visitante: str,
    tipo: Annotated[TipoEquipo | None, Query()] = None,
    limite: Annotated[int, Query(ge=1, le=100)] = 20,
) -> CaraACara:
    tipo = _tipo_de(local, tipo)
    if local == visitante:
        raise HTTPException(422, "Elige dos equipos distintos.")
    fl, fv = _ficha(reg, tipo, local), _ficha(reg, tipo, visitante)
    h = _historial(reg, tipo)
    directos = _enriquecer(reg, tipo, h.entre(local, visitante, limite))
    todos = h.entre(local, visitante)
    ult_l = h.partidos(local, 10)
    ult_v = h.partidos(visitante, 10)
    rl, rv = resumen(ult_l), resumen(ult_v)
    n_l, n_v = max(rl["partidos"], 1), max(rv["partidos"], 1)
    mejor_l, mejor_v = h.mejor_elo(local), h.mejor_elo(visitante)
    comparacion = [
        _comparar("elo", "Elo actual", fl.elo, fv.elo, "entero"),
        _comparar(
            "mejor_elo",
            "Mejor Elo histórico",
            mejor_l["elo"] if mejor_l else 0.0,
            mejor_v["elo"] if mejor_v else 0.0,
            "entero",
        ),
        _comparar(
            "ppp",
            "Puntos por partido (últimos 10)",
            puntos_por_partido(ult_l),
            puntos_por_partido(ult_v),
            "decimal",
        ),
        _comparar(
            "victorias", "Victorias (últimos 10)", rl["ganados"] / n_l, rv["ganados"] / n_v, "porcentaje"
        ),
        _comparar(
            "gf",
            "Goles a favor por partido (últimos 10)",
            round(rl["goles_favor"] / n_l, 2),
            round(rv["goles_favor"] / n_v, 2),
            "decimal",
        ),
        _comparar(
            "gc",
            "Goles en contra por partido (últimos 10)",
            round(rl["goles_contra"] / n_l, 2),
            round(rv["goles_contra"] / n_v, 2),
            "decimal",
            mayor_es_mejor=False,
        ),
    ]
    desde = _desde(10, h.datos_hasta)
    return CaraACara(
        local=Equipo.model_validate(fl),
        visitante=Equipo.model_validate(fv),
        resumen={
            "partidos": len(todos),
            "ganados_local": sum(p["resultado"] == "G" for p in todos),
            "empates": sum(p["resultado"] == "E" for p in todos),
            "ganados_visitante": sum(p["resultado"] == "P" for p in todos),
            "goles_local": sum(p["goles_favor"] for p in todos),
            "goles_visitante": sum(p["goles_contra"] for p in todos),
        },
        partidos=directos,
        comparacion=comparacion,
        forma_local=[p["resultado"] for p in ult_l[:5]],
        forma_visitante=[p["resultado"] for p in ult_v[:5]],
        serie_elo_local=h.serie_elo(local, fl.elo, desde),
        serie_elo_visitante=h.serie_elo(visitante, fv.elo, desde),
    )
