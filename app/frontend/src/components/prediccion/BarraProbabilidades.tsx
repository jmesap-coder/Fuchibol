import { motion } from 'framer-motion'

import { NumeroAnimado } from '@/components/comunes/NumeroAnimado'
import { formato } from '@/lib/formato'
import type { Lado, Probabilidades } from '@/lib/tipos'
import { cn } from '@/lib/utils'

const COLOR: Record<Lado, string> = { local: 'bg-local', empate: 'bg-empate', visitante: 'bg-visitante' }
const TEXTO: Record<Lado, string> = { local: 'text-local', empate: 'text-empate', visitante: 'text-visitante' }

export function BarraProbabilidades({
  p,
  nombres,
  destacado,
  compacta = false,
}: {
  p: Probabilidades
  nombres: { local: string; visitante: string }
  destacado?: Lado
  compacta?: boolean
}) {
  const lados: { lado: Lado; simbolo: string; etiqueta: string; valor: number }[] = [
    { lado: 'local', simbolo: '1', etiqueta: `Gana ${nombres.local}`, valor: p.local },
    { lado: 'empate', simbolo: 'X', etiqueta: 'Empate', valor: p.empate },
    { lado: 'visitante', simbolo: '2', etiqueta: `Gana ${nombres.visitante}`, valor: p.visitante },
  ]
  const descripcion = lados.map((l) => `${l.etiqueta}: ${formato.pct1(l.valor)}`).join(', ')

  return (
    <figure className="space-y-3" aria-label={`Probabilidades. ${descripcion}`}>
      {!compacta && (
        <div className="grid grid-cols-3 gap-2" aria-hidden>
          {lados.map((l) => (
            <div
              key={l.lado}
              className={cn(
                'flex flex-col gap-0.5',
                l.lado === 'empate' && 'items-center text-center',
                l.lado === 'visitante' && 'items-end text-right',
              )}
            >
              <span className="flex items-center gap-1.5 text-xs font-semibold text-muted-foreground">
                <span
                  className={cn('grid size-5 place-items-center rounded-md text-[11px] text-black/80', COLOR[l.lado])}
                >
                  {l.simbolo}
                </span>
                <span className="line-clamp-1 break-all">
                  {l.lado === 'empate' ? 'Empate' : l.lado === 'local' ? nombres.local : nombres.visitante}
                </span>
              </span>
              <NumeroAnimado
                valor={l.valor * 100}
                formatear={(x) => `${Math.round(x)}%`}
                className={cn(
                  'num text-3xl font-extrabold tracking-tight sm:text-4xl',
                  destacado === l.lado ? TEXTO[l.lado] : 'text-foreground',
                )}
              />
            </div>
          ))}
        </div>
      )}
      <div className="flex h-4 w-full gap-1 overflow-hidden rounded-full bg-muted p-0.5" aria-hidden>
        {lados.map((l, i) => (
          <motion.div
            key={l.lado}
            className={cn('h-full rounded-full', COLOR[l.lado], destacado && destacado !== l.lado && 'opacity-55')}
            initial={{ width: '0%' }}
            animate={{ width: `${l.valor * 100}%` }}
            transition={{ duration: 0.9, delay: 0.08 * i, ease: [0.22, 1, 0.36, 1] }}
          />
        ))}
      </div>
      <figcaption className="sr-only">{descripcion}</figcaption>
    </figure>
  )
}
