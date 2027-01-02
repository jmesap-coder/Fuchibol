package com.fuchibol.app.juego

import com.fuchibol.app.datos.*
import com.fuchibol.app.vivo.EnVivo
import kotlin.math.abs

/** El marcador de un partido que se está jugando, o que acaba de terminar y todavía no entra en los resultados. */
data class Parcial(val partido: Partido, val gl: Int, val gv: Int, val minuto: String, val terminado: Boolean) {
    fun rival(clave: String) = if (clave == partido.local) partido.visita else partido.local
    /** Primero los goles de [clave]. */
    fun marcador(clave: String) = if (clave == partido.local) "$gl-$gv" else "$gv-$gl"
    internal fun jugado() = Jugado(partido.div, partido.dia, partido.local, partido.visita, gl, gv, 0, 0)
}

/** Un partido que lleva más que esto "en juego" es una lectura vieja que nadie corrigió. */
private const val LARGO = 5 * 3600L

/** La hora, en segundos. Las pruebas ponen la suya. */
@Volatile internal var relojVivo: () -> Long = { System.currentTimeMillis() / 1000 }

/** Los parciales de una competición, según lo último que dijo la fuente en vivo. [ahora] va en segundos. */
fun parciales(e: Estado, div: String, vivos: Map<String, EnVivo>, ahora: Long): List<Parcial> {
    if (vivos.values.none { it.estado == "in" || it.terminado }) return emptyList()
    return e.partidos.filter { it.div == div && !it.jugado && abs(it.dia - ahora / 86400) <= 2 }.mapNotNull { p ->
        val x = vivos["${p.local}>${p.visita}"]?.takeIf { abs(it.inicio / 86400 - p.dia) <= 1 } ?: return@mapNotNull null
        if (!x.terminado && (x.estado != "in" || ahora - x.inicio > LARGO)) null else Parcial(p, x.local.goles, x.visita.goles, x.minuto, x.terminado)
    }
}

/** ¿Se juega algo de [div] por estas horas? Solo entonces vale la pena preguntar por los marcadores. */
fun hayCerca(e: Estado, div: String, ahora: Long) = e.partidos.any { it.div == div && !it.jugado && !it.aplazado && (it.inicio?.let { t -> ahora - t in -3 * 3600..LARGO } ?: (it.dia.toLong() == ahora / 86400)) }

/** Lo que una tabla muestra de más mientras se juega: el parcial de cada equipo y cuántos puestos sube o baja con él. */
class Movida(val parciales: Map<String, Parcial> = emptyMap(), val movio: Map<String, Int> = emptyMap())

/** [antes] y [con] son las mismas tablas (una por grupo o zona) sin los parciales y con ellos. */
fun movida(antes: List<List<Fila>>, con: List<List<Fila>>, l: List<Parcial>): Movida {
    if (l.isEmpty()) return Movida()
    val puesto = HashMap<String, Int>(); for (g in antes) g.forEachIndexed { i, f -> puesto[f.clave] = i }
    val movio = HashMap<String, Int>()
    // si con los parciales empieza otro torneo, los puestos del anterior no dicen nada
    if (con.sumOf { it.size } == puesto.size && con.all { g -> g.all { it.clave in puesto } } && con.sumOf { g -> g.sumOf { it.pj } } >= antes.sumOf { g -> g.sumOf { it.pj } })
        for (g in con) g.forEachIndexed { i, f -> movio[f.clave] = puesto.getValue(f.clave) - i }
    val suman = con.flatMap { g -> g.map { it.clave } }.toSet()
    return Movida(l.flatMap { x -> listOf(x.partido.local to x, x.partido.visita to x) }.filter { it.first in suman }.toMap(), movio)
}

/** Si la tabla de hoy es la del torneo en que se juega o se jugó [p]. La de una liga es la del último torneo; las copas guardan cada edición. */
fun enTabla(e: Estado, p: Partido): Boolean {
    if (p.copa != null) return true
    val l = e.ligas[p.div] ?: return false; if (l.ultima == null) return false
    return !p.jugado || p.dia >= inicioTorneo(e, p.div, l.ultima!!)
}
