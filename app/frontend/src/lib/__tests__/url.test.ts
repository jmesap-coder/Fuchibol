import { describe, expect, it } from 'vitest'

import { leerPrediccion, urlCaraACara, urlEquipo, urlPrediccion } from '@/lib/url'

describe('urlPrediccion / leerPrediccion', () => {
  it('hace ida y vuelta para selecciones', () => {
    const s = {
      tipo: 'seleccion',
      local: 'Colombia',
      visitante: 'Argentina',
      sede: 'local',
      torneo: 'Copa América',
    } as const
    const url = urlPrediccion(s)
    expect(url.startsWith('/prediccion?')).toBe(true)
    expect(leerPrediccion(new URLSearchParams(url.split('?')[1]))).toEqual(s)
  })

  it('hace ida y vuelta para clubes con cuotas', () => {
    const s = {
      tipo: 'club',
      local: 'ENG|Arsenal',
      visitante: 'ENG|Chelsea',
      liga: 'E0',
      cuotas: [1.8, 3.6, 4.5] as [number, number, number],
    } as const
    const q = new URLSearchParams(urlPrediccion(s).split('?')[1])
    expect(leerPrediccion(q)).toEqual(s)
  })

  it('usa sede neutral y Mundial por defecto', () => {
    const q = new URLSearchParams({ tipo: 'seleccion', local: 'Spain', visitante: 'France' })
    expect(leerPrediccion(q)).toMatchObject({ sede: 'neutral', torneo: 'FIFA World Cup' })
  })

  it('descarta cuotas inválidas', () => {
    const q = new URLSearchParams({ tipo: 'club', local: 'a', visitante: 'b', cuotas: '1.5,0.9,3' })
    expect(leerPrediccion(q)?.cuotas).toBeNull()
  })

  it('devuelve null si falta algo o el tipo no existe', () => {
    expect(leerPrediccion(new URLSearchParams({ tipo: 'seleccion', local: 'Spain' }))).toBeNull()
    expect(leerPrediccion(new URLSearchParams({ tipo: 'otro', local: 'a', visitante: 'b' }))).toBeNull()
  })
})

describe('otras rutas', () => {
  it('codifica los ids de club', () => {
    expect(urlEquipo('club', 'ESP|Real Madrid')).toBe('/equipo/club/ESP%7CReal%20Madrid')
    expect(urlCaraACara('club', 'ESP|Real Madrid', 'ESP|Barcelona')).toContain('local=ESP%7CReal+Madrid')
  })
})
