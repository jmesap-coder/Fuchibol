// Lo que la web sabe de los partidos: lo que calculó el modelo (archivos de datos/, hechos con el código de Android) y, encima, los marcadores en vivo de ESPN.

const ESPN = 'https://site.api.espn.com/apis/site/v2/sports/soccer';
const DIA = 86400;
export const ahoraS = () => Math.floor(Date.now() / 1000);
/** Número de día (desde 1970) de una fecha local. */
export const diaDe = d => Math.round(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5);
export const fechaDe = n => { const d = new Date(n * 864e5); return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()); };
export const hoy = () => diaDe(new Date());

/** Lee y escribe en el teléfono. Si no se puede (modo privado o sin espacio), la app sigue igual. */
export const guardado = {
  leer(k, x) { try { const t = localStorage.getItem('fuchibol.' + k); return t == null ? x : JSON.parse(t); } catch { return x; } },
  poner(k, x) { try { if (x == null) localStorage.removeItem('fuchibol.' + k); else localStorage.setItem('fuchibol.' + k, JSON.stringify(x)); return true; } catch { return false; } },
};

export const signo = (a, b) => a > b ? 0 : a === b ? 1 : 2;
/** 3 puntos por el marcador exacto, 1 por acertar quién gana o el empate. */
export const puntos = (gl, gv, p) => gl === p.gl && gv === p.gv ? 3 : signo(gl, gv) === signo(p.gl, p.gv) ? 1 : 0;
/** Tres porcentajes enteros que siempre suman 100. */
export function pct3(p) {
  const b = p.map(x => Math.floor(x * 100 + 1e-9)); const falta = 100 - b.reduce((s, x) => s + x, 0);
  [0, 1, 2].sort((i, j) => (p[j] * 100 - b[j]) - (p[i] * 100 - b[i])).slice(0, falta).forEach(i => b[i]++); return b;
}
export const mayor = p => p.indexOf(Math.max(...p));

export class Partido {
  constructor(r) {
    const [sufijo, div, dia, inicio, local, visita, gl, gv, p, ml, mv, aplazado, copa] = r;
    Object.assign(this, { div, dia, inicio, local, visita, gl, gv, p, ml, mv, aplazado: !!aplazado, clave: `${div}|${local}|${visita}|${sufijo}` });
    this.copa = copa && { id: copa[0], etapa: copa[1], alargue: copa[2], penales: copa[3], unico: !!copa[4] };
  }
  get jugado() { return this.gl != null && this.gv != null; }
  get diaLocal() { return this.inicio ? diaDe(new Date(this.inicio * 1000)) : this.dia; }
  /** Cuándo se cierra. Si no se sabe la hora, al empezar ese día: se corrige cuando se conozca. */
  get cierre() { return this.inicio ?? this.dia * DIA; }
}

/** Goles a los 90 minutos y, si hubo alargue o penales, cómo terminó. */
function noventa(x) {
  let a = x.gl, b = x.gv; const largo = x.detalle === 'STATUS_FINAL_AET' || x.detalle === 'STATUS_FINAL_PEN';
  if (largo) for (const s of x.goles) if (s.seg > 5400) { if (s.lado === 0) a--; else if (s.lado === 1) b--; }
  return { a: Math.max(a, 0), b: Math.max(b, 0), largo };
}

/** Un partido como lo cuenta ESPN. */
export function leerVivo(e) {
  const c = e.competitions[0], st = e.status ?? c.status, de = k => c.competitors.find(x => x.homeAway === k), l = de('home'), v = de('away');
  const goles = (c.details ?? []).filter(d => d.scoringPlay && !d.shootout).map(d => ({ seg: d.clock?.value ?? 0, lado: String(d.team?.id) === String(l.team.id) ? 0 : 1 }));
  const entero = x => { const n = parseInt(x, 10); return Number.isFinite(n) ? n : 0; };
  return {
    id: e.id, liga: /l:(\d+)/.exec(e.uid ?? '')?.[1] ?? '', inicio: Date.parse(c.date ?? e.date) / 1000, estado: st.type.state, detalle: st.type.name ?? '', reloj: st.displayClock ?? '',
    idL: String(l.team.id), idV: String(v.team.id), gl: entero(l.score), gv: entero(v.score), pl: l.shootoutScore ?? null, pv: v.shootoutScore ?? null, goles,
    get terminado() { return this.estado === 'post' && /^STATUS_(FULL|FINAL)/.test(this.detalle); },
    get minuto() { return this.detalle === 'STATUS_HALFTIME' ? 'Descanso' : this.detalle === 'STATUS_SHOOTOUT' ? 'Penales' : this.terminado ? 'Final' : this.reloj; },
  };
}

export class Datos {
  constructor(base = 'datos/') {
    this.base = base; this.partidos = []; this.porClave = new Map(); this.meses = new Map(); this.estado = null; this.vivos = new Map(); this.finales = new Map();
    this.detalles = new Map(); this.sinRed = false; this.generado = 0; this.version = 0; this.ultimoVivo = 0;
  }
  async pedir(f) { const r = await fetch(this.base + f); if (!r.ok) throw new Error(`${r.status} ${f}`); return r.json(); }

  /** Baja lo que se ve en el calendario y, si hace falta, los meses de los marcadores viejos. Devuelve si algo cambió. */
  async cargar(desde = Infinity) {
    const e = await this.pedir('estado.json'); const nuevo = e.generado !== this.generado;
    const mesDe = n => { const d = new Date(n * 864e5); return d.getUTCFullYear() * 100 + d.getUTCMonth() + 1; };
    const a = mesDe(Math.min(desde, hoy() - 10)); const faltan = e.meses.filter(m => m >= a && (nuevo || !this.meses.has(m)));
    if (!nuevo && !faltan.length) return false;
    const l = await Promise.all(faltan.map(m => this.pedir(`meses/${m}.json`)));
    if (nuevo) { this.meses.clear(); this.detalles.clear(); this.estado = e; this.generado = e.generado; this.ids = new Map(); for (const [k, q] of Object.entries(e.equipos)) for (const i of q[4]) this.ids.set(i, k); }
    faltan.forEach((m, i) => this.meses.set(m, l[i])); this.armar(); return true;
  }
  armar() {
    this.partidos = [...this.meses.keys()].sort().flatMap(m => this.meses.get(m)).map(r => new Partido(r)); this.porClave = new Map(this.partidos.map(p => [p.clave, p]));
    for (const x of this.finales.values()) this.cerrar(x); this.version++;
  }
  /** Donde el mismo cruce se repite en el año, la clave lleva el día: si la fuente lo corrió un poco, sigue siendo el mismo partido. */
  buscar(clave) {
    const p = this.porClave.get(clave); if (p) return p; const i = clave.lastIndexOf('|'), d = Number(clave.slice(i + 1));
    if (Number.isInteger(d) && d > 10000) for (const n of [1, -1, 2, -2, 3, -3]) { const q = this.porClave.get(`${clave.slice(0, i)}|${d + n}`); if (q) return q; }
    return undefined;
  }
  async detalle(p) {
    if (!this.detalles.has(p.dia)) this.detalles.set(p.dia, this.pedir(`detalle/${p.dia}.json`).catch(x => { this.detalles.delete(p.dia); throw x; }));
    return (await this.detalles.get(p.dia))[p.clave] ?? null;
  }

  equipo(k) { const q = this.estado?.equipos[k]; return q ? { clave: k, nombre: q[0], abr: q[1], c1: q[2], c2: q[3], id: q[4][0], fuerza: q[5] } : { clave: k, nombre: k.slice(k.indexOf('|') + 1), abr: k.slice(k.indexOf('|') + 1).replace(/[^\p{L}]/gu, '').slice(0, 3).toUpperCase(), c1: '', c2: '', id: null, fuerza: 0 }; }
  nombre(k) { return this.equipo(k).nombre; }
  div(d) { const x = this.estado?.divs[d]; return x ? { codigo: d, nombre: x[0], lugar: x[1], bandera: x[2], orden: x[3], copa: !!x[4] } : null; }
  orden(d) { return this.estado?.divs[d]?.[3] ?? 99; }

  // ---- en vivo ----

  vivo(p) { if (!p || p.jugado) return null; const x = this.vivos.get(`${p.local}>${p.visita}`); return x && x.estado !== 'pre' && (x.estado !== 'post' || x.terminado) && Math.abs(Math.floor(x.inicio / DIA) - p.dia) <= 1 ? x : null; }
  /** ¿Hay algo que pueda estar jugándose? */
  hayVivo(l = this.partidos) { const t = ahoraS(); return l.some(p => !p.jugado && !p.aplazado && p.inicio && t - p.inicio > -600 && t - p.inicio < 4 * 3600); }

  /** Cierra el partido con el final visto en vivo, con las mismas reglas de la app: en liga solo si terminó en 90 minutos. */
  cerrar(x) {
    const a = this.ids?.get(x.idL), b = this.ids?.get(x.idV); if (!a || !b) return false;
    const p = this.partidos.find(p => p.local === a && p.visita === b && !p.jugado && (p.copa ? p.copa.id === x.id : Math.abs(Math.floor(x.inicio / DIA) - p.dia) <= 3)); if (!p) return false;
    if (!p.copa) { if (x.detalle !== 'STATUS_FULL_TIME' || this.estado.espn[x.liga] !== p.div) return false; p.gl = x.gl; p.gv = x.gv; return true; }
    const n = noventa(x), igual = Math.min(n.a, n.b); p.gl = n.largo && p.copa.unico ? igual : n.a; p.gv = n.largo && p.copa.unico ? igual : n.b;
    if (n.largo) { p.copa.alargue = [x.gl, x.gv]; if (x.detalle === 'STATUS_FINAL_PEN') p.copa.penales = [x.pl ?? 0, x.pv ?? 0]; }
    return true;
  }

  /** Un día de ESPN, que los ordena con la hora de Nueva York. Devuelve si cambió algo que se ve. */
  async pedirDia(fecha) {
    const r = await fetch(`${ESPN}/all/scoreboard?dates=${fecha}&limit=500`); if (!r.ok) throw new Error(`ESPN ${r.status}`);
    const o = await r.json(); if (!Array.isArray(o.events)) throw new Error('ESPN cambió'); return this.anotar(o.events);
  }
  anotar(eventos) {
    let cambio = false;
    for (const e of eventos) {
      let x; try { x = leerVivo(e); } catch { continue; }
      const a = this.ids.get(x.idL), b = this.ids.get(x.idV); if (!a || !b) continue;
      const k = `${a}>${b}`, v = this.vivos.get(k); if (!v || v.minuto !== x.minuto || v.estado !== x.estado || v.gl !== x.gl || v.gv !== x.gv) cambio = true;
      this.vivos.set(k, x); if (x.terminado && !this.finales.has(x.id)) { this.finales.set(x.id, x); if (this.cerrar(x)) { cambio = true; this.version++; } }
    }
    return cambio;
  }
  /** Los marcadores de hoy y, si quedó alguno de los tres días anteriores sin resultado, también los de ese día. */
  async ponerVivo() {
    const ny = s => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/New_York' }).format(new Date(s * 1000)).replaceAll('-', ''); const t = ahoraS(); const dias = new Set([ny(t)]); this.viejos ??= new Set();
    for (const p of this.partidos) if (!p.jugado && !p.aplazado && p.inicio && p.inicio < t - 100 * 60 && p.inicio > t - 3 * DIA) { const d = ny(p.inicio); if (!this.viejos.has(d)) dias.add(d); }
    const l = await Promise.allSettled([...dias].map(d => this.pedirDia(d).then(c => { if (d !== ny(t)) this.viejos.add(d); return c; }))); this.ultimoVivo = Date.now();
    return l.some(x => x.status === 'fulfilled' && x.value);
  }
}
