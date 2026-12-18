// Prueba de extremo a extremo, solo con teclado, en un navegador real:
// elegir local y visitante con el buscador, enviar y ver la predicción.
// Uso: npm run e2e  (con backend y frontend levantados; BASE=http://localhost:5173 por defecto)
import assert from 'node:assert/strict'

import { chromium } from 'playwright-core'

const BASE = process.env.BASE ?? 'http://localhost:5173'
const navegador = await chromium.launch({ channel: process.env.CANAL ?? 'msedge' })
const p = await navegador.newPage({ viewport: { width: 1280, height: 900 } })
const errores = []
p.on('console', (m) => m.type() === 'error' && errores.push(m.text()))

const foco = () =>
  p.evaluate(() => {
    const e = document.activeElement
    return { tag: e?.tagName, texto: (e?.getAttribute('aria-label') ?? e?.textContent ?? '').trim() }
  })
async function tabHasta(condicion, max = 30) {
  for (let i = 0; i < max; i++) {
    await p.keyboard.press('Tab')
    if (condicion(await foco())) return
  }
  throw new Error('No se llegó al elemento esperado con Tab')
}
async function elegir(texto) {
  await p.keyboard.press('Enter')
  await p.locator('[cmdk-input]').waitFor()
  await p.keyboard.type(texto)
  await p
    .getByRole('option')
    .first()
    .filter({ hasText: new RegExp(texto, 'i') })
    .waitFor()
  await p.keyboard.press('Enter')
  await p.locator('[cmdk-input]').waitFor({ state: 'detached' })
}

try {
  await p.goto(BASE)
  await p.waitForLoadState('networkidle')

  await p.keyboard.press('Tab')
  assert.equal((await foco()).texto, 'Saltar al contenido', 'el primer Tab debe ir al enlace de salto')

  await tabHasta((f) => f.tag === 'BUTTON' && f.texto === 'Busca una selección')
  await elegir('colom')
  assert.match((await foco()).texto, /Colombia/, 'al elegir, el foco vuelve al selector con el equipo')

  await tabHasta((f) => f.tag === 'BUTTON' && f.texto === 'Busca una selección')
  await elegir('brasil')

  await tabHasta((f) => f.texto === 'Ver predicción')
  await p.keyboard.press('Enter')
  await p.waitForURL(/\/prediccion\?/)
  const h1 = p.locator('h1')
  await h1.waitFor()
  assert.equal(await h1.textContent(), 'Predicción: Colombia contra Brasil')
  assert.deepEqual(errores, [], 'no debe haber errores en la consola')
  console.log('✓ flujo con teclado: inicio → elegir equipos → predicción')
} finally {
  await navegador.close()
}
