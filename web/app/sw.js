// Siempre intenta lo más nuevo y, sin internet, muestra lo último que se vio. No guarda nada de las cuentas ni de los grupos.
const TODO = 'fuchibol-1', ESCUDOS = 'escudos-1';
const BASE = ['./', 'estilo.css', 'app.js', 'datos.js', 'polla.js', 'vistas.js', 'iconos.js', 'firebase.json', 'datos/estado.json', 'letra/cifra_500.woff2', 'letra/cifra_700.woff2', 'letra/texto_400.woff2', 'letra/texto_500.woff2', 'letra/texto_600.woff2'];

self.addEventListener('install', e => { self.skipWaiting(); e.waitUntil(caches.open(TODO).then(c => Promise.allSettled(BASE.map(x => c.add(new Request(x, { cache: 'no-cache' })))))); });
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(l => Promise.all(l.filter(k => k !== TODO && k !== ESCUDOS && /^(fuchibol|escudos)-/.test(k)).map(k => caches.delete(k)))).then(() => self.clients.claim())));

async function red(pedido) {
  const c = await caches.open(TODO), url = new URL(pedido.url), clave = url.origin + url.pathname;
  const viejo = c.match(clave);
  const nuevo = fetch(clave, { cache: 'no-cache' }).then(async r => { if (r.ok) await c.put(clave, r.clone()); return r; });
  // con mala señal no se queda esperando si ya hay algo que mostrar
  const espera = new Promise(r => setTimeout(r, 4000)).then(async () => (await viejo) || nuevo);
  try { const r = await Promise.race([nuevo, espera]); return r.ok || !(await viejo) ? r : viejo; } catch (x) { const v = await viejo; if (v) return v; throw x; }
}
async function escudo(pedido) {
  const c = await caches.open(ESCUDOS), v = await c.match(pedido); if (v) return v;
  const r = await fetch(pedido); if (r.ok) { await c.put(pedido, r.clone()); const l = await c.keys(); if (l.length > 500) await Promise.all(l.slice(0, 60).map(k => c.delete(k))); }
  return r;
}
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url); if (e.request.method !== 'GET') return;
  if (u.origin === location.origin) e.respondWith(red(e.request));
  else if (u.hostname === 'a.espncdn.com') e.respondWith(escudo(e.request));
});
