import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { SelectorEquipo } from '@/components/SelectorEquipo'
import type { Equipo } from '@/lib/tipos'

const equipo = (id: string, nombre: string, elo: number): Equipo =>
  ({
    id,
    tipo: 'seleccion',
    nombre,
    pais: nombre,
    bandera: 'co',
    confederacion: 'CONMEBOL',
    liga: null,
    liga_nombre: null,
    elo,
    ultimo_partido: '2026-11-17',
    activo: true,
    fifa: true,
  }) as Equipo

function montar(props: Partial<Parameters<typeof SelectorEquipo>[0]> = {}) {
  const onCambio = vi.fn()
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={cliente}>
      <SelectorEquipo tipo="seleccion" etiqueta="Local" valor={null} onCambio={onCambio} {...props} />
    </QueryClientProvider>,
  )
  return { onCambio }
}

afterEach(() => vi.unstubAllGlobals())

describe('SelectorEquipo', () => {
  it('busca en el servidor y devuelve el equipo elegido', async () => {
    const fetch = vi.fn((url: string) => {
      const q = new URL(url, 'http://x').searchParams.get('q') ?? ''
      const todos = [equipo('Argentina', 'Argentina', 2237), equipo('Colombia', 'Colombia', 2050)]
      const equipos = todos.filter((e) => e.nombre.toLowerCase().startsWith(q.toLowerCase()))
      return Promise.resolve(new Response(JSON.stringify({ total: equipos.length, equipos })))
    })
    vi.stubGlobal('fetch', fetch)
    const u = userEvent.setup()
    const { onCambio } = montar()

    const disparador = screen.getByRole('button', { name: 'Local' })
    expect(disparador).toHaveAccessibleDescription('Busca una selección')
    await u.click(disparador)
    expect(await screen.findByText('Argentina')).toBeInTheDocument()

    await u.type(screen.getByRole('combobox', { name: 'Buscar local' }), 'col')
    await waitFor(() => expect(screen.queryByText('Argentina')).not.toBeInTheDocument())
    await u.click(screen.getByRole('option', { name: /Colombia/ }))

    expect(onCambio).toHaveBeenCalledWith(expect.objectContaining({ id: 'Colombia' }))
    expect(fetch).toHaveBeenLastCalledWith(expect.stringContaining('q=col'), expect.anything())
  })

  // La regresión real (cmdk sin elemento resaltado tras una búsqueda) solo se reproduce en un
  // navegador: la cubre scripts/e2e-teclado.mjs.
  it('con teclado, Enter elige el primer resultado de la búsqueda', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        const q = new URL(url, 'http://x').searchParams.get('q') ?? ''
        const todos = [equipo('Argentina', 'Argentina', 2237), equipo('Colombia', 'Colombia', 2050)]
        const equipos = todos.filter((e) => e.nombre.toLowerCase().startsWith(q.toLowerCase()))
        return Promise.resolve(new Response(JSON.stringify({ total: equipos.length, equipos })))
      }),
    )
    const u = userEvent.setup()
    const { onCambio } = montar()
    screen.getByRole('button', { name: 'Local' }).focus()
    await u.keyboard('{Enter}')
    await screen.findByText('Argentina')
    await u.keyboard('col')
    await waitFor(() => expect(screen.queryByText('Argentina')).not.toBeInTheDocument())
    await u.keyboard('{Enter}')
    expect(onCambio).toHaveBeenCalledWith(expect.objectContaining({ id: 'Colombia' }))
  })

  it('no ofrece el equipo excluido (el rival ya elegido)', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() =>
        Promise.resolve(
          new Response(
            JSON.stringify({
              total: 2,
              equipos: [equipo('Argentina', 'Argentina', 2237), equipo('Colombia', 'Colombia', 2050)],
            }),
          ),
        ),
      ),
    )
    const u = userEvent.setup()
    montar({ excluir: 'Argentina' })
    await u.click(screen.getByRole('button', { name: 'Local' }))
    expect(await screen.findByText('Colombia')).toBeInTheDocument()
    expect(screen.queryByText('Argentina')).not.toBeInTheDocument()
  })

  it('muestra un error si la búsqueda falla', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.reject(new TypeError('sin red'))),
    )
    const u = userEvent.setup()
    montar()
    await u.click(screen.getByRole('button', { name: 'Local' }))
    expect(await screen.findByText(/No se pudo buscar/)).toBeInTheDocument()
  })

  it('muestra el equipo seleccionado', () => {
    vi.stubGlobal('fetch', vi.fn())
    montar({ valor: equipo('Colombia', 'Colombia', 2050) })
    expect(screen.getByRole('button', { name: 'Local' })).toHaveTextContent('Colombia')
  })
})
