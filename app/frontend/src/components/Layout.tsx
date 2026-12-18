import { BarChart3, Home, Info, Moon, Sun, Swords, Trophy } from 'lucide-react'
import { useEffect } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'

import { Logo } from '@/components/comunes/Logo'
import { Button } from '@/components/ui/button'
import { useSalud } from '@/hooks/consultas'
import { formato } from '@/lib/formato'
import { useTema } from '@/lib/tema'
import { cn } from '@/lib/utils'

const NAV = [
  { a: '/', texto: 'Inicio', icono: Home, fin: true },
  { a: '/cara-a-cara', texto: 'Cara a cara', icono: Swords },
  { a: '/ligas', texto: 'Ligas', icono: Trophy },
  { a: '/acerca', texto: 'El modelo', icono: BarChart3 },
] as const

function BotonTema() {
  const { tema, alternar } = useTema()
  const oscuro = tema === 'oscuro'
  return (
    <Button
      variant="ghost"
      size="icon"
      className="size-10 rounded-full"
      onClick={alternar}
      aria-label={oscuro ? 'Cambiar a modo claro' : 'Cambiar a modo oscuro'}
      title={oscuro ? 'Modo claro' : 'Modo oscuro'}
    >
      {oscuro ? <Sun aria-hidden /> : <Moon aria-hidden />}
    </Button>
  )
}

function Pie() {
  const { data } = useSalud()
  return (
    <footer className="border-t pb-24 md:pb-0">
      <div className="mx-auto flex max-w-6xl flex-col gap-3 px-4 py-8 text-sm text-muted-foreground md:flex-row md:items-center md:justify-between">
        <p className="flex items-start gap-2">
          <Info aria-hidden className="mt-0.5 size-4 shrink-0" />
          <span>
            Probabilidades estimadas por modelos estadísticos.{' '}
            <strong className="font-medium text-foreground">No es un consejo de apuestas.</strong>
          </span>
        </p>
        {data?.estado === 'ok' && (
          <p className="num">
            Datos: selecciones hasta el {formato.fechaCorta(data.modelos.selecciones.datos_hasta ?? '')} · clubes hasta
            el {formato.fechaCorta(data.modelos.clubes.datos_hasta ?? '')}
          </p>
        )}
      </div>
    </footer>
  )
}

/** Vuelve arriba al cambiar de página (respetando los enlaces con ancla). */
function ArribaAlNavegar() {
  const { pathname } = useLocation()
  useEffect(() => {
    window.scrollTo({ top: 0 })
  }, [pathname])
  return null
}

export function Layout() {
  return (
    <div className="flex min-h-dvh flex-col">
      <ArribaAlNavegar />
      <a
        href="#contenido"
        className="sr-only z-50 rounded-md bg-primary px-3 py-2 text-primary-foreground focus:not-sr-only focus:fixed focus:top-3 focus:left-3"
      >
        Saltar al contenido
      </a>
      <header className="sticky top-0 z-40 border-b bg-background/75 backdrop-blur-xl supports-backdrop-filter:bg-background/60">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-4">
          <Link to="/" aria-label="FUCHIBOL, ir al inicio" className="rounded-md">
            <Logo />
          </Link>
          <nav aria-label="Principal" className="hidden md:block">
            <ul className="flex items-center gap-1">
              {NAV.map(({ a, texto, icono: Icono, ...r }) => (
                <li key={a}>
                  <NavLink
                    to={a}
                    end={'fin' in r}
                    className={({ isActive }) =>
                      cn(
                        'inline-flex items-center gap-2 rounded-full px-3.5 py-2 text-sm font-medium text-muted-foreground transition-colors hover:bg-accent hover:text-foreground',
                        isActive && 'bg-accent text-foreground',
                      )
                    }
                  >
                    <Icono aria-hidden className="size-4" />
                    {texto}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
          <BotonTema />
        </div>
      </header>

      <main id="contenido" tabIndex={-1} className="mx-auto w-full max-w-6xl flex-1 px-4 py-6 outline-none md:py-10">
        <Outlet />
      </main>

      <Pie />

      {/* Navegación inferior en móvil */}
      <nav
        aria-label="Principal (móvil)"
        className="fixed inset-x-0 bottom-0 z-40 border-t bg-background/85 pb-[env(safe-area-inset-bottom)] backdrop-blur-xl md:hidden"
      >
        <ul className="grid grid-cols-4">
          {NAV.map(({ a, texto, icono: Icono, ...r }) => (
            <li key={a}>
              <NavLink
                to={a}
                end={'fin' in r}
                className={({ isActive }) =>
                  cn(
                    'flex flex-col items-center gap-1 py-2.5 text-[11px] font-medium text-muted-foreground',
                    isActive && 'text-primary',
                  )
                }
              >
                <Icono aria-hidden className="size-5" />
                {texto}
              </NavLink>
            </li>
          ))}
        </ul>
      </nav>
    </div>
  )
}
