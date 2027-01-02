package com.fuchibol.app.polla

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.juego.Pronostico
import com.fuchibol.app.juego.puntos
import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

/** El marcador que alguien puso. [puesto]: cuándo lo recibió el servidor, en milisegundos. */
class Jugada(val gl: Int, val gv: Int, val puesto: Long)

/** Un partido por el que se compite en un grupo. Nace cuando el primero pone su marcador y guarda lo que el modelo decía ese día. */
class Cita(val id: String, val clave: String, val div: String, val local: String, val visita: String, val dia: Int, val inicio: Instant, val ml: Int, val mv: Int, val creada: Instant)

class Miembro(val uid: String, val apodo: String, val desde: Instant)

/** Un grupo de amigos, como se vio la última vez. Su [id] es el código para entrar. */
data class Polla(
    val id: String, val nombre: String, val dueno: String, val torneos: List<String>, val bloqueados: List<String> = emptyList(), val miembros: List<Miembro> = emptyList(),
    val citas: Map<String, Cita> = emptyMap(),
    /** Lo que puso cada uno en los partidos que ya empezaron. Desde ahí no cambia, así que se pide una sola vez. */
    val destapadas: Map<String, Map<String, Jugada>> = emptyMap(),
    /** Lo mío según el servidor; nulo si no he puesto nada. Si falta, no se ha preguntado. */
    val mias: Map<String, Jugada?> = emptyMap(),
    /** Hasta dónde se han leído los cambios de partidos. */
    val leido: Instant = Instant.EPOCH,
    /** Cuál foto tiene puesta, o vacío. El archivo lo da [Amigos.foto]. */
    val foto: String = "",
) {
    val codigo get() = id.take(4) + "-" + id.drop(4)
}

/** Un lugar en la tabla. El modelo no tiene [uid]. */
class Lugar(val uid: String?, val apodo: String, val puesto: Int, val puntos: Int, val exactos: Int, val aciertos: Int, val jugados: Int)

/** Un partido del grupo con su estado en la app. */
class Cotejado(val cita: Cita, val partido: Partido, val jugadas: Map<String, Jugada>?) {
    /** Cuenta lo que se puso antes de la hora real del partido, aunque la guardada en el grupo fuera otra. */
    fun vale(j: Jugada) = j.puesto < minOf(cita.inicio.epochSecond, partido.inicio ?: Long.MAX_VALUE) * 1000
    fun puntosDe(uid: String): Int? = if (!partido.jugado) null else jugadas?.get(uid)?.let { if (vale(it)) puntos(it.gl, it.gv, partido) else 0 }
    val puntosModelo: Int? get() = if (partido.jugado) puntos(cita.ml, cita.mv, partido) else null
}

private const val LETRAS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
private val CODIGO = Regex("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}")

/** Ocho signos al azar, sin los que se confunden: un billón de combinaciones, imposible de adivinar a punta de intentos. */
fun codigoNuevo(r: SecureRandom = SecureRandom()) = String(CharArray(8) { LETRAS[r.nextInt(LETRAS.length)] })

/** Saca el código de lo que se escribió, aunque sea el mensaje de invitación completo. */
fun leerCodigo(t: String): String? {
    val m = t.uppercase(); CODIGO.find(m)?.let { return it.value.replace("-", "") }
    return m.filter { it.isLetterOrDigit() }.takeIf { it.length == 8 && Regex("[A-HJ-NP-Z2-9]{8}").matches(it) }
}

/** El mismo partido tiene el mismo id en todos los teléfonos. */
fun idCita(clave: String) = MessageDigest.getInstance("SHA-256").digest(clave.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

/** Cuándo se cierra un partido. Si no se sabe la hora, al empezar ese día: se corrige cuando se conozca. */
fun cierre(p: Partido): Instant = Instant.ofEpochSecond(p.inicio ?: (p.dia * 86400L))

/**
 * Los partidos del grupo que la app conoce. Dos teléfonos pueden haber creado el mismo con un día de diferencia, si sus fuentes no coincidían:
 * manda el más viejo, que es donde todos terminan poniendo su marcador.
 */
fun Polla.cotejos(e: Estado): List<Cotejado> = citas.values.sortedWith(compareBy({ it.creada }, { it.id })).mapNotNull { c -> e.buscar(c.clave)?.let { c to it } }
    .distinctBy { (_, p) -> e.clave(p) }.map { (c, p) -> Cotejado(c, p, destapadas[c.id]) }

/** La tabla: 3 puntos por el marcador exacto y 1 por el resultado. El modelo juega los partidos en que alguien puso marcador. */
fun Polla.tabla(e: Estado): List<Lugar> {
    val ids = miembros.map { it.uid }.toSet(); val l = cotejos(e).filter { c -> c.partido.jugado && c.jugadas.orEmpty().any { (u, j) -> u in ids && c.vale(j) } }
    fun lugar(uid: String?, apodo: String, n: List<Int>) = Lugar(uid, apodo, 0, n.sum(), n.count { it == 3 }, n.count { it > 0 }, n.size)
    val x = miembros.map { m -> lugar(m.uid, m.apodo, l.mapNotNull { it.puntosDe(m.uid) }) } + lugar(null, "Modelo", l.map { it.puntosModelo!! })
    val o = x.sortedWith(compareBy({ -it.puntos }, { -it.exactos }, { it.uid == null }, { it.apodo.lowercase() }))
    return o.map { a -> Lugar(a.uid, a.apodo, 1 + o.count { it.puntos > a.puntos || (it.puntos == a.puntos && it.exactos > a.exactos) }, a.puntos, a.exactos, a.aciertos, a.jugados) }
}

/** ¿Mi marcador de este partido ya está guardado en el grupo? */
fun Polla.tiene(e: Estado, g: Pronostico): Boolean = cotejos(e).firstOrNull { e.clave(it.partido) == g.clave }?.let { c -> mias[c.cita.id]?.let { it.gl == g.gl && it.gv == g.gv } } == true

// ---- en el teléfono ----

internal fun Polla.aJson(): JsonObject = buildJsonObject {
    put("id", id); put("nombre", nombre); put("dueno", dueno); put("leido", leido.toString()); put("foto", foto)
    putJsonArray("torneos") { torneos.forEach { add(it) } }; putJsonArray("bloqueados") { bloqueados.forEach { add(it) } }
    putJsonArray("miembros") { for (m in miembros) addJsonArray { add(m.uid); add(m.apodo); add(m.desde.toString()) } }
    putJsonArray("citas") { for (c in citas.values) addJsonArray { add(c.id); add(c.clave); add(c.div); add(c.local); add(c.visita); add(c.dia); add(c.inicio.toString()); add(c.ml); add(c.mv); add(c.creada.toString()) } }
    putJsonObject("destapadas") { for ((k, v) in destapadas) putJsonObject(k) { for ((u, j) in v) put(u, j.aJson()) } }
    putJsonObject("mias") { for ((k, j) in mias) put(k, j?.aJson() ?: JsonNull) }
}
private fun Jugada.aJson() = buildJsonArray { add(gl); add(gv); add(puesto) }
private fun jugada(x: JsonElement) = x.jsonArray.let { Jugada(it[0].jsonPrimitive.int, it[1].jsonPrimitive.int, it[2].jsonPrimitive.long) }

internal fun polla(o: JsonObject): Polla {
    fun l(k: String) = o.getValue(k).jsonArray
    fun JsonArray.s(i: Int) = this[i].jsonPrimitive.content
    fun JsonArray.n(i: Int) = this[i].jsonPrimitive.int
    return Polla(o.texto("id"), o.texto("nombre"), o.texto("dueno"), l("torneos").map { it.jsonPrimitive.content }, l("bloqueados").map { it.jsonPrimitive.content },
        l("miembros").map { it.jsonArray }.map { Miembro(it.s(0), it.s(1), Instant.parse(it.s(2))) },
        l("citas").map { it.jsonArray }.map { Cita(it.s(0), it.s(1), it.s(2), it.s(3), it.s(4), it.n(5), Instant.parse(it.s(6)), it.n(7), it.n(8), Instant.parse(it.s(9))) }.associateBy { it.id },
        o.getValue("destapadas").jsonObject.mapValues { (_, v) -> v.jsonObject.mapValues { jugada(it.value) } },
        o.getValue("mias").jsonObject.mapValues { (_, v) -> if (v is JsonNull) null else jugada(v) }, Instant.parse(o.texto("leido")), o["foto"]?.jsonPrimitive?.content.orEmpty())
}
