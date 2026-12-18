import { CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

import { formato } from '@/lib/formato'
import type { PuntoElo } from '@/lib/tipos'

export interface SerieElo {
  nombre: string
  puntos: PuntoElo[]
  color: string
}

const aTiempo = (iso: string) => Date.parse(`${iso}T00:00:00Z`)

/** Evolución del Elo; admite varias series (cara a cara). */
export function GraficoElo({ series, alto = 280 }: { series: SerieElo[]; alto?: number }) {
  const datos = series.map((s) => ({ ...s, puntos: s.puntos.map((p) => ({ t: aTiempo(p.fecha), elo: p.elo })) }))
  const todos = datos.flatMap((s) => s.puntos.map((p) => p.elo))
  if (!todos.length) return null
  const min = Math.floor((Math.min(...todos) - 20) / 50) * 50
  const max = Math.ceil((Math.max(...todos) + 20) / 50) * 50
  const resumen = series
    .map((s) => {
      const p = s.puntos
      if (!p.length) return ''
      return `${s.nombre}: de ${formato.entero(p[0].elo)} el ${formato.fecha(p[0].fecha)} a ${formato.entero(p[p.length - 1].elo)} el ${formato.fecha(p[p.length - 1].fecha)}`
    })
    .join('. ')

  return (
    <figure>
      <div style={{ height: alto }} aria-hidden>
        <ResponsiveContainer width="100%" height="100%">
          <LineChart accessibilityLayer={false} margin={{ top: 8, right: 8, bottom: 0, left: -8 }}>
            <CartesianGrid stroke="var(--border)" vertical={false} />
            <XAxis
              dataKey="t"
              type="number"
              scale="time"
              domain={['dataMin', 'dataMax']}
              tickFormatter={(t: number) => formato.mesAnio(new Date(t).toISOString().slice(0, 10))}
              tick={{ fill: 'var(--muted-foreground)', fontSize: 11 }}
              tickLine={false}
              axisLine={false}
              minTickGap={40}
            />
            <YAxis
              domain={[min, max]}
              tick={{ fill: 'var(--muted-foreground)', fontSize: 11 }}
              tickLine={false}
              axisLine={false}
              width={48}
              tickFormatter={(v: number) => formato.entero(v)}
            />
            <Tooltip
              contentStyle={{
                background: 'var(--popover)',
                border: '1px solid var(--border)',
                borderRadius: 12,
                color: 'var(--popover-foreground)',
                fontSize: 12,
              }}
              labelFormatter={(t) => formato.fecha(new Date(Number(t)).toISOString().slice(0, 10))}
              formatter={(v, nombre) => [formato.entero(Number(v)), String(nombre)]}
            />
            {series.length > 1 && <Legend wrapperStyle={{ fontSize: 12 }} />}
            {datos.map((s) => (
              <Line
                key={s.nombre}
                data={s.puntos}
                dataKey="elo"
                name={s.nombre}
                stroke={s.color}
                strokeWidth={2.25}
                dot={false}
                activeDot={{ r: 4 }}
                animationDuration={900}
              />
            ))}
          </LineChart>
        </ResponsiveContainer>
      </div>
      <figcaption className="sr-only">Evolución del Elo. {resumen}.</figcaption>
    </figure>
  )
}
