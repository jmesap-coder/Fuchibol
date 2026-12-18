import { motion } from 'framer-motion'
import { useState } from 'react'

import { formato } from '@/lib/formato'
import { cn } from '@/lib/utils'

/** Mapa de calor de marcadores 0-0 a 5-5. Filas = goles del local, columnas = goles del visitante. */
export function MapaCalor({
  matriz,
  local,
  visitante,
  fuera,
}: {
  matriz: number[][]
  local: string
  visitante: string
  fuera: number
}) {
  const max = Math.max(...matriz.flat())
  const [activa, setActiva] = useState<[number, number] | null>(null)
  const info = activa
    ? `${local} ${activa[0]} – ${activa[1]} ${visitante}: ${formato.pct1(matriz[activa[0]][activa[1]])}`
    : 'Pasa el cursor o el foco por una casilla para ver su probabilidad.'

  return (
    <div className="space-y-3">
      <div className="overflow-x-auto">
        <table className="mx-auto border-separate border-spacing-1 text-xs">
          <caption className="sr-only">
            Probabilidad de cada marcador. Filas: goles de {local}. Columnas: goles de {visitante}.
          </caption>
          <thead>
            <tr>
              <th scope="col" className="p-1 text-left align-bottom text-[10px] font-medium text-muted-foreground">
                <span className="text-local">{local}</span> ↓ · <span className="text-visitante">{visitante}</span> →
              </th>
              {matriz[0].map((_, j) => (
                <th key={j} scope="col" className="num w-10 p-1 text-center font-semibold text-visitante sm:w-12">
                  {j}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {matriz.map((fila, i) => (
              <tr key={i}>
                <th scope="row" className="num p-1 pr-2 text-right font-semibold text-local">
                  {i}
                </th>
                {fila.map((v, j) => {
                  const t = max > 0 ? v / max : 0
                  const zona = i > j ? 'local' : i === j ? 'empate' : 'visitante'
                  return (
                    <td key={j} className="p-0">
                      <motion.button
                        type="button"
                        initial={{ opacity: 0, scale: 0.8 }}
                        animate={{ opacity: 1, scale: 1 }}
                        transition={{ delay: 0.015 * (i * 6 + j), duration: 0.25 }}
                        onMouseEnter={() => setActiva([i, j])}
                        onFocus={() => setActiva([i, j])}
                        onMouseLeave={() => setActiva(null)}
                        aria-label={`${i} a ${j}: ${formato.pct1(v)}`}
                        className={cn(
                          'num relative grid aspect-square w-10 place-items-center rounded-md text-[11px] font-semibold ring-1 ring-foreground/5 transition-transform hover:scale-110 focus-visible:scale-110 sm:w-12 sm:text-xs',
                          t > 0.55 ? 'text-black/85' : 'text-foreground/80',
                        )}
                        style={{
                          background: `color-mix(in oklch, var(--${zona}) ${Math.round(6 + t * 88)}%, transparent)`,
                        }}
                      >
                        {v >= 0.005 ? Math.round(v * 100) : v > 0 ? '<1' : '0'}
                      </motion.button>
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="min-h-5 text-center text-xs text-muted-foreground" aria-live="polite">
        {info}
      </p>
      <p className="text-center text-[11px] text-muted-foreground">
        Valores en %. Verde: gana {local}; ámbar: empate; azul: gana {visitante}. Marcadores con 6 goles o más:{' '}
        {formato.pct1(fuera)}.
      </p>
    </div>
  )
}
