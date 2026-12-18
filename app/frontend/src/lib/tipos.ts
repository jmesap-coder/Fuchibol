// Tipos de la API de FUCHIBOL (espejo de app/backend/fuchibol_api/esquemas.py)

export type TipoEquipo = 'seleccion' | 'club'
export type Sede = 'local' | 'neutral' | 'visitante'
export type Lado = 'local' | 'empate' | 'visitante'
export type Resultado = 'G' | 'E' | 'P'

export interface Equipo {
  id: string
  tipo: TipoEquipo
  nombre: string
  nombre_modelo: string
  pais: string
  bandera: string | null
  confederacion: string | null
  liga: string | null
  liga_nombre: string | null
  elo: number
  ultimo_partido: string | null
  activo: boolean
  fifa: boolean | null
}

export interface RespuestaEquipos {
  total: number
  equipos: Equipo[]
}

export interface Liga {
  codigo: string
  nombre: string
  pais: string
  bandera: string | null
  nivel: number
  region: string
  region_nombre: string
  n_equipos: number
  datos_hasta: string
}

export interface Torneo {
  codigo: string
  nombre: string
  importancia: number
  nivel: string
}

export interface EstadoModelo {
  cargado: boolean
  datos_hasta: string | null
  n_equipos: number
  segundos_carga: number | null
}

export interface Salud {
  estado: 'ok' | 'cargando'
  version: string
  modelos: Record<'selecciones' | 'clubes', EstadoModelo>
}

export interface SolicitudPrediccion {
  tipo: TipoEquipo
  local: string
  visitante: string
  sede?: Sede | null
  torneo?: string
  liga?: string | null
  fecha?: string | null
  cuotas?: [number, number, number] | null
}

export interface Par {
  local: number
  visitante: number
}

export interface Probabilidades extends Par {
  empate: number
}

export interface Marcador {
  marcador: string
  local: number
  visitante: number
  probabilidad: number
}

export interface Factor {
  clave: string
  titulo: string
  texto: string
  favorece: 'local' | 'visitante' | 'ninguno'
  intensidad: number
}

export interface Confianza {
  nivel: 'alta' | 'media' | 'baja'
  puntuacion: number
  margen: number
  descripcion: string
}

export interface Prediccion {
  tipo: TipoEquipo
  local: Equipo
  visitante: Equipo
  sede: Sede
  contexto: string
  probabilidades: Probabilidades
  resultado_mas_probable: Lado
  resumen: string
  goles_esperados: Par
  matriz_marcadores: number[][]
  prob_fuera_matriz: number
  top_marcadores: Marcador[]
  alerta_empate: boolean
  umbral_empate: number
  confianza: Confianza
  factores: Factor[]
  elo: Par
  p_modelo_sin_cuotas: Probabilidades | null
  avisos: string[]
  datos_hasta: string
}

export interface EquipoBreve {
  id: string
  nombre: string
  bandera: string | null
}

export interface Partido {
  fecha: string
  rival: EquipoBreve
  condicion: 'local' | 'visitante' | 'neutral'
  goles_favor: number
  goles_contra: number
  resultado: Resultado
  competicion: string
  elo_antes: number
  elo_rival_antes: number
}

export interface ResumenPartidos {
  partidos: number
  ganados: number
  empatados: number
  perdidos: number
  goles_favor: number
  goles_contra: number
}

export interface PuntoElo {
  fecha: string
  elo: number
}

export interface HistorialEquipo {
  equipo: Equipo
  elo_actual: number
  mejor_elo: PuntoElo | null
  forma: Resultado[]
  resumen: ResumenPartidos
  partidos: Partido[]
  serie_elo: PuntoElo[]
  total_partidos: number
}

export interface Comparacion {
  clave: string
  metrica: string
  local: number
  visitante: number
  mejor: 'local' | 'visitante' | 'igual'
  formato: 'entero' | 'decimal' | 'porcentaje'
}

export interface CaraACara {
  local: Equipo
  visitante: Equipo
  resumen: {
    partidos: number
    ganados_local: number
    empates: number
    ganados_visitante: number
    goles_local: number
    goles_visitante: number
  }
  partidos: Partido[]
  comparacion: Comparacion[]
  forma_local: Resultado[]
  forma_visitante: Resultado[]
  serie_elo_local: PuntoElo[]
  serie_elo_visitante: PuntoElo[]
}
