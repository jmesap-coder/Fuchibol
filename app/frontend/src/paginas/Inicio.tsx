import { motion } from 'framer-motion'
import { ArrowLeftRight, ChevronDown, Globe2, Shield, Sparkles } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'

import { Insignia } from '@/components/comunes/Insignia'
import { SelectorEquipo } from '@/components/SelectorEquipo'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { useSalud, useTorneos } from '@/hooks/consultas'
import { formato } from '@/lib/formato'
import type { Equipo, Sede, TipoEquipo } from '@/lib/tipos'
import { urlPrediccion } from '@/lib/url'
import { cn } from '@/lib/utils'

const DESTACADOS: {
  tipo: TipoEquipo
  local: [string, string, string]
  visitante: [string, string, string]
  extra?: Record<string, string>
}[] = [
  {
    tipo: 'seleccion',
    local: ['Colombia', 'Colombia', 'co'],
    visitante: ['Argentina', 'Argentina', 'ar'],
    extra: { sede: 'local', torneo: 'FIFA World Cup qualification' },
  },
  { tipo: 'seleccion', local: ['Spain', 'España', 'es'], visitante: ['France', 'Francia', 'fr'] },
  { tipo: 'club', local: ['ESP|Real Madrid', 'Real Madrid', 'es'], visitante: ['ESP|Barcelona', 'Barcelona', 'es'] },
  { tipo: 'club', local: ['ENG|Arsenal', 'Arsenal', 'gb-eng'], visitante: ['ENG|Chelsea', 'Chelsea', 'gb-eng'] },
  {
    tipo: 'club',
    local: ['ARG|Boca Juniors', 'Boca Juniors', 'ar'],
    visitante: ['ARG|River Plate', 'River Plate', 'ar'],
  },
]

const SEDES: { valor: Sede; texto: string }[] = [
  { valor: 'local', texto: 'Local en casa' },
  { valor: 'neutral', texto: 'Neutral' },
  { valor: 'visitante', texto: 'Visitante en casa' },
]

function Segmentado<T extends string>({
  etiqueta,
  opciones,
  valor,
  onCambio,
  className,
}: {
  etiqueta: string
  opciones: { valor: T; texto: string; icono?: React.ReactNode }[]
  valor: T
  onCambio: (v: T) => void
  className?: string
}) {
  return (
    <div role="radiogroup" aria-label={etiqueta} className={cn('inline-flex rounded-full bg-muted p-1', className)}>
      {opciones.map((o) => {
        const activo = o.valor === valor
        return (
          <button
            key={o.valor}
            type="button"
            role="radio"
            aria-checked={activo}
            onClick={() => onCambio(o.valor)}
            onKeyDown={(e) => {
              const i = opciones.findIndex((x) => x.valor === valor)
              const paso = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
              if (paso) {
                e.preventDefault()
                const sig = opciones[(i + paso + opciones.length) % opciones.length]
                onCambio(sig.valor)
                ;(
                  e.currentTarget.parentElement?.querySelectorAll('button')[opciones.indexOf(sig)] as HTMLButtonElement
                )?.focus()
              }
            }}
            tabIndex={activo ? 0 : -1}
            className={cn(
              'relative inline-flex min-w-0 flex-1 items-center justify-center gap-2 rounded-full px-2.5 py-2 text-[13px] leading-tight font-medium transition-colors sm:px-4 sm:text-sm',
              activo ? 'text-foreground' : 'text-muted-foreground hover:text-foreground',
            )}
          >
            {activo && (
              <motion.span
                layoutId={`seg-${etiqueta}`}
                className="absolute inset-0 rounded-full bg-background shadow-sm ring-1 ring-foreground/5"
                transition={{ type: 'spring', stiffness: 500, damping: 38 }}
              />
            )}
            <span className="relative inline-flex items-center gap-2">
              {o.icono}
              {o.texto}
            </span>
          </button>
        )
      })}
    </div>
  )
}

export default function Inicio() {
  const navegar = useNavigate()
  const { data: salud } = useSalud()
  const { data: torneos } = useTorneos()
  const [tipo, setTipo] = useState<TipoEquipo>('seleccion')
  const [local, setLocal] = useState<Equipo | null>(null)
  const [visitante, setVisitante] = useState<Equipo | null>(null)
  const [sede, setSede] = useState<Sede>('neutral')
  const [torneo, setTorneo] = useState('FIFA World Cup')
  const [verCuotas, setVerCuotas] = useState(false)
  const [cuotas, setCuotas] = useState(['', '', ''])

  const paisLocal = tipo === 'club' && local ? local.id.split('|')[0] : undefined
  const cuotasNum = cuotas.map((c) => Number(c.replace(',', '.')))
  const cuotasValidas = cuotas.every((c) => c === '') || cuotasNum.every((c) => c > 1)
  const listo = Boolean(local && visitante && local.id !== visitante.id && cuotasValidas)

  function cambiarTipo(t: TipoEquipo) {
    setTipo(t)
    setLocal(null)
    setVisitante(null)
  }

  function cambiarLocal(e: Equipo) {
    setLocal(e)
    if (tipo === 'club' && visitante && visitante.id.split('|')[0] !== e.id.split('|')[0]) setVisitante(null)
  }

  function intercambiar() {
    setLocal(visitante)
    setVisitante(local)
    if (sede !== 'neutral') setSede(sede === 'local' ? 'visitante' : 'local')
  }

  function enviar(ev: FormEvent) {
    ev.preventDefault()
    if (!local || !visitante) return
    navegar(
      urlPrediccion({
        tipo,
        local: local.id,
        visitante: visitante.id,
        sede: tipo === 'seleccion' ? sede : 'local',
        torneo,
        liga: tipo === 'club' ? local.liga : null,
        cuotas: tipo === 'club' && cuotas.every((c) => c !== '') ? (cuotasNum as [number, number, number]) : null,
      }),
    )
  }

  return (
    <div className="space-y-10">
      <section className="space-y-4 pt-2 text-center md:pt-6">
        <motion.p
          initial={{ opacity: 0, y: 6 }}
          animate={{ opacity: 1, y: 0 }}
          className="mx-auto inline-flex items-center gap-2 rounded-full bg-primary/10 px-3 py-1 text-xs font-semibold text-primary"
        >
          <Sparkles aria-hidden className="size-3.5" />
          {salud?.estado === 'ok'
            ? `${formato.entero(salud.modelos.selecciones.n_equipos)} selecciones y ${formato.entero(salud.modelos.clubes.n_equipos)} clubes`
            : 'Modelos de selecciones y clubes'}
        </motion.p>
        <motion.h1
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.05 }}
          className="text-4xl font-extrabold sm:text-5xl md:text-6xl"
        >
          ¿Quién gana <span className="text-primary">el partido</span>?
        </motion.h1>
        <motion.p
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.1 }}
          className="mx-auto max-w-2xl text-base text-muted-foreground md:text-lg"
        >
          Probabilidades de victoria, empate y derrota, marcadores más probables y una explicación clara de cada
          predicción, con modelos validados en miles de partidos.
        </motion.p>
      </section>

      <motion.form
        onSubmit={enviar}
        initial={{ opacity: 0, y: 14 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ delay: 0.15 }}
        aria-labelledby="titulo-form"
        className="mx-auto max-w-3xl space-y-6 rounded-3xl border bg-card/80 p-4 shadow-xl shadow-black/5 backdrop-blur sm:p-6"
      >
        <div className="flex flex-col items-center justify-between gap-4 sm:flex-row">
          <h2 id="titulo-form" className="text-lg font-bold">
            Arma el partido
          </h2>
          <Segmentado
            etiqueta="Tipo de partido"
            valor={tipo}
            onCambio={cambiarTipo}
            className="w-full sm:w-auto"
            opciones={[
              { valor: 'seleccion', texto: 'Selecciones', icono: <Globe2 aria-hidden className="size-4" /> },
              { valor: 'club', texto: 'Clubes', icono: <Shield aria-hidden className="size-4" /> },
            ]}
          />
        </div>

        <div className="grid items-end gap-3 sm:grid-cols-[1fr_auto_1fr]">
          <SelectorEquipo
            key={`l-${tipo}`}
            tipo={tipo}
            etiqueta="Local"
            valor={local}
            onCambio={cambiarLocal}
            excluir={visitante?.id}
          />
          <Button
            type="button"
            variant="outline"
            size="icon"
            onClick={intercambiar}
            disabled={!local && !visitante}
            aria-label="Intercambiar local y visitante"
            className="mx-auto mb-4 rounded-full"
          >
            <ArrowLeftRight aria-hidden className="rotate-90 sm:rotate-0" />
          </Button>
          <SelectorEquipo
            key={`v-${tipo}`}
            tipo={tipo}
            etiqueta="Visitante"
            valor={visitante}
            onCambio={setVisitante}
            pais={paisLocal}
            excluir={local?.id}
            acento="visitante"
          />
        </div>

        {tipo === 'seleccion' ? (
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="min-w-0 space-y-2">
              <span className="text-xs font-semibold tracking-wider text-muted-foreground uppercase">Sede</span>
              <Segmentado etiqueta="Sede" valor={sede} onCambio={setSede} opciones={SEDES} className="flex w-full" />
            </div>
            <div className="space-y-2">
              <Label htmlFor="torneo" className="text-xs font-semibold tracking-wider text-muted-foreground uppercase">
                Torneo
              </Label>
              <Select
                value={torneo}
                onValueChange={(v) => v && setTorneo(v)}
                items={Object.fromEntries((torneos ?? []).map((t) => [t.codigo, t.nombre]))}
              >
                <SelectTrigger id="torneo" className="h-10 w-full rounded-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {(torneos ?? []).map((t) => (
                    <SelectItem key={t.codigo} value={t.codigo}>
                      {t.nombre}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <p className="text-sm text-muted-foreground">
              {local
                ? `Partido de ${local.liga_nombre ?? 'liga'} (${local.pais}) en el estadio de ${local.nombre}.`
                : 'El modelo predice partidos de liga: el visitante debe ser del mismo país que el local.'}
            </p>
            <button
              type="button"
              onClick={() => setVerCuotas((v) => !v)}
              aria-expanded={verCuotas}
              aria-controls="cuotas"
              className="inline-flex items-center gap-1 text-sm font-medium text-primary"
            >
              Tengo las cuotas del partido (opcional)
              <ChevronDown aria-hidden className={cn('size-4 transition-transform', verCuotas && 'rotate-180')} />
            </button>
            {verCuotas && (
              <fieldset id="cuotas" className="grid grid-cols-3 gap-3">
                <legend className="mb-2 text-xs text-muted-foreground">
                  Cuotas decimales. Si las das, las probabilidades finales salen del mercado (como en el reporte).
                </legend>
                {['Local (1)', 'Empate (X)', 'Visitante (2)'].map((t, i) => (
                  <div key={t} className="space-y-1">
                    <Label htmlFor={`cuota-${i}`} className="text-xs">
                      {t}
                    </Label>
                    <Input
                      id={`cuota-${i}`}
                      inputMode="decimal"
                      placeholder="2,10"
                      value={cuotas[i]}
                      aria-invalid={cuotas[i] !== '' && !(cuotasNum[i] > 1)}
                      onChange={(e) => setCuotas((c) => c.map((x, j) => (j === i ? e.target.value : x)))}
                    />
                  </div>
                ))}
              </fieldset>
            )}
            {!cuotasValidas && (
              <p role="alert" className="text-sm text-destructive">
                Las cuotas deben ser números mayores que 1.
              </p>
            )}
          </div>
        )}

        <Button
          type="submit"
          size="lg"
          disabled={!listo}
          className="h-12 w-full rounded-full text-base font-semibold disabled:bg-muted disabled:text-muted-foreground disabled:opacity-100"
        >
          Ver predicción
        </Button>
      </motion.form>

      <section aria-labelledby="destacados" className="mx-auto max-w-3xl space-y-3">
        <h2 id="destacados" className="text-sm font-semibold tracking-wider text-muted-foreground uppercase">
          Partidos destacados
        </h2>
        <ul className="grid gap-2 sm:grid-cols-2">
          {DESTACADOS.map((d) => (
            <li key={d.local[0] + d.visitante[0]} className="min-w-0">
              <button
                type="button"
                onClick={() =>
                  navegar(
                    urlPrediccion({
                      tipo: d.tipo,
                      local: d.local[0],
                      visitante: d.visitante[0],
                      sede: (d.extra?.sede as Sede) ?? 'neutral',
                      torneo: d.extra?.torneo ?? 'FIFA World Cup',
                    }),
                  )
                }
                className="flex w-full items-center gap-3 rounded-2xl border bg-card px-4 py-3 text-left text-sm transition-all hover:-translate-y-0.5 hover:border-primary/40 hover:bg-accent/60"
              >
                <Insignia nombre={d.local[1]} bandera={d.local[2]} tipo={d.tipo} tamano={24} />
                <span className="truncate font-medium">{d.local[1]}</span>
                <span className="text-xs text-muted-foreground">vs</span>
                <span className="truncate font-medium">{d.visitante[1]}</span>
                <Insignia nombre={d.visitante[1]} bandera={d.visitante[2]} tipo={d.tipo} tamano={24} />
                <span className="ml-auto text-xs text-muted-foreground">
                  {d.tipo === 'club' ? 'Clubes' : 'Selecciones'}
                </span>
              </button>
            </li>
          ))}
        </ul>
      </section>
    </div>
  )
}
