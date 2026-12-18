import type { Sede, SolicitudPrediccion, TipoEquipo } from './tipos'

/** La predicción vive en la URL para que se pueda compartir y recargar. */
export function urlPrediccion(s: SolicitudPrediccion): string {
  const q = new URLSearchParams({ tipo: s.tipo, local: s.local, visitante: s.visitante })
  if (s.tipo === 'seleccion') {
    q.set('sede', s.sede ?? 'neutral')
    if (s.torneo) q.set('torneo', s.torneo)
  } else {
    if (s.liga) q.set('liga', s.liga)
    if (s.cuotas) q.set('cuotas', s.cuotas.join(','))
  }
  return `/prediccion?${q.toString()}`
}

export function leerPrediccion(q: URLSearchParams): SolicitudPrediccion | null {
  const tipo = q.get('tipo') as TipoEquipo | null
  const local = q.get('local')
  const visitante = q.get('visitante')
  if ((tipo !== 'seleccion' && tipo !== 'club') || !local || !visitante) return null
  if (tipo === 'seleccion') {
    const sede = (q.get('sede') ?? 'neutral') as Sede
    return { tipo, local, visitante, sede, torneo: q.get('torneo') ?? 'FIFA World Cup' }
  }
  const cuotas = q.get('cuotas')?.split(',').map(Number)
  return {
    tipo,
    local,
    visitante,
    liga: q.get('liga'),
    cuotas: cuotas?.length === 3 && cuotas.every((c) => c > 1) ? (cuotas as [number, number, number]) : null,
  }
}

export const urlEquipo = (tipo: TipoEquipo, id: string) => `/equipo/${tipo}/${encodeURIComponent(id)}`

export const urlCaraACara = (tipo: TipoEquipo, local: string, visitante: string) =>
  `/cara-a-cara?${new URLSearchParams({ tipo, local, visitante }).toString()}`
