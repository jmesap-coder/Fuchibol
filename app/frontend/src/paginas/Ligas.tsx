import { motion } from 'framer-motion'
import { ArrowLeft, CalendarClock, ChevronRight, Search } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'

import { EnlaceBoton } from '@/components/comunes/EnlaceBoton'
import { EstadoError, EstadoVacio } from '@/components/comunes/Estados'
import { Insignia } from '@/components/comunes/Insignia'
import { Seccion } from '@/components/comunes/Seccion'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { useEquiposLiga, useLigas, useSalud } from '@/hooks/consultas'
import { formato } from '@/lib/formato'
import type { Liga } from '@/lib/tipos'
import { urlEquipo } from '@/lib/url'

/** Se avisa si los datos de una liga terminan mucho antes que los del resto. */
function desactualizada(l: Liga, referencia?: string | null) {
  if (!referencia) return false
  return Date.parse(referencia) - Date.parse(l.datos_hasta) > 120 * 864e5
}

function ListaLigas() {
  const { data, error, isPending, refetch } = useLigas()
  const { data: salud } = useSalud()
  const [q, setQ] = useState('')
  const grupos = useMemo(() => {
    const n = q.trim().toLowerCase()
    const filtradas = (data ?? []).filter((l) => !n || `${l.nombre} ${l.pais} ${l.codigo}`.toLowerCase().includes(n))
    const g = new Map<string, Liga[]>()
    for (const l of filtradas) g.set(l.region_nombre, [...(g.get(l.region_nombre) ?? []), l])
    return [...g.entries()]
  }, [data, q])

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div className="space-y-2">
          <h1 className="text-3xl font-extrabold sm:text-4xl">Ligas</h1>
          <p className="text-muted-foreground">
            {data ? `${data.length} ligas de clubes.` : 'Ligas de clubes.'} Elige una para ver la fuerza estimada de
            cada equipo.
          </p>
        </div>
        <div className="relative w-full sm:w-72">
          <Search aria-hidden className="absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Buscar liga o país"
            aria-label="Buscar liga o país"
            className="h-10 rounded-full pl-9"
          />
        </div>
      </div>
      {isPending ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3" aria-busy="true" aria-label="Cargando ligas">
          {Array.from({ length: 9 }, (_, i) => (
            <Skeleton key={i} className="h-20 rounded-2xl" />
          ))}
        </div>
      ) : error ? (
        <EstadoError error={error} reintentar={() => void refetch()} />
      ) : grupos.length === 0 ? (
        <EstadoVacio titulo="Ninguna liga coincide" descripcion={`No hay ligas con «${q}».`} />
      ) : (
        grupos.map(([region, ligas]) => (
          <section key={region} aria-labelledby={`r-${region}`} className="space-y-3">
            <h2 id={`r-${region}`} className="text-sm font-semibold tracking-wider text-muted-foreground uppercase">
              {region}
            </h2>
            <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {ligas.map((l, i) => (
                <motion.li
                  key={l.codigo}
                  initial={{ opacity: 0, y: 6 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: i * 0.02 }}
                >
                  <Link
                    to={`/ligas/${l.codigo}`}
                    className="group flex items-center gap-3 rounded-2xl border bg-card p-4 transition-all hover:-translate-y-0.5 hover:border-primary/40 hover:bg-accent/40"
                  >
                    <Insignia nombre={l.pais} bandera={l.bandera} tamano={32} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate font-semibold">{l.nombre}</span>
                      <span className="block truncate text-xs text-muted-foreground">
                        {l.pais} · {l.nivel}.ª división · {l.n_equipos} equipos
                      </span>
                      {desactualizada(l, salud?.modelos.clubes.datos_hasta) && (
                        <span className="mt-1 inline-flex items-center gap-1 text-[11px] text-alerta">
                          <CalendarClock aria-hidden className="size-3" /> Datos hasta {formato.mesAnio(l.datos_hasta)}
                        </span>
                      )}
                    </span>
                    <ChevronRight
                      aria-hidden
                      className="size-4 text-muted-foreground transition-transform group-hover:translate-x-0.5"
                    />
                  </Link>
                </motion.li>
              ))}
            </ul>
          </section>
        ))
      )}
    </div>
  )
}

function TablaLiga({ codigo }: { codigo: string }) {
  const { data: ligas } = useLigas()
  const { data, error, isPending, refetch } = useEquiposLiga(codigo)
  const liga = ligas?.find((l) => l.codigo === codigo)
  if (ligas && !liga)
    return <EstadoVacio encabezado="h1" titulo="Liga no encontrada" descripcion={`No existe la liga «${codigo}».`} />
  const equipos = data?.equipos ?? []
  // escala de la barra: del más débil al más fuerte de la liga
  const elos = equipos.map((e) => e.elo)
  const max = elos.length ? Math.max(...elos) : 1
  const min = elos.length ? Math.min(...elos) : 0

  return (
    <div className="space-y-6">
      <EnlaceBoton to="/ligas" variant="ghost" className="-ml-2 rounded-full">
        <ArrowLeft aria-hidden /> Todas las ligas
      </EnlaceBoton>
      <div className="flex items-center gap-4">
        {liga && <Insignia nombre={liga.pais} bandera={liga.bandera} tamano={52} />}
        <div>
          <h1 className="text-3xl font-extrabold sm:text-4xl">{liga?.nombre ?? codigo}</h1>
          {liga && (
            <p className="text-sm text-muted-foreground">
              {liga.pais} · {liga.nivel}.ª división · datos hasta el {formato.fecha(liga.datos_hasta)}
            </p>
          )}
        </div>
      </div>
      <Seccion
        titulo="Fuerza estimada"
        descripcion="Equipos ordenados por Elo actual según el modelo. No es la tabla de posiciones: mide la fuerza, no los puntos."
      >
        {isPending ? (
          <div className="space-y-2" aria-busy="true" aria-label="Cargando equipos">
            {Array.from({ length: 10 }, (_, i) => (
              <Skeleton key={i} className="h-11 rounded-xl" />
            ))}
          </div>
        ) : error ? (
          <EstadoError error={error} reintentar={() => void refetch()} />
        ) : equipos.length === 0 ? (
          <EstadoVacio titulo="Sin equipos activos" />
        ) : (
          <table className="w-full text-sm">
            <caption className="sr-only">Equipos de {liga?.nombre} ordenados por Elo</caption>
            <thead>
              <tr className="text-left text-xs text-muted-foreground">
                <th scope="col" className="w-10 py-2 font-medium">
                  #
                </th>
                <th scope="col" className="py-2 font-medium">
                  Equipo
                </th>
                <th scope="col" className="hidden w-2/5 py-2 font-medium sm:table-cell">
                  <span className="sr-only">Barra de fuerza</span>
                </th>
                <th scope="col" className="py-2 text-right font-medium">
                  Elo
                </th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {equipos.map((e, i) => (
                <tr key={e.id} className="transition-colors hover:bg-accent/40">
                  <td className="num py-2.5 text-muted-foreground">{i + 1}</td>
                  <td className="py-2.5">
                    <Link
                      to={urlEquipo('club', e.id)}
                      className="flex items-center gap-2.5 font-medium hover:underline"
                    >
                      <Insignia nombre={e.nombre} bandera={null} tipo="club" tamano={26} />
                      <span className="truncate">{e.nombre}</span>
                    </Link>
                  </td>
                  <td className="hidden py-2.5 pr-4 sm:table-cell" aria-hidden>
                    <div className="h-2 overflow-hidden rounded-full bg-muted">
                      <motion.div
                        className="h-full rounded-full bg-primary"
                        initial={{ width: 0 }}
                        animate={{ width: `${10 + ((e.elo - min) / Math.max(1, max - min)) * 90}%` }}
                        transition={{ duration: 0.6, delay: i * 0.015 }}
                      />
                    </div>
                  </td>
                  <td className="num py-2.5 text-right font-semibold">{formato.entero(e.elo)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Seccion>
    </div>
  )
}

export default function Ligas() {
  const { codigo } = useParams<{ codigo?: string }>()
  return codigo ? <TablaLiga codigo={codigo} /> : <ListaLigas />
}
