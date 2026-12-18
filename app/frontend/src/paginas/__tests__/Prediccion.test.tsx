import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'

import Prediccion from '@/paginas/Prediccion'
import respuesta from '@/test/fixtures/prediccion-colombia-argentina.json'

function montar(url: string) {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={cliente}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route path="/prediccion" element={<Prediccion />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const URL_OK = '/prediccion?tipo=seleccion&local=Colombia&visitante=Argentina&sede=neutral&torneo=FIFA+World+Cup'

afterEach(() => vi.unstubAllGlobals())

describe('página de predicción', () => {
  it('pide la predicción y muestra probabilidades, mapa, marcadores y factores', async () => {
    const fetch = vi.fn(() => Promise.resolve(new Response(JSON.stringify(respuesta))))
    vi.stubGlobal('fetch', fetch)
    montar(URL_OK)

    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent(/Colombia.*Argentina/)
    const [, init] = fetch.mock.calls[0] as unknown as [string, RequestInit]
    expect(JSON.parse(init.body as string)).toMatchObject({
      local: 'Colombia',
      visitante: 'Argentina',
      sede: 'neutral',
    })

    expect(screen.getAllByRole('figure')[0].getAttribute('aria-label')?.replace(/\s/g, ' ')).toContain(
      'Gana Argentina: 53,7 %',
    )
    expect(screen.getAllByRole('button', { name: /^\d a \d:/ })).toHaveLength(36)
    expect(screen.getByRole('heading', { name: /Marcadores más probables/ })).toBeInTheDocument()
    const factores = screen.getByRole('heading', { name: /Por qué el modelo/ }).closest('section')!
    expect(within(factores).getByText(/Fuerza \(Elo\)/)).toBeInTheDocument()
  })

  it('muestra el error del servidor si un equipo no existe', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() =>
        Promise.resolve(
          new Response(JSON.stringify({ detail: "No se encontró el equipo 'Atlantis'." }), { status: 404 }),
        ),
      ),
    )
    montar('/prediccion?tipo=seleccion&local=Atlantis&visitante=Brazil')
    expect(await screen.findByText("No se encontró el equipo 'Atlantis'.")).toBeInTheDocument()
    expect(screen.getByText('No se pudo calcular la predicción')).toBeInTheDocument()
  })

  it('pide elegir equipos si la URL está incompleta', () => {
    vi.stubGlobal('fetch', vi.fn())
    montar('/prediccion')
    expect(screen.getByRole('link', { name: 'Ir al inicio' })).toBeInTheDocument()
  })
})
