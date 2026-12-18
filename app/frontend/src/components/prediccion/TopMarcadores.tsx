import { motion } from 'framer-motion'

import { formato } from '@/lib/formato'
import type { Marcador } from '@/lib/tipos'
import { cn } from '@/lib/utils'

export function TopMarcadores({ marcadores }: { marcadores: Marcador[] }) {
  const max = Math.max(...marcadores.map((m) => m.probabilidad))
  return (
    <ol className="space-y-2.5">
      {marcadores.map((m, i) => {
        const zona = m.local > m.visitante ? 'bg-local' : m.local === m.visitante ? 'bg-empate' : 'bg-visitante'
        return (
          <li key={m.marcador} className="flex items-center gap-3">
            <span className="num w-4 text-right text-xs text-muted-foreground">{i + 1}</span>
            <span className="num w-14 rounded-lg bg-muted py-1 text-center font-bold">
              {m.local}–{m.visitante}
            </span>
            <span className="h-2 flex-1 overflow-hidden rounded-full bg-muted" aria-hidden>
              <motion.span
                className={cn('block h-full rounded-full', zona)}
                initial={{ width: 0 }}
                animate={{ width: `${(m.probabilidad / max) * 100}%` }}
                transition={{ duration: 0.7, delay: 0.1 + i * 0.06 }}
              />
            </span>
            <span className="num w-12 text-right text-sm font-semibold">{formato.pct1(m.probabilidad)}</span>
          </li>
        )
      })}
    </ol>
  )
}
