import { motion } from 'framer-motion'
import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

export function Seccion({
  titulo,
  descripcion,
  accion,
  children,
  className,
  id,
  retraso = 0,
}: {
  titulo?: string
  descripcion?: ReactNode
  accion?: ReactNode
  children: ReactNode
  className?: string
  id?: string
  retraso?: number
}) {
  const idTitulo = id ? `${id}-titulo` : undefined
  return (
    <motion.section
      id={id}
      aria-labelledby={idTitulo}
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ delay: retraso, duration: 0.4 }}
      className={cn('rounded-3xl border bg-card/80 p-5 shadow-sm backdrop-blur sm:p-6', className)}
    >
      {(titulo || accion) && (
        <header className="mb-5 flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            {titulo && (
              <h2 id={idTitulo} className="text-lg font-bold">
                {titulo}
              </h2>
            )}
            {descripcion && <p className="text-sm text-muted-foreground">{descripcion}</p>}
          </div>
          {accion}
        </header>
      )}
      {children}
    </motion.section>
  )
}
