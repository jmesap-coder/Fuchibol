import {
  CartesianGrid,
  ComposedChart,
  Line,
  ReferenceLine,
  ResponsiveContainer,
  Scatter,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import { formato } from '@/lib/formato'
import type { PuntoCalibracion } from '@/lib/datosModelo'

export function GraficoCalibracion({ puntos }: { puntos: PuntoCalibracion[] }) {
  const ticks = [0, 0.2, 0.4, 0.6, 0.8, 1]
  return (
    <figure>
      <div className="h-72" aria-hidden>
        <ResponsiveContainer width="100%" height="100%">
          <ComposedChart accessibilityLayer={false} data={puntos} margin={{ top: 8, right: 12, bottom: 20, left: 0 }}>
            <CartesianGrid stroke="var(--border)" />
            <XAxis
              dataKey="predicha"
              type="number"
              domain={[0, 1]}
              ticks={ticks}
              tickFormatter={(v: number) => formato.pct(v)}
              tick={{ fill: 'var(--muted-foreground)', fontSize: 11 }}
              label={{
                value: 'Probabilidad predicha',
                position: 'insideBottom',
                offset: -12,
                fill: 'var(--muted-foreground)',
                fontSize: 11,
              }}
            />
            <YAxis
              type="number"
              domain={[0, 1]}
              ticks={ticks}
              tickFormatter={(v: number) => formato.pct(v)}
              tick={{ fill: 'var(--muted-foreground)', fontSize: 11 }}
              width={44}
            />
            <ReferenceLine
              segment={[
                { x: 0, y: 0 },
                { x: 1, y: 1 },
              ]}
              stroke="var(--muted-foreground)"
              strokeDasharray="4 4"
            />
            <Tooltip
              contentStyle={{
                background: 'var(--popover)',
                border: '1px solid var(--border)',
                borderRadius: 12,
                color: 'var(--popover-foreground)',
                fontSize: 12,
              }}
              formatter={(v, nombre) => [
                formato.pct1(Number(v)),
                nombre === 'real' ? 'Frecuencia real' : String(nombre),
              ]}
              labelFormatter={(v) => `Predicho: ${formato.pct1(Number(v))}`}
            />
            <Line dataKey="real" stroke="var(--primary)" strokeWidth={2} dot={false} isAnimationActive />
            <Scatter dataKey="real" fill="var(--primary)" />
          </ComposedChart>
        </ResponsiveContainer>
      </div>
      <figcaption className="sr-only">
        Calibración:{' '}
        {puntos.map((p) => `predicho ${formato.pct(p.predicha)}, ocurrió ${formato.pct(p.real)}`).join('; ')}.
      </figcaption>
    </figure>
  )
}
