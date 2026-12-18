import { cn } from '@/lib/utils'

interface Props {
  nombre: string
  bandera: string | null
  tipo?: 'seleccion' | 'club'
  /** Tamaño en px */
  tamano?: number
  className?: string
}

function iniciales(nombre: string): string {
  const palabras = nombre
    .replace(/[^\p{L}\p{N} ]/gu, ' ')
    .split(/\s+/)
    .filter((p) => p.length > 1 && !['FC', 'CF', 'AC', 'SC', 'de', 'del', 'la', 'RJ', 'SP'].includes(p))
  if (palabras.length === 0) return nombre.slice(0, 2).toUpperCase()
  if (palabras.length === 1) return palabras[0].slice(0, 3).toUpperCase()
  return (palabras[0][0] + palabras[1][0]).toUpperCase()
}

function tono(nombre: string): number {
  let h = 0
  for (const c of nombre) h = (h * 31 + c.charCodeAt(0)) % 360
  return h
}

/**
 * Bandera (selecciones) o escudo genérico con iniciales y bandera del país (clubes).
 * Es decorativa: el nombre del equipo siempre aparece al lado.
 */
export function Insignia({ nombre, bandera, tipo = 'seleccion', tamano = 32, className }: Props) {
  if (tipo === 'seleccion') {
    return bandera ? (
      <span
        aria-hidden
        className={cn('fi fis redonda shrink-0 shadow-sm ring-1 ring-foreground/10', `fi-${bandera}`, className)}
        style={{ fontSize: tamano }}
      />
    ) : (
      <span
        aria-hidden
        className={cn(
          'inline-flex shrink-0 items-center justify-center rounded-full bg-muted text-[0.4em] font-semibold text-muted-foreground ring-1 ring-foreground/10',
          className,
        )}
        style={{ width: tamano, height: tamano, fontSize: tamano }}
      >
        <span style={{ fontSize: tamano * 0.36 }}>{iniciales(nombre)}</span>
      </span>
    )
  }
  const h = tono(nombre)
  return (
    <span
      aria-hidden
      className={cn('relative inline-flex shrink-0', className)}
      style={{ width: tamano, height: tamano }}
    >
      <span
        className="inline-flex size-full items-center justify-center rounded-[30%] font-bold tracking-tight text-white shadow-sm ring-1 ring-black/10"
        style={{
          background: `linear-gradient(145deg, oklch(0.62 0.16 ${h}), oklch(0.42 0.13 ${(h + 40) % 360}))`,
          fontSize: tamano * 0.34,
        }}
      >
        {iniciales(nombre)}
      </span>
      {bandera && tamano >= 30 && (
        <span
          className={cn('fi fis redonda absolute -right-1 -bottom-1 ring-2 ring-background', `fi-${bandera}`)}
          style={{ fontSize: Math.max(10, tamano * 0.42) }}
        />
      )}
    </span>
  )
}
