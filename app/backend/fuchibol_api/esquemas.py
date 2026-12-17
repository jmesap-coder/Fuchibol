"""Esquemas Pydantic de las respuestas de la API."""

from __future__ import annotations

from datetime import date
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

TipoEquipo = Literal["seleccion", "club"]


class Equipo(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str = Field(description="Identificador del equipo en el modelo (club: 'PAÍS|Nombre').")
    tipo: TipoEquipo
    nombre: str = Field(description="Nombre para mostrar (en español en el caso de las selecciones).")
    nombre_modelo: str = Field(description="Nombre que usa el modelo (como en los CSV originales).")
    pais: str
    bandera: str | None = Field(description="Código de bandera ISO 3166-1 alfa-2 (o gb-eng, gb-sct...).")
    confederacion: str | None = None
    liga: str | None = Field(default=None, description="Código de la liga actual (solo clubes).")
    liga_nombre: str | None = None
    elo: float
    ultimo_partido: date | None
    activo: bool
    fifa: bool | None = Field(default=None, description="Miembro de la FIFA (solo selecciones).")


class RespuestaEquipos(BaseModel):
    total: int
    equipos: list[Equipo]


class Liga(BaseModel):
    codigo: str
    nombre: str
    pais: str
    bandera: str | None
    nivel: int
    region: str
    region_nombre: str
    n_equipos: int = Field(description="Equipos activos cuya liga actual es esta.")
    datos_hasta: date


class Torneo(BaseModel):
    codigo: str = Field(description="Nombre del torneo tal como lo espera el modelo.")
    nombre: str
    importancia: int = Field(ge=0, le=5)
    nivel: str


class EstadoModelo(BaseModel):
    cargado: bool
    datos_hasta: date | None
    n_equipos: int
    segundos_carga: float | None


class Salud(BaseModel):
    estado: Literal["ok", "cargando"]
    version: str
    modelos: dict[str, EstadoModelo]


class Error(BaseModel):
    detalle: str
