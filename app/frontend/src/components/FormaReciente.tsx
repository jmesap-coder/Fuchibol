import { TEXTO_RESULTADO } from '@/lib/formato'
import type { Resultado } from '@/lib/tipos'
import { cn } from '@/lib/utils'

const ESTILO: Record<Resultado, string> = {
  G: 'bg-exito text-black/80',
  E: 'bg-empate text-black/80',
  P: 'bg-destructive text-white',
}

export function FormaReciente({ forma, className }: { forma: Resultado[]; className?: string }) {
  if (!forma.length) return <span className="text-sm text-muted-foreground">Sin partidos</span>
  const texto = forma.map((r) => TEXTO_RESULTADO[r].toLowerCase()).join(', ')
  return (
    <ol
      className={cn('flex gap-1.5', className)}
      aria-label={`Últimos resultados, del más reciente al más antiguo: ${texto}`}
    >
      {forma.map((r, i) => (
        <li
          key={i}
          aria-hidden
          title={TEXTO_RESULTADO[r]}
          className={cn(
            'grid size-6 place-items-center rounded-md text-[11px] font-bold sm:size-7 sm:rounded-lg sm:text-xs',
            ESTILO[r],
          )}
        >
          {r}
        </li>
      ))}
    </ol>
  )
}
