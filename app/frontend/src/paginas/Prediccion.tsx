import { motion } from 'framer-motion'
import { AlertTriangle, ArrowLeft, Link2, MapPin, Scale, Swords } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router'

import { EstadoError, EstadoVacio } from '@/components/comunes/Estados'
import { Insignia } from '@/components/comunes/Insignia'
import { Seccion } from '@/components/comunes/Seccion'
import { BarraProbabilidades } from '@/components/prediccion/BarraProbabilidades'
import { Factores } from '@/components/prediccion/Factores'
import { MapaCalor } from '@/components/prediccion/MapaCalor'
import { MedidorConfianza } from '@/components/prediccion/MedidorConfianza'
import { TopMarcadores } from '@/components/prediccion/TopMarcadores'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { usePrediccion } from '@/hooks/consultas'
import { subtitulo } from '@/lib/equipos'
import { fechasLegibles, formato } from '@/lib/formato'
import type { Equipo, Prediccion as TPrediccion } from '@/lib/tipos'
import { leerPrediccion, urlCaraACara, urlEquipo } from '@/lib/url'
import { cn } from '@/lib/utils'

function EquipoCabecera({ e, lado }: { e: Equipo; lado: 'local' | 'visitante' }) {
  return (
    <Link
      to={urlEquipo(e.tipo, e.id)}
      className={cn(
        'group flex min-w-0 flex-col items-center gap-2 rounded-2xl p-2 text-center transition-colors hover:bg-accent/50',
      )}
    >
      <motion.span
        initial={{ scale: 0.6, opacity: 0, x: lado === 'local' ? -16 : 16 }}
        animate={{ scale: 1, opacity: 1, x: 0 }}
        transition={{ type: 'spring', stiffness: 180, damping: 16 }}
      >
        <Insignia nombre={e.nombre} bandera={e.bandera} tipo={e.tipo} tamano={64} />
      </motion.span>
      <span className="w-full truncate text-lg font-bold group-hover:underline sm:text-2xl">{e.nombre}</span>
      <span className="w-full truncate text-xs text-muted-foreground">{subtitulo(e)}</span>
    </Link>
  )
}

function Esqueleto() {
  return (
    <div className="space-y-6" aria-busy="true" aria-label="Calculando la predicción">
      <Skeleton className="h-64 w-full rounded-3xl" />
      <div className="grid gap-6 lg:grid-cols-[1.2fr_1fr]">
        <Skeleton className="h-96 rounded-3xl" />
        <Skeleton className="h-96 rounded-3xl" />
      </div>
      <Skeleton className="h-72 rounded-3xl" />
      <p className="text-center text-sm text-muted-foreground">Calculando… los partidos de clubes tardan un segundo.</p>
    </div>
  )
}

function CompartirEnlace() {
  const [copiado, setCopiado] = useState(false)
  return (
    <Button
      variant="outline"
      className="rounded-full"
      onClick={async () => {
        try {
          await navigator.clipboard.writeText(window.location.href)
          setCopiado(true)
          window.setTimeout(() => setCopiado(false), 2000)
        } catch {
          /* el navegador no permite copiar: no pasa nada */
        }
      }}
    >
      <Link2 aria-hidden /> {copiado ? '¡Enlace copiado!' : 'Copiar enlace'}
    </Button>
  )
}

function Contenido({ d }: { d: TPrediccion }) {
  const L = d.local.nombre
  const V = d.visitante.nombre
  const sedeTexto =
    d.tipo === 'club'
      ? `En el estadio de ${L}`
      : d.sede === 'neutral'
        ? 'Cancha neutral'
        : `En ${d.sede === 'local' ? L : V}`

  return (
    <div className="space-y-6">
      <Seccion className="overflow-hidden">
        <div className="mb-4 flex flex-wrap items-center justify-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
          <span className="inline-flex items-center gap-1.5">
            <Scale aria-hidden className="size-3.5" /> {d.contexto}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <MapPin aria-hidden className="size-3.5" /> {sedeTexto}
          </span>
          <span className="num">Datos hasta el {formato.fecha(d.datos_hasta)}</span>
        </div>
        <h1 className="sr-only">
          Predicción: {L} contra {V}
        </h1>
        <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-2">
          <EquipoCabecera e={d.local} lado="local" />
          <span className="text-sm font-semibold text-muted-foreground">VS</span>
          <EquipoCabecera e={d.visitante} lado="visitante" />
        </div>
        <div className="mt-6">
          <BarraProbabilidades
            p={d.probabilidades}
            nombres={{ local: L, visitante: V }}
            destacado={d.resultado_mas_probable}
          />
        </div>
        <div className="mt-6 grid gap-4 border-t pt-5 sm:grid-cols-[1fr_auto]">
          <div className="space-y-3">
            <p className="text-base font-medium sm:text-lg">{d.resumen}</p>
            {d.alerta_empate && (
              <p className="inline-flex items-center gap-2 rounded-full bg-alerta/10 px-3 py-1 text-xs font-semibold text-alerta ring-1 ring-alerta/30">
                <AlertTriangle aria-hidden className="size-3.5" />
                Alerta de empate: P(empate) ≥ {formato.pct1(d.umbral_empate)}
              </p>
            )}
          </div>
          <MedidorConfianza confianza={d.confianza} />
        </div>
      </Seccion>

      {d.avisos.length > 0 && (
        <div role="note" className="space-y-1 rounded-2xl border border-alerta/30 bg-alerta/5 p-4 text-sm">
          {d.avisos.map((a) => (
            <p key={a} className="flex gap-2">
              <AlertTriangle aria-hidden className="mt-0.5 size-4 shrink-0 text-alerta" />
              {fechasLegibles(a)}
            </p>
          ))}
        </div>
      )}

      {d.p_modelo_sin_cuotas && (
        <Seccion
          titulo="Mercado frente al modelo"
          descripcion="Con cuotas, la predicción final sale del mercado afinado."
        >
          <div className="space-y-5">
            <div className="space-y-2">
              <p className="text-sm font-medium">Final (mercado afinado)</p>
              <BarraProbabilidades p={d.probabilidades} nombres={{ local: L, visitante: V }} compacta />
              <p className="num text-xs text-muted-foreground">
                {formato.pct1(d.probabilidades.local)} · {formato.pct1(d.probabilidades.empate)} ·{' '}
                {formato.pct1(d.probabilidades.visitante)}
              </p>
            </div>
            <div className="space-y-2">
              <p className="text-sm font-medium">Solo el modelo</p>
              <BarraProbabilidades p={d.p_modelo_sin_cuotas} nombres={{ local: L, visitante: V }} compacta />
              <p className="num text-xs text-muted-foreground">
                {formato.pct1(d.p_modelo_sin_cuotas.local)} · {formato.pct1(d.p_modelo_sin_cuotas.empate)} ·{' '}
                {formato.pct1(d.p_modelo_sin_cuotas.visitante)}
              </p>
            </div>
          </div>
        </Seccion>
      )}

      <div className="grid gap-6 lg:grid-cols-[1.25fr_1fr]">
        <Seccion
          id="marcadores"
          titulo="Mapa de marcadores"
          descripcion="Probabilidad de cada resultado exacto, de 0-0 a 5-5."
          retraso={0.05}
        >
          <MapaCalor matriz={d.matriz_marcadores} local={L} visitante={V} fuera={d.prob_fuera_matriz} />
        </Seccion>
        <div className="space-y-6">
          <Seccion id="goles" titulo="Goles esperados" retraso={0.1}>
            <div className="grid grid-cols-2 gap-4">
              {(['local', 'visitante'] as const).map((l) => (
                <div key={l} className="rounded-2xl border bg-background/40 p-4 text-center">
                  <p className="truncate text-xs text-muted-foreground">{l === 'local' ? L : V}</p>
                  <p className={cn('num text-4xl font-extrabold', l === 'local' ? 'text-local' : 'text-visitante')}>
                    {formato.dec2(d.goles_esperados[l])}
                  </p>
                </div>
              ))}
            </div>
          </Seccion>
          <Seccion id="top" titulo="Marcadores más probables" retraso={0.15}>
            <TopMarcadores marcadores={d.top_marcadores} />
          </Seccion>
        </div>
      </div>

      <Seccion
        id="porque"
        titulo="¿Por qué el modelo piensa eso?"
        descripcion="Los factores que más pesan, con los números que vio el modelo para este partido."
        retraso={0.2}
      >
        <Factores factores={d.factores} local={L} visitante={V} />
        <p className="mt-4 text-xs text-muted-foreground">
          Elo actual: {L} {formato.entero(d.elo.local)} · {V} {formato.entero(d.elo.visitante)}. Ordenados de mayor a
          menor influencia.
        </p>
      </Seccion>

      <div className="flex flex-wrap justify-center gap-3">
        <Button nativeButton={false} variant="outline" className="rounded-full" render={<Link to="/" />}>
          <ArrowLeft aria-hidden /> Otro partido
        </Button>
        <Button
          nativeButton={false}
          variant="outline"
          className="rounded-full"
          render={<Link to={urlCaraACara(d.tipo, d.local.id, d.visitante.id)} />}
        >
          <Swords aria-hidden /> Cara a cara
        </Button>
        <CompartirEnlace />
      </div>
    </div>
  )
}

export default function Prediccion() {
  const [params] = useSearchParams()
  const solicitud = useMemo(() => leerPrediccion(params), [params])
  const { data, error, isPending, refetch } = usePrediccion(solicitud)

  if (!solicitud) {
    return (
      <EstadoVacio
        className="mx-auto mt-6 max-w-lg"
        titulo="Falta elegir el partido"
        descripcion="Elige el local y el visitante en el inicio para ver la predicción."
        accion={
          <Button nativeButton={false} render={<Link to="/" />}>
            Ir al inicio
          </Button>
        }
      />
    )
  }
  if (isPending) return <Esqueleto />
  if (error) {
    return (
      <EstadoError
        className="mx-auto mt-6 max-w-xl"
        titulo="No se pudo calcular la predicción"
        error={error}
        reintentar={() => void refetch()}
      />
    )
  }
  return <Contenido d={data} />
}
