import { Datos, ahoraS, guardado, pct3 } from './datos.js';
import { Amigos, Aviso, Nube, achicar, conGuion, irAGoogle, leerCodigo, vueltaDeGoogle } from './polla.js';
import * as V from './vistas.js';

const $ = id => document.getElementById(id); const { h } = V;
const s = {
  datos: new Datos(), amigos: null, favoritos: new Set(guardado.leer('favoritos', [])), marcadores: guardado.leer('marcadores', {}), dia: null, filtro: 'todos', pestana: 0, mes: '', busca: '', apodo: '', falla: '', abiertos: {}, goles: null,
  arma: null, entrada: { texto: '', codigo: null, visto: null }, sinConsejo: guardado.leer('sinConsejo', false), instalada: matchMedia('(display-mode: standalone)').matches || navigator.standalone === true,
  iphone: /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1),
};
let proyecto = null, ruta = [], ultimaVista = '', detalle = null, hojaDe = null, antesHoja = null;

// ---- dibujar ----

const SECCIONES = [['partidos', '#/', 'Partidos'], ['predecir', '#/pronosticos', 'Pronósticos'], ['persona', '#/amigos', 'Amigos']];
const partidoDe = () => s.datos.buscar(ruta[1] ?? '');
const grupoDe = () => s.amigos?.grupos.find(g => g.id === ruta[1]);
function cuerpo() {
  if (!s.datos.generado) return s.datos.sinRed ? V.vacio('No hay conexión', 'Abre la app con internet la primera vez. Después podrás ver lo último aunque no tengas.', h`<button class="opcion" data-a="reintentar">Intentar de nuevo</button>`) : V.cargando();
  switch (ruta[0]) {
    case 'partido': return V.partido(s, partidoDe(), detalle);
    case 'pronosticos': return V.pronosticos(s);
    case 'equipos': return V.equipos(s);
    case 'amigos': return V.amigos(s);
    case 'grupo': if (ruta[2] === 'cambiar' && grupoDe()?.dueno === s.amigos?.uid && grupoDe()) return V.armar(s, grupoDe()); return V.grupo(s, grupoDe());
    case 'crear': return s.amigos?.apodo ? V.armar(s, null) : V.amigos(s);
    case 'entrar': return s.amigos?.apodo ? V.entrarGrupo(s) : V.amigos(s);
    case 'cuenta': return V.cuenta(s);
    default: return V.partidos(s);
  }
}
/** Vuelve a dibujar la pantalla. Si alguien está escribiendo, conserva el campo y el cursor; y nunca mueve lo que se estaba viendo. */
function pintar() {
  const t = String(cuerpo()); if (t === ultimaVista) return; const foco = document.activeElement?.closest?.('[data-i]'), i = foco?.dataset.i, [a, b] = i && i !== 'foto' ? [foco.selectionStart, foco.selectionEnd] : [];
  const activo = !foco && document.activeElement?.closest?.('#vista [data-a]'), marca = activo && `[data-a="${activo.dataset.a}"]${activo.dataset.v != null ? `[data-v="${CSS.escape(activo.dataset.v)}"]` : ''}${activo.dataset.k ? `[data-k="${activo.dataset.k}"]` : ''}`;
  const lados = [...document.querySelectorAll('[data-guarda]')].map(x => [x.dataset.guarda, x.scrollLeft]), y = scrollY;
  $('vista').innerHTML = ultimaVista = t;
  for (const [k, x] of lados) { const e = document.querySelector(`[data-guarda="${k}"]`); if (e) e.scrollLeft = x; } if (scrollY !== y) scrollTo(0, y);
  if (i) { const e = document.querySelector(`[data-i="${i}"]`); if (e) { e.focus({ preventScroll: true }); if (a != null) e.setSelectionRange(a, b); } } else if (marca) document.querySelector(`#vista ${marca}`)?.focus({ preventScroll: true });
}
function barra() {
  const k = { pronosticos: 1, amigos: 2 }[ruta[0]] ?? 0, suelta = !['', 'pronosticos', 'amigos'].includes(ruta[0]); document.body.classList.toggle('sinbarra', suelta); document.body.classList.toggle('conpie', ruta[0] === 'crear' || ruta[2] === 'cambiar');
  $('barra').innerHTML = String(h`${SECCIONES.map(([i, r, t], n) => h`<a href="${r}" ${n === k ? h`aria-current="page"` : ''}>${V.icono(n === k ? `${i}_llena` : i)}<span>${t}</span></a>`)}`);
}
const centrarDia = () => { const e = document.querySelector('.dias [aria-pressed=true]'); if (e) e.parentElement.scrollLeft = e.offsetLeft - (e.parentElement.clientWidth - e.offsetWidth) / 2; };
let reloj; function decir(t) { $('dice').innerHTML = String(h`<span>${t}</span>`); clearTimeout(reloj); reloj = setTimeout(() => { $('dice').textContent = ''; }, 3500); }

// ---- la hoja que sube desde abajo ----

function abrirHoja(pinta, hacer) { antesHoja = document.activeElement; hojaDe = { pinta, hacer }; pintarHoja(); document.body.style.overflow = 'hidden'; $('hoja').querySelector('button')?.focus({ preventScroll: true }); }
function pintarHoja() { const a = document.activeElement?.closest?.('#hoja [data-k]'); $('hoja').innerHTML = String(h`<div role="dialog" aria-modal="true">${hojaDe.pinta()}</div>`); if (a) $('hoja').querySelector(`[data-k="${a.dataset.k}"][data-v="${a.dataset.v}"]`)?.focus(); }
function cerrarHoja() { hojaDe = null; $('hoja').innerHTML = ''; document.body.style.overflow = ''; if (antesHoja?.isConnected) antesHoja.focus({ preventScroll: true }); }
const confirmar = (t, x, si, f) => abrirHoja(() => h`<h2 style="font-size:24px">${t}</h2><p class="suave">${x}</p><button class="boton linea mal" data-a="si">${si}</button><button class="boton linea" data-a="no">Cancelar</button>`, f);
function ponerMarcador(clave) {
  const p = s.datos.buscar(clave), m = s.marcadores[clave]; if (!p || p.cierre <= ahoraS()) { decir('Ese partido ya empezó.'); return pintar(); } s.goles = { a: m?.gl ?? p.ml ?? 1, b: m?.gv ?? p.mv ?? 0 };
  abrirHoja(() => h`<h2 class="centro">Tu marcador</h2>${V.pasos([s.datos.nombre(p.local), s.datos.nombre(p.visita)], s.goles.a, s.goles.b)}<p class="nota centro">El modelo pronostica ${p.ml}-${p.mv}.</p><button class="boton" data-a="si">Guardar ${s.goles.a}-${s.goles.b}</button><a class="boton linea" href="#/partido/${encodeURIComponent(p.clave)}" data-a="no">Ver el partido</a>`, () => guardarMarcador(p));
}
function guardarMarcador(p) {
  if (p.cierre <= ahoraS() || p.jugado) { decir('Ese partido ya empezó.'); return pintar(); } const { a, b } = s.goles;
  s.marcadores = { ...s.marcadores, [p.clave]: { clave: p.clave, div: p.div, local: p.local, visita: p.visita, dia: p.dia, gl: a, gv: b, ml: p.ml, mv: p.mv } };
  decir(guardado.poner('marcadores', s.marcadores) ? `Guardado: ${a}-${b}` : 'Este navegador no deja guardar. Si estás en modo privado, usa una pestaña normal.'); pintar(); clearTimeout(subida); subida = setTimeout(() => sincronizar(true), 1200);
}
let subida;

// ---- ir y venir ----

function navegar() {
  const r = location.hash.replace(/^#\/?/, '').split('/').map(x => { try { return decodeURIComponent(x); } catch { return x; } }), antes = ruta; const q = r[0] === 'entrar' && r[1]; if (q) { const c = leerCodigo(q); s.entrada = { texto: c ? conGuion(c) : '', codigo: c, visto: null }; guardado.poner('invitacion', c); history.replaceState({ n: paso }, '', '#/entrar'); r.length = 1; }
  ruta = r; s.pestana = antes.join('/') === ruta.join('/') ? s.pestana : vistos[paso]?.pestana ?? 0; s.falla = ''; if (hojaDe) cerrarHoja(); detalle = null; s.verMatriz = false; s.mas = false; s.busca = '';
  if (ruta[0] !== 'cuenta') s.porBorrar = false;
  if (ruta[0] === 'entrar' && !q) s.entrada = guardado.leer('invitacion', null) ? { texto: conGuion(guardado.leer('invitacion')), codigo: guardado.leer('invitacion'), visto: null } : { texto: '', codigo: null, visto: null };
  if (ruta[0] === 'amigos' || ruta[0] === 'cuenta') s.apodo = s.amigos?.apodo || s.apodo;
  if (ruta[0] === 'crear' || ruta[2] === 'cambiar') { const g = ruta[2] && grupoDe(); s.arma = { nombre: g?.nombre ?? '', torneos: [...(g?.torneos ?? [])], antes: g?.torneos ?? [], busca: '', foto: undefined }; }
  const p = ruta[0] === 'partido' && partidoDe(); if (p) { const m = s.marcadores[p.clave]; s.goles = { a: m?.gl ?? p.ml ?? 1, b: m?.gv ?? p.mv ?? 0 }; traerDetalle(p); }
  barra(); ultimaVista = ''; pintar(); scrollTo(0, vistos[paso]?.y ?? 0); if (!ruta[0]) centrarDia();
  if (['amigos', 'grupo'].includes(ruta[0])) sincronizar(); else if (ruta[0] === 'partido' && s.amigos?.uid) sincronizar();
}
// cada paso del historial guarda su número: así se sabe si se avanza o se vuelve, también con el gesto del iPhone, y se recupera lo que se veía
const vistos = []; let paso = 0, ultimoY = 0;
history.scrollRestoration = 'manual'; addEventListener('scroll', () => { ultimoY = scrollY; }, { passive: true });
addEventListener('popstate', () => {
  vistos[paso] = { y: ultimoY, pestana: s.pestana }; const n = history.state?.n;
  if (n == null) { paso++; vistos.length = paso; history.replaceState({ n: paso }, ''); } else paso = n; navegar();
});
const ir = r => { location.hash = r; };
const volver = () => { if (paso > 0) history.back(); else ir({ grupo: '#/amigos', crear: '#/amigos', entrar: '#/amigos', cuenta: '#/amigos' }[ruta[0]] ?? '#/'); };
async function traerDetalle(p) { try { const d = await s.datos.detalle(p); if (ruta[0] === 'partido' && partidoDe()?.clave === p.clave) { detalle = d; pintar(); } } catch { /* sin detalle queda lo principal */ } }

// ---- al día ----

let bajando = null;
function actualizar() {
  return bajando ??= (async () => {
    const viejos = [...Object.values(s.marcadores).map(m => m.dia), ...(s.amigos?.grupos ?? []).flatMap(g => Object.values(g.citas).map(c => c.dia))];
    try { const c = await s.datos.cargar(viejos.length ? Math.min(...viejos) - 3 : undefined); s.datos.sinRed = !navigator.onLine; if (c && ruta[0] === 'partido') { const p = partidoDe(); if (p && !detalle) { s.goles ??= { a: p.ml ?? 1, b: p.mv ?? 0 }; traerDetalle(p); } } } catch { s.datos.sinRed = true; }
    pintar();
  })().finally(() => { bajando = null; });
}
async function vivo() { if (!s.datos.generado) return; try { if (await s.datos.ponerVivo()) pintar(); } catch { /* se intenta en la próxima */ } }
async function sincronizar(forzar = false) { if (!s.amigos?.uid) return; await s.amigos.sincronizar(s.datos, () => Object.values(s.marcadores), forzar); }
/** Mientras está a la vista: marcadores cada 30 segundos si hay algo jugándose, grupos cada minuto y pronósticos nuevos cada 20 minutos. */
let latido = 0;
setInterval(() => {
  if (document.hidden) return; latido++; const activa = s.datos.hayVivo();
  if (latido % (activa ? 6 : 60) === 0) vivo(); if (latido % 12 === 0 && ['amigos', 'grupo'].includes(ruta[0])) sincronizar(); if (latido % 240 === 0) actualizar();
}, 5000);
document.addEventListener('visibilitychange', () => { if (document.hidden) return; if (Date.now() - s.datos.generado > 3600e3 || s.datos.sinRed) actualizar(); if (Date.now() - s.datos.ultimoVivo > 25000) vivo(); sincronizar(); });
addEventListener('online', () => { actualizar().then(vivo); sincronizar(true); });
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', pintar);

// ---- lo que se toca ----

async function conAmigos(f, bien) { s.falla = ''; try { const r = await f(s.amigos); await bien?.(r); return true; } catch (x) { if (!(x instanceof Aviso)) console.error(x); s.falla = x instanceof Aviso ? x.message : 'No se pudo hacer. Inténtalo de nuevo.'; return false; } finally { pintar(); } }
async function compartir(texto, url) { try { if (navigator.share) return await navigator.share(url ? { text: texto, url } : { text: texto }); } catch (x) { if (x.name === 'AbortError') return; } try { await navigator.clipboard.writeText(url ? `${texto}\n${url}` : texto); decir('Copiado. Pégalo donde quieras.'); } catch { decir('No se pudo compartir desde este navegador.'); } }
const aqui = () => location.origin + location.pathname;
async function google(para) { s.falla = ''; s.yendo = true; pintar(); try { await irAGoogle(proyecto, para); } catch (x) { s.yendo = false; s.falla = x instanceof Aviso ? x.message : 'No se pudo abrir Google.'; pintar(); } }
const alternar = k => { s.favoritos = new Set(s.favoritos); if (!s.favoritos.delete(k)) s.favoritos.add(k); guardado.poner('favoritos', [...s.favoritos]); pintar(); };
const TOCAR = {
  volver, reintentar: () => { s.datos.sinRed = false; pintar(); actualizar(); },
  dia: v => { s.dia = v === '' ? null : Number(v); pintar(); centrarDia(); scrollTo(0, 0); },
  filtro: v => { s.filtro = v; pintar(); }, mes: v => { s.mes = v; pintar(); }, mas: () => { s.mas = true; pintar(); }, matriz: () => { s.verMatriz = !s.verMatriz; pintar(); },
  pestana: v => { s.pestana = Number(v); s.falla = ''; pintar(); }, sinConsejo: () => { s.sinConsejo = true; guardado.poner('sinConsejo', true); pintar(); }, favorito: alternar,
  poner: ponerMarcador, guardarMarcador: () => guardarMarcador(partidoDe()), gol: (v, e) => { const k = e.dataset.k; s.goles = { ...s.goles, [k]: Math.min(10, Math.max(0, s.goles[k] + Number(v))) }; if (hojaDe) pintarHoja(); else pintar(); },
  si: () => { const f = hojaDe.hacer; cerrarHoja(); f(); }, no: cerrarHoja, abrir: (v, e) => { s.abiertos = { ...s.abiertos, [v]: !(s.abiertos[v] ?? !!e.dataset.ya) }; pintar(); },
  compartirPartido: () => { const p = partidoDe(), q = pct3(p.p), n = k => s.datos.nombre(k); compartir(`${n(p.local)} vs. ${n(p.visita)}\n\nGana ${n(p.local)}: ${q[0]}%\nEmpate: ${q[1]}%\nGana ${n(p.visita)}: ${q[2]}%\n\nMarcador más probable según Fuchibol: ${p.ml}-${p.mv}`); },
  invitar: () => { const g = grupoDe(); compartir(`Te invito a «${g.nombre}», mi polla de fútbol en Fuchibol.\n\nCódigo: ${conGuion(g.id)}\n\nEn Android abre la app, toca Tú, luego Amigos, Entrar con código, y pega este mensaje. En iPhone abre este enlace en Safari:\n${aqui()}#/entrar/${g.id}`); },
  google: () => google(), torneo: v => { const a = s.arma; a.torneos = a.torneos.includes(v) ? a.torneos.filter(x => x !== v) : a.torneos.length < 30 ? [...a.torneos, v] : a.torneos; pintar(); }, sinFoto: () => { s.arma.foto = null; pintar(); },
  sacar: v => { const g = grupoDe(), m = g.miembros.find(x => x.uid === v); if (m && !s.amigos.ocupado) confirmar(`¿Sacar a ${m.apodo}?`, 'Se borran sus marcadores del grupo y no podrá volver a entrar.', 'Sacar', () => conAmigos(a => a.sacar(g.id, v))); },
  salir: () => { const g = grupoDe(), sola = g.miembros.length === 1, otro = g.miembros.find(m => m.uid !== s.amigos.uid); if (!s.amigos.ocupado) confirmar(`¿${sola ? 'Borrar' : 'Salir de'} «${g.nombre}»?`, sola ? 'Se borra con todos sus marcadores. No se puede deshacer.' : `Se borran tus marcadores y tus puntos en este grupo, y no se pueden recuperar.${g.dueno === s.amigos.uid ? ` ${otro.apodo} queda a cargo.` : ''}`, sola ? 'Borrar' : 'Salir', () => conAmigos(a => a.salir(g.id), volver)); },
  cerrar: async () => { await s.amigos.cerrar(); s.apodo = ''; volver(); }, borrar: () => confirmar('¿Borrar tu cuenta?', 'Sales de todos tus grupos y se borran tus marcadores en ellos. No se puede deshacer. Google te pedirá confirmar que eres tú.', 'Continuar', () => google({ borrar: s.amigos.uid })),
  borrarYa: () => conAmigos(a => a.borrarTodo(), () => { s.porBorrar = false; s.apodo = ''; decir('Tu cuenta se borró.'); ir('#/amigos'); }),
};
document.addEventListener('click', e => { const b = e.target.closest('[data-a]'); if (b && !b.disabled) TOCAR[b.dataset.a]?.(b.dataset.v, b); else if (e.target.id === 'hoja') cerrarHoja(); });
document.addEventListener('keydown', e => { if (!hojaDe) return; if (e.key === 'Escape') cerrarHoja(); if (e.key === 'Tab') { const l = [...$('hoja').querySelectorAll('button:not(:disabled),a')]; const i = l.indexOf(document.activeElement); e.preventDefault(); l[(i + (e.shiftKey ? l.length - 1 : 1)) % l.length]?.focus(); } });
document.addEventListener('input', async e => {
  const x = e.target.closest('[data-i]'); if (!x) return; const v = x.value; s.falla = '';
  switch (x.dataset.i) {
    case 'busca': s.busca = v; break; case 'apodo': s.apodo = v.slice(0, 20); break; case 'nombre': s.arma.nombre = v.slice(0, 30); break; case 'liga': s.arma.busca = v; break;
    case 'codigo': { const c = leerCodigo(v); s.entrada = { texto: c && v.length > 9 ? conGuion(c) : v, codigo: c, visto: null }; if (s.entrada.texto !== v) x.value = s.entrada.texto; break; }
    case 'foto': { const f = x.files[0]; if (!f) return; const b = await achicar(f); if (b) s.arma.foto = b; else s.falla = 'Esa imagen no se pudo abrir. Prueba con otra.'; }
  }
  pintar();
});
const FORMAS = {
  apodo: () => conAmigos(a => a.llamarse(s.apodo), () => { if (ruta[0] === 'cuenta') { decir('Apodo guardado.'); } else if (guardado.leer('invitacion', null)) ir('#/entrar'); sincronizar(true); }),
  armar: async () => {
    const a = s.arma, g = ruta[2] && grupoDe();
    if (g) return conAmigos(async x => { if (a.nombre.trim() !== g.nombre || String(a.torneos) !== String(g.torneos)) await x.cambiar(g.id, a.nombre, a.torneos); if (a.foto !== undefined) await x.ponerFoto(g.id, a.foto); }, () => { sincronizar(true); volver(); });
    let id; if (!await conAmigos(async x => { id = await x.crear(a.nombre, a.torneos); })) return; if (a.foto) await conAmigos(x => x.ponerFoto(id, a.foto)); if (s.falla) decir(s.falla); entrarA(id);
  },
  codigo: () => { const e = s.entrada; if (!e.codigo) return; if (!e.visto) return conAmigos(a => a.mirar(e.codigo), x => { if (!x) s.falla = 'No hay ningún grupo con ese código. Revisa que esté completo.'; s.entrada = { ...e, visto: x }; }); return conAmigos(a => a.unirse(e.codigo), () => { guardado.poner('invitacion', null); entrarA(e.codigo); }); },
};
/** Abre el grupo en lugar del formulario, para que al volver se llegue a la lista. */
const entrarA = id => { history.replaceState({ n: paso }, '', `#/grupo/${id}`); navegar(); sincronizar(true); };
document.addEventListener('submit', e => { e.preventDefault(); const b = e.target.querySelector('.boton:not(label):not([type=button])'); if (!b?.disabled) FORMAS[e.target.dataset.f]?.(); });
// un escudo que no existe para fondo oscuro se pide en el normal; si tampoco, quedan las iniciales
document.addEventListener('error', e => { const i = e.target; if (i.tagName !== 'IMG' || !i.parentElement?.classList.contains('esc')) return; if (i.dataset.otro) { i.dataset.otro = ''; i.src = i.src.replace('500-dark', '500'); } else { const t = i.parentElement.querySelector('template'); if (t) i.replaceWith(t.content.cloneNode(true)); } }, true);

// ---- empezar ----

async function empezar() {
  const vuelta = vueltaDeGoogle(); paso = history.state?.n ?? 0; history.replaceState({ n: paso }, ''); navegar(); const datos = actualizar();
  try { const r = await fetch('firebase.json'); if (r.ok) proyecto = await r.json(); } catch { /* sin eso la polla queda escondida */ }
  if (proyecto?.clave) s.amigos = new Amigos(new Nube(proyecto), { avisar: pintar, recuperar: m => { s.marcadores = { ...s.marcadores, [m.clave]: m }; guardado.poner('marcadores', s.marcadores); } });
  s.apodo = s.amigos?.apodo ?? ''; await datos; ultimaVista = ''; if (['grupo', 'crear', 'entrar'].includes(ruta[0]) || ruta[0] === 'partido') navegar(); else { pintar(); centrarDia(); } vivo();
  if (vuelta && s.amigos) {
    if (vuelta.falla) { s.falla = vuelta.falla; pintar(); }
    else if (vuelta.credencial) await conAmigos(a => a.entrar(vuelta.credencial, vuelta.nonce, vuelta.borrar), () => {
      if (vuelta.borrar) { s.porBorrar = true; history.replaceState({ n: paso }, '', '#/cuenta'); return navegar(), s.porBorrar = true; }
      s.apodo = s.amigos.apodo || vuelta.nombre.slice(0, 20); if (s.amigos.apodo && guardado.leer('invitacion', null)) ir('#/entrar');
    });
  }
  if (s.amigos?.grupos.length) await actualizar(); sincronizar(true);
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
}
empezar();
