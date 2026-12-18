const pct0 = new Intl.NumberFormat('es-ES', { style: 'percent', maximumFractionDigits: 0 })
const pct1 = new Intl.NumberFormat('es-ES', { style: 'percent', minimumFractionDigits: 1, maximumFractionDigits: 1 })
const dec1 = new Intl.NumberFormat('es-ES', { minimumFractionDigits: 1, maximumFractionDigits: 1 })
const dec2 = new Intl.NumberFormat('es-ES', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const ent = new Intl.NumberFormat('es-ES', { maximumFractionDigits: 0 })
const fechaLarga = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' })
const fechaCorta = new Intl.DateTimeFormat('es-ES', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
})
const mesAnio = new Intl.DateTimeFormat('es-ES', { month: 'short', year: 'numeric', timeZone: 'UTC' })

export const formato = {
  pct: (x: number) => pct0.format(x),
  pct1: (x: number) => pct1.format(x),
  dec1: (x: number) => dec1.format(x),
  dec2: (x: number) => dec2.format(x),
  entero: (x: number) => ent.format(x),
  fecha: (iso: string) => fechaLarga.format(new Date(`${iso}T00:00:00Z`)),
  fechaCorta: (iso: string) => fechaCorta.format(new Date(`${iso}T00:00:00Z`)),
  mesAnio: (iso: string) => mesAnio.format(new Date(`${iso}T00:00:00Z`)),
}

export const TEXTO_RESULTADO = { G: 'Ganó', E: 'Empató', P: 'Perdió' } as const

/** Sustituye las fechas ISO (2026-08-31) de un texto por fechas legibles en español. */
export const fechasLegibles = (texto: string) => texto.replace(/\b(\d{4}-\d{2}-\d{2})\b/g, (iso) => formato.fecha(iso))
