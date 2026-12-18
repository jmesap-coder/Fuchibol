import '@testing-library/jest-dom/vitest'

import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => cleanup())

// jsdom no implementa estas APIs, que usan cmdk, Base UI y Recharts
class ObservadorFalso {
  observe() {}
  unobserve() {}
  disconnect() {}
}
globalThis.ResizeObserver ??= ObservadorFalso as unknown as typeof ResizeObserver
globalThis.IntersectionObserver ??= ObservadorFalso as unknown as typeof IntersectionObserver
Element.prototype.scrollIntoView ??= function () {}
window.matchMedia ??= ((q: string) => ({
  matches: false,
  media: q,
  onchange: null,
  addEventListener() {},
  removeEventListener() {},
  addListener() {},
  removeListener() {},
  dispatchEvent: () => false,
})) as unknown as typeof window.matchMedia
