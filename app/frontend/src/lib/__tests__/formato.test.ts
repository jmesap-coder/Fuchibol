import { describe, expect, it } from 'vitest'

import { fechasLegibles, formato } from '@/lib/formato'

const limpio = (s: string) => s.replace(/\s/g, ' ')

describe('formato', () => {
  it('usa coma decimal y porcentajes en español', () => {
    expect(limpio(formato.pct(0.537))).toBe('54 %')
    expect(limpio(formato.pct1(0.1774))).toBe('17,7 %')
    expect(formato.dec2(1.254)).toBe('1,25')
  })

  it('formatea fechas sin desfase de zona horaria', () => {
    expect(formato.fecha('2026-11-17')).toBe('17 de noviembre de 2026')
  })

  it('reemplaza fechas ISO dentro de un texto', () => {
    expect(fechasLegibles('Los datos terminan el 2026-08-31.')).toBe('Los datos terminan el 31 de agosto de 2026.')
  })
})
