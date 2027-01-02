package com.fuchibol.app.widget

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.juego.pct3
import com.fuchibol.app.polla.Circulo
import com.fuchibol.app.polla.cotejos
import com.fuchibol.app.polla.tabla
import com.fuchibol.app.ui.Tablero
import com.fuchibol.app.ui.parDeColores
import com.fuchibol.app.vivo.EnVivo
import com.fuchibol.app.vivo.Vivos
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Un partido tal como lo necesita un widget. [estado]: pre, in o post, igual que en la fuente en vivo. */
data class Encuentro(
    val clave: String, val local: String, val visita: String, val nombres: List<String>, val siglas: List<String>, val comp: String, val dia: Int, val inicio: Long?,
    val pct: List<Int>, val colores: List<Int>, /** La fuente en vivo cubre su competición. */ val cubierto: Boolean,
    val id: String? = null, val estado: String = "pre", val gl: Int = 0, val gv: Int = 0, val minuto: String = "", /** Cuándo se leyó el marcador, en segundos. */ val visto: Long = 0,
) {
    val cruce get() = "$local>$visita"
    /** Sin hora confirmada cuenta como al final de ese día. */
    val cuando get() = inicio ?: (dia * 86400L + 86399)
    fun porSeguir(ahora: Long) = cubierto && estado != "post" && inicio != null && ahora in inicio - 60..inicio + SIGUE
}

/** Una fila de la tabla de un grupo. */
data class Puesto(val puesto: Int, val apodo: String, val puntos: Int, val yo: Boolean)
/** [pendientes]: a qué hora empiezan los partidos del grupo que faltan, para saber cuándo volver a mirar la tabla. */
data class Grupo(val id: String, val nombre: String, val filas: List<Puesto>, val jugados: Int, val pendientes: List<Long>)

/**
 * Lo que los widgets muestran, guardado aparte: abrir los modelos tarda segundos y el teléfono puede pedir el dibujo con la app cerrada.
 * [propios]: los partidos son de los equipos de la persona; si no, son los destacados. [entro]: tiene sesión en la polla.
 */
data class Resumen(val partidos: List<Encuentro>, val propios: Boolean, val entro: Boolean, val grupos: List<Grupo>) {
    fun aTexto() = buildJsonObject {
        put("propios", propios); put("entro", entro)
        putJsonArray("partidos") { for (x in partidos) addJsonArray {
            add(x.clave); add(x.local); add(x.visita); add(x.nombres[0]); add(x.nombres[1]); add(x.siglas[0]); add(x.siglas[1]); add(x.comp); add(x.dia); add(x.inicio)
            for (i in 0..2) add(x.pct[i]); add(x.colores[0]); add(x.colores[1]); add(x.cubierto); add(x.id); add(x.estado); add(x.gl); add(x.gv); add(x.minuto); add(x.visto)
        } }
        putJsonArray("grupos") { for (g in grupos) addJsonObject {
            put("id", g.id); put("nombre", g.nombre); put("jugados", g.jugados); putJsonArray("pendientes") { g.pendientes.forEach { add(it) } }
            putJsonArray("filas") { for (f in g.filas) addJsonArray { add(f.puesto); add(f.apodo); add(f.puntos); add(f.yo) } }
        } }
    }.toString()

    companion object {
        fun deTexto(t: String): Resumen? = runCatching {
            val o = Json.parseToJsonElement(t).jsonObject
            Resumen(o.getValue("partidos").jsonArray.map { l ->
                val a = l.jsonArray
                fun s(i: Int) = a[i].jsonPrimitive.content
                fun n(i: Int) = a[i].jsonPrimitive.int
                Encuentro(s(0), s(1), s(2), listOf(s(3), s(4)), listOf(s(5), s(6)), s(7), n(8), a[9].jsonPrimitive.longOrNull, listOf(n(10), n(11), n(12)), listOf(n(13), n(14)), a[15].jsonPrimitive.boolean,
                    a[16].jsonPrimitive.contentOrNull, s(17), n(18), n(19), s(20), a[21].jsonPrimitive.long)
            }, o.getValue("propios").jsonPrimitive.boolean, o.getValue("entro").jsonPrimitive.boolean, o.getValue("grupos").jsonArray.map { g ->
                val x = g.jsonObject
                Grupo(x.getValue("id").jsonPrimitive.content, x.getValue("nombre").jsonPrimitive.content, x.getValue("filas").jsonArray.map { f -> f.jsonArray.let { Puesto(it[0].jsonPrimitive.int, it[1].jsonPrimitive.content, it[2].jsonPrimitive.int, it[3].jsonPrimitive.boolean) } },
                    x.getValue("jugados").jsonPrimitive.int, x.getValue("pendientes").jsonArray.map { it.jsonPrimitive.long })
            })
        }.getOrNull()
    }
}

/** Cuánto después del inicio se deja de esperar el final de un partido. */
internal const val SIGUE = 4 * 3600L
private const val DIA = 86400L
private const val CABEN = 12

/** Arma el resumen con lo que la app sabe ahora. De [antes] se conserva el marcador de lo que se estaba jugando. */
fun resumir(c: Context, e: Estado, favoritos: Set<String>, campanas: Set<String>, circulo: Circulo?, antes: Resumen?, ahora: Long): Resumen {
    fun cuando(p: Partido) = p.inicio ?: (p.dia * DIA + 86399)
    val cerca = e.partidos.filter { !it.aplazado && cuando(it) in ahora - DIA..ahora + 21 * DIA }
    val mios = cerca.filter { it.local in favoritos || it.visita in favoritos || Vivos.campana(it.local, it.visita, it.dia) in campanas }
    val propios = favoritos.isNotEmpty() || mios.isNotEmpty()
    val l = if (propios) { val (ya, faltan) = mios.partition { it.jugado }; ya.takeLast(4) + faltan.take(CABEN - 4) }
        else cerca.filter { !it.jugado && it.inicio != null && it.inicio in ahora - 2 * 3600..ahora + 2 * DIA }.sortedWith(compareBy({ Estado.orden(it.div) }, { -(e.copas.fuerza(it.local) + e.copas.fuerza(it.visita)) })).take(6)
    val eq = Vivos.equivalencias(c); val previos = antes?.partidos.orEmpty().associateBy { it.clave }
    val partidos = l.map { p ->
        val k = e.clave(p); val (a, b) = parDeColores(c, e, p.local, p.visita, Tablero)
        val x = Encuentro(k, p.local, p.visita, listOf(e.nombre(p.local), e.nombre(p.visita)), listOf(e.equipo(p.local).abr, e.equipo(p.visita).abr), e.competencia(p.div), p.dia, p.inicio,
            if (p.jugado) listOf(0, 0, 0) else pct3(e.predecir(p).p), listOf(a.toArgb(), b.toArgb()), p.copa != null || eq.ruta(p.div) != null, p.copa?.id)
        val v = previos[k]
        when {
            p.jugado -> { val f = p.copa?.alargue ?: (p.gl!! to p.gv!!); x.copy(estado = "post", gl = f.first, gv = f.second, minuto = p.copa?.penales?.let { (m, n) -> "Pen. $m-$n" } ?: "Final") }
            v != null -> x.copy(id = v.id ?: x.id, estado = v.estado, gl = v.gl, gv = v.gv, minuto = v.minuto, visto = v.visto)
            else -> x
        }
    }
    val grupos = circulo?.uid?.let { yo -> circulo.pollas.map { p ->
        val t = p.tabla(e)
        Grupo(p.id, p.nombre, t.map { Puesto(it.puesto, it.apodo, it.puntos, it.uid == yo) }, t.maxOf { it.jugados }, p.cotejos(e).filter { !it.partido.jugado && !it.partido.aplazado }.map { cuando(it.partido) }.distinct().sorted())
    } }.orEmpty()
    return Resumen(partidos, propios, circulo?.uid != null, grupos)
}

/** Pone los marcadores en vivo. [leidas]: los ids que se acaban de consultar, aunque no hayan cambiado. */
fun Resumen.conVivos(vivos: Map<String, EnVivo>, leidas: Set<String>, ahora: Long) = copy(partidos = partidos.map { x ->
    val v = vivos[x.cruce]?.takeIf { abs(it.inicio / DIA - x.dia) <= 1 }
    // un final que ya trajo la fuente de resultados no vuelve atrás
    if (v == null || (x.estado == "post" && v.estado != "post")) x else {
        val pen = v.local.penales?.let { a -> v.visita.penales?.let { b -> "Pen. $a-$b" } }
        val y = x.copy(id = v.id, inicio = v.inicio, estado = v.estado, gl = v.local.goles, gv = v.visita.goles, minuto = if (v.estado == "post") { if (!v.terminado) "Aplazado" else pen ?: "Final" } else if (v.estado == "in") v.minuto else "")
        if (y != x || v.id in leidas) y.copy(visto = ahora) else x
    }
})

/** En qué orden se muestran: lo que se juega, lo que acaba de terminar, lo que viene y, al final, lo de ayer. */
fun Resumen.enOrden(ahora: Long): List<Encuentro> {
    fun turno(x: Encuentro) = when (x.estado) { "in" -> 0; "post" -> if (ahora - x.cuando < 5 * 3600) 1 else 3; else -> 2 }
    return partidos.filter { x -> if (x.estado == "post") ahora - x.cuando < DIA else x.cuando > ahora - SIGUE }.sortedWith(compareBy({ turno(it) }, { if (it.estado == "post") -it.cuando else it.cuando }))
}

private val ES = Locale.forLanguageTag("es-CO")
private val SEMANA = DateTimeFormatter.ofPattern("EEE", ES); private val FECHA = DateTimeFormatter.ofPattern("d MMM", ES); private val HORA = DateTimeFormatter.ofPattern("HH:mm")

/** Qué día es, visto desde hoy: "Hoy", "Mañana", "Sáb" o "14 ene". */
fun Encuentro.fecha(hoy: LocalDate): String {
    val d = inicio?.let { Instant.ofEpochSecond(it).atZone(ZONA).toLocalDate() } ?: LocalDate.ofEpochDay(dia.toLong())
    return when (d.toEpochDay() - hoy.toEpochDay()) { -1L -> "Ayer"; 0L -> "Hoy"; 1L -> "Mañana"; in 2L..6L -> d.format(SEMANA).replace(".", "").replaceFirstChar { it.uppercase() }; else -> d.format(FECHA).replace(".", "") }
}
fun Encuentro.hora(): String? = inicio?.let { Instant.ofEpochSecond(it).atZone(ZONA).format(HORA) }

/** Cómo va: el minuto, "Final" o nada si no ha empezado. Un minuto viejo no se muestra como si fuera de ahora. */
fun Encuentro.marcha(ahora: Long): String? = when {
    estado == "post" -> minuto
    estado == "in" -> if (ahora - visto > 600 && minuto != "Descanso") "En juego" else minuto.ifEmpty { "En juego" }
    inicio != null && inicio < ahora - 120 -> "Ya empezó"
    else -> null
}

/** Lo más probable, en palabras cortas. */
fun Encuentro.favorito(corto: Boolean): Pair<Int, String> { val k = pct.indices.maxBy { pct[it] }; return pct[k] to if (k == 1) "Empate" else "Gana ${(if (corto) siglas else nombres)[k / 2]}" }

/** Cómo va la persona en el grupo, en una línea. */
fun Grupo.situacion(): String {
    val yo = filas.firstOrNull { it.yo } ?: return ""; if (jugados == 0) return "Aún sin partidos jugados"
    val otros = filas.filter { !it.yo }; val rival = (if (yo.puesto == 1) otros.firstOrNull() else filas.first()) ?: return ""; val d = abs(rival.puntos - yo.puntos)
    val n = if (d == 1) "1 punto" else "$d puntos"
    return if (yo.puesto == 1) { if (rival.puesto == 1) "Empatas con ${rival.apodo}" else if (d == 0) "Le ganas a ${rival.apodo} por exactos" else "Le llevas $n a ${rival.apodo}" } else if (d == 0) "Igual en puntos que ${rival.apodo}" else "A $n de ${rival.apodo}"
}

/** Las filas que caben; la de la persona siempre está, aunque vaya de última. */
fun Grupo.quepan(n: Int): List<Puesto> { val i = filas.indexOfFirst { it.yo }; return if (n <= 0) emptyList() else if (i < n) filas.take(n) else filas.take(n - 1) + filas[i] }

/** Cuándo conviene revisar la tabla: el partido ya debió terminar y todavía no cuenta. */
private const val DURA = 115 * 60L
fun Resumen.pollaPorVer(ahora: Long, vista: Long) = ahora - vista !in 0 until 25 * 60 && grupos.any { g -> g.pendientes.any { ahora in it + DURA..it + 8 * 3600 } }

/** El próximo momento en que algo de lo que se ve cambia, en segundos. */
fun Resumen.proximo(ahora: Long): Long {
    val l = arrayListOf(Instant.ofEpochSecond(ahora).atZone(ZONA).toLocalDate().plusDays(1).atStartOfDay(ZONA).toEpochSecond() + 5)
    for (x in partidos) {
        if (x.porSeguir(ahora)) l += ahora + 120
        // empieza, deja de ser el principal y sale de la lista
        for (t in listOf(x.inicio?.plus(60), x.cuando + SIGUE + 5, x.cuando + 5 * 3600 + 5, x.cuando + DIA + 5)) if (t != null && t > ahora) l += t
    }
    for (t in grupos.flatMap { it.pendientes }) if (t + DURA > ahora) l += t + DURA else if (ahora < t + 8 * 3600) l += ahora + 30 * 60
    return l.min()
}
