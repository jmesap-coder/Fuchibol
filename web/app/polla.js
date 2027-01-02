// La polla: los mismos grupos, documentos y reglas de la app de Android (android/app/.../polla). Si cambia algo allá, tiene que cambiar aquí.
import { guardado, puntos } from './datos.js';

/** Algo que la persona debe saber, ya escrito para mostrarse. */
export class Aviso extends Error {}

export class Rechazo extends Error {
  constructor(codigo, motivo) { super(`${codigo} ${motivo}`); this.codigo = codigo; this.motivo = motivo; }
  get sinPermiso() { return this.codigo === 403; }
  get sinSesion() { return /^(TOKEN_EXPIRED|USER_|INVALID_REFRESH|INVALID_ID_TOKEN|CREDENTIAL_TOO_OLD)/.test(this.motivo); }
}
class SinRed extends Error {}

/** Lo justo de Firebase (cuentas y Firestore) por su interfaz web, como en Nube.kt. Las horas van en milisegundos; las del servidor traen más precisión y se guardan enteras. */
export class Nube {
  constructor(p) {
    this.p = p; this.sesion = null; this.desfase = 0; this.raiz = `projects/${p.proyecto}/databases/(default)/documents`;
    this.firestore = p.firestore ?? 'https://firestore.googleapis.com'; this.cuentas = p.cuentas ?? 'https://identitytoolkit.googleapis.com'; this.fichas = p.fichas ?? 'https://securetoken.googleapis.com';
  }
  /** La hora del servidor: la del teléfono puede estar mal. */
  ahora() { return Date.now() + this.desfase; }

  async pedir(url, metodo, cuerpo, { tipo = 'application/json', ficha } = {}) {
    let r, t; const c = new AbortController(), reloj = setTimeout(() => c.abort(), 20000);
    try {
      r = await fetch(url, { method: metodo, body: cuerpo, signal: c.signal, headers: { ...(cuerpo != null ? { 'Content-Type': tipo } : {}), ...(ficha ? { Authorization: `Bearer ${ficha}` } : {}) } }); t = await r.text();
    } catch (x) { throw new SinRed(x.message); } finally { clearTimeout(reloj); }
    const d = Date.parse(r.headers.get('Date') ?? ''); if (d) this.desfase = d + 500 - Date.now();
    let j = {}; try { j = t ? JSON.parse(t) : {}; } catch { if (r.ok) throw new Error('respuesta ilegible'); }
    if (!r.ok) { const e = (Array.isArray(j) ? j[0] : j)?.error ?? {}; throw new Rechazo(r.status, (e.status && e.status !== 'INVALID_ARGUMENT' ? e.status : e.message) ?? ''); }
    return j;
  }

  /** Cambia la credencial de Google por una sesión de Firebase. */
  async entrar(credencial, nonce) {
    const r = await this.pedir(`${this.cuentas}/v1/accounts:signInWithIdp?key=${this.p.clave}`, 'POST', JSON.stringify({ postBody: new URLSearchParams({ id_token: credencial, providerId: 'google.com', ...(nonce ? { nonce } : {}) }).toString(), requestUri: location.origin, returnSecureToken: true }));
    return this.sesion = { uid: r.localId, fresca: r.refreshToken, ficha: r.idToken, vence: Date.now() + Number(r.expiresIn) * 1000 };
  }
  async ficha() {
    const s = this.sesion; if (!s) throw new Rechazo(401, 'USER_SIN_SESION'); if (s.ficha && s.vence - Date.now() > 120000) return s.ficha;
    return (this.renovando ??= (async () => {
      const r = await this.pedir(`${this.fichas}/v1/token?key=${this.p.clave}`, 'POST', new URLSearchParams({ grant_type: 'refresh_token', refresh_token: s.fresca }).toString(), { tipo: 'application/x-www-form-urlencoded' });
      const n = { uid: s.uid, fresca: r.refresh_token, ficha: r.id_token, vence: Date.now() + Number(r.expires_in) * 1000 }; if (this.sesion === s) this.sesion = n; return n.ficha; // si entretanto se cerró la sesión, no se revive
    })().finally(() => { this.renovando = null; }));
  }
  async borrarCuenta() { await this.pedir(`${this.cuentas}/v1/accounts:delete?key=${this.p.clave}`, 'POST', JSON.stringify({ idToken: await this.ficha() })); }

  url(r) { return `${this.firestore}/v1/${this.raiz}${r}`; }
  async leer(ruta) { try { return doc(await this.pedir(this.url('/' + ruta), 'GET', null, { ficha: await this.ficha() })); } catch (x) { if (x instanceof Rechazo && x.codigo === 404) return null; throw x; } }
  async listar(ruta) {
    const out = []; let sigue = '';
    do { const r = await this.pedir(this.url(`/${ruta}?pageSize=300${sigue && '&pageToken=' + encodeURIComponent(sigue)}`), 'GET', null, { ficha: await this.ficha() }); out.push(...(r.documents ?? []).map(doc)); sigue = r.nextPageToken ?? ''; } while (sigue);
    return out;
  }
  /** Los documentos de una colección con [campo] igual o posterior a [desde], en ese orden. */
  async desde(padre, coleccion, campo, desde) {
    const q = { structuredQuery: { from: [{ collectionId: coleccion }], where: { fieldFilter: { field: { fieldPath: campo }, op: 'GREATER_THAN_OR_EQUAL', value: { timestampValue: desde } } }, orderBy: [{ field: { fieldPath: campo } }] } };
    return (await this.pedir(this.url(`/${padre}:runQuery`), 'POST', JSON.stringify(q), { ficha: await this.ficha() })).filter(x => x.document).map(x => doc(x.document));
  }
  /** Todo o nada. */
  async guardar(l) {
    if (!l.length) return;
    const writes = l.map(x => x.borrar ? { delete: `${this.raiz}/${x.borrar}` } : {
      update: { name: `${this.raiz}/${x.poner}`, fields: Object.fromEntries(Object.entries(x.datos).map(([k, v]) => [k, valor(v)])) },
      ...(x.parcial ? { updateMask: { fieldPaths: Object.keys(x.datos) } } : {}), ...(x.horas ? { updateTransforms: x.horas.map(h => ({ fieldPath: h, setToServerValue: 'REQUEST_TIME' })) } : {}),
      ...(x.nuevo || x.parcial ? { currentDocument: { exists: !!x.parcial } } : {}),
    });
    await this.pedir(this.url(':commit'), 'POST', JSON.stringify({ writes }), { ficha: await this.ficha() });
  }
}

/** Un instante, para distinguirlo de un texto al guardarlo. */
class Hora { constructor(ms) { this.ms = ms; } }
class Foto { constructor(b64) { this.b64 = b64; } }
const valor = v => typeof v === 'string' ? { stringValue: v } : typeof v === 'number' ? { integerValue: String(v) } : v instanceof Hora ? { timestampValue: new Date(v.ms).toISOString() } : v instanceof Foto ? { bytesValue: v.b64 } : { arrayValue: { values: v.map(valor) } };
const leerValor = o => { const [k, v] = Object.entries(o)[0]; return k === 'integerValue' ? Number(v) : k === 'arrayValue' ? (v.values ?? []).map(leerValor) : k === 'nullValue' ? null : v; };
const doc = o => { const ruta = o.name.slice(o.name.indexOf('/documents/') + 11); return { id: ruta.slice(ruta.lastIndexOf('/') + 1), ruta, d: Object.fromEntries(Object.entries(o.fields ?? {}).map(([k, v]) => [k, leerValor(v)])) }; };
const texto = (x, k) => typeof x?.d[k] === 'string' ? x.d[k] : ''; const lista = (x, k) => (Array.isArray(x?.d[k]) ? x.d[k] : []).filter(y => typeof y === 'string'); const entero = (x, k) => Number.isInteger(x?.d[k]) ? x.d[k] : 0;
const ms = t => Date.parse(t) || 0;

const LETRAS = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789', ID_FOTO = /^[A-Z0-9]{8}$/, NACE = '1970-01-01T00:00:00Z';
/** Ocho signos al azar, sin los que se confunden. Se descartan los bytes que harían unas letras más probables que otras. */
export function codigoNuevo() { let s = ''; while (s.length < 8) for (const b of crypto.getRandomValues(new Uint8Array(16))) if (b < 248 && s.length < 8) s += LETRAS[b % 31]; return s; }
/** Saca el código de lo que se escribió, aunque sea el mensaje de invitación completo. */
export function leerCodigo(t) {
  const m = t.toUpperCase(), x = /[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}/.exec(m); if (x) return x[0].replace('-', '');
  const y = m.replace(/[^\p{L}\p{N}]/gu, ''); return /^[A-HJ-NP-Z2-9]{8}$/.test(y) ? y : null;
}
export const conGuion = id => `${id.slice(0, 4)}-${id.slice(4)}`;
/** El mismo partido tiene el mismo id en todos los teléfonos. */
export async function idCita(clave) { const h = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(clave))); return [...h.slice(0, 10)].map(b => b.toString(16).padStart(2, '0')).join(''); }

// ---- la tabla ----

/** Los partidos del grupo que la app conoce. Si dos teléfonos crearon el mismo con un día de diferencia, manda el más viejo. */
export function cotejos(g, datos) {
  const vistos = new Set(), out = [];
  for (const c of Object.values(g.citas).sort((a, b) => a.creada < b.creada ? -1 : a.creada > b.creada ? 1 : a.id < b.id ? -1 : 1)) {
    const p = datos.buscar(c.clave); if (!p || vistos.has(p.clave)) continue; vistos.add(p.clave); const jugadas = g.destapadas[c.id] ?? null;
    // cuenta lo que se puso antes de la hora real del partido, aunque la guardada en el grupo fuera otra
    const vale = j => j[2] < Math.min(Math.floor(c.inicio / 1000), p.inicio ?? Infinity) * 1000;
    out.push({ cita: c, partido: p, jugadas, vale, puntosDe: uid => !p.jugado || !jugadas?.[uid] ? null : vale(jugadas[uid]) ? puntos(jugadas[uid][0], jugadas[uid][1], p) : 0, puntosModelo: p.jugado ? puntos(c.ml, c.mv, p) : null });
  }
  return out;
}
/** El modelo juega los partidos en que alguien puso marcador. */
export function tabla(g, datos) {
  const ids = new Set(g.miembros.map(m => m.uid)), l = cotejos(g, datos).filter(c => c.partido.jugado && Object.entries(c.jugadas ?? {}).some(([u, j]) => ids.has(u) && c.vale(j)));
  const lugar = (uid, apodo, n) => ({ uid, apodo, puntos: n.reduce((s, x) => s + x, 0), exactos: n.filter(x => x === 3).length, aciertos: n.filter(x => x > 0).length, jugados: n.length });
  const x = [...g.miembros.map(m => lugar(m.uid, m.apodo, l.map(c => c.puntosDe(m.uid)).filter(n => n != null))), lugar(null, 'Modelo', l.map(c => c.puntosModelo))];
  const min = s => s.toLowerCase(); x.sort((a, b) => b.puntos - a.puntos || b.exactos - a.exactos || (a.uid == null) - (b.uid == null) || (min(a.apodo) < min(b.apodo) ? -1 : min(a.apodo) > min(b.apodo) ? 1 : 0));
  return x.map(a => ({ ...a, puesto: 1 + x.filter(b => b.puntos > a.puntos || (b.puntos === a.puntos && b.exactos > a.exactos)).length }));
}
/** ¿Este marcador ya está guardado en el grupo? */
export const tiene = (g, datos, m) => { const c = cotejos(g, datos).find(c => c.partido.clave === m.clave), j = c && g.mias[c.cita.id]; return !!j && j[0] === m.gl && j[1] === m.gv; };

// ---- los grupos ----

/** Como Amigos.kt: guarda lo último que vio, sube los marcadores propios y baja los ajenos cuando el partido empieza. */
export class Amigos {
  constructor(nube, { avisar = () => {}, recuperar = () => {} } = {}) {
    this.nube = nube; this.avisar = avisar; this.recuperar = recuperar; this.ocupado = false; this.sinRed = false; this.fondo = 0; this.ultima = 0; this.turno = Promise.resolve(); this.vaciar();
    const o = guardado.leer('polla', null); if (o?.uid && o.fresca) { this.uid = o.uid; this.apodo = o.apodo; this.grupos = o.grupos ?? []; nube.sesion = { uid: o.uid, fresca: o.fresca, ficha: '', vence: 0 }; } this.fotos = guardado.leer('fotos', {});
  }
  vaciar() { this.uid = null; this.apodo = ''; this.grupos = []; this.fotos = {}; }
  escribir() { const s = this.nube.sesion; guardado.poner('polla', this.uid && s ? { uid: this.uid, fresca: s.fresca, apodo: this.apodo, grupos: this.grupos } : null); guardado.poner('fotos', this.fotos); }
  olvidar() { this.nube.sesion = null; this.vaciar(); this.fondo = 0; this.ultima = 0; this.escribir(); this.avisar(); }
  enTurno(f) { const r = this.turno.then(f); this.turno = r.catch(() => {}); return r; }

  /** Una acción pedida por la persona: de a una y con los fallos en palabras. */
  accion(f) {
    return this.enTurno(async () => {
      this.ocupado = true; this.avisar();
      try { const r = await f(); this.escribir(); return r; } catch (x) {
        if (x instanceof Aviso) throw x; if (x instanceof SinRed) throw new Aviso('No hay conexión. Inténtalo cuando tengas internet.');
        if (x instanceof Rechazo) { if (x.sinSesion) { this.olvidar(); throw new Aviso('Tu sesión se cerró. Entra otra vez con Google.'); } throw new Aviso(x.codigo === 429 ? 'Hoy se usó todo el cupo gratuito del servicio. Vuelve a intentarlo mañana.' : 'No se pudo hacer. Inténtalo de nuevo en un momento.'); }
        console.error(x); throw new Aviso('El servicio respondió algo inesperado. Inténtalo de nuevo en un momento.');
      } finally { this.ocupado = false; this.avisar(); }
    });
  }
  async mios() { return lista(await this.nube.leer(`usuarios/${this.uid}`), 'grupos'); }
  yo(apodo, grupos) { return { poner: `usuarios/${this.uid}`, datos: { apodo, grupos } }; }
  miembro(g, apodo) { return { poner: `grupos/${g}/miembros/${this.uid}`, datos: { apodo }, horas: ['desde'], nuevo: true }; }
  grupo(id) { const g = this.grupos.find(x => x.id === id); if (!g) throw new Aviso('Ya no estás en ese grupo.'); return g; }
  poner(g) { const i = this.grupos.findIndex(x => x.id === g.id); if (i < 0) this.grupos.push(g); else this.grupos[i] = g; }
  quitar(id) { this.grupos = this.grupos.filter(g => g.id !== id); delete this.fotos[id]; }

  /** [debe]: la cuenta que tiene que ser, si se está confirmando quién es para borrar todo. */
  entrar(credencial, nonce, debe) {
    return this.accion(async () => {
      const antes = this.uid, s = await this.nube.entrar(credencial, nonce);
      if (debe && s.uid !== debe) { this.olvidar(); throw new Aviso('Esa es otra cuenta de Google. Entra con la que usas en Fuchibol y vuelve a intentarlo.'); }
      const d = await this.nube.leer(`usuarios/${s.uid}`); this.fondo = this.ultima = 0; if (antes !== s.uid) { this.grupos = []; this.fotos = {}; } this.uid = s.uid; this.apodo = texto(d, 'apodo');
    });
  }
  cerrar() { return this.enTurno(async () => this.olvidar()); }
  llamarse(apodo) {
    return this.accion(async () => {
      const a = apodo.trim().slice(0, 20); if (!a) throw new Aviso('Escribe un apodo.'); const l = await this.mios(); await this.nube.guardar([this.yo(a, l)]);
      for (const g of l) try { await this.nube.guardar([{ poner: `grupos/${g}/miembros/${this.uid}`, datos: { apodo: a }, parcial: true }]); } catch (x) { if (!(x instanceof Rechazo) || (x.codigo !== 404 && !x.sinPermiso)) throw x; }
      this.apodo = a; for (const g of this.grupos) for (const m of g.miembros) if (m.uid === this.uid) m.apodo = a;
    });
  }
  limpio(n) { const t = n.trim().slice(0, 30); if (!t) throw new Aviso('Ponle un nombre al grupo.'); return t; }
  cabe(l) { if (l.length >= 20) throw new Aviso('Ya estás en 20 grupos, que es el máximo. Sal de alguno para entrar a otro.'); }
  nuevoGrupo(x) { return { bloqueados: [], miembros: [], citas: {}, destapadas: {}, mias: {}, leido: NACE, foto: '', ...x }; }

  /** Devuelve el código. */
  crear(nombre, torneos) {
    return this.accion(async () => {
      const g = codigoNuevo(), l = await this.mios(); this.cabe(l); const n = this.limpio(nombre); if (!torneos.length) throw new Aviso('Elige al menos una competición.');
      await this.nube.guardar([{ poner: `grupos/${g}`, datos: { nombre: n, dueno: this.uid, torneos, bloqueados: [] }, horas: ['creado'], nuevo: true }, this.miembro(g, this.apodo), this.yo(this.apodo, [...l, g])]);
      this.poner(this.nuevoGrupo({ id: g, nombre: n, dueno: this.uid, torneos, miembros: [{ uid: this.uid, apodo: this.apodo, desde: new Date(this.nube.ahora()).toISOString() }] })); this.ultima = 0; return g;
    });
  }
  /** El grupo de un código, antes de entrar: solo nombre y competiciones. Nulo si no existe. */
  mirar(codigo) { return this.accion(async () => { const d = await this.nube.leer(`grupos/${codigo}`); return d && this.leida(d); }); }
  unirse(codigo) {
    return this.accion(async () => {
      if (this.grupos.some(g => g.id === codigo)) return; const d = await this.nube.leer(`grupos/${codigo}`); if (!d) throw new Aviso('No hay ningún grupo con ese código.'); const l = await this.mios(); this.cabe(l); const yo = this.yo(this.apodo, [...new Set([...l, codigo])]);
      try { await this.nube.guardar([this.miembro(codigo, this.apodo), yo]); } catch (x) {
        if (x instanceof Rechazo && x.sinPermiso) throw new Aviso('Quien administra el grupo no permite que entres.');
        if (x instanceof Rechazo && x.codigo === 409) await this.nube.guardar([yo]); else throw x; // ya era miembro
      }
      const g = this.leida(d); g.miembros = await this.miembros(codigo); this.poner(g); await this.bajarFoto(g); this.ultima = 0;
    });
  }
  leida(d) { const f = texto(d, 'foto'); return this.nuevoGrupo({ id: d.id, nombre: texto(d, 'nombre'), dueno: texto(d, 'dueno'), torneos: lista(d, 'torneos'), bloqueados: lista(d, 'bloqueados'), foto: ID_FOTO.test(f) ? f : '' }); }
  async miembros(g) { return (await this.nube.listar(`grupos/${g}/miembros`)).map(d => ({ uid: d.id, apodo: texto(d, 'apodo'), desde: texto(d, 'desde') })).sort((a, b) => ms(a.desde) - ms(b.desde)); }
  cambiar(id, nombre, torneos) {
    return this.accion(async () => { const n = this.limpio(nombre); if (!torneos.length) throw new Aviso('Elige al menos una competición.'); await this.nube.guardar([{ poner: `grupos/${id}`, datos: { nombre: n, torneos }, parcial: true }]); Object.assign(this.grupo(id), { nombre: n, torneos }); this.ultima = 0; });
  }

  foto(g) { const f = this.fotos[g.id]; return g.foto && f?.[0] === g.foto ? f[1] : null; }
  /** [jpg] en base64, o nulo para quitarla. */
  ponerFoto(id, jpg) {
    return this.accion(async () => {
      const d = await this.nube.leer(`grupos/${id}`); if (!d) throw new Aviso('Ese grupo ya no existe.'); const vieja = ID_FOTO.test(texto(d, 'foto')) ? texto(d, 'foto') : null; if (!jpg && !vieja) return; const nueva = jpg ? codigoNuevo() : '';
      try { await this.nube.guardar([...(jpg ? [{ poner: `grupos/${id}/fotos/${nueva}`, datos: { jpg: new Foto(jpg) }, nuevo: true }] : []), { poner: `grupos/${id}`, datos: { foto: nueva }, parcial: true }, ...(vieja ? [{ borrar: `grupos/${id}/fotos/${vieja}` }] : [])]); }
      catch (x) { if (x instanceof Rechazo && x.sinPermiso) throw new Aviso('La foto no se pudo guardar: el servicio no la aceptó.'); throw x; }
      if (jpg) this.fotos[id] = [nueva, jpg]; else delete this.fotos[id]; this.grupo(id).foto = nueva;
    });
  }
  /** Solo cuando cambió. Si falla, el grupo sigue sin foto y se intenta la próxima vez. */
  async bajarFoto(g) {
    if (!g.foto) { delete this.fotos[g.id]; return; } if (this.fotos[g.id]?.[0] === g.foto) return;
    try { const b = (await this.nube.leer(`grupos/${g.id}/fotos/${g.foto}`))?.d.jpg; if (typeof b === 'string' && /^[A-Za-z0-9+/=]+$/.test(b)) this.fotos[g.id] = [g.foto, b]; } catch (x) { if (!(x instanceof Rechazo && x.sinPermiso)) throw x; }
  }

  /** Saca a alguien, que no podrá volver, y borra sus marcadores del grupo. */
  sacar(id, quien) {
    return this.accion(async () => {
      const g = this.grupo(id), d = await this.nube.leer(`grupos/${id}`); if (!d) throw new Aviso('Ese grupo ya no existe.'); const b = [...new Set([...lista(d, 'bloqueados'), quien])];
      await this.nube.guardar([{ poner: `grupos/${id}`, datos: { bloqueados: b }, parcial: true }, { borrar: `grupos/${id}/miembros/${quien}` }]); await this.borrarMarcadores(id, quien);
      g.bloqueados = b; g.miembros = g.miembros.filter(m => m.uid !== quien); for (const v of Object.values(g.destapadas)) delete v[quien];
    });
  }
  async porTandas(l) { for (let i = 0; i < l.length; i += 400) await this.nube.guardar(l.slice(i, i + 400)); }
  async borrarMarcadores(id, quien) { await this.porTandas((await this.nube.listar(`grupos/${id}/partidos`)).map(d => ({ borrar: `${d.ruta}/marcadores/${quien}` }))); }
  /** Sale y borra sus marcadores. Si mandaba, queda a cargo quien lleve más tiempo; si era la única persona, el grupo se borra. */
  salir(id) { return this.accion(async () => { await this.irse(id); this.quitar(id); }); }
  async irse(id) {
    const a = this.apodo, resto = (await this.mios()).filter(x => x !== id), d = await this.nube.leer(`grupos/${id}`); let otros = d ? null : [];
    if (d) try { otros = (await this.miembros(id)).filter(m => m.uid !== this.uid); } catch (x) { if (!(x instanceof Rechazo && x.sinPermiso)) throw x; }
    if (!d || !otros) { await this.nube.guardar([this.yo(a, resto)]); return; } // ya no existía o ya no estaba
    await this.borrarMarcadores(id, this.uid); const fuera = { borrar: `grupos/${id}/miembros/${this.uid}` };
    if (texto(d, 'dueno') !== this.uid) await this.nube.guardar([fuera, this.yo(a, resto)]);
    else if (otros.length) await this.nube.guardar([{ poner: `grupos/${id}`, datos: { dueno: otros[0].uid }, parcial: true }, fuera, this.yo(a, resto)]);
    else { await this.porTandas((await this.nube.listar(`grupos/${id}/partidos`)).map(x => ({ borrar: x.ruta }))); const f = texto(d, 'foto'); await this.nube.guardar([...(ID_FOTO.test(f) ? [{ borrar: `grupos/${id}/fotos/${f}` }] : []), { borrar: `grupos/${id}` }, fuera, this.yo(a, resto)]); }
  }
  /** Borra todo lo que hay de esta persona en la nube. Google exige haber entrado hace poco: por eso antes se confirma la cuenta. */
  borrarTodo() { return this.accion(async () => { for (const g of await this.mios()) await this.irse(g); await this.nube.guardar([{ borrar: `usuarios/${this.uid}` }]); await this.nube.borrarCuenta(); this.olvidar(); }); }

  // ---- al día ----

  /** Sube lo pendiente y baja lo nuevo. Nunca falla. Para no gastar el cupo gratuito, los miembros se releen cada diez minutos y lo demás, como mucho, cada veinte segundos. */
  sincronizar(datos, marcadores, forzar = false) {
    if (!this.uid || !this.apodo || !datos.generado) return Promise.resolve();
    return this.enTurno(async () => {
      const t = Date.now(); if (!this.uid || (!forzar && t - this.ultima >= 0 && t - this.ultima < 20000)) return;
      try {
        if (forzar || !(t - this.fondo >= 0 && t - this.fondo < 600000)) { await this.ponerse(); this.fondo = t; }
        for (const g of [...this.grupos]) try { await this.alDia(datos, g, marcadores()); } catch (x) { if (x instanceof Rechazo && x.sinPermiso) this.fondo = 0; else throw x; } // lo sacaron: se confirma en la próxima
        this.ultima = t; this.sinRed = false;
      } catch (x) { if (x instanceof Rechazo && x.sinSesion) { this.olvidar(); return; } if (!(x instanceof SinRed || x instanceof Rechazo)) console.error(x); this.sinRed = true; }
      this.escribir(); this.avisar();
    });
  }
  async ponerse() {
    const d = await this.nube.leer(`usuarios/${this.uid}`); if (!d) return; const fuera = [];
    for (const id of lista(d, 'grupos')) {
      const x = await this.nube.leer(`grupos/${id}`); let m = null; if (x) try { m = await this.miembros(id); } catch (y) { if (!(y instanceof Rechazo && y.sinPermiso)) throw y; }
      if (!x || !m) { fuera.push(id); this.quitar(id); continue; }
      const n = this.leida(x), v = this.grupos.find(g => g.id === id); if (v) Object.assign(v, { nombre: n.nombre, dueno: n.dueno, torneos: n.torneos, bloqueados: n.bloqueados, miembros: m, foto: n.foto }); else { n.miembros = m; this.poner(n); } await this.bajarFoto(v ?? n);
    }
    if (fuera.length) await this.nube.guardar([this.yo(texto(d, 'apodo'), lista(d, 'grupos').filter(g => !fuera.includes(g)))]);
    this.apodo = texto(d, 'apodo'); this.grupos = this.grupos.filter(g => lista(d, 'grupos').includes(g.id));
  }
  async alDia(datos, g, marcadores) {
    const ruta = `grupos/${g.id}`, yo = this.uid, t = () => this.nube.ahora();
    const bajar = async () => {
      const l = await this.nube.desde(ruta, 'partidos', 'tocado', g.leido); if (!l.length) return;
      for (const x of l) g.citas[x.id] = { id: x.id, clave: texto(x, 'clave'), div: texto(x, 'div'), local: texto(x, 'local'), visita: texto(x, 'visita'), dia: entero(x, 'dia'), inicio: ms(texto(x, 'inicio')), ml: entero(x, 'ml'), mv: entero(x, 'mv'), creada: new Date(ms(texto(x, 'creado'))).toISOString() };
      g.leido = texto(l.at(-1), 'tocado') || g.leido;
    };
    await bajar(); const ahora = t();
    // la primera vez en este teléfono: lo que ya había puesto
    const conocidos = new Set(marcadores.map(m => m.clave));
    for (const c of Object.values(g.citas)) if (c.inicio > ahora && !(c.id in g.mias)) {
      const d = await this.nube.leer(`${ruta}/partidos/${c.id}/marcadores/${yo}`); g.mias[c.id] = d ? jugada(d) : null;
      if (d) { const k = datos.buscar(c.clave)?.clave ?? c.clave; if (!conocidos.has(k)) { const [gl, gv] = g.mias[c.id]; conocidos.add(k); this.recuperar({ clave: k, div: c.div, local: c.local, visita: c.visita, dia: c.dia, gl, gv, ml: c.ml, mv: c.mv }); } }
    }
    // las horas que cambiaron y los marcadores por subir
    const porClave = new Map(cotejos(g, datos).map(c => [c.partido.clave, c])); let subi = false;
    for (const { cita, partido: p } of porClave.values()) if (p.inicio && cita.inicio > ahora && p.cierre * 1000 > ahora && !p.jugado && !p.aplazado && p.cierre * 1000 !== cita.inicio)
      subi = await this.subir([{ poner: `${ruta}/partidos/${cita.id}`, datos: { inicio: new Hora(p.cierre * 1000), por: yo }, horas: ['tocado'], parcial: true }]) || subi;
    for (const m of marcadores) {
      if (!g.torneos.includes(m.div)) continue; const p = datos.buscar(m.clave); if (!p || p.jugado || p.aplazado || p.cierre * 1000 <= ahora) continue;
      const c = porClave.get(p.clave)?.cita, j = c && g.mias[c.id]; if (c && (c.inicio <= ahora || (j && j[0] === m.gl && j[1] === m.gv))) continue;
      const id = c?.id ?? await idCita(p.clave), l = [];
      if (!c) l.push({ poner: `${ruta}/partidos/${id}`, datos: { clave: p.clave, div: p.div, local: p.local, visita: p.visita, dia: p.dia, inicio: new Hora(p.cierre * 1000), ml: m.ml, mv: m.mv, por: yo }, horas: ['creado', 'tocado'], nuevo: true });
      l.push({ poner: `${ruta}/partidos/${id}/marcadores/${yo}`, datos: { gl: m.gl, gv: m.gv }, horas: ['puesto'] });
      if (await this.subir(l)) { subi = true; g.mias[id] = [m.gl, m.gv, ahora]; }
    }
    if (subi) await bajar();
    // los que ya empezaron: se destapan los marcadores de todos, una sola vez
    for (const c of Object.values(g.citas)) if (c.inicio <= t() - 3000 && !(c.id in g.destapadas)) g.destapadas[c.id] = Object.fromEntries((await this.nube.listar(`${ruta}/partidos/${c.id}/marcadores`)).map(d => [d.id, jugada(d)]));
  }
  /** Falso si el servidor no lo aceptó: el partido acaba de empezar, o alguien más lo creó en este instante y se hará en la próxima. */
  async subir(l) { try { await this.nube.guardar(l); return true; } catch (x) { if (x instanceof Rechazo && (x.sinPermiso || x.codigo === 409)) return false; throw x; } }
}
const jugada = d => [entero(d, 'gl'), entero(d, 'gv'), ms(texto(d, 'puesto'))];

// ---- entrar con Google ----

const b64url = b => btoa(String.fromCharCode(...new Uint8Array(b))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const azar = () => b64url(crypto.getRandomValues(new Uint8Array(24)));
const aqui = () => location.origin + location.pathname.replace(/index\.html$/, '');

/**
 * Va a la página de Google y vuelve a esta con la credencial. Es una ida y vuelta completa, sin ventanas aparte, porque desde la pantalla de inicio
 * del iPhone las ventanas no le pueden responder a la app.
 */
export async function irAGoogle(p, para = {}) {
  const nonce = azar(), estado = azar(); if (!guardado.poner('ida', { nonce, estado, cuando: Date.now(), ...para })) throw new Aviso('Este navegador no deja guardar la sesión. Si estás en modo privado, abre la página en una pestaña normal.');
  const h = b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(nonce))), hex = [...atob(h.replace(/-/g, '+').replace(/_/g, '/'))].map(c => c.charCodeAt(0).toString(16).padStart(2, '0')).join('');
  location.assign('https://accounts.google.com/o/oauth2/v2/auth?' + new URLSearchParams({ client_id: p.cliente, redirect_uri: aqui(), response_type: 'id_token', scope: 'openid email profile', nonce: hex, state: estado, prompt: 'select_account', hl: 'es' }));
}
/** Lo que trae la dirección al volver de Google, o nulo si no se viene de allá. Limpia la dirección para que la credencial no quede a la vista ni en el historial. */
export function vueltaDeGoogle() {
  const q = new URLSearchParams(location.hash.slice(1)); if (!q.has('state') || !(q.has('id_token') || q.has('error'))) return null;
  const ida = guardado.leer('ida', null); guardado.poner('ida', null); history.replaceState(null, '', aqui() + '#/amigos');
  if (!ida || ida.estado !== q.get('state') || Date.now() - ida.cuando > 15 * 60000) return { falla: 'La entrada con Google venció. Inténtalo otra vez.' };
  if (q.has('error')) return { ...ida, falla: q.get('error') === 'access_denied' ? '' : 'Google no dejó entrar. Inténtalo otra vez.' };
  let nombre = ''; try { nombre = JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(q.get('id_token').split('.')[1].replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0)))).given_name ?? ''; } catch { /* solo sirve para proponer un apodo */ }
  return { ...ida, credencial: q.get('id_token'), nombre };
}

/** La imagen elegida, recortada al centro y en unos 30 KB, en base64. Al rehacerla se pierde lo que trae escondido, como el lugar donde se tomó. */
export async function achicar(archivo) {
  const url = URL.createObjectURL(archivo);
  try {
    const im = new Image(); im.src = url; await im.decode(); const corto = Math.min(im.naturalWidth, im.naturalHeight), n = Math.min(384, corto); if (!n) return null;
    const c = document.createElement('canvas'); c.width = c.height = n; const x = c.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, n, n); x.drawImage(im, (im.naturalWidth - corto) / 2, (im.naturalHeight - corto) / 2, corto, corto, 0, 0, n, n);
    for (const q of [.82, .65, .45]) { const b = c.toDataURL('image/jpeg', q).split(',')[1]; if (b.length * .75 <= 100000) return b; } return null;
  } catch { return null; } finally { URL.revokeObjectURL(url); }
}
