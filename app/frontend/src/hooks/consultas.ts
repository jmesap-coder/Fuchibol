import { keepPreviousData, useQuery } from '@tanstack/react-query'

import { api } from '@/lib/api'
import type { SolicitudPrediccion, TipoEquipo } from '@/lib/tipos'

const HORA = 60 * 60 * 1000

export const useSalud = () => useQuery({ queryKey: ['salud'], queryFn: api.salud, staleTime: 5 * 60 * 1000 })

export const useLigas = () => useQuery({ queryKey: ['ligas'], queryFn: api.ligas, staleTime: HORA })

export const useTorneos = () => useQuery({ queryKey: ['torneos'], queryFn: api.torneos, staleTime: HORA })

export function useBuscarEquipos(tipo: TipoEquipo, q: string, pais?: string, habilitado = true) {
  return useQuery({
    queryKey: ['equipos', tipo, q, pais],
    queryFn: () => api.equipos({ tipo, q: q || undefined, pais, limite: q ? 30 : 40 }),
    staleTime: HORA,
    placeholderData: keepPreviousData,
    enabled: habilitado,
  })
}

export function useEquiposLiga(liga: string | undefined) {
  return useQuery({
    queryKey: ['equipos-liga', liga],
    queryFn: () => api.equipos({ tipo: 'club', liga, limite: 200 }),
    staleTime: HORA,
    enabled: Boolean(liga),
  })
}

export function usePrediccion(s: SolicitudPrediccion | null) {
  return useQuery({
    queryKey: ['prediccion', s],
    queryFn: () => api.predecir(s as SolicitudPrediccion),
    enabled: s !== null,
    staleTime: HORA,
    retry: (n, e) => n < 1 && !('estado' in e && [404, 422].includes((e as { estado: number }).estado)),
  })
}

export function useHistorial(id: string | undefined, tipo?: TipoEquipo, anios = 10) {
  return useQuery({
    queryKey: ['historial', id, tipo, anios],
    queryFn: () => api.historial(id as string, { tipo, limite: 20, anios }),
    enabled: Boolean(id),
    staleTime: HORA,
    placeholderData: keepPreviousData,
  })
}

export function useCaraACara(local: string | undefined, visitante: string | undefined, tipo?: TipoEquipo) {
  return useQuery({
    queryKey: ['h2h', local, visitante, tipo],
    queryFn: () => api.h2h({ local: local as string, visitante: visitante as string, tipo }),
    enabled: Boolean(local && visitante && local !== visitante),
    staleTime: HORA,
  })
}
