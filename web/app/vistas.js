// Las pantallas, como texto HTML. Todo lo que viene de afuera (nombres, apodos, grupos) pasa por h``, que lo escapa.
import { ICONOS } from './iconos.js';
import { ahoraS, fechaDe, hoy, mayor, pct3, puntos, signo } from './datos.js';
import { conGuion, cotejos, tabla, tiene } from './polla.js';

class Html { constructor(t) { this.t = t; } toString() { return this.t; } }
const esc = x => x instanceof Html ? x.t : Array.isArray(x) ? x.map(esc).join('') : x == null || x === false ? '' : String(x).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
export const h = (s, ...v) => new Html(s.reduce((a, x, i) => a + x + (i < v.length ? esc(v[i]) : ''), ''));

export const icono = (n, clase = '') => { const [w, d] = ICONOS[n]; return h`<svg class="i ${clase}" viewBox="0 ${w === 960 ? -960 : 0} ${w} ${w}" aria-hidden="true"><path d="${d}"/></svg>`; };
export const marca = (t = 16) => h`<svg class="marca" style="--t:${t}px" viewBox="0 0 20 20" aria-hidden="true"><g fill="var(--tinta)"><rect x="2.5" y="1" width="5" height="18" rx=".4"/><rect x="8.5" y="1" width="9.5" height="5" rx=".4"/></g><rect x="8.5" y="7.5" width="6" height="5" rx=".4" fill="var(--vivo)"/></svg>`;

// ---- palabras ----

const ES = 'es-CO', MESES = 'ene feb mar abr may jun jul ago sep oct nov dic'.split(' ');
export const cuantos = (n, uno, varios) => n === 1 ? `1 ${uno}` : `${n} ${varios}`;
const pct = x => x > 0 && x < .01 ? '<1%' : x > .99 && x < 1 ? '>99%' : `${Math.round(x * 100)}%`;
const dec = x => x.toFixed(1).replace('.', ',');
const diaMes = n => { const d = fechaDe(n); return `${d.getDate()} ${MESES[d.getMonth()]}`; };
const diaMesAnio = n => `${diaMes(n)} ${String(fechaDe(n).getFullYear()).slice(2)}`;
export const hora = p => p.inicio ? new Date(p.inicio * 1000).toLocaleTimeString('es', { hour: '2-digit', minute: '2-digit', hour12: false }) : null;
const cuando = p => diaMes(p.diaLocal) + (hora(p) ? `, ${hora(p)}` : '');
const mayuscula = s => s[0].toUpperCase() + s.slice(1);
const fechaTitulo = n => { const d = fechaDe(n), otro = d.getFullYear() !== new Date().getFullYear(); return mayuscula(d.toLocaleDateString(ES, { weekday: 'long', day: 'numeric', month: 'long', ...(otro ? { year: 'numeric' } : {}) }).replace(',', '')); };

// ---- colores de los equipos, con las reglas de ui/Escudos.kt ----

const TELAS = { ro: 'C8202F', bl: 'F2F3F2', az: '1F4FA8', am: '16264F', ce: '6FA9D8', ne: '1B1C1F', ve: '13774A', ye: 'EDBE2B', na: 'E0731F', gr: '7C1838', mo: '573485', rs: 'E3A0B6', gi: '9AA0A4', mr: '6B3F24', ma: '5A3522' };
const rgb = x => [0, 2, 4].map(i => parseInt(x.slice(i, i + 2), 16) / 255);
const tela = k => { const x = k?.[0] === '#' ? k.slice(1) : TELAS[k]; return x && /^[0-9a-f]{6}$/i.test(x) ? rgb(x) : null; };
const css = c => `rgb(${c.map(x => Math.round(x * 255)).join(' ')})`;
const luz = c => { const [r, g, b] = c.map(x => x <= .04045 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4); return .2126 * r + .7152 * g + .0722 * b; };
const contraste = (a, b) => { const x = luz(a), y = luz(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); };
const lejos = (a, b) => Math.sqrt((a[0] - b[0]) ** 2 * .9 + (a[1] - b[1]) ** 2 * 1.3 + (a[2] - b[2]) ** 2 * .8);
const mezcla = (a, b, t) => a.map((x, i) => x + (b[i] - x) * t);
const BLANCO = [1, 1, 1], sobre = c => contraste(c, BLANCO) >= 3.2 ? BLANCO : rgb('0E1013');
const oscuro = () => matchMedia('(prefers-color-scheme: dark)').matches;
/** Un color de cada equipo que se distinga del fondo, del gris del empate y del rival. */
function par(datos, local, visita, pizarra) {
  const noche = pizarra || oscuro(), papel = rgb(pizarra ? (oscuro() ? '17191D' : '111315') : noche ? '0B0C0E' : 'FFFFFF'), gris = rgb(noche ? '6C737E' : 'A6ACB5');
  const sirve = x => contraste(x, papel) >= 1.35 && lejos(x, gris) > .22, vivo = x => Math.max(...x) - Math.min(...x) > .35 && contraste(x, papel) >= 1.12;
  const ajustar = x => { let y = x; for (let i = 0; i < 6; i++) { if (sirve(y)) return y; y = mezcla(y, noche ? BLANCO : y[0] > .7 && y[1] > .6 && y[2] < .4 ? rgb('D08A00') : [0, 0, 0], .1); } return y; };
  const neutros = (noche ? ['E4E6EA', '8FA0BC'] : ['23272E', '5F7596']).map(rgb), col = k => { const q = datos.equipo(k); return [tela(q.c1), tela(q.c2)].filter(Boolean); };
  const opciones = l => [...l.filter(x => sirve(x) || vivo(x)), ...l.filter(x => contraste(x, BLANCO) > 2)].map(ajustar);
  const a = opciones(col(local))[0] ?? neutros[0]; return [a, [...opciones(col(visita)), ...neutros].find(x => lejos(x, a) > .34) ?? neutros[1]];
}
const colores = (datos, p, pizarra) => { const [a, b] = par(datos, p.local, p.visita, pizarra); return h`--local:${css(a)};--visita:${css(b)}`; };

export function escudo(datos, k, t, noche = oscuro()) {
  const q = datos.equipo(k), a = tela(q.c1), b = tela(q.c2), letra = a ? css(b && contraste(a, b) >= 4 ? b : sobre(a)) : 'var(--suave)';
  const insignia = h`<b style="background:${a ? css(a) : 'var(--hueco)'};color:${letra}">${q.abr}</b>`, lado = t > 48 ? 200 : 96;
  // si el escudo no llega, app.js lo cambia por la insignia que va al lado
  return h`<span class="esc" style="--t:${t}px" aria-hidden="true">${q.id ? h`<img src="https://a.espncdn.com/combiner/i?img=/i/teamlogos/soccer/${noche ? '500-dark' : '500'}/${q.id}.png&w=${lado}&h=${lado}" crossorigin="anonymous" loading="lazy" decoding="async" alt="" data-otro="${noche ? 1 : ''}"><template>${insignia}</template>` : insignia}</span>`;
}
const bandera = (c, t = 18) => c ? h`<img class="bandera" style="--t:${t}px" src="banderas/${c}.webp" alt="">` : icono('copa');

// ---- piezas ----

let rayas = 0;
/** La franja: las tres probabilidades a escala. El más probable va más alto y el empate va rayado: se lee sin depender del color. */
function franja(p, alto) {
  const k = mayor(p), g = alto > 12 ? .6 : 1.6, util = 100 - 2 * g, id = `r${++rayas}`, paso = alto > 12 ? 6 : 3; let x = 0;
  return h`<svg class="b" height="${alto}" aria-hidden="true"><defs><pattern id="${id}" width="${paso}" height="${paso}" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><rect width="${paso}" height="${paso}" fill="var(--empate)" opacity=".22"/><rect width="${alto > 12 ? 1.6 : 1}" height="${paso}" fill="var(--empate)"/></pattern></defs>${p.map((v, i) => { const w = util * v, al = i === k ? alto : alto * .55, r = h`<rect x="${x.toFixed(2)}%" y="${(alto - al).toFixed(1)}" width="${w.toFixed(2)}%" height="${al.toFixed(1)}" fill="${i === 0 ? 'var(--local)' : i === 1 ? `url(#${id})` : 'var(--visita)'}"/>`; x += w + g; return r; })}</svg>`;
}
const muestra = i => h`<svg class="muestra" aria-hidden="true"><rect width="9" height="9" fill="${i === 0 ? 'var(--local)' : i === 1 ? 'var(--empate)' : 'var(--visita)'}"/></svg>`;
const describir = (datos, p) => { const q = pct3(p.p); return `Gana ${datos.nombre(p.local)} ${q[0]} por ciento, empate ${q[1]} por ciento, gana ${datos.nombre(p.visita)} ${q[2]} por ciento`; };
function bloques(datos, p, alto = 30) {
  const q = pct3(p.p), k = mayor(p.p), n = [datos.nombre(p.local), 'Empate', datos.nombre(p.visita)];
  return h`<div class="bloques" role="img" aria-label="${describir(datos, p)}"><div class="n">${q.map((x, i) => h`<div class="${i === k ? 'mas' : ''}"><div class="cifra">${x}%</div><div class="chico">${i < 2 && muestra(i)}<span class="corta">${n[i]}</span>${i === 2 && muestra(2)}</div></div>`)}</div>${franja(p.p, alto)}</div>`;
}
const ahora = v => h`<span class="ahora ${v.terminado ? 'ya' : ''}">${!v.terminado && h`<i class="punto"></i>`}${v.minuto}</span>`;
const acierto = (si, grande) => h`<span class="visto ${si ? 'si' : ''} ${grande ? 'g' : ''}">${icono(si ? 'visto' : 'equis')}</span>`;
export const arriba = (t, acciones = '') => h`<div class="atras"><div class="f"><button class="toque" data-a="volver" aria-label="Volver">${icono('atras')}</button><div class="rotulo crece corta">${t}</div>${acciones}</div></div>`;
const seccion = (t, cuerpo, extra, nota) => h`<section class="seccion"><header><h2>${t}</h2>${extra && h`<span class="chico">${extra}</span>`}${nota && h`<p class="nota">${nota}</p>`}</header>${cuerpo}</section>`;
const titulo = (t, nota) => h`<div class="seccion filas"><header><h2>${t}</h2>${nota && h`<p class="nota">${nota}</p>`}</header></div>`;
export const vacio = (t, x, botones = '') => h`<div class="vacio"><h2>${t}</h2><p class="suave">${x}</p>${botones}</div>`;
export const cargando = () => h`<div class="cargando" role="status" aria-label="Cargando">${[46, 60, 38, 52, 44, 58].map(w => h`<i style="width:${w}%"></i>`)}</div>`;
const pestanas = (l, ver) => h`<div class="pestanas" role="tablist">${l.map((t, i) => h`<button role="tab" aria-selected="${i === ver}" data-a="pestana" data-v="${i}">${t}</button>`)}</div>`;
const avisoBanda = t => h`<div class="aviso banda">${icono('aviso')}<span>${t}</span></div>`;
const irA = p => `#/partido/${encodeURIComponent(p.clave)}`;
const falla = m => m ? h`<div class="aviso falla" role="alert">${icono('aviso')}<span>${m}</span></div>` : '';
export const pasos = (n, a, b) => h`<div class="pasos">${[[n[0], a, 'a'], [n[1], b, 'b']].map(([t, x, k]) => h`<div role="group" aria-label="Goles de ${t}"><div class="chico corta">${t}</div><div class="f"><button data-a="gol" data-k="${k}" data-v="-1" aria-label="Un gol menos" ${x <= 0 ? 'disabled' : ''}>−</button><output class="cifra">${x}</output><button data-a="gol" data-k="${k}" data-v="1" aria-label="Un gol más" ${x >= 10 ? 'disabled' : ''}>+</button></div></div>`)}</div>`;

// ---- Partidos ----

function instalar(s) {
  if (s.instalada || s.sinConsejo || !s.iphone) return '';
  return h`<div class="instalar"><img src="icono/180.png" alt=""><div class="crece"><div class="fuerte">Ponla en tu pantalla de inicio</div><p class="nota">En Safari toca Compartir (en algunos iPhone está dentro del botón •••) y luego «Agregar a inicio». Queda como una app.</p></div><button class="toque" data-a="sinConsejo" aria-label="Quitar este consejo" style="margin:-10px -10px 0 0">${icono('equis')}</button></div>`;
}
export function fila(datos, p) {
  const v = datos.vivo(p), real = p.jugado ? signo(p.gl, p.gv) : null, t = ahoraS(), pasado = !p.jugado && (p.inicio ?? p.dia * 86400 + 86400) < t - 7200, k = p.p && mayor(p.p), q = p.p && pct3(p.p);
  const izq = p.jugado ? h`<span class="chico">Final</span>${p.copa?.alargue && h`<small>${p.copa.penales ? `pen. ${p.copa.penales.join('-')}` : `al. ${p.copa.alargue.join('-')}`}</small>`}` : v ? ahora(v) : h`${hora(p) ?? (!p.aplazado && !pasado ? h`<span class="chico">Sin hora</span>` : '')}${p.aplazado ? h`<small>Aplaz.</small>` : pasado ? h`<small>sin dato</small>` : ''}`;
  const lado = (e, i) => h`<div>${escudo(datos, e, 22)}<span class="crece corta ${real === i ? 'fuerte' : 'medio'} ${real != null && real !== i && real !== 1 ? 'suave' : ''}">${datos.nombre(e)}</span>${(v || p.jugado) && h`<span class="cifra ${v && !v.terminado ? 'rojo' : p.jugado && real !== i && real !== 1 ? 'suave' : ''}">${v ? (i ? v.gv : v.gl) : (i ? p.gv : p.gl)}</span>`}</div>`;
  return h`<a class="fila partido ${v && !v.terminado ? 'envivo' : ''}" href="${irA(p)}" style="${colores(datos, p)}"><div class="hora">${izq}</div><div class="equipos">${lado(p.local, 0)}${lado(p.visita, 2)}</div>${p.p && h`<div class="pron" role="img" aria-label="${describir(datos, p)}${real == null ? '' : k === real ? '. El modelo acertó' : '. El modelo falló'}">${real == null ? h`<div class="tres" style="width:auto">${q.map((x, i) => h`<span class="cifra ${i === k ? 'mas' : ''}">${x}</span>`)}</div>` : h`<div class="acerto ${k === real ? 'si' : ''}">${k === real ? 'Acertó' : 'Falló'} ${acierto(k === real)}</div>`}${franja(p.p, 8)}</div>`}</a>`;
}
const lado = (datos, k, t) => { const n = datos.nombre(k); return h`<div class="lado ${n.split(' ').some(x => x.length > 10) ? 'largo' : ''}">${escudo(datos, k, t, true)}<span>${n}</span></div>`; };
function estelar(datos, p, mio) {
  const v = datos.vivo(p), x = hora(p);
  return h`<a class="fila estelar pizarra" href="${irA(p)}" style="${colores(datos, p, true)}"><div class="f" style="margin-bottom:18px"><span class="fuerte crece">${mio ? 'Tu equipo' : 'Partido destacado'}</span><span class="nota">${datos.div(p.div)?.nombre}</span></div><div class="duelo" style="margin-bottom:16px">${lado(datos, p.local, 72)}<div class="medio0">${v ? h`<div class="goles cifra">${v.gl}<i></i>${v.gv}</div>${ahora(v)}` : h`<div class="cifra" style="font-size:${x ? 42 : 18}px">${x ?? 'Hora por definir'}</div><div class="chico">Pronóstico ${p.ml}-${p.mv}</div>`}</div>${lado(datos, p.visita, 72)}</div>${bloques(datos, p)}</a>`;
}
export function partidos(s) {
  const { datos, favoritos } = s, h0 = hoy(), porDia = new Map(); for (const p of datos.partidos) { const d = p.diaLocal; if (d >= h0 - 10 && d <= h0 + 21) { if (!porDia.has(d)) porDia.set(d, []); porDia.get(d).push(p); } }
  const dias = [...porDia.keys()].sort((a, b) => a - b), d = s.dia ?? dias.find(x => x >= h0) ?? dias.at(-1) ?? h0, l = porDia.get(d) ?? [], tope = Math.max(1, ...[...porDia.values()].map(x => x.length));
  const juega = p => datos.vivo(p)?.estado === 'in', mio = p => favoritos.has(p.local) || favoritos.has(p.visita), enJuego = l.filter(juega).length, ver = l.filter(p => s.filtro === 'vivo' ? juega(p) : s.filtro === 'mios' ? mio(p) : true);
  const fin = l.filter(p => p.jugado), med = fin.filter(p => p.p), bien = med.filter(p => mayor(p.p) === signo(p.gl, p.gv)).length;
  const resumen = l.length ? cuantos(l.length, 'partido', 'partidos') + (enJuego ? `, ${enJuego} en juego` : fin.length === l.length && med.length ? `. El modelo acertó ${bien} de ${med.length}` : fin.length ? `, ${cuantos(fin.length, 'terminado', 'terminados')}` : '') : '';
  const opcion = (k, t, v) => h`<button class="opcion" data-a="filtro" data-v="${k}" aria-pressed="${s.filtro === k}">${v && h`<i class="punto"></i>`}${t}</button>`;
  const deMios = ver.filter(mio), base = (deMios.length ? deMios : ver).filter(p => !p.jugado && !p.aplazado), fuerza = p => datos.equipo(p.local).fuerza + datos.equipo(p.visita).fuerza;
  const est = base.sort((a, b) => datos.orden(a.div) - datos.orden(b.div) || fuerza(b) - fuerza(a))[0], resto = ver.filter(p => p !== est), m2 = resto.filter(mio), grupos = new Map(); for (const p of resto) if (!mio(p)) { if (!grupos.has(p.div)) grupos.set(p.div, []); grupos.get(p.div).push(p); }
  const cabeza = (ps, nombre, pais, band, copa) => h`<div class="liga">${band ? bandera(band) : copa && icono('copa')}<h2 class="corta">${nombre}</h2><span class="chico pais corta">${pais}</span>${ps.some(p => !p.jugado && p.p) ? h`<span class="tres chico" aria-hidden="true"><span>1</span><span>X</span><span>2</span></span>` : ps.some(p => p.p) && h`<span class="chico">Modelo</span>`}</div>`;
  const lista = [...grupos].sort(([a], [b]) => datos.orden(a) - datos.orden(b) || (a < b ? -1 : 1)).map(([k, ps]) => { const x = datos.div(k); const et = new Set(ps.map(p => p.copa?.etapa)); return h`${cabeza(ps, x?.nombre ?? k, x?.copa ? (et.size === 1 ? [...et][0] : '') : x?.lugar, x?.bandera, true)}${ps.map(p => fila(datos, p))}`; });
  const titulos = { vivo: 'No se está jugando nada ahora', mios: 'No hay partidos de tus equipos este día' };
  return h`<header class="cabeza"><div class="f">${marca(22)}<h1 class="titulo crece">Fuchibol</h1><a class="toque" href="#/equipos" aria-label="Elegir tus equipos">${icono(favoritos.size ? 'estrella_llena' : 'estrella')}</a></div><div class="dias" data-guarda="dias">${dias.map(x => h`<button data-a="dia" data-v="${x}" aria-pressed="${x === d}" aria-label="${fechaTitulo(x)}, ${cuantos(porDia.get(x).length, 'partido', 'partidos')}"><span>${x === h0 ? 'Hoy' : mayuscula(fechaDe(x).toLocaleDateString(ES, { weekday: 'short' }).replace('.', ''))}</span><span class="cifra">${fechaDe(x).getDate()}</span><i style="width:${Math.round(4 + 28 * Math.sqrt(porDia.get(x).length / tope))}px"></i></button>`)}</div></header>
${s.datos.sinRed && avisoBanda('Sin conexión. Estás viendo lo último que se guardó.')}${viejo(datos)}${instalar(s)}
<div class="caja f" style="padding-top:14px;gap:8px"><div class="crece"><h1>${fechaTitulo(d)}</h1><p class="nota">${resumen}</p></div>${d !== h0 && h`<button class="opcion" data-a="dia" data-v="">Hoy</button>`}</div>
<div class="opciones" data-guarda="op">${opcion('todos', 'Todos')}${(enJuego > 0 || s.filtro === 'vivo') && opcion('vivo', `En vivo ${enJuego}`, true)}${opcion('mios', 'Mis equipos')}</div>
${!l.length ? vacio('No hay partidos este día', 'Prueba con otra fecha.') : !ver.length ? vacio(titulos[s.filtro], 'Puedes ver todos los partidos del día.', h`<button class="opcion" data-a="filtro" data-v="todos">Ver todos</button>${s.filtro === 'mios' && h`<a class="opcion" href="#/equipos" style="color:inherit;text-decoration:none">Elegir equipos</a>`}`) : h`${est && estelar(datos, est, mio(est))}${m2.length > 0 && h`${cabeza(m2, 'Tus equipos', '', null)}${m2.map(p => fila(datos, p))}`}${lista}`}`;
}
/** Los datos se rehacen solos varias veces al día: si llevan mucho quietos, se dice. */
const viejo = datos => { const n = (Date.now() - datos.generado) / 36e5; return n > 26 ? avisoBanda(`Los pronósticos no se actualizan desde hace ${cuantos(Math.round(n / 24), 'día', 'días')}. Los marcadores en vivo sí.`) : ''; };

// ---- un partido ----

export function partido(s, p, det) {
  const { datos, favoritos } = s; if (!p) return h`${arriba('Partido')}${vacio('Este partido ya no está', 'Salió del calendario o cambió de fecha.')}`;
  const v = datos.vivo(p), x = hora(p), d = datos.div(p.div), n = [datos.nombre(p.local), datos.nombre(p.visita)], real = p.jugado && signo(p.gl, p.gv), m = s.marcadores[p.clave];
  const centro = v ? h`<div class="goles cifra">${v.gl}<i></i>${v.gv}</div><div>${ahora(v)}</div><div class="chico">Pronóstico ${p.ml}-${p.mv}</div>` : p.jugado ? h`<div class="goles cifra">${p.gl}<i></i>${p.gv}</div><div class="fuerte">Final</div><div class="chico">${diaMesAnio(p.diaLocal)}</div>` : h`<div class="cifra" style="font-size:${x ? 46 : 26}px">${x ?? diaMes(p.diaLocal)}</div><div class="chico">${p.aplazado ? 'Aplazado' : x ? diaMesAnio(p.diaLocal) : 'Hora por definir'}</div>${p.ml != null && h`<div class="medio" style="font-size:13px;margin-top:8px">Pronóstico ${p.ml}-${p.mv}</div>`}`;
  const k = p.p && mayor(p.p), exacto = p.jugado && p.ml === p.gl && p.mv === p.gv;
  const cerrado = p.cierre <= ahoraS(), corte = p.copa?.alargue && p.jugado && p.copa;
  return h`<div class="pizarra" style="${colores(datos, p, true)}">${arriba(`${d?.nombre ?? p.div}${p.copa ? ` · ${p.copa.etapa}` : ` · ${d?.lugar ?? ''}`}`, !p.jugado && p.p && h`<button class="toque" data-a="compartirPartido" aria-label="Compartir">${icono('compartir')}</button>`)}<div class="duelo" style="padding:6px 8px 20px">${lado(datos, p.local, 76)}<div class="medio0">${centro}</div>${lado(datos, p.visita, 76)}</div></div>
<div style="${colores(datos, p)}">
${corte && h`<div class="caja" style="padding-top:18px"><p class="fuerte">${corte.penales ? `Terminó ${corte.alargue.join('-')} y ganó ${n[corte.penales[0] > corte.penales[1] ? 0 : 1]} en los penales, ${Math.max(...corte.penales)}-${Math.min(...corte.penales)}.` : `Terminó ${corte.alargue.join('-')} en el alargue.`}</p><p class="nota">El marcador de arriba es el de los 90 minutos, que es lo que se pronostica.</p></div>`}
${p.p ? h`<div class="caja" style="padding-top:22px">${bloques(datos, p, 40)}<div style="height:16px"></div>${p.jugado ? h`<div class="f" style="gap:10px">${acierto(k === real, true)}<span class="fuerte">${exacto ? 'El modelo acertó el marcador exacto.' : `El modelo ${k === real ? 'acertó el resultado' : 'falló'}. Decía ${p.ml}-${p.mv}.`}</span></div>` : det ? h`<p class="cifra" style="font-size:22px;line-height:1.15">${det.titular}</p>${det.aviso && h`<div class="aviso falla">${icono('aviso')}<span class="suave">${det.aviso}</span></div>`}<p class="nota" style="margin-top:4px">Es una estimación, no una garantía. ${det.alcance}</p>` : ''}</div>` : h`<p class="caja suave" style="padding-top:22px">El modelo no tiene pronóstico para este partido.</p>`}
${enTusGrupos(s, p)}
${!p.jugado && !p.aplazado && p.p && (m || !cerrado) && seccion('Tu marcador', cerrado ? h`<p>Pusiste ${m.gl}-${m.gv}. El modelo, ${m.ml}-${m.mv}. Falta el resultado final.</p>` : h`${s.goles ? pasos(n, s.goles.a, s.goles.b) : ''}<div style="height:12px"></div><button class="boton" data-a="guardarMarcador" ${m && m.gl === s.goles.a && m.gv === s.goles.b ? 'disabled' : ''}>${!m ? `Guardar ${s.goles.a}-${s.goles.b}` : m.gl === s.goles.a && m.gv === s.goles.b ? 'Guardado' : `Cambiar a ${s.goles.a}-${s.goles.b}`}</button><p class="nota" style="margin-top:8px">3 puntos por el marcador exacto y 1 por acertar el resultado. El modelo pronostica ${p.ml}-${p.mv}.</p>${cuentaEn(s, p, m)}`)}
${p.jugado || !det ? '' : cuerpo(datos, p, det, n, s.verMatriz)}
<div class="caja botones" style="padding-top:28px">${[p.local, p.visita].map((e, i) => h`<button class="boton linea" data-a="favorito" data-v="${e}">${icono(favoritos.has(e) ? 'estrella_llena' : 'estrella')}<span class="corta">${favoritos.has(e) ? `${n[i]} es de tus equipos` : `Agregar a ${n[i]} a tus equipos`}</span></button>`)}</div></div>`;
}
function cuerpo(datos, p, det, n, todo) {
  const mejor = [p.ml, p.mv], top = det.marcadores[0], igual = top[0] === mejor[0] && top[1] === mejor[1], k = mayor(p.p), max = Math.max(...det.matriz.flat());
  const [a, b] = par(datos, p.local, p.visita), hueco = rgb(oscuro() ? '1E2125' : 'F1F2F3'), gris = rgb(oscuro() ? '6C737E' : 'A6ACB5');
  const casilla = (x, i, j) => { const f = mezcla(hueco, [a, gris, b][signo(i, j)], .04 + .96 * x / max); return h`<td style="background:${css(f)};color:${css(sobre(f))}" class="${i === p.ml && j === p.mv ? 'mejor' : ''}">${x >= .005 ? Math.round(x * 100) : '·'}</td>`; };
  const medidas = ['Tres goles o más', 'Marcan los dos', `${n[0]} no recibe gol`, `${n[1]} no recibe gol`, 'Se define por dos goles o más'];
  const contra = (j, e) => { const casa = j[1] === e, r = casa ? j[2] : j[1], g = casa ? [j[3], j[4]] : [j[4], j[3]], x = g[0] > g[1] ? 'G' : g[0] < g[1] ? 'P' : 'E'; return h`<div class="resultado"><span class="chico fecha" style="width:46px">${diaMes(j[0])}</span>${escudo(datos, r, 20)}<span class="medio corta">${datos.nombre(r)}</span><span class="chico crece">${casa ? 'en casa' : 'fuera'}</span><span class="cifra" style="font-size:20px">${g.join('-')}</span><span class="letra ${x}" role="img" aria-label="${{ G: 'Ganó', P: 'Perdió', E: 'Empató' }[x]}">${x}</span></div>`; };
  return h`${seccion('Marcador pronosticado', h`<div class="f" style="gap:14px;align-items:flex-end"><span class="cifra" style="font-size:72px">${mejor.join('-')}</span><div style="padding-bottom:10px"><div class="cifra" style="font-size:26px">${pct(det.mejor)}</div><p class="nota">${k === 1 ? 'Si empatan' : `Si gana ${n[k ? 1 : 0]}`}.${igual ? ' También es el que más se repite.' : ` En total se repite más el ${top[0]}-${top[1]}, con ${pct(top[2])}.`}</p></div></div><p class="chico" style="margin-top:12px">Los que siguen</p><div class="siguen">${det.marcadores.filter(x => x[0] !== p.ml || x[1] !== p.mv).slice(0, 5).map(x => h`<div><div class="cifra">${x[0]}-${x[1]}</div><div class="chico">${pct(x[2])}</div></div>`)}</div><div style="height:14px"></div><button class="boton linea" data-a="matriz">${todo ? 'Ocultar la tabla de marcadores' : 'Ver todos los marcadores'}</button>${todo && h`<table class="matriz" style="margin-top:14px"><caption class="chico" style="text-align:left;padding:0 0 4px 30px">Goles de ${n[1]}</caption><tr><th></th>${[0, 1, 2, 3, 4, 5].map(j => h`<th scope="col">${j}</th>`)}</tr>${det.matriz.map((f, i) => h`<tr><th scope="row">${i}</th>${f.map((x, j) => casilla(x, i, j))}</tr>`)}</table><p class="nota">Goles de ${n[0]} de arriba abajo. Cada casilla es el porcentaje de ese marcador.</p>`}`)}
${seccion('Goles', h`<div class="datos2">${det.goles.map((g, i) => h`<div><div class="cifra">${dec(g)}</div><div class="nota">goles esperados de ${n[i]}</div></div>`)}</div>${det.medidas.map((x, i) => h`<div class="medida"><div><span>${medidas[i]}</span><span class="cifra">${pct(x)}</span></div><div class="regla"><i style="width:${(x * 100).toFixed(1)}%"></i></div></div>`)}`)}
${seccion('Por qué', h`<div class="f chico" style="gap:7px;color:var(--tinta)">${muestra(0)}<span class="crece corta">${n[0]}</span><span class="crece corta fin">${n[1]}</span>${muestra(2)}</div>${det.porque.map(([t, x, w]) => h`<div class="factor"><div class="fuerte">${t}</div><div class="eje"><i style="${w > 0 ? 'right' : 'left'}:50%;width:${Math.abs(w) * 50}%;background:var(--${w > 0 ? 'local' : 'visita'})"></i></div><p class="nota">${x}</p></div>`)}`)}
${seccion('Últimos partidos', [p.local, p.visita].map((e, i) => h`<div style="margin-bottom:18px"><h3 style="font-size:19px;padding-bottom:8px">${n[i]}</h3>${det.forma[i].length ? det.forma[i].map(j => contra(j, e)) : h`<p class="nota">Sin partidos recientes.</p>`}</div>`))}
${seccion('Entre ellos', det.cruces.length ? det.cruces.map(j => h`<div class="resultado"><span class="chico fecha">${diaMesAnio(j[0])}</span><span class="crece corta fin ${j[3] > j[4] ? 'fuerte' : ''}">${datos.nombre(j[1])}</span><span class="cifra" style="font-size:20px">${j[3]}-${j[4]}</span><span class="crece corta ${j[4] > j[3] ? 'fuerte' : ''}">${datos.nombre(j[2])}</span></div>`) : h`<p class="suave">No hay partidos entre ellos en los datos de la app.</p>`)}`;
}

// ---- Pronósticos ----

export function cotejo(s, p) {
  const m = s.marcadores[p.clave], { datos } = s, q = p.p && pct3(p.p), subido = m && s.grupo && tiene(s.grupo, datos, m);
  return h`<button class="cotejo" data-a="poner" data-v="${p.clave}" style="${colores(datos, p)}"><div class="f"><span class="n ${m && m.gl > m.gv ? 'gana' : ''}">${datos.nombre(p.local)}</span>${escudo(datos, p.local, 24)}<span class="q">${m ? h`<span class="cifra">${m.gl}-${m.gv}</span>` : q && h`<span class="chico">${q.join('  ')}</span>${franja(p.p, 7)}`}</span>${escudo(datos, p.visita, 24)}<span class="n ${m && m.gv > m.gl ? 'gana' : ''}">${datos.nombre(p.visita)}</span></div><div class="chico">${m && (s.grupo && !subido ? 'Tu marcador, por subir · ' : 'Tu marcador · ')}${datos.div(p.div)?.nombre} · ${cuando(p)}</div></button>`;
}
function filaMia(s, m, p) {
  const { datos } = s, v = datos.vivo(p), fin = p?.jugado, n = fin && puntos(m.gl, m.gv, p);
  return h`<${h`a`} class="fila" ${p ? h`href="${irA(p)}"` : ''}>${escudo(datos, m.local, 26)}${escudo(datos, m.visita, 26)}<div class="crece"><div class="fuerte corta">${datos.nombre(m.local)} - ${datos.nombre(m.visita)}</div><div class="nota">${fin ? `Final ${p.gl}-${p.gv}` : v ? `${v.minuto}, ${v.gl}-${v.gv}` : p ? cuando(p) : diaMes(m.dia)}. Tú ${m.gl}-${m.gv}, modelo ${m.ml}-${m.mv}</div></div>${fin && h`<span class="cifra ${n ? 'bien' : 'suave'}" style="font-size:28px">${n ? `+${n}` : 0}</span>`}</a>`;
}
export function pronosticos(s) {
  const { datos, favoritos } = s, t = ahoraS(), h0 = Math.floor(t / 86400), ver = s.pestana, cab = h`<header class="cabeza"><div class="f"><h1 class="crece" style="font-size:28px">Pronósticos</h1></div>${pestanas(['Tus marcadores', 'Aciertos del modelo'], ver)}</header>`;
  if (ver === 1) return h`${cab}${aciertos(s)}`;
  const l = Object.values(s.marcadores).map(m => [m, datos.buscar(m.clave)]).sort((a, b) => b[0].dia - a[0].dia), listos = l.filter(([, p]) => p?.jugado), abiertos = l.filter(([, p]) => !p?.jugado).reverse();
  const yo = listos.reduce((a, [m, p]) => a + puntos(m.gl, m.gv, p), 0), el = listos.reduce((a, [m, p]) => a + puntos(m.ml, m.mv, p), 0), bien = f => listos.filter(([m, p]) => puntos(...f(m), p) > 0).length;
  const mio = p => favoritos.has(p.local) || favoritos.has(p.visita) ? 0 : 1, lejos0 = p => p.dia > h0 + 5 ? 1 : 0;
  const faltan = datos.partidos.filter(p => !p.jugado && !p.aplazado && p.p && p.dia >= h0 - 1 && p.dia <= h0 + 10 && (p.inicio ? p.inicio > t : p.dia > h0) && !s.marcadores[p.clave]).sort((a, b) => mio(a) - mio(b) || lejos0(a) - lejos0(b) || datos.orden(a.div) - datos.orden(b.div) || (a.inicio ?? 1e12) - (b.inicio ?? 1e12)).slice(0, s.mas ? 40 : 10).sort((a, b) => a.cierre - b.cierre);
  return h`${cab}${listos.length > 0 && h`<div class="pizarra" style="padding:18px var(--m) 20px"><h2 style="font-size:28px">${yo > el ? `Le ganas al modelo por ${yo - el}` : yo < el ? `El modelo te gana por ${el - yo}` : 'Van empatados'}</h2><div class="datos2" style="margin:10px 0 0">${[['Tú', yo, `Acertaste ${bien(m => [m.gl, m.gv])} de ${listos.length}`], ['Modelo', el, `Acertó ${bien(m => [m.ml, m.mv])} de ${listos.length}`]].map(([q, n, x]) => h`<div><div><span class="cifra" style="font-size:64px">${n}</span> <span class="chico">${n === 1 ? 'punto' : 'puntos'}</span></div><div class="fuerte">${q}</div><div class="nota">${x}</div></div>`)}</div></div>`}
${faltan.length > 0 ? h`${titulo('Próximos partidos', 'Toca uno y pon tu marcador.')}${faltan.map(p => cotejo({ ...s, grupo: null }, p))}${!s.mas && faltan.length === 10 && h`<div class="caja" style="padding-top:12px"><button class="boton linea" data-a="mas">Ver más partidos</button></div>`}` : !l.length && vacio('Sin pronósticos', 'Cuando haya partidos por jugar, aquí podrás poner tu marcador y compararte con el modelo.')}
${abiertos.length > 0 && h`${titulo('Por definirse')}${abiertos.map(([m, p]) => filaMia(s, m, p))}`}${listos.length > 0 && h`${titulo('Cerrados')}${listos.map(([m, p]) => filaMia(s, m, p))}`}`;
}
function aciertos(s) {
  const { datos } = s, todo = datos.estado.aciertos, meses = [...new Set(todo.map(x => x[0]))].sort().reverse().slice(0, 12), x = todo.filter(y => !s.mes || y[0] === s.mes), suma = l => l.reduce((a, y) => [a[0] + y[2], a[1] + y[3], a[2] + y[4]], [0, 0, 0]);
  const t = suma(x), por = new Map(); for (const y of x) por.set(y[1], [...(por.get(y[1]) ?? []), y]);
  const nom = m => { const [a, b] = m.split('-'); return mayuscula(new Date(a, b - 1, 1).toLocaleDateString(ES, { month: 'long', year: 'numeric' }).replace(' de ', ' ')); };
  return h`<div class="opciones" data-guarda="meses">${[['', 'Todo'], ...meses.map(m => [m, nom(m)])].map(([k, n]) => h`<button class="opcion" data-a="mes" data-v="${k}" aria-pressed="${(s.mes ?? '') === k}">${n}</button>`)}</div>
<div class="caja datos2" style="padding-top:22px"><div><div class="cifra" style="font-size:56px">${t[0] ? pct(t[1] / t[0]) : '–'}</div><div class="nota">acertó quién gana o el empate: ${t[1].toLocaleString(ES)} de ${t[0].toLocaleString(ES)}</div></div><div><div class="cifra" style="font-size:56px">${t[0] ? pct(t[2] / t[0]) : '–'}</div><div class="nota">acertó el marcador exacto</div></div></div>
<p class="caja nota">Solo cuentan partidos posteriores al entrenamiento del modelo, con lo que decía antes de cada uno.</p>
${titulo('Por competición')}${[...por].sort(([a], [b]) => datos.orden(a) - datos.orden(b) || (a < b ? -1 : 1)).map(([k, l]) => { const y = suma(l), d = datos.div(k); return d && h`<div class="fila">${bandera(d.bandera, 24)}<div class="crece"><div class="medio corta">${d.nombre}</div><div class="chico">${d.lugar}. ${y[1]} de ${y[0]}</div></div><span class="cifra" style="font-size:22px">${pct(y[1] / y[0])}</span></div>`; })}`;
}

// ---- tus equipos ----

export const normal = s => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
export function equipos(s) {
  const { datos, favoritos } = s, q = normal(s.busca.trim()), l = Object.keys(datos.estado.equipos).filter(k => q ? normal(datos.nombre(k)).includes(q) || normal(k).includes(q) : favoritos.has(k)).sort((a, b) => favoritos.has(b) - favoritos.has(a) || datos.equipo(b).fuerza - datos.equipo(a).fuerza).slice(0, 40);
  return h`${arriba('Tus equipos')}<div class="caja"><label class="campo">Busca un equipo<input data-i="busca" value="${s.busca}" placeholder="Por ejemplo, Nacional" autocomplete="off" autocorrect="off" enterkeyhint="search"></label><p class="nota" style="margin:8px 0 12px">Salen primero en Partidos y en los próximos por pronosticar.</p></div>${l.length ? l.map(k => h`<button class="fila" data-a="favorito" data-v="${k}" role="checkbox" aria-checked="${favoritos.has(k)}">${escudo(datos, k, 32)}<span class="crece corta nom medio">${datos.nombre(k)}</span><span class="casilla">${icono('visto')}</span></button>`) : h`<p class="caja suave">${q ? 'No aparece ese equipo entre los que juegan por estos días.' : 'Todavía no has elegido ninguno.'}</p>`}`;
}

// ---- Amigos ----

const cuadro = (am, g, t, otra) => { const f = otra !== undefined ? otra : am?.foto(g); if (f) return h`<span class="cuadro" style="--t:${t}px;background-image:url(data:image/jpeg;base64,${f})"></span>`; const w = (g?.nombre ?? '').split(' ').filter(x => /^[\p{L}\p{N}]/u.test(x)), l = w.filter(x => x.length > 3); return h`<span class="cuadro" style="--t:${t}px" aria-hidden="true">${(l.length ? l : w).slice(0, 2).map(x => [...x][0].toUpperCase()).join('')}</span>`; };
const sinRed = () => avisoBanda('Los grupos no se pudieron actualizar. Ves lo último que se guardó; tus marcadores suben cuando vuelva la conexión.');
const apodo = (s, boton) => h`<form class="caja" data-f="apodo" style="padding-top:24px"><h1 style="font-size:28px">¿Cómo te van a ver?</h1><p class="suave" style="margin-bottom:18px">Es el nombre que sale en la tabla de tus grupos.</p><label class="campo">Tu apodo<input data-i="apodo" maxlength="20" value="${s.apodo}" placeholder="Por ejemplo, Juancho" autocomplete="off"></label>${falla(s.falla)}<div style="height:16px"></div><button class="boton" ${!s.apodo.trim() || s.amigos.ocupado ? 'disabled' : ''}>${s.amigos.ocupado ? 'Guardando…' : boton}</button></form>`;
export function amigos(s) {
  const am = s.amigos, cab = h`<header class="cabeza"><div class="f"><h1 class="crece" style="font-size:28px">Amigos</h1></div></header>`;
  if (!am) return h`${cab}${vacio('La polla todavía no está disponible', 'Mientras tanto puedes poner tus marcadores en Pronósticos y compararte con el modelo.')}`;
  if (!am.uid) return h`${cab}<div class="pizarra" style="padding:26px var(--m) 24px"><h1>Arma la polla con tus amigos</h1><p class="suave" style="margin-top:8px">Cada uno pone sus marcadores. Gana quien sume más puntos, y el modelo juega como uno más.</p></div><div class="caja">${[['Crea un grupo', 'Elige las ligas y copas que cuentan y comparte el código.'], ['Pon tus marcadores', 'Se cierran cuando empieza cada partido. Hasta ese momento nadie ve los de los demás.'], ['Suma puntos', '3 por el marcador exacto y 1 por acertar quién gana o el empate.']].map(([t, x], i) => h`<div class="f" style="padding:14px 0;align-items:flex-start;border-bottom:1px solid var(--linea)"><span class="cifra num">${i + 1}</span><div><h2>${t}</h2><p class="nota">${x}</p></div></div>`)}<div style="height:20px"></div>
${s.iphone && !s.instalada && h`<div class="aviso banda" style="margin-bottom:12px">${icono('aviso')}<span>Antes de entrar, agrega Fuchibol a tu pantalla de inicio y ábrela desde allá. En el iPhone la app instalada no comparte la sesión con Safari.</span></div>`}<button class="boton" data-a="google" ${am.ocupado || s.yendo ? 'disabled' : ''}>${am.ocupado || s.yendo ? 'Entrando…' : 'Entrar con Google'}</button>${falla(s.falla)}<p class="fuerte" style="margin:10px 0 8px">Si ya juegas en Android, entra con la misma cuenta y verás tus grupos.</p><p class="nota">La cuenta es opcional: todo lo demás funciona igual sin entrar. Tus amigos solo ven el apodo que elijas. Tu correo queda guardado en la cuenta, pero no se le muestra a nadie. Puedes borrar todo cuando quieras.</p></div>`;
  if (!am.apodo) return h`${cab}${apodo(s, 'Guardar apodo')}`;
  return h`${cab}${am.sinRed && sinRed()}${am.grupos.length ? h`${titulo('Tus grupos')}${am.grupos.map(g => { const t = tabla(g, s.datos), mio = t.find(x => x.uid === am.uid), n = Math.max(...t.map(x => x.jugados)); return h`<a class="fila" href="#/grupo/${g.id}" style="min-height:76px;gap:14px">${cuadro(am, g, 48)}<div class="crece"><h2 class="corta">${g.nombre}</h2><p class="nota">${cuantos(g.miembros.length, 'persona', 'personas')} y el modelo. ${!n ? 'Aún sin partidos jugados.' : t[0].uid === am.uid ? 'Vas adelante.' : `Adelante va ${t[0].apodo}, con ${t[0].puntos}.`}</p></div>${mio && n > 0 && h`<div class="fin"><div class="cifra" style="font-size:30px">${mio.puesto}.º</div><div class="chico">${cuantos(mio.puntos, 'punto', 'puntos')}</div></div>`}${icono('derecha', 'suave')}</a>`; })}` : vacio('Todavía no tienes grupos', 'Crea uno y comparte el código, o entra con el que te enviaron.')}
<div class="caja botones" style="padding-top:18px"><a class="boton" href="#/crear">Crear un grupo</a><a class="boton linea" href="#/entrar">Entrar con código</a></div><div class="seccion filas"><header style="margin:0"></header></div><a class="fila" href="#/cuenta">${icono('persona')}<div class="crece"><h2 class="corta">Juegas como ${am.apodo}</h2><p class="nota">Apodo, sesión y datos</p></div>${icono('derecha', 'suave')}</a>`;
}

const voz = (x, yo) => `Puesto ${x.puesto}, ${x.uid === yo ? 'tú' : x.apodo}: ${cuantos(x.puntos, 'punto', 'puntos')}, ${cuantos(x.exactos, 'marcador exacto', 'marcadores exactos')} y ${cuantos(x.aciertos, 'acierto', 'aciertos')} en ${cuantos(x.jugados, 'partido', 'partidos')}`;
function resumen(t, yo) {
  const mio = t.find(x => x.uid === yo), n = Math.max(...t.map(x => x.jugados)); if (!mio) return ''; if (!n) return 'Todavía no se ha jugado ningún partido del grupo.';
  const otro = t.find(x => x.uid !== yo), d = t[0].puntos - mio.puntos;
  return `${mio.puesto === 1 ? otro.puesto === 1 ? `Vas adelante, empatado con ${otro.apodo}` : `Vas adelante por ${mio.puntos === otro.puntos ? 'marcadores exactos' : cuantos(mio.puntos - otro.puntos, 'punto', 'puntos')}` : `Vas de ${mio.puesto}.º, ${d ? `a ${cuantos(d, 'punto', 'puntos')} de` : 'igual en puntos que'} ${t[0].apodo}`}. ${cuantos(n, 'partido jugado', 'partidos jugados')}.`;
}
/** Lo que puso cada uno en un partido que ya empezó. */
function jugadas(g, c, yo) {
  if (!c.jugadas) return h`<p class="nota">Los marcadores de los demás llegan en un momento.</p>`;
  const l = g.miembros.filter(m => c.jugadas[m.uid]).map(m => [m.uid === yo ? 'Tú' : m.apodo, c.jugadas[m.uid], c.puntosDe(m.uid)]).sort((a, b) => (b[2] ?? 0) - (a[2] ?? 0) || a[0].localeCompare(b[0], 'es')), faltan = g.miembros.filter(m => !c.jugadas[m.uid]).length;
  const f = (n, x, q, nota) => h`<div><div class="crece"><div class="medio corta">${n}</div>${nota && h`<div class="chico">${nota}</div>`}</div><span class="cifra">${x}</span>${q != null && h`<span class="mas ${q ? 'bien' : 'suave'}">${q ? `+${q}` : 0}</span>`}</div>`;
  return h`${l.map(([n, j, q]) => f(n, `${j[0]}-${j[1]}`, q, c.vale(j) ? '' : 'Puesto con el partido empezado: no cuenta'))}${f('Modelo', `${c.cita.ml}-${c.cita.mv}`, c.puntosModelo)}${faltan > 0 && h`<p class="nota">${faltan === 1 ? '1 persona no puso marcador.' : `${faltan} personas no pusieron marcador.`}</p>`}`;
}
export function grupo(s, g) {
  const am = s.amigos, { datos } = s, yo = am?.uid; if (!g || !yo) return h`${arriba('Grupo')}${vacio('Ya no estás en este grupo', 'Salió de tu lista o lo borraron.')}`;
  const t = tabla(g, datos), dueno = yo === g.dueno, ver = s.pestana;
  return h`<div class="pizarra">${arriba(`${cuantos(g.miembros.length, 'persona', 'personas')} y el modelo`, h`${dueno && h`<a class="toque" href="#/grupo/${g.id}/cambiar" style="color:inherit" aria-label="Cambiar foto, nombre o competiciones">${icono('foto')}</a>`}<button class="toque" data-a="invitar" aria-label="Compartir invitación">${icono('compartir')}</button>`)}<div class="f caja" style="gap:14px;padding-bottom:14px;padding-top:4px">${am.foto(g) && cuadro(am, g, 64)}<div class="crece"><h1 style="overflow-wrap:anywhere">${g.nombre}</h1><p class="suave">${resumen(t, yo)}</p></div></div>${pestanas(['Tabla', 'Partidos', 'Grupo'], ver)}</div>${am.sinRed && sinRed()}${ver === 0 ? verTabla(t, yo, g) : ver === 1 ? verPartidos(s, g, yo) : verGrupo(s, g, yo)}`;
}
function verTabla(t, yo, g) {
  const podio = t.length >= 3 && t.some(x => x.jugados) ? t.slice(0, 3) : [], resto = t.slice(podio.length);
  return h`${podio.length > 0 && h`<div class="podio">${[1, 0, 2].map(i => { const x = podio[i]; return h`<div class="${i ? '' : 'uno'}" role="img" aria-label="${voz(x, yo)}">${x.uid == null && marca(18)}<div class="nombre">${x.apodo}</div>${x.uid === yo && h`<div class="chico">tú</div>`}<div class="bloque" style="min-height:${[156, 122, 98][i]}px"><div class="cifra">${x.puntos}</div><div class="chico" style="color:inherit">${x.puntos === 1 ? 'punto' : 'puntos'}</div><div class="chico corta" style="color:inherit;opacity:.8;margin-top:4px">${x.puesto}.º · ${cuantos(x.exactos, 'exacto', 'exactos')}</div></div></div>`; })}</div>`}
<div class="tabla">${resto.length > 0 && h`<div class="fila rot" aria-hidden="true"><span class="crece"></span><span class="c ex">Exactos</span><span class="c">Aciertos</span><span class="t">Pts</span></div>`}${resto.map(x => h`<div class="fila ${x.uid === yo ? 'yo' : ''}" role="img" aria-label="${voz(x, yo)}"><span class="p">${x.puesto}</span>${x.uid == null && h`${marca(16)}<span style="width:8px"></span>`}<div class="crece"><div class="corta ${x.uid === yo ? 'fuerte' : 'medio'}">${x.apodo}${x.uid === yo ? ' (tú)' : ''}</div><div class="chico">${cuantos(x.jugados, 'marcador', 'marcadores')}</div></div><span class="c ex">${x.exactos}</span><span class="c">${x.aciertos}</span><span class="t cifra">${x.puntos}</span></div>`)}</div>
<div class="caja" style="padding-top:14px"><p class="nota">3 puntos por el marcador exacto y 1 por acertar quién gana o el empate. Si hay empate en puntos, va primero quien tenga más exactos, que también suman como aciertos. Cuentan los 90 minutos.</p>${g.miembros.length === 1 && h`<button class="boton" data-a="invitar" style="margin-top:18px">Invitar amigos</button>`}</div>`;
}
function verPartidos(s, g, yo) {
  const { datos } = s, t = ahoraS(), h0 = Math.floor(t / 86400), l = cotejos(g, datos), empezo = c => c.cita.inicio / 1000 <= t || c.partido.cierre <= t;
  const jugando = l.filter(c => !c.partido.jugado && empezo(c) && c.partido.dia >= h0 - 7).sort((a, b) => b.cita.inicio - a.cita.inicio), listos = l.filter(c => c.partido.jugado).sort((a, b) => b.partido.cierre - a.partido.cierre).slice(0, 60);
  const por = datos.partidos.filter(p => !p.jugado && !p.aplazado && g.torneos.includes(p.div) && p.dia <= h0 + 10 && p.cierre > t).sort((a, b) => a.cierre - b.cierre || datos.orden(a.div) - datos.orden(b.div)).slice(0, 40);
  const destapado = (c, ya) => { const p = c.partido, v = datos.vivo(p), mia = c.jugadas?.[yo], n = c.puntosDe(yo), ab = s.abiertos[c.cita.id] ?? ya; return h`<button class="fila conlinea" data-a="abrir" data-v="${c.cita.id}" data-ya="${ya ? 1 : ''}" aria-expanded="${ab}">${escudo(datos, p.local, 26)}${escudo(datos, p.visita, 26)}<div class="crece"><div class="fuerte corta">${datos.nombre(p.local)} - ${datos.nombre(p.visita)}</div><div class="nota corta">${p.jugado ? `Final ${p.gl}-${p.gv}` : v ? `${v.minuto}, ${v.gl}-${v.gv}` : cuando(p)}. ${mia ? `Tú ${mia[0]}-${mia[1]}` : 'No pusiste marcador'}</div></div>${n != null && h`<span class="cifra ${n ? 'bien' : 'suave'}" style="font-size:24px">${n ? `+${n}` : 0}</span>`}${icono('abajo', ab ? 'suave gira' : 'suave')}</button>${ab && h`<div class="abierto">${jugadas(g, c, yo)}<a href="${irA(p)}" class="fuerte" style="display:block;padding:12px 0;color:inherit;text-decoration:none">Ver el partido</a></div>`}`; };
  return h`${jugando.length > 0 && h`${titulo('Empezaron')}${jugando.map(c => destapado(c, true))}`}${titulo('Por jugar', 'Toca uno y pon tu marcador. Vale para todos tus grupos.')}${por.length ? por.map(p => cotejo({ ...s, grupo: g }, p)) : h`<p class="caja suave">No hay partidos de estas competiciones en los próximos 10 días.</p>`}${listos.length > 0 && h`${titulo('Terminados')}${listos.map(c => destapado(c, false))}`}`;
}
const nombres = (datos, l) => `${l.map(k => datos.div(k)?.nombre).filter(Boolean).join(', ')}.`;
function verGrupo(s, g, yo) {
  const dueno = yo === g.dueno, sola = g.miembros.length === 1;
  return h`${seccion('Invitar', h`<p class="nota">Código para entrar</p><div class="cifra" style="font-size:44px">${conGuion(g.id)}</div><p class="nota" style="margin-bottom:12px">Quien tenga el código puede entrar. Compártelo solo con quien quieras en el grupo.</p><button class="boton" data-a="invitar">Compartir invitación</button>${falla(s.falla)}`)}
${titulo('Personas')}${g.miembros.map(m => h`<div class="fila" style="min-height:54px;padding-top:5px;padding-bottom:5px"><div class="crece"><div class="fuerte corta">${m.apodo}${m.uid === yo ? ' (tú)' : ''}</div>${m.uid === g.dueno && h`<div class="nota">Administra el grupo</div>`}</div>${dueno && m.uid !== yo && h`<button class="toque suave" data-a="sacar" data-v="${m.uid}" aria-label="Sacar a ${m.apodo}">${icono('equis')}</button>`}</div>`)}
${seccion('Competiciones que cuentan', h`<p>${nombres(s.datos, g.torneos)}</p>${dueno && h`<a class="boton linea" style="margin-top:12px" href="#/grupo/${g.id}/cambiar">Cambiar foto, nombre o competiciones</a>`}`)}<div class="caja" style="padding-top:26px"><button class="boton linea mal" data-a="salir">${sola ? 'Borrar el grupo' : 'Salir del grupo'}</button></div>`;
}
/** Crea un grupo o, con [g], cambia uno. */
export function armar(s, g) {
  const { datos, arma: a, amigos: am } = s, q = normal(a.busca.trim()), sel = new Set(a.torneos), busy = am.ocupado;
  const deEquipo = new Map(); if (q.length >= 3) for (const p of datos.partidos) for (const e of [p.local, p.visita]) if (!deEquipo.has(p.div) && normal(datos.nombre(e)).includes(q)) deEquipo.set(p.div, datos.nombre(e));
  const l = datos.estado.elegibles.map(k => datos.div(k)).filter(d => d && (!q || normal(`${d.nombre} ${d.lugar}`).includes(q) || deEquipo.has(d.codigo))); if (!q) l.sort((x, y) => a.antes.includes(y.codigo) - a.antes.includes(x.codigo));
  const hay = a.foto !== undefined ? a.foto : g && am.foto(g), n = cuantos(sel.size, 'competición', 'competiciones');
  return h`${arriba(g ? 'Cambiar el grupo' : 'Crear un grupo')}<form data-f="armar"><div class="caja"><div class="f" style="gap:16px;padding-bottom:12px">${cuadro(am, { ...g, nombre: a.nombre }, 84, a.foto !== undefined ? a.foto : g ? undefined : null)}<div class="crece"><label class="boton linea" style="cursor:pointer">${icono('foto')}${hay ? 'Cambiar foto' : 'Agregar foto'}<input type="file" accept="image/*" data-i="foto" style="position:absolute;opacity:0;width:1px;height:1px"></label>${hay && h`<button type="button" class="fuerte suave" data-a="sinFoto" style="min-height:44px">Quitar foto</button>`}</div></div><label class="campo">Nombre del grupo<input data-i="nombre" maxlength="30" value="${a.nombre}" placeholder="Por ejemplo, Los del barrio" autocomplete="off"></label></div>${seccion('¿Qué competiciones cuentan?', h`<label class="campo"><input data-i="liga" value="${a.busca}" aria-label="Buscar una competición" placeholder="Liga, copa, país o equipo" autocomplete="off" autocorrect="off"></label>`, '', 'Con pocas es más fácil que todos pongan sus marcadores.')}<div style="padding-top:8px">${l.length ? l.map(d => h`<button type="button" class="fila" role="checkbox" aria-checked="${sel.has(d.codigo)}" data-a="torneo" data-v="${d.codigo}" style="gap:16px">${bandera(d.bandera, 26)}<div class="crece"><div class="medio nom corta">${d.nombre}</div><div class="chico">${d.lugar}</div></div><span class="casilla">${icono('visto')}</span></button>`) : h`<p class="caja suave">Ninguna coincide.</p>`}</div><div class="pegado">${falla(s.falla)}<button class="boton" ${!a.nombre.trim() || !sel.size || busy ? 'disabled' : ''}>${busy ? 'Guardando…' : !a.nombre.trim() ? 'Falta el nombre' : !sel.size ? 'Elige al menos una competición' : `${g ? 'Guardar' : 'Crear'} con ${n}`}</button></div></form>`;
}
export function entrarGrupo(s) {
  const e = s.entrada, am = s.amigos, g = e.visto;
  return h`${arriba('Entrar con código')}<form class="caja" data-f="codigo" style="padding-top:12px"><label class="campo">Código<input data-i="codigo" value="${e.texto}" placeholder="ABCD-2345, o pega la invitación" autocomplete="off" autocorrect="off" autocapitalize="characters" spellcheck="false"></label>${falla(s.falla)}<div style="height:16px"></div>${!g ? h`<button class="boton" ${!e.codigo || am.ocupado ? 'disabled' : ''}>${am.ocupado ? 'Buscando…' : 'Buscar grupo'}</button>` : h`<div style="border-top:2px solid var(--tinta);padding-top:12px"><h1 style="font-size:28px">${g.nombre}</h1><p class="suave">Cuentan: ${nombres(s.datos, g.torneos)}</p><p class="nota" style="margin:6px 0 16px">Las personas del grupo verán tu apodo, ${am.apodo}, y tus marcadores cuando empiece cada partido.</p><button class="boton" ${am.ocupado ? 'disabled' : ''}>${am.ocupado ? 'Entrando…' : 'Entrar al grupo'}</button></div>`}</form>`;
}
export function cuenta(s) {
  const am = s.amigos; if (!am?.uid) return h`${arriba('Tu cuenta')}${vacio('No has entrado', 'Entra con Google desde Amigos.')}`;
  return h`${arriba('Tu cuenta')}${s.porBorrar && h`<div class="aviso banda">${icono('aviso')}<div><p class="fuerte">Ya confirmaste que eres tú</p><p>Falta un toque para borrar tu cuenta. No se puede deshacer.</p><button class="boton linea mal" data-a="borrarYa" style="margin-top:10px" ${am.ocupado ? 'disabled' : ''}>${am.ocupado ? 'Borrando…' : 'Borrar ahora'}</button></div></div>`}${apodo(s, 'Guardar apodo')}${seccion('Sesión', h`<p class="nota" style="margin-bottom:12px">Al cerrarla sigues en tus grupos. Cuando vuelvas a entrar, todo estará ahí.</p><button class="boton linea" data-a="cerrar">Cerrar sesión</button>`)}${seccion('Tus datos', h`<p class="nota" style="margin-bottom:12px">En internet se guardan tu correo de Google, tu apodo, tus grupos y los marcadores que pones en ellos. Borrar la cuenta elimina todo eso. Lo que está en este teléfono, como tus equipos, se queda.</p><button class="boton linea mal" data-a="borrar">Borrar mi cuenta</button>`)}`;
}

/** En qué grupos cuenta este partido y si el marcador ya llegó a cada uno. */
function cuentaEn(s, p, m) {
  const l = (s.amigos?.grupos ?? []).filter(g => g.torneos.includes(p.div)); if (!l.length) return ''; const n = x => x.map(g => g.nombre).join(', '), faltan = m ? l.filter(g => !tiene(g, s.datos, m)) : [];
  return h`<p class="nota" style="margin-top:4px">${!m ? `Cuenta para tus grupos: ${n(l)}.` : !faltan.length ? `Ya está en tus grupos: ${n(l)}.` : `Por subir a ${n(faltan)}. Necesita internet antes de que empiece el partido.`}</p>`;
}
function enTusGrupos(s, p) {
  const yo = s.amigos?.uid; if (!yo) return '';
  return s.amigos.grupos.map(g => { const c = cotejos(g, s.datos).find(x => x.partido === p); return c && c.cita.inicio / 1000 <= ahoraS() ? seccion(g.nombre, h`<div class="abierto" style="padding:0">${jugadas(g, c, yo)}</div>`, 'Marcadores del grupo') : ''; });
}
