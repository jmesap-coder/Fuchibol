"""Esquemas Pydantic de las respuestas de la API."""

from __future__ import annotations

from datetime import date
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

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


# ------------------------------------------------------------------------------ predicción
Sede = Literal["local", "neutral", "visitante"]
Lado = Literal["local", "empate", "visitante"]


class SolicitudPrediccion(BaseModel):
    model_config = ConfigDict(
        json_schema_extra={
            "examples": [
                {
                    "tipo": "seleccion",
                    "local": "Colombia",
                    "visitante": "Brazil",
                    "sede": "local",
                    "torneo": "FIFA World Cup qualification",
                },
                {"tipo": "club", "local": "ENG|Arsenal", "visitante": "ENG|Chelsea"},
            ]
        }
    )

    tipo: TipoEquipo
    local: str = Field(min_length=1, max_length=80, description="id del equipo local (ver /equipos)")
    visitante: str = Field(min_length=1, max_length=80)
    sede: Sede | None = Field(
        default=None,
        description="Solo selecciones: quién juega en casa (por defecto, neutral).",
    )
    torneo: str = Field(
        default="FIFA World Cup", max_length=80, description="Solo selecciones (ver /torneos)"
    )
    liga: str | None = Field(default=None, description="Solo clubes; por defecto, la liga actual del local")
    fecha: date | None = Field(
        default=None, description="Fecha del partido; por defecto, tras el último dato"
    )
    cuotas: tuple[float, float, float] | None = Field(
        default=None, description="Solo clubes: cuotas decimales (local, empate, visitante)"
    )

    @field_validator("cuotas")
    @classmethod
    def _cuotas_validas(cls, v):
        if v is not None and any(c <= 1.0 or c > 1000 for c in v):
            raise ValueError("Las cuotas deben ser decimales mayores que 1.")
        return v

    @model_validator(mode="after")
    def _coherencia(self):
        if self.local == self.visitante:
            raise ValueError("El local y el visitante deben ser equipos distintos.")
        if self.tipo == "club" and self.sede not in (None, "local"):
            raise ValueError("En clubes el local siempre juega en su estadio.")
        if self.tipo == "seleccion" and self.cuotas is not None:
            raise ValueError("Las cuotas solo se usan en el modelo de clubes.")
        return self


class Probabilidades(BaseModel):
    local: float
    empate: float
    visitante: float


class Par(BaseModel):
    """Un valor para cada equipo."""

    local: float
    visitante: float


class Marcador(BaseModel):
    marcador: str
    local: int
    visitante: int
    probabilidad: float


class Confianza(BaseModel):
    nivel: Literal["alta", "media", "baja"]
    puntuacion: float = Field(description="1 - entropía/log(3): 0 = totalmente abierto, 1 = seguro")
    margen: float = Field(description="Diferencia entre la opción más probable y la segunda")
    descripcion: str


class Factor(BaseModel):
    clave: str
    titulo: str
    texto: str
    favorece: Literal["local", "visitante", "ninguno"]
    intensidad: float = Field(ge=0, le=1)


class Prediccion(BaseModel):
    tipo: TipoEquipo
    local: Equipo
    visitante: Equipo
    sede: Sede
    contexto: str = Field(description="Torneo (selecciones) o liga (clubes)")
    probabilidades: Probabilidades
    resultado_mas_probable: Lado
    resumen: str
    goles_esperados: Par
    matriz_marcadores: list[list[float]] = Field(
        description="6×6: fila = goles del local (0-5), columna = goles del visitante (0-5)"
    )
    prob_fuera_matriz: float = Field(description="Probabilidad de marcadores con 6 goles o más de un equipo")
    top_marcadores: list[Marcador]
    alerta_empate: bool
    umbral_empate: float
    confianza: Confianza
    factores: list[Factor]
    elo: Par
    p_modelo_sin_cuotas: Probabilidades | None = None
    avisos: list[str]
    datos_hasta: date


# ------------------------------------------------------------------------------- historial
Resultado = Literal["G", "E", "P"]


class EquipoBreve(BaseModel):
    id: str
    nombre: str
    bandera: str | None


class Partido(BaseModel):
    fecha: date
    rival: EquipoBreve
    condicion: Literal["local", "visitante", "neutral"]
    goles_favor: int
    goles_contra: int
    resultado: Resultado = Field(description="G = ganó, E = empató, P = perdió")
    competicion: str
    elo_antes: float
    elo_rival_antes: float


class Resumen(BaseModel):
    partidos: int
    ganados: int
    empatados: int
    perdidos: int
    goles_favor: int
    goles_contra: int


class PuntoElo(BaseModel):
    fecha: date
    elo: float


class HistorialEquipo(BaseModel):
    equipo: Equipo
    elo_actual: float
    mejor_elo: PuntoElo | None
    forma: list[Resultado] = Field(description="Últimos 5 resultados, del más reciente al más antiguo")
    resumen: Resumen = Field(description="Sobre los partidos devueltos")
    partidos: list[Partido]
    serie_elo: list[PuntoElo]
    total_partidos: int


class Comparacion(BaseModel):
    clave: str
    metrica: str
    local: float
    visitante: float
    mejor: Literal["local", "visitante", "igual"]
    formato: Literal["entero", "decimal", "porcentaje"]


class ResumenH2H(BaseModel):
    partidos: int
    ganados_local: int
    empates: int
    ganados_visitante: int
    goles_local: int
    goles_visitante: int


class CaraACara(BaseModel):
    local: Equipo
    visitante: Equipo
    resumen: ResumenH2H
    partidos: list[Partido] = Field(description="Desde el punto de vista del local")
    comparacion: list[Comparacion]
    forma_local: list[Resultado]
    forma_visitante: list[Resultado]
    serie_elo_local: list[PuntoElo]
    serie_elo_visitante: list[PuntoElo]
