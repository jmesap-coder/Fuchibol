import { Check, ChevronsUpDown, Loader2 } from 'lucide-react'
import { useId, useState } from 'react'

import { Insignia } from '@/components/comunes/Insignia'
import { Command, CommandEmpty, CommandGroup, CommandInput, CommandItem, CommandList } from '@/components/ui/command'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import { Skeleton } from '@/components/ui/skeleton'
import { useBuscarEquipos } from '@/hooks/consultas'
import { useDebounce } from '@/hooks/useDebounce'
import { subtitulo } from '@/lib/equipos'
import { formato } from '@/lib/formato'
import type { Equipo, TipoEquipo } from '@/lib/tipos'
import { cn } from '@/lib/utils'

interface Props {
  tipo: TipoEquipo
  etiqueta: string
  valor: Equipo | null
  onCambio: (e: Equipo) => void
  /** Solo clubes: restringe la búsqueda a un país (código, p. ej. ENG). */
  pais?: string
  excluir?: string
  acento?: 'local' | 'visitante'
}

export function SelectorEquipo({ tipo, etiqueta, valor, onCambio, pais, excluir, acento = 'local' }: Props) {
  const [abierto, setAbierto] = useState(false)
  const [q, setQ] = useState('')
  const qDeb = useDebounce(q.trim(), 180)
  const { data, isFetching, isError } = useBuscarEquipos(tipo, qDeb, pais, abierto)
  const idEtiqueta = useId()
  const equipos = (data?.equipos ?? []).filter((e) => e.id !== excluir)
  // cmdk no vuelve a resaltar nada cuando cambian los resultados del servidor: sin esto, Enter no elegiría.
  const [resaltado, setResaltado] = useState('')
  const valorResaltado = equipos.some((e) => e.id === resaltado) ? resaltado : (equipos[0]?.id ?? '')
  const placeholder =
    tipo === 'seleccion' ? 'Busca una selección' : pais ? 'Busca un club del mismo país' : 'Busca un club'

  return (
    <div className="flex min-w-0 flex-col gap-2">
      <span
        id={idEtiqueta}
        className="flex items-center gap-2 text-xs font-semibold tracking-wider text-muted-foreground uppercase"
      >
        <span aria-hidden className={cn('size-2 rounded-full', acento === 'local' ? 'bg-local' : 'bg-visitante')} />
        {etiqueta}
      </span>
      <Popover
        open={abierto}
        onOpenChange={(o) => {
          setAbierto(o)
          if (!o) setQ('')
        }}
      >
        <PopoverTrigger
          aria-labelledby={idEtiqueta}
          aria-describedby={valor ? undefined : `${idEtiqueta}-vacio`}
          className={cn(
            'group flex h-[4.5rem] w-full items-center gap-3 rounded-2xl border bg-card px-3.5 text-left shadow-sm transition-colors outline-none hover:bg-accent/60 focus-visible:ring-2 focus-visible:ring-ring',
            abierto && 'ring-2 ring-ring',
          )}
        >
          {valor ? (
            <>
              <Insignia nombre={valor.nombre} bandera={valor.bandera} tipo={valor.tipo} tamano={40} />
              <span className="min-w-0 flex-1">
                <span className="block truncate text-base font-semibold">{valor.nombre}</span>
                <span className="block truncate text-xs text-muted-foreground">{subtitulo(valor)}</span>
              </span>
            </>
          ) : (
            <span id={`${idEtiqueta}-vacio`} className="flex-1 text-sm text-muted-foreground">
              {placeholder}
            </span>
          )}
          <ChevronsUpDown aria-hidden className="size-4 shrink-0 text-muted-foreground" />
        </PopoverTrigger>
        <PopoverContent align="start" className="w-(--anchor-width) min-w-72 p-0">
          <Command
            shouldFilter={false}
            label={`Buscar ${etiqueta.toLowerCase()}`}
            value={valorResaltado}
            onValueChange={setResaltado}
          >
            <CommandInput
              placeholder={placeholder}
              value={q}
              onValueChange={setQ}
              aria-label={`Buscar ${etiqueta.toLowerCase()}`}
            />
            <CommandList aria-busy={isFetching}>
              {!data && isFetching && (
                <div className="space-y-2 p-2" aria-hidden>
                  {Array.from({ length: 5 }, (_, i) => (
                    <div key={i} className="flex items-center gap-3">
                      <Skeleton className="size-7 rounded-full" />
                      <Skeleton className="h-4 flex-1" />
                    </div>
                  ))}
                </div>
              )}
              {isError && <p className="p-3 text-sm text-destructive">No se pudo buscar. Revisa la conexión.</p>}
              {data && (
                <CommandEmpty>{qDeb ? `Sin resultados para «${qDeb}».` : 'No hay equipos disponibles.'}</CommandEmpty>
              )}
              {equipos.length > 0 && (
                <CommandGroup
                  heading={
                    <span className="flex items-center justify-between">
                      {qDeb ? 'Resultados' : 'Más fuertes por Elo'}
                      {isFetching && <Loader2 aria-label="Buscando" className="size-3 animate-spin" />}
                    </span>
                  }
                >
                  {equipos.map((e) => (
                    <CommandItem
                      key={e.id}
                      value={e.id}
                      onSelect={() => {
                        onCambio(e)
                        setAbierto(false)
                        setQ('')
                      }}
                      className="gap-3 py-2"
                    >
                      <Insignia nombre={e.nombre} bandera={e.bandera} tipo={e.tipo} tamano={26} />
                      <span className="min-w-0 flex-1">
                        <span className="block truncate font-medium">{e.nombre}</span>
                        <span className="block truncate text-xs text-muted-foreground">{subtitulo(e)}</span>
                      </span>
                      <span className="num text-xs text-muted-foreground">{formato.entero(e.elo)}</span>
                      {valor?.id === e.id && <Check aria-hidden className="size-4 text-primary" />}
                    </CommandItem>
                  ))}
                </CommandGroup>
              )}
            </CommandList>
          </Command>
        </PopoverContent>
      </Popover>
    </div>
  )
}
