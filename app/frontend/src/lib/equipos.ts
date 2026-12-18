import type { Equipo } from './tipos'

/** Segunda línea descriptiva de un equipo: liga y país (clubes) o confederación (selecciones). */
export function subtitulo(e: Equipo): string {
  if (e.tipo === 'club') return [e.liga_nombre, e.pais].filter(Boolean).join(' · ')
  return e.confederacion ?? (e.fifa ? 'FIFA' : 'Fuera de la FIFA')
}
