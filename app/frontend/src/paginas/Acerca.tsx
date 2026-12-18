import { AlertOctagon, BookOpen, CheckCircle2, FlaskConical, Info } from 'lucide-react'
import { useState } from 'react'

import { Seccion } from '@/components/comunes/Seccion'
import { GraficoCalibracion } from '@/components/graficos/GraficoCalibracion'
import { GLOSARIO, MODELOS } from '@/lib/datosModelo'
import { formato } from '@/lib/formato'
import { cn } from '@/lib/utils'

export default function Acerca() {
  const [clave, setClave] = useState<(typeof MODELOS)[number]['clave']>('selecciones')
  const m = MODELOS.find((x) => x.clave === clave) ?? MODELOS[0]
  const mejorLogloss = Math.min(...m.metricas.map((f) => f.logloss))

  return (
    <div className="space-y-6">
      <div className="space-y-3">
        <h1 className="text-3xl font-extrabold sm:text-4xl">Acerca del modelo</h1>
        <p className="max-w-3xl text-muted-foreground">
          FUCHIBOL usa dos modelos estadísticos: uno para selecciones y otro para clubes. Las cifras de esta página son
          las de su <strong className="text-foreground">prueba final intocada</strong>: partidos que no se usaron
          durante el desarrollo y se evaluaron una sola vez.
        </p>
      </div>

      <div
        role="note"
        className="flex gap-3 rounded-2xl border border-destructive/30 bg-destructive/5 p-4 text-sm sm:items-center"
      >
        <AlertOctagon aria-hidden className="size-5 shrink-0 text-destructive" />
        <p>
          <strong>No es un consejo de apuestas.</strong> Son probabilidades, no certezas: un resultado con 70 % de
          probabilidad falla, en promedio, 3 de cada 10 veces. En clubes, las casas de apuestas siguen siendo algo más
          precisas que el modelo.
        </p>
      </div>

      <div role="tablist" aria-label="Modelo" className="inline-flex rounded-full bg-muted p-1">
        {MODELOS.map((x) => (
          <button
            key={x.clave}
            role="tab"
            id={`tab-${x.clave}`}
            aria-selected={clave === x.clave}
            aria-controls={`panel-${x.clave}`}
            tabIndex={clave === x.clave ? 0 : -1}
            onClick={() => setClave(x.clave)}
            onKeyDown={(e) => {
              if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
                const otro = MODELOS.find((y) => y.clave !== clave)
                if (otro) {
                  setClave(otro.clave)
                  document.getElementById(`tab-${otro.clave}`)?.focus()
                }
              }
            }}
            className={cn(
              'rounded-full px-5 py-2 text-sm font-medium transition-colors',
              clave === x.clave ? 'bg-background shadow-sm' : 'text-muted-foreground hover:text-foreground',
            )}
          >
            {x.titulo}
          </button>
        ))}
      </div>

      <div role="tabpanel" id={`panel-${m.clave}`} aria-labelledby={`tab-${m.clave}`} className="space-y-6">
        <div className="grid gap-4 sm:grid-cols-3">
          {m.destacados.map((d) => (
            <div key={d.titulo} className="rounded-3xl border bg-card/80 p-5">
              <p className="text-xs font-semibold tracking-wider text-muted-foreground uppercase">{d.titulo}</p>
              <p className="num mt-2 text-3xl font-extrabold text-primary">{d.valor}</p>
              <p className="mt-1 text-sm text-muted-foreground">{d.detalle}</p>
            </div>
          ))}
        </div>

        <Seccion
          id="como"
          titulo="Cómo funciona"
          accion={<FlaskConical aria-hidden className="size-5 text-muted-foreground" />}
        >
          <div className="space-y-3 text-sm leading-relaxed">
            <p>{m.enfoque}</p>
            <p className="text-muted-foreground">
              <strong className="text-foreground">Datos:</strong> {m.datos}
            </p>
          </div>
        </Seccion>

        <Seccion
          id="metricas"
          titulo={`Prueba final (${m.prueba.periodo})`}
          descripcion={`${formato.entero(m.prueba.partidos)} partidos. Log-loss y Brier: más bajo es mejor.`}
        >
          <div className="-mx-2 overflow-x-auto px-2">
            <table className="w-full min-w-[34rem] text-sm">
              <caption className="sr-only">Métricas de la prueba final del modelo de {m.titulo.toLowerCase()}</caption>
              <thead>
                <tr className="text-left text-xs text-muted-foreground">
                  <th scope="col" className="py-2 font-medium">
                    Modelo
                  </th>
                  <th scope="col" className="py-2 text-right font-medium">
                    Acierto
                  </th>
                  <th scope="col" className="py-2 text-right font-medium">
                    Log-loss
                  </th>
                  <th scope="col" className="py-2 text-right font-medium">
                    Brier
                  </th>
                  <th scope="col" className="py-2 text-right font-medium">
                    ECE
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {m.metricas.map((f) => (
                  <tr key={f.modelo} className={cn(f.destacado && 'bg-primary/5')}>
                    <th scope="row" className={cn('py-2.5 pr-3 text-left font-normal', f.destacado && 'font-semibold')}>
                      <span className="inline-flex items-center gap-2">
                        {f.destacado && <CheckCircle2 aria-hidden className="size-4 text-primary" />}
                        {f.modelo}
                        {f.destacado && <span className="sr-only">(modelo que usa la app)</span>}
                      </span>
                    </th>
                    <td className="num py-2.5 text-right">{formato.pct1(f.acierto)}</td>
                    <td className={cn('num py-2.5 text-right', f.logloss === mejorLogloss && 'font-bold')}>
                      {f.logloss.toLocaleString('es-ES', { minimumFractionDigits: 3, maximumFractionDigits: 4 })}
                    </td>
                    <td className="num py-2.5 text-right">
                      {f.brier.toLocaleString('es-ES', { minimumFractionDigits: 3, maximumFractionDigits: 4 })}
                    </td>
                    <td className="num py-2.5 text-right">
                      {f.ece.toLocaleString('es-ES', { minimumFractionDigits: 3 })}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Seccion>

        <div className="grid gap-6 lg:grid-cols-2">
          <Seccion
            id="calibracion"
            titulo="Calibración"
            descripcion="Cuanto más cerca de la diagonal, más honestas son las probabilidades."
          >
            <GraficoCalibracion puntos={m.calibracion.puntos} />
            <p className="mt-2 text-xs text-muted-foreground">{m.calibracion.nota}</p>
          </Seccion>
          <div className="space-y-6">
            <Seccion id="empate" titulo="El empate">
              <p className="text-sm leading-relaxed">{m.empate}</p>
            </Seccion>
            <Seccion id="limites" titulo="Límites">
              <ul className="space-y-2 text-sm">
                {m.limitaciones.map((l) => (
                  <li key={l} className="flex gap-2">
                    <Info aria-hidden className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                    <span>{l}</span>
                  </li>
                ))}
              </ul>
            </Seccion>
          </div>
        </div>
      </div>

      <Seccion
        id="glosario"
        titulo="Glosario"
        accion={<BookOpen aria-hidden className="size-5 text-muted-foreground" />}
      >
        <dl className="grid gap-4 sm:grid-cols-2">
          {GLOSARIO.map((g) => (
            <div key={g.termino}>
              <dt className="font-semibold">{g.termino}</dt>
              <dd className="text-sm text-muted-foreground">{g.definicion}</dd>
            </div>
          ))}
        </dl>
      </Seccion>
    </div>
  )
}
