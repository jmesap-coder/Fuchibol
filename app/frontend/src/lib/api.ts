import type {
  CaraACara,
  HistorialEquipo,
  Liga,
  Prediccion,
  RespuestaEquipos,
  Salud,
  SolicitudPrediccion,
  TipoEquipo,
  Torneo,
} from './tipos'

/** En desarrollo, Vite redirige /api al backend; en producción se usa VITE_API_URL. */
export const URL_API = (import.meta.env.VITE_API_URL as string | undefined)?.replace(/\/$/, '') ?? '/api'

export class ErrorApi extends Error {
  readonly estado: number

  constructor(mensaje: string, estado: number) {
    super(mensaje)
    this.name = 'ErrorApi'
    this.estado = estado
  }
}

function mensajeDeError(cuerpo: unknown, estado: number): string {
  if (cuerpo && typeof cuerpo === 'object' && 'detail' in cuerpo) {
    const d = (cuerpo as { detail: unknown }).detail
    if (typeof d === 'string') return d
    if (Array.isArray(d) && d.length) {
      const primero = d[0] as { msg?: string }
      return (primero.msg ?? 'Solicitud no válida.').replace(/^Value error, /, '')
    }
  }
  if (estado === 503) return 'El servidor se está iniciando. Inténtalo de nuevo en unos segundos.'
  return `Error del servidor (${estado}).`
}

async function pedir<T>(ruta: string, init?: RequestInit): Promise<T> {
  let r: Response
  try {
    r = await fetch(`${URL_API}${ruta}`, {
      ...init,
      headers: { 'Content-Type': 'application/json', ...init?.headers },
    })
  } catch {
    throw new ErrorApi('No se pudo conectar con el servidor. Revisa tu conexión.', 0)
  }
  const cuerpo: unknown = await r.json().catch(() => null)
  if (!r.ok) throw new ErrorApi(mensajeDeError(cuerpo, r.status), r.status)
  return cuerpo as T
}

function consulta(params: Record<string, string | number | boolean | null | undefined>): string {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') q.set(k, String(v))
  const s = q.toString()
  return s ? `?${s}` : ''
}

export const api = {
  salud: () => pedir<Salud>('/salud'),
  equipos: (p: {
    tipo?: TipoEquipo
    liga?: string
    pais?: string
    q?: string
    limite?: number
    solo_activos?: boolean
  }) => pedir<RespuestaEquipos>(`/equipos${consulta(p)}`),
  ligas: () => pedir<Liga[]>('/ligas'),
  torneos: () => pedir<Torneo[]>('/torneos'),
  predecir: (s: SolicitudPrediccion) => pedir<Prediccion>('/predecir', { method: 'POST', body: JSON.stringify(s) }),
  historial: (id: string, p: { tipo?: TipoEquipo; limite?: number; anios?: number }) =>
    pedir<HistorialEquipo>(`/historial/${encodeURIComponent(id)}${consulta(p)}`),
  h2h: (p: { local: string; visitante: string; tipo?: TipoEquipo; limite?: number }) =>
    pedir<CaraACara>(`/h2h${consulta(p)}`),
}
