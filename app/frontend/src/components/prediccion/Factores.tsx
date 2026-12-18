import { motion } from 'framer-motion'
import { Coins, Flame, Handshake, Home, Swords, TrendingUp, Trophy } from 'lucide-react'

import type { Factor } from '@/lib/tipos'
import { cn } from '@/lib/utils'

const ICONOS: Record<string, typeof Trophy> = {
  elo: Trophy,
  forma: Flame,
  valor: Coins,
  mercado: TrendingUp,
  localia: Home,
  h2h: Swords,
  cuotas: Handshake,
}

function Inclinacion({ f, local, visitante }: { f: Factor; local: string; visitante: string }) {
  const signo = f.favorece === 'local' ? -1 : f.favorece === 'visitante' ? 1 : 0
  const desplazamiento = 50 + signo * f.intensidad * 46
  const texto =
    f.favorece === 'ninguno'
      ? 'No inclina la balanza'
      : `Favorece a ${f.favorece === 'local' ? local : visitante}${f.intensidad > 0.66 ? ' con fuerza' : f.intensidad < 0.33 ? ' ligeramente' : ''}`
  return (
    <div className="space-y-1">
      <div className="relative h-1.5 rounded-full bg-muted" aria-hidden>
        <span className="absolute top-1/2 left-1/2 h-3 w-px -translate-y-1/2 bg-foreground/20" />
        <motion.span
          className={cn(
            'absolute top-1/2 size-3.5 -translate-x-1/2 -translate-y-1/2 rounded-full ring-2 ring-background',
            f.favorece === 'local' ? 'bg-local' : f.favorece === 'visitante' ? 'bg-visitante' : 'bg-muted-foreground',
          )}
          initial={{ left: '50%' }}
          animate={{ left: `${desplazamiento}%` }}
          transition={{ type: 'spring', stiffness: 120, damping: 16, delay: 0.2 }}
        />
      </div>
      <div className="flex justify-between text-[11px] text-muted-foreground">
        <span aria-hidden>{local}</span>
        <span className="font-medium text-foreground/80">{texto}</span>
        <span aria-hidden>{visitante}</span>
      </div>
    </div>
  )
}

export function Factores({ factores, local, visitante }: { factores: Factor[]; local: string; visitante: string }) {
  return (
    <ul className="grid gap-3 md:grid-cols-2">
      {factores.map((f, i) => {
        const Icono = ICONOS[f.clave] ?? Trophy
        return (
          <motion.li
            key={f.clave}
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.05 * i }}
            className="space-y-3 rounded-2xl border bg-background/40 p-4"
          >
            <div className="flex items-center gap-2.5">
              <span className="grid size-8 place-items-center rounded-lg bg-primary/10 text-primary">
                <Icono aria-hidden className="size-4" />
              </span>
              <h3 className="font-semibold">{f.titulo}</h3>
            </div>
            <p className="text-sm leading-relaxed text-muted-foreground">{f.texto}</p>
            {f.clave !== 'cuotas' && <Inclinacion f={f} local={local} visitante={visitante} />}
          </motion.li>
        )
      })}
    </ul>
  )
}
