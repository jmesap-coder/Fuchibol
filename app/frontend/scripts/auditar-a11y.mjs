// Auditoría de accesibilidad con axe-core sobre la app en marcha.
// Uso: npm run a11y  (con backend y frontend levantados; BASE=http://localhost:5173 por defecto)
// Necesita Microsoft Edge o Chrome instalado (CANAL=chrome para usar Chrome).
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'

import { chromium } from 'playwright-core'

const require = createRequire(import.meta.url)
const axe = readFileSync(require.resolve('axe-core/axe.min.js'), 'utf8')
const BASE = process.env.BASE ?? 'http://localhost:5173'

const RUTAS = [
  '/',
  '/prediccion?tipo=seleccion&local=Colombia&visitante=Argentina&sede=neutral&torneo=FIFA+World+Cup',
  '/prediccion?tipo=club&local=ENG%7CArsenal&visitante=ENG%7CChelsea&liga=E0&cuotas=1.8,3.8,4.5',
  '/equipo/seleccion/Argentina',
  '/cara-a-cara?tipo=club&local=ESP%7CReal+Madrid&visitante=ESP%7CBarcelona',
  '/ligas',
  '/ligas/E0',
  '/acerca',
  '/no-existe',
]

const navegador = await chromium.launch({ channel: process.env.CANAL ?? 'msedge' })
let fallos = 0
for (const tema of ['oscuro', 'claro']) {
  const ctx = await navegador.newContext({ viewport: { width: 1280, height: 900 }, reducedMotion: 'reduce' })
  await ctx.addInitScript((t) => localStorage.setItem('fuchibol-tema', t), tema)
  const pagina = await ctx.newPage()
  for (const ruta of RUTAS) {
    await pagina.goto(BASE + ruta)
    await pagina.waitForLoadState('networkidle')
    await pagina.waitForTimeout(1200)
    await pagina.addScriptTag({ content: axe })
    const r = await pagina.evaluate(() =>
      // @ts-expect-error axe se inyecta en la página
      window.axe.run(document, { runOnly: ['wcag2a', 'wcag2aa', 'wcag21aa', 'best-practice'] }),
    )
    const graves = r.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')
    const resto = r.violations.length - graves.length
    console.log(`${graves.length ? '✗' : '✓'} [${tema}] ${ruta}${resto ? `  (${resto} avisos menores)` : ''}`)
    for (const v of r.violations) {
      console.log(`   - ${v.impact}: ${v.id} — ${v.help} (${v.nodes.length})`)
      for (const n of v.nodes.slice(0, 3))
        console.log(`       ${n.target.join(' ')} ${n.failureSummary?.split('\n')[1] ?? ''}`)
    }
    fallos += graves.length
  }
  await ctx.close()
}
await navegador.close()
process.exitCode = fallos ? 1 : 0
