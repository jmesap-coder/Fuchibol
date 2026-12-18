import { ArrowLeft, Medal, TrendingUp } from 'lucide-react'
import { useState } from 'react'
import { useParams } from 'react-router'

import { EnlaceBoton } from '@/components/comunes/EnlaceBoton'
import { EstadoError, EstadoVacio } from '@/components/comunes/Estados'
import { Insignia } from '@/components/comunes/Insignia'
import { Seccion } from '@/components/comunes/Seccion'
import { FormaReciente } from '@/components/FormaReciente'
import { GraficoElo } from '@/components/graficos/GraficoElo'
import { ListaPartidos } from '@/components/ListaPartidos'
import { Skeleton } from '@/components/ui/skeleton'
import { useHistorial } from '@/hooks/consultas'
import { subtitulo } from '@/lib/equipos'
import { formato } from '@/lib/formato'
import type { TipoEquipo } from '@/lib/tipos'
import { cn } from '@/lib/utils'

const RANGOS = [
  { anios: 2, texto: '2 años' },
  { anios: 5, texto: '5 años' },
  { anios: 10, texto: '10 años' },
  { anios: 160, texto: 'Todo' },
]

function Dato({ etiqueta, valor, detalle }: { etiqueta: string; valor: string; detalle?: string }) {
  return (
    <div className="rounded-2xl border bg-background/40 p-4">
      <dt className="text-xs text-muted-foreground">{etiqueta}</dt>
      <dd className="num mt-1 text-2xl font-extrabold">{valor}</dd>
      {detalle && <dd className="mt-0.5 text-xs text-muted-foreground">{detalle}</dd>}
    </div>
  )
}

export default function PaginaEquipo() {
  const { tipo, id } = useParams<{ tipo: TipoEquipo; id: string }>()
  const [anios, setAnios] = useState(10)
  const valido = tipo === 'seleccion' || tipo === 'club'
  const { data, error, isPending, isFetching, refetch } = useHistorial(valido ? id : undefined, tipo, anios)

  if (!valido) return <EstadoVacio encabezado="h1" titulo="Equipo no válido" descripcion="El enlace está incompleto." />
  if (isPending)
    return (
      <div className="space-y-6" aria-busy="true" aria-label="Cargando equipo">
        <Skeleton className="h-40 rounded-3xl" />
        <Skeleton className="h-80 rounded-3xl" />
        <Skeleton className="h-96 rounded-3xl" />
      </div>
    )
  if (error)
    return (
      <EstadoError
        encabezado="h1"
        titulo="No se pudo cargar el equipo"
        error={error}
        reintentar={() => void refetch()}
      />
    )

  const e = data.equipo
  const r = data.resumen
  return (
    <div className="space-y-6">
      <Seccion>
        <div className="flex flex-col gap-6 md:flex-row md:items-center md:justify-between">
          <div className="flex items-center gap-4">
            <Insignia nombre={e.nombre} bandera={e.bandera} tipo={e.tipo} tamano={72} />
            <div className="min-w-0 space-y-1">
              <h1 className="text-3xl font-extrabold sm:text-4xl">{e.nombre}</h1>
              <p className="text-sm text-muted-foreground">
                {subtitulo(e)}
                {e.ultimo_partido && ` · último partido: ${formato.fecha(e.ultimo_partido)}`}
              </p>
              <div className="pt-1">
                <FormaReciente forma={data.forma} />
              </div>
            </div>
          </div>
          <dl className="grid grid-cols-3 gap-3">
            <Dato etiqueta="Elo actual" valor={formato.entero(data.elo_actual)} />
            <Dato
              etiqueta="Mejor Elo"
              valor={data.mejor_elo ? formato.entero(data.mejor_elo.elo) : '—'}
              detalle={data.mejor_elo ? formato.mesAnio(data.mejor_elo.fecha) : undefined}
            />
            <Dato etiqueta="Partidos" valor={formato.entero(data.total_partidos)} detalle="en el histórico" />
          </dl>
        </div>
      </Seccion>

      <Seccion
        id="elo"
        titulo="Evolución del Elo"
        descripcion="Fuerza estimada antes de cada partido; el último punto es el Elo actual."
        accion={
          <div role="group" aria-label="Periodo del gráfico" className="inline-flex rounded-full bg-muted p-1">
            {RANGOS.map((g) => (
              <button
                key={g.anios}
                type="button"
                aria-pressed={anios === g.anios}
                onClick={() => setAnios(g.anios)}
                className={cn(
                  'rounded-full px-3 py-1 text-xs font-medium transition-colors',
                  anios === g.anios
                    ? 'bg-background text-foreground shadow-sm'
                    : 'text-muted-foreground hover:text-foreground',
                )}
              >
                {g.texto}
              </button>
            ))}
          </div>
        }
      >
        <div className={cn('transition-opacity', isFetching && 'opacity-60')}>
          <GraficoElo series={[{ nombre: e.nombre, puntos: data.serie_elo, color: 'var(--chart-1)' }]} />
        </div>
      </Seccion>

      <Seccion
        id="historial"
        titulo="Últimos partidos"
        descripcion={`${r.ganados} ganados, ${r.empatados} empatados y ${r.perdidos} perdidos en los últimos ${r.partidos} · ${r.goles_favor} goles a favor y ${r.goles_contra} en contra.`}
        accion={
          <span className="inline-flex items-center gap-1 text-xs text-muted-foreground">
            <TrendingUp aria-hidden className="size-3.5" />
            {formato.pct((r.ganados * 3 + r.empatados) / Math.max(1, r.partidos * 3))} de los puntos
          </span>
        }
      >
        {data.partidos.length ? (
          <ListaPartidos partidos={data.partidos} tipo={e.tipo} />
        ) : (
          <EstadoVacio titulo="Sin partidos" icono={<Medal aria-hidden className="size-5" />} />
        )}
      </Seccion>

      <EnlaceBoton to="/" variant="outline" className="rounded-full">
        <ArrowLeft aria-hidden /> Volver al inicio
      </EnlaceBoton>
    </div>
  )
}
