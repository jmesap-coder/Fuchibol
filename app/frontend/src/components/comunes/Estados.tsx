import { AlertTriangle, RefreshCw, SearchX } from 'lucide-react'
import type { ReactNode } from 'react'

import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'

export function EstadoError({
  titulo = 'Algo salió mal',
  error,
  reintentar,
  className,
  encabezado: Titulo = 'p',
}: {
  titulo?: string
  error?: unknown
  reintentar?: () => void
  className?: string
  /** Úsalo como título de la página cuando el estado ocupa la pantalla entera. */
  encabezado?: 'h1' | 'h2' | 'p'
}) {
  const mensaje = error instanceof Error ? error.message : 'Error inesperado.'
  return (
    <div
      role="alert"
      className={cn(
        'flex flex-col items-center gap-3 rounded-2xl border border-destructive/30 bg-destructive/5 px-6 py-10 text-center',
        className,
      )}
    >
      <span className="grid size-11 place-items-center rounded-full bg-destructive/10 text-destructive">
        <AlertTriangle aria-hidden className="size-5" />
      </span>
      <div className="space-y-1">
        <Titulo className="font-semibold">{titulo}</Titulo>
        <p className="max-w-md text-sm text-muted-foreground">{mensaje}</p>
      </div>
      {reintentar && (
        <Button variant="outline" size="sm" onClick={reintentar}>
          <RefreshCw aria-hidden /> Reintentar
        </Button>
      )}
    </div>
  )
}

export function EstadoVacio({
  titulo,
  descripcion,
  icono,
  accion,
  className,
  encabezado: Titulo = 'p',
}: {
  titulo: string
  descripcion?: string
  icono?: ReactNode
  accion?: ReactNode
  className?: string
  /** Úsalo como título de la página cuando el estado ocupa la pantalla entera. */
  encabezado?: 'h1' | 'h2' | 'p'
}) {
  return (
    <div
      className={cn(
        'flex flex-col items-center gap-3 rounded-2xl border border-dashed px-6 py-10 text-center',
        className,
      )}
    >
      <span className="grid size-11 place-items-center rounded-full bg-muted text-muted-foreground">
        {icono ?? <SearchX aria-hidden className="size-5" />}
      </span>
      <div className="space-y-1">
        <Titulo className="font-semibold">{titulo}</Titulo>
        {descripcion && <p className="max-w-md text-sm text-muted-foreground">{descripcion}</p>}
      </div>
      {accion}
    </div>
  )
}
