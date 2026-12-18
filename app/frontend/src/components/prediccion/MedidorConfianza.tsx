import { Gauge } from 'lucide-react'

import type { Confianza } from '@/lib/tipos'
import { cn } from '@/lib/utils'

const NIVELES = { baja: 1, media: 2, alta: 3 } as const

export function MedidorConfianza({ confianza }: { confianza: Confianza }) {
  const n = NIVELES[confianza.nivel]
  return (
    <div className="flex items-start gap-3">
      <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-muted">
        <Gauge aria-hidden className="size-5" />
      </span>
      <div className="space-y-1.5">
        <p className="text-sm font-semibold">
          Confianza <span className="capitalize">{confianza.nivel}</span>
        </p>
        <div className="flex gap-1" role="img" aria-label={`Confianza ${confianza.nivel}: ${n} de 3`}>
          {[1, 2, 3].map((i) => (
            <span key={i} className={cn('h-1.5 w-8 rounded-full', i <= n ? 'bg-primary' : 'bg-muted')} />
          ))}
        </div>
        <p className="text-xs text-muted-foreground">{confianza.descripcion}</p>
      </div>
    </div>
  )
}
