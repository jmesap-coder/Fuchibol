package com.fuchibol.app.polla

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.juego.Pronostico
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.time.Instant

/** Lo que muestran las pantallas. [uid] nulo: no ha entrado. [apodo] vacío: entró pero no ha elegido cómo llamarse. */
data class Circulo(val uid: String? = null, val apodo: String = "", val pollas: List<Polla> = emptyList(), val ocupado: Boolean = false, val sinRed: Boolean = false, /** Sube cuando se baja una foto. */ val fotos: Int = 0)

/** Algo que la persona debe saber, ya escrito para mostrarse. */
class Aviso(m: String) : Exception(m)

/**
 * Los grupos de amigos. Guarda en el teléfono lo último que vio y lo pone al día: sube los marcadores propios y baja los ajenos cuando el
 * partido empieza. Un marcador puesto en la app vale para todos los grupos que siguen esa competición.
 */
class Amigos(private val nube: Nube, private val archivo: File, /** Guarda un marcador que solo estaba en la nube, por ejemplo al cambiar de teléfono. */ private val recuperar: (Pronostico) -> Unit) {
    val circulo = MutableStateFlow(Circulo())
    private val fotos = File(archivo.parentFile, "fotos_grupos")
    private val turno = Mutex()
    private var fondo = 0L; private var ultima = 0L

    init {
        runCatching {
            val o = Json.parseToJsonElement(archivo.readText()).jsonObject; val uid = o.texto("uid")
            circulo.value = Circulo(uid, o.texto("apodo"), o.getValue("pollas").jsonArray.map { polla(it.jsonObject) }); nube.sesion = Sesion(uid, o.texto("fresca"))
        }
    }

    private fun escribir() {
        val c = circulo.value; val s = nube.sesion
        if (c.uid == null || s == null) { archivo.delete(); return }
        val t = File(archivo.path + ".tmp"); t.writeText(buildJsonObject { put("uid", c.uid); put("fresca", s.fresca); put("apodo", c.apodo); putJsonArray("pollas") { c.pollas.forEach { add(it.aJson()) } } }.toString()); t.renameTo(archivo)
    }

    private fun olvidar() { nube.sesion = null; circulo.value = Circulo(); archivo.delete(); fotos.deleteRecursively(); fondo = 0; ultima = 0 }

    /** Una acción pedida por la persona: con internet, de a una, y con los fallos en palabras. */
    private suspend fun <X> accion(f: () -> X): X = turno.withLock { withContext(Dispatchers.IO) {
        circulo.update { it.copy(ocupado = true) }
        try { f().also { escribir() } }
        catch (e: Aviso) { throw e }
        catch (e: Rechazo) { if (e.sinSesion) { olvidar(); throw Aviso("Tu sesión se cerró. Entra otra vez con Google.") }; throw Aviso(if (e.codigo == 429) "Hoy se usó todo el cupo gratuito del servicio. Vuelve a intentarlo mañana." else "No se pudo hacer. Inténtalo de nuevo en un momento.") }
        catch (_: IOException) { throw Aviso("No hay conexión. Inténtalo cuando tengas internet.") }
        catch (_: RuntimeException) { throw Aviso("El servicio respondió algo inesperado. Inténtalo de nuevo en un momento.") }
        finally { circulo.update { it.copy(ocupado = false) } }
    } }

    private val uid get() = circulo.value.uid ?: throw Aviso("Entra primero con Google.")
    private fun grupos() = nube.leer("usuarios/$uid")?.lista("grupos").orEmpty()
    private fun yo(apodo: String, grupos: List<String>) = Poner("usuarios/$uid", mapOf("apodo" to apodo, "grupos" to grupos))
    private fun miembro(g: String, apodo: String) = Poner("grupos/$g/miembros/$uid", mapOf("apodo" to apodo), listOf("desde"), nuevo = true)
    private fun poner(p: Polla) = circulo.update { c -> c.copy(pollas = if (c.pollas.any { it.id == p.id }) c.pollas.map { if (it.id == p.id) p else it } else c.pollas + p) }
    private fun quitar(id: String) = circulo.update { c -> c.copy(pollas = c.pollas.filter { it.id != id }) }
    private fun polla(id: String) = circulo.value.pollas.firstOrNull { it.id == id } ?: throw Aviso("Ya no estás en ese grupo.")

    suspend fun entrar(credencial: String) = accion {
        val s = nube.entrar(credencial); val d = nube.leer("usuarios/${s.uid}"); fondo = 0; ultima = 0
        circulo.update { c -> Circulo(s.uid, d?.texto("apodo").orEmpty(), if (c.uid == s.uid) c.pollas else emptyList(), true) }
    }

    /** Deja la cuenta y los grupos como están; solo los olvida este teléfono. */
    suspend fun cerrar() = turno.withLock { olvidar() }

    suspend fun llamarse(apodo: String) = accion {
        val a = apodo.trim().take(20); if (a.isEmpty()) throw Aviso("Escribe un apodo.")
        val l = grupos(); nube.guardar(listOf(yo(a, l)))
        for (g in l) try { nube.guardar(listOf(Poner("grupos/$g/miembros/$uid", mapOf("apodo" to a), parcial = true))) } catch (e: Rechazo) { if (e.codigo != 404 && !e.sinPermiso) throw e }
        circulo.update { c -> c.copy(apodo = a, pollas = c.pollas.map { p -> p.copy(miembros = p.miembros.map { if (it.uid == uid) Miembro(it.uid, a, it.desde) else it }) }) }
    }

    /** Devuelve el código. */
    suspend fun crear(nombre: String, torneos: List<String>): String = accion {
        val g = codigoNuevo(); val l = grupos(); lleno(l); val n = limpio(nombre); if (torneos.isEmpty()) throw Aviso("Elige al menos una competición."); val a = circulo.value.apodo
        nube.guardar(listOf(Poner("grupos/$g", mapOf("nombre" to n, "dueno" to uid, "torneos" to torneos, "bloqueados" to emptyList<String>()), listOf("creado"), nuevo = true), miembro(g, a), yo(a, l + g)))
        poner(Polla(g, n, uid, torneos, miembros = listOf(Miembro(uid, a, nube.ahora())))); ultima = 0; g
    }

    private fun limpio(n: String) = n.trim().take(30).ifEmpty { throw Aviso("Ponle un nombre al grupo.") }
    private fun lleno(l: List<String>) { if (l.size >= 20) throw Aviso("Ya estás en 20 grupos, que es el máximo. Sal de alguno para entrar a otro.") }

    /** El grupo de un código, antes de entrar: solo nombre y competiciones. Nulo si no existe. */
    suspend fun mirar(codigo: String): Polla? = accion { nube.leer("grupos/$codigo")?.let(::leida) }

    suspend fun unirse(codigo: String) = accion {
        if (circulo.value.pollas.any { it.id == codigo }) return@accion
        val d = nube.leer("grupos/$codigo")?.let(::leida) ?: throw Aviso("No hay ningún grupo con ese código."); val l = grupos(); lleno(l); val a = circulo.value.apodo
        try { nube.guardar(listOf(miembro(codigo, a), yo(a, (l + codigo).distinct()))) }
        catch (e: Rechazo) {
            if (e.sinPermiso) throw Aviso("Quien administra el grupo no permite que entres.")
            if (e.codigo == 409) nube.guardar(listOf(yo(a, (l + codigo).distinct()))) else throw e // ya era miembro
        }
        poner(d.copy(miembros = miembros(codigo))); bajarFoto(codigo, d.foto); ultima = 0
    }

    private fun leida(d: Doc) = Polla(d.id, d.texto("nombre"), d.texto("dueno"), d.lista("torneos"), d.lista("bloqueados"), foto = d.texto("foto").takeIf { ID_FOTO.matches(it) }.orEmpty())
    private fun miembros(g: String) = nube.listar("grupos/$g/miembros").map { Miembro(it.id, it.texto("apodo"), it.hora("desde")) }.sortedBy { it.desde }

    suspend fun cambiar(id: String, nombre: String, torneos: List<String>) = accion {
        val n = limpio(nombre); if (torneos.isEmpty()) throw Aviso("Elige al menos una competición.")
        nube.guardar(listOf(Poner("grupos/$id", mapOf("nombre" to n, "torneos" to torneos), parcial = true))); poner(polla(id).copy(nombre = n, torneos = torneos)); ultima = 0
    }

    /** El archivo de la foto de un grupo, si tiene y ya se bajó. */
    fun foto(p: Polla): File? = if (ID_FOTO.matches(p.foto)) File(fotos, "${p.id}_${p.foto}.jpg").takeIf { it.exists() } else null

    /** Cambia la foto del grupo, o la quita si [jpg] es nulo. */
    suspend fun ponerFoto(id: String, jpg: ByteArray?) = accion {
        val vieja = (nube.leer("grupos/$id") ?: throw Aviso("Ese grupo ya no existe.")).texto("foto").takeIf { ID_FOTO.matches(it) }; if (jpg == null && vieja == null) return@accion
        val nueva = if (jpg == null) "" else codigoNuevo()
        try { nube.guardar(listOfNotNull(jpg?.let { Poner("grupos/$id/fotos/$nueva", mapOf("jpg" to it), nuevo = true) }, Poner("grupos/$id", mapOf("foto" to nueva), parcial = true), vieja?.let { Borrar("grupos/$id/fotos/$it") })) }
        catch (e: Rechazo) { if (e.sinPermiso) throw Aviso("La foto no se pudo guardar: el servicio todavía no acepta fotos de grupo."); throw e }
        if (jpg != null) guardarFoto(id, nueva, jpg) else borrarFotos(id); poner(polla(id).copy(foto = nueva))
    }

    private fun borrarFotos(id: String) { fotos.listFiles { f -> f.name.startsWith("${id}_") }?.forEach { it.delete() } }
    private fun guardarFoto(id: String, cual: String, b: ByteArray) { borrarFotos(id); fotos.mkdirs(); File(fotos, "${id}_$cual.jpg").writeBytes(b) }
    /** Solo cuando cambió. Si falla, el grupo sigue sin foto y se intenta la próxima vez. */
    private fun bajarFoto(id: String, cual: String) {
        if (cual.isEmpty()) { borrarFotos(id); return }; if (File(fotos, "${id}_$cual.jpg").exists()) return
        val b = try { nube.leer("grupos/$id/fotos/$cual")?.datos?.get("jpg") as? ByteArray } catch (e: Rechazo) { if (!e.sinPermiso) throw e; null } ?: return
        // las pantallas se enteran porque cambia el grupo
        guardarFoto(id, cual, b); circulo.update { it.copy(fotos = it.fotos + 1) }
    }

    private companion object { val ID_FOTO = Regex("[A-Z0-9]{8}") }

    /** Saca a alguien, que no podrá volver, y borra sus marcadores del grupo. */
    suspend fun sacar(id: String, quien: String) = accion {
        val p = polla(id); val b = (nube.leer("grupos/$id") ?: throw Aviso("Ese grupo ya no existe.")).lista("bloqueados")
        nube.guardar(listOf(Poner("grupos/$id", mapOf("bloqueados" to (b + quien).distinct()), parcial = true), Borrar("grupos/$id/miembros/$quien")))
        borrarMarcadores(id, quien); poner(p.copy(bloqueados = b + quien, miembros = p.miembros.filter { it.uid != quien }, destapadas = p.destapadas.mapValues { (_, v) -> v - quien }))
    }

    private fun borrarMarcadores(id: String, quien: String) = nube.listar("grupos/$id/partidos").map { Borrar("${it.ruta}/marcadores/$quien") }.chunked(400).forEach(nube::guardar)

    /** Sale y borra sus marcadores. Si mandaba, queda a cargo quien lleve más tiempo; si era la única persona, el grupo se borra. */
    suspend fun salir(id: String) = accion { irse(id); quitar(id) }

    private fun irse(id: String) {
        val a = circulo.value.apodo; val resto = grupos() - id; val d = nube.leer("grupos/$id")
        val otros = if (d == null) emptyList() else try { miembros(id).filter { it.uid != uid } } catch (e: Rechazo) { if (!e.sinPermiso) throw e; null }
        if (d == null || otros == null) { nube.guardar(listOf(yo(a, resto))); return } // ya no existía o ya no estaba
        borrarMarcadores(id, uid); val fuera = Borrar("grupos/$id/miembros/$uid")
        if (d.texto("dueno") != uid) nube.guardar(listOf(fuera, yo(a, resto)))
        else if (otros.isNotEmpty()) nube.guardar(listOf(Poner("grupos/$id", mapOf("dueno" to otros.first().uid), parcial = true), fuera, yo(a, resto)))
        else { nube.listar("grupos/$id/partidos").map { Borrar(it.ruta) }.chunked(400).forEach(nube::guardar); nube.guardar(listOfNotNull(d.texto("foto").takeIf { ID_FOTO.matches(it) }?.let { Borrar("grupos/$id/fotos/$it") }, Borrar("grupos/$id"), fuera, yo(a, resto))) }
    }

    /** Borra todo lo que hay de esta persona en la nube. [credencial]: recién pedida a Google, que lo exige para borrar la cuenta. */
    suspend fun borrarTodo(credencial: String) = accion {
        val antes = uid; val s = nube.entrar(credencial); if (s.uid != antes) { olvidar(); throw Aviso("Esa es otra cuenta de Google. Entra con la que usas en Fuchibol y vuelve a intentarlo.") }
        for (g in grupos()) irse(g)
        nube.guardar(listOf(Borrar("usuarios/$uid"))); nube.borrarCuenta(); olvidar()
    }

    // ---- al día ----

    /**
     * Sube lo pendiente y baja lo nuevo. Nunca falla: si no hay red queda para después. Los miembros y el grupo se releen cada diez minutos;
     * lo demás, como mucho cada veinte segundos, para no gastar el cupo gratuito.
     */
    suspend fun sincronizar(e: Estado, mios: Collection<Pronostico>, forzar: Boolean = false) {
        if (circulo.value.uid == null || circulo.value.apodo.isEmpty()) return
        turno.withLock { withContext(Dispatchers.IO) {
            val t = System.currentTimeMillis(); if (circulo.value.uid == null || (!forzar && t - ultima in 0 until 20_000)) return@withContext
            try {
                if (forzar || t - fondo !in 0 until 600_000) { ponerse(); fondo = t }
                for (p in circulo.value.pollas) try { poner(alDia(e, p, mios)) } catch (x: Rechazo) { if (x.sinPermiso) fondo = 0 else throw x } // lo sacaron: se confirma en la próxima
                ultima = t; circulo.update { it.copy(sinRed = false) }; escribir()
            } catch (x: Rechazo) { if (x.sinSesion) olvidar() else circulo.update { it.copy(sinRed = true) } }
            catch (_: IOException) { circulo.update { it.copy(sinRed = true) }; escribir() }
            catch (_: RuntimeException) { circulo.update { it.copy(sinRed = true) } }
        } }
    }

    private fun ponerse() {
        val d = nube.leer("usuarios/$uid") ?: return; val fuera = ArrayList<String>()
        for (g in d.lista("grupos")) {
            val x = nube.leer("grupos/$g")?.let(::leida); val m = if (x == null) null else try { miembros(g) } catch (e: Rechazo) { if (!e.sinPermiso) throw e; null }
            if (x == null || m == null) { fuera += g; quitar(g); continue }
            val v = circulo.value.pollas.firstOrNull { it.id == g }; poner((v ?: x).copy(nombre = x.nombre, dueno = x.dueno, torneos = x.torneos, bloqueados = x.bloqueados, miembros = m, foto = x.foto))
            bajarFoto(g, x.foto)
        }
        if (fuera.isNotEmpty()) nube.guardar(listOf(yo(d.texto("apodo"), d.lista("grupos") - fuera.toSet())))
        circulo.update { c -> c.copy(apodo = d.texto("apodo"), pollas = c.pollas.filter { it.id in d.lista("grupos") }) }
    }

    private fun alDia(e: Estado, antes: Polla, mios: Collection<Pronostico>): Polla {
        var p = antes; val ruta = "grupos/${p.id}"
        fun bajar() {
            val l = nube.desde(ruta, "partidos", "tocado", p.leido); if (l.isEmpty()) return
            p = p.copy(citas = p.citas + l.associate { it.id to Cita(it.id, it.texto("clave"), it.texto("div"), it.texto("local"), it.texto("visita"), it.entero("dia"), it.hora("inicio"), it.entero("ml"), it.entero("mv"), it.hora("creado")) }, leido = l.last().hora("tocado"))
        }
        bajar(); val ahora = nube.ahora()
        // la primera vez en este teléfono: lo que ya había puesto
        val conocidos = mios.associateBy { it.clave }
        for (c in p.citas.values) if (c.inicio > ahora && c.id !in p.mias) {
            val j = nube.leer("$ruta/partidos/${c.id}/marcadores/$uid")?.let(::jugada); p = p.copy(mias = p.mias + (c.id to j))
            if (j != null) { val x = e.buscar(c.clave); val k = x?.let(e::clave) ?: c.clave; if (k !in conocidos) recuperar(Pronostico(k, c.div, c.local, c.visita, c.dia, j.gl, j.gv, c.ml, c.mv)) }
        }
        // las horas que cambiaron y los marcadores por subir
        val porClave = p.cotejos(e).associateBy { e.clave(it.partido) }.toMutableMap()
        fun corregir(c: Cita, x: Partido): Boolean = c.inicio > ahora && cierre(x) > ahora && !x.jugado && !x.aplazado && cierre(x) != c.inicio
        fun mover(c: Cita, x: Partido) = Poner("$ruta/partidos/${c.id}", mapOf("inicio" to cierre(x), "por" to uid), listOf("tocado"), parcial = true)
        var subi = false
        for (c in porClave.values) if (corregir(c.cita, c.partido) && c.partido.inicio != null) subi = subir(mover(c.cita, c.partido)) || subi
        for (g in mios) {
            if (g.div !in p.torneos) continue
            val x = e.buscar(g.clave) ?: continue; if (x.jugado || x.aplazado || cierre(x) <= ahora) continue
            val c = porClave[e.clave(x)]?.cita; if (c != null && (c.inicio <= ahora || p.mias[c.id]?.let { it.gl == g.gl && it.gv == g.gv } == true)) continue
            val clave = e.clave(x); val id = c?.id ?: idCita(clave); val l = ArrayList<Cambio>()
            if (c == null) l += Poner("$ruta/partidos/$id", mapOf("clave" to clave, "div" to x.div, "local" to x.local, "visita" to x.visita, "dia" to x.dia, "inicio" to cierre(x), "ml" to g.ml, "mv" to g.mv, "por" to uid), listOf("creado", "tocado"), nuevo = true)
            l += Poner("$ruta/partidos/$id/marcadores/$uid", mapOf("gl" to g.gl, "gv" to g.gv), listOf("puesto"))
            if (subir(*l.toTypedArray())) { subi = true; p = p.copy(mias = p.mias + (id to Jugada(g.gl, g.gv, ahora.toEpochMilli()))) }
        }
        if (subi) bajar()
        // los que ya empezaron: se destapan los marcadores de todos, una sola vez
        for (c in p.citas.values) if (c.inicio <= nube.ahora().minusSeconds(3) && c.id !in p.destapadas)
            p = p.copy(destapadas = p.destapadas + (c.id to nube.listar("$ruta/partidos/${c.id}/marcadores").associate { it.id to jugada(it) }))
        return p
    }

    /** Falso si el servidor no lo aceptó: el partido acaba de empezar, o alguien más lo creó en este instante y se hará en la próxima. */
    private fun subir(vararg l: Cambio): Boolean = try { nube.guardar(l.toList()); true } catch (e: Rechazo) { if (e.sinPermiso || e.codigo == 409) false else throw e }
    private fun jugada(d: Doc) = Jugada(d.entero("gl"), d.entero("gv"), d.hora("puesto").toEpochMilli())
}
