import { Link } from 'react-router'

import { Insignia } from '@/components/comunes/Insignia'
import { formato, TEXTO_RESULTADO } from '@/lib/formato'
import type { Partido, TipoEquipo } from '@/lib/tipos'
import { urlEquipo } from '@/lib/url'
import { cn } from '@/lib/utils'

const COLOR = { G: 'bg-exito text-black/80', E: 'bg-empate text-black/80', P: 'bg-destructive text-white' }
const CONDICION = { local: 'Local', visitante: 'Visitante', neutral: 'Neutral' }

export function ListaPartidos({ partidos, tipo }: { partidos: Partido[]; tipo: TipoEquipo }) {
  return (
    <ul className="divide-y">
      {partidos.map((p, i) => (
        <li key={`${p.fecha}-${p.rival.id}-${i}`} className="flex items-center gap-3 py-3">
          <span
            className={cn('grid size-7 shrink-0 place-items-center rounded-lg text-xs font-bold', COLOR[p.resultado])}
            aria-label={TEXTO_RESULTADO[p.resultado]}
            title={TEXTO_RESULTADO[p.resultado]}
          >
            {p.resultado}
          </span>
          <span className="num w-11 shrink-0 text-center text-base font-bold sm:w-14">
            {p.goles_favor}–{p.goles_contra}
          </span>
          <span className="flex min-w-0 flex-1 items-center gap-2.5">
            <Insignia nombre={p.rival.nombre} bandera={p.rival.bandera} tipo={tipo} tamano={24} />
            <span className="min-w-0">
              <Link to={urlEquipo(tipo, p.rival.id)} className="block truncate font-medium hover:underline">
                <span className="sr-only">contra </span>
                {p.rival.nombre}
              </Link>
              <span className="block truncate text-xs text-muted-foreground">
                <span className="sm:hidden">{formato.fechaCorta(p.fecha)} · </span>
                {CONDICION[p.condicion]} · {p.competicion}
              </span>
            </span>
          </span>
          <span className="num hidden shrink-0 text-right text-xs text-muted-foreground sm:block">
            Elo rival {formato.entero(p.elo_rival_antes)}
          </span>
          <time
            dateTime={p.fecha}
            className="num hidden w-24 shrink-0 text-right text-xs text-muted-foreground sm:block"
          >
            {formato.fechaCorta(p.fecha)}
          </time>
        </li>
      ))}
    </ul>
  )
}
