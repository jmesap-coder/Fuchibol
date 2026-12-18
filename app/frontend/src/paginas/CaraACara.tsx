import { motion } from 'framer-motion'
import { Globe2, Shield, Sparkles, Swords } from 'lucide-react'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'

import { EstadoError, EstadoVacio } from '@/components/comunes/Estados'
import { Insignia } from '@/components/comunes/Insignia'
import { Seccion } from '@/components/comunes/Seccion'
import { FormaReciente } from '@/components/FormaReciente'
import { GraficoElo } from '@/components/graficos/GraficoElo'
import { ListaPartidos } from '@/components/ListaPartidos'
import { SelectorEquipo } from '@/components/SelectorEquipo'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { useCaraACara } from '@/hooks/consultas'
import { formato } from '@/lib/formato'
import type { CaraACara as TCaraACara, Comparacion, Equipo, TipoEquipo } from '@/lib/tipos'
import { urlPrediccion } from '@/lib/url'
import { cn } from '@/lib/utils'

function valorComparacion(c: Comparacion, x: number) {
  if (c.formato === 'porcentaje') return formato.pct(x)
  if (c.formato === 'decimal') return formato.dec2(x)
  return formato.entero(x)
}

function FilaComparacion({ c }: { c: Comparacion }) {
  // reparto según la diferencia relativa (con Elo ~1600 frente a ~1650, un reparto proporcional sería siempre 50/50)
  const suma = Math.abs(c.local) + Math.abs(c.visitante) || 1
  const pl = 50 + Math.max(-45, Math.min(45, ((c.local - c.visitante) / suma) * (c.clave.includes('elo') ? 600 : 150)))
  return (
    <li className="space-y-1.5">
      <div className="flex items-center justify-between text-sm">
        <span className={cn('num font-bold', c.mejor === 'local' && 'text-local')}>{valorComparacion(c, c.local)}</span>
        <span className="px-2 text-center text-xs text-muted-foreground">{c.metrica}</span>
        <span className={cn('num font-bold', c.mejor === 'visitante' && 'text-visitante')}>
          {valorComparacion(c, c.visitante)}
        </span>
      </div>
      <div className="flex h-2 gap-0.5 overflow-hidden rounded-full bg-muted" aria-hidden>
        <motion.span
          className={cn('rounded-full', c.mejor === 'local' ? 'bg-local' : 'bg-local/40')}
          initial={{ width: '50%' }}
          animate={{ width: `${pl}%` }}
          transition={{ duration: 0.7 }}
        />
        <span className={cn('flex-1 rounded-full', c.mejor === 'visitante' ? 'bg-visitante' : 'bg-visitante/40')} />
      </div>
    </li>
  )
}

function Contenido({ d }: { d: TCaraACara }) {
  const L = d.local.nombre
  const V = d.visitante.nombre
  const r = d.resumen
  return (
    <div className="space-y-6">
      <Seccion>
        <h1 className="sr-only">
          {L} contra {V}: cara a cara
        </h1>
        <div className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-center gap-2 text-center sm:gap-3">
          {[d.local, d.visitante].map((e, i) => (
            <div key={e.id} className={cn('flex min-w-0 flex-col items-center gap-2', i === 1 && 'col-start-3')}>
              <Insignia nombre={e.nombre} bandera={e.bandera} tipo={e.tipo} tamano={56} />
              <span className="max-w-full truncate text-base font-bold sm:text-lg">{e.nombre}</span>
              <FormaReciente forma={i === 0 ? d.forma_local : d.forma_visitante} className="flex-wrap justify-center" />
            </div>
          ))}
          <div className="col-start-2 row-start-1 space-y-1">
            <p className="num text-2xl font-extrabold sm:text-3xl">
              <span className="text-local">{r.ganados_local}</span>
              <span className="mx-1.5 text-xl text-muted-foreground">·</span>
              <span className="text-empate">{r.empates}</span>
              <span className="mx-1.5 text-xl text-muted-foreground">·</span>
              <span className="text-visitante">{r.ganados_visitante}</span>
            </p>
            <p className="text-xs text-muted-foreground">
              {r.partidos ? `${formato.entero(r.partidos)} partidos` : 'Nunca se enfrentaron'}
            </p>
          </div>
        </div>
        {r.partidos > 0 && (
          <div className="mt-5 space-y-2">
            <div className="flex h-3 gap-0.5 overflow-hidden rounded-full bg-muted p-0.5" aria-hidden>
              {[
                [r.ganados_local, 'bg-local'],
                [r.empates, 'bg-empate'],
                [r.ganados_visitante, 'bg-visitante'],
              ].map(([n, c], i) => (
                <motion.span
                  key={i}
                  className={cn('rounded-full', c as string)}
                  initial={{ flexGrow: 0 }}
                  animate={{ flexGrow: n as number }}
                  style={{ flexBasis: 0 }}
                  transition={{ duration: 0.8, delay: i * 0.08 }}
                />
              ))}
            </div>
            <p className="text-center text-sm text-muted-foreground">
              {L} ganó {r.ganados_local}, empataron {r.empates} y {V} ganó {r.ganados_visitante}. Goles:{' '}
              <span className="num">
                {r.goles_local}–{r.goles_visitante}
              </span>
              .
            </p>
          </div>
        )}
        <div className="mt-5 flex justify-center">
          <Button
            nativeButton={false}
            className="rounded-full"
            render={
              <Link
                to={urlPrediccion({
                  tipo: d.local.tipo,
                  local: d.local.id,
                  visitante: d.visitante.id,
                  sede: d.local.tipo === 'seleccion' ? 'neutral' : 'local',
                  liga: d.local.liga,
                })}
              />
            }
          >
            <Sparkles aria-hidden /> Predecir este partido
          </Button>
        </div>
      </Seccion>

      <div className="grid gap-6 lg:grid-cols-2">
        <Seccion
          id="comparacion"
          titulo="Comparación"
          descripcion="Estado actual y rendimiento en los últimos 10 partidos."
        >
          <ul className="space-y-4">
            {d.comparacion.map((c) => (
              <FilaComparacion key={c.clave} c={c} />
            ))}
          </ul>
        </Seccion>
        <Seccion id="elo" titulo="Elo en los últimos 10 años">
          <GraficoElo
            alto={300}
            series={[
              { nombre: L, puntos: d.serie_elo_local, color: 'var(--local)' },
              { nombre: V, puntos: d.serie_elo_visitante, color: 'var(--visitante)' },
            ]}
          />
        </Seccion>
      </div>

      <Seccion
        id="directos"
        titulo="Historial directo"
        descripcion={r.partidos ? `Últimos enfrentamientos, desde el punto de vista de ${L}.` : undefined}
      >
        {d.partidos.length ? (
          <ListaPartidos partidos={d.partidos} tipo={d.local.tipo} />
        ) : (
          <EstadoVacio
            titulo="Sin enfrentamientos en el histórico"
            descripcion="Estos equipos no se han enfrentado en los datos disponibles."
            icono={<Swords aria-hidden className="size-5" />}
          />
        )}
      </Seccion>
    </div>
  )
}

export default function CaraACara() {
  const [params, setParams] = useSearchParams()
  const tipo: TipoEquipo = params.get('tipo') === 'club' ? 'club' : 'seleccion'
  const local = params.get('local') ?? undefined
  const visitante = params.get('visitante') ?? undefined
  const { data, error, isFetching, refetch } = useCaraACara(local, visitante, tipo)

  const fijar = (cambios: Record<string, string | undefined>) => {
    const q = new URLSearchParams(params)
    for (const [k, v] of Object.entries(cambios)) {
      if (v) q.set(k, v)
      else q.delete(k)
    }
    setParams(q, { replace: true })
  }
  // equipos elegidos en esta visita (para mostrarlos antes de que llegue la comparación)
  const [elegidos, setElegidos] = useState<Record<string, Equipo>>({})
  const elegir = (lado: 'local' | 'visitante') => (e: Equipo) => {
    setElegidos((x) => ({ ...x, [e.id]: e }))
    fijar({ tipo, [lado]: e.id })
  }
  const valor = (lado: 'local' | 'visitante'): Equipo | null => {
    const id = params.get(lado)
    if (!id) return null
    if (data && data[lado].id === id) return data[lado]
    return elegidos[id] ?? null
  }

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <h2 className="text-3xl font-extrabold sm:text-4xl">Cara a cara</h2>
        <p className="text-muted-foreground">
          Compara dos equipos: su historial directo, su forma y la evolución de su fuerza.
        </p>
      </div>
      <div className="space-y-4 rounded-3xl border bg-card/80 p-4 sm:p-5">
        <div role="radiogroup" aria-label="Tipo de equipo" className="inline-flex rounded-full bg-muted p-1">
          {(
            [
              ['seleccion', 'Selecciones', Globe2],
              ['club', 'Clubes', Shield],
            ] as const
          ).map(([t, texto, Icono]) => (
            <button
              key={t}
              type="button"
              role="radio"
              aria-checked={tipo === t}
              onClick={() => fijar({ tipo: t, local: undefined, visitante: undefined })}
              className={cn(
                'inline-flex items-center gap-2 rounded-full px-4 py-1.5 text-sm font-medium',
                tipo === t ? 'bg-background shadow-sm' : 'text-muted-foreground',
              )}
            >
              <Icono aria-hidden className="size-4" /> {texto}
            </button>
          ))}
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <SelectorEquipo
            key={`l-${tipo}`}
            tipo={tipo}
            etiqueta="Equipo A"
            valor={valor('local')}
            onCambio={elegir('local')}
            excluir={visitante}
          />
          <SelectorEquipo
            key={`v-${tipo}`}
            tipo={tipo}
            etiqueta="Equipo B"
            valor={valor('visitante')}
            onCambio={elegir('visitante')}
            excluir={local}
            acento="visitante"
          />
        </div>
      </div>

      {!local || !visitante ? (
        <EstadoVacio
          titulo="Elige dos equipos"
          descripcion="Selecciona el equipo A y el equipo B para ver su comparación."
          icono={<Swords aria-hidden className="size-5" />}
        />
      ) : error ? (
        <EstadoError titulo="No se pudo cargar la comparación" error={error} reintentar={() => void refetch()} />
      ) : !data || (isFetching && (data.local.id !== local || data.visitante.id !== visitante)) ? (
        <div className="space-y-6" aria-busy="true" aria-label="Cargando comparación">
          <Skeleton className="h-64 rounded-3xl" />
          <div className="grid gap-6 lg:grid-cols-2">
            <Skeleton className="h-80 rounded-3xl" />
            <Skeleton className="h-80 rounded-3xl" />
          </div>
        </div>
      ) : (
        <Contenido d={data} />
      )}
    </div>
  )
}
