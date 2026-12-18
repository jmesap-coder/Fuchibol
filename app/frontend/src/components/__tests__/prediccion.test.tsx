import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { FormaReciente } from '@/components/FormaReciente'
import { BarraProbabilidades } from '@/components/prediccion/BarraProbabilidades'
import { MapaCalor } from '@/components/prediccion/MapaCalor'
import { MedidorConfianza } from '@/components/prediccion/MedidorConfianza'

const limpio = (s: string | null) => (s ?? '').replace(/\s/g, ' ')

describe('BarraProbabilidades', () => {
  const p = { local: 0.177, empate: 0.286, visitante: 0.537 }

  it('describe las tres probabilidades para lectores de pantalla', () => {
    render(<BarraProbabilidades p={p} nombres={{ local: 'Colombia', visitante: 'Argentina' }} />)
    const figura = screen.getByRole('figure')
    expect(limpio(figura.getAttribute('aria-label'))).toContain('Gana Colombia: 17,7 %')
    expect(limpio(figura.getAttribute('aria-label'))).toContain('Empate: 28,6 %')
    expect(limpio(figura.getAttribute('aria-label'))).toContain('Gana Argentina: 53,7 %')
  })

  it('muestra los nombres de los equipos', () => {
    render(<BarraProbabilidades p={p} nombres={{ local: 'Colombia', visitante: 'Argentina' }} />)
    expect(screen.getByText('Colombia')).toBeInTheDocument()
    expect(screen.getByText('Argentina')).toBeInTheDocument()
  })

  it('en modo compacto no muestra las cifras grandes', () => {
    render(<BarraProbabilidades compacta p={p} nombres={{ local: 'Colombia', visitante: 'Argentina' }} />)
    expect(screen.queryByText('Colombia')).not.toBeInTheDocument()
    expect(screen.getByRole('figure')).toBeInTheDocument()
  })
})

describe('MapaCalor', () => {
  const matriz = Array.from({ length: 6 }, (_, i) =>
    Array.from({ length: 6 }, (_, j) => (i === 1 && j === 0 ? 0.12 : 0.02)),
  )

  it('tiene una casilla accesible por marcador, de 0-0 a 5-5', () => {
    render(<MapaCalor matriz={matriz} local="Arsenal" visitante="Chelsea" fuera={0.017} />)
    expect(screen.getAllByRole('button')).toHaveLength(36)
    expect(limpio(screen.getByRole('button', { name: /^1 a 0/ }).getAttribute('aria-label'))).toBe('1 a 0: 12,0 %')
  })

  it('anuncia el marcador al recibir el foco', () => {
    render(<MapaCalor matriz={matriz} local="Arsenal" visitante="Chelsea" fuera={0.017} />)
    fireEvent.focus(screen.getByRole('button', { name: /^1 a 0/ }))
    expect(limpio(screen.getByText(/Arsenal 1 – 0 Chelsea/).textContent)).toBe('Arsenal 1 – 0 Chelsea: 12,0 %')
  })

  it('muestra la probabilidad de marcadores fuera de la tabla', () => {
    render(<MapaCalor matriz={matriz} local="Arsenal" visitante="Chelsea" fuera={0.017} />)
    expect(limpio(screen.getByText(/6 goles o más/).textContent)).toContain('1,7 %')
  })
})

describe('MedidorConfianza', () => {
  it.each([
    ['alta', '3 de 3'],
    ['media', '2 de 3'],
    ['baja', '1 de 3'],
  ] as const)('nivel %s', (nivel, texto) => {
    render(<MedidorConfianza confianza={{ nivel, puntuacion: 0.3, margen: 0.1, descripcion: 'x' }} />)
    expect(screen.getByRole('img')).toHaveAccessibleName(`Confianza ${nivel}: ${texto}`)
  })
})

describe('FormaReciente', () => {
  it('lee los resultados en orden', () => {
    render(<FormaReciente forma={['G', 'E', 'P']} />)
    expect(screen.getByRole('list')).toHaveAccessibleName(
      'Últimos resultados, del más reciente al más antiguo: ganó, empató, perdió',
    )
  })

  it('tiene estado vacío', () => {
    render(<FormaReciente forma={[]} />)
    expect(screen.getByText('Sin partidos')).toBeInTheDocument()
  })
})
