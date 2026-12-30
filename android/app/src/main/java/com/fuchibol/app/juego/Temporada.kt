package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.Prediccion
import com.fuchibol.app.motor.signoDe
import java.time.LocalDate
import kotlin.random.Random

class Fila(val clave: String) {
    var pj = 0; var g = 0; var e = 0; var p = 0; var gf = 0; var gc = 0
    val pts get() = 3 * g + e
    val dif get() = gf - gc
    fun sumar(a: Int, b: Int) { pj++; gf += a; gc += b; when (signoDe(a, b)) { 0 -> g++; 1 -> e++; else -> p++ } }
}

class Tabla(val filas: List<Fila>, val pendientes: List<Partido>, val hasta: Int?, val completa: Boolean)

/** Chances de cada equipo al final del campeonato. [arriba] es el corte de la columna del medio (4 primeros, ascenso...). */
class Proyeccion(val clave: String, val campeon: Double, val arriba: Double, val descenso: Double, val puntos: Double)

fun cupos(div: String): Triple<String, Int, Int> = when (div) {
    "E1" -> Triple("Ascenso", 2, 3)
    "D1", "F1", "N1", "P1" -> Triple("Top 4", 4, 2)
    "BRA" -> Triple("Top 4", 4, 4)
    else -> Triple("Top 4", 4, 3)
}

private fun orden(div: String): Comparator<Fila> =
    if (div == "BRA") compareBy({ -it.pts }, { -it.g }, { -it.dif }, { -it.gf }) else compareBy({ -it.pts }, { -it.dif }, { -it.gf })

fun tabla(e: Estado, div: String): Tabla {
    val l = e.ligas.getValue(div); val u = l.ultima ?: return Tabla(emptyList(), emptyList(), null, false)
    val dias = e.jugadosClubes.filter { it.comp == div && u - it.dia < 370 }
    val desde = if (l.torneosCortos) {
        var ini = u
        for (d in dias.map { it.dia }.distinct().sortedDescending()) { if (ini - d > 25) break; ini = d }
        ini
    } else l.temporada(u).let { LocalDate.of(it, if (l.calendario) 1 else 7, 1).toEpochDay().toInt() }
    val m = LinkedHashMap<String, Fila>()
    val calendario = e.partidos.filter { it.div == div && it.dia >= desde && l.temporada(it.dia) == l.temporada(u) }
    val pendientes = calendario.filter { !it.jugado }
    for (p in calendario) { m.getOrPut(p.local) { Fila(p.local) }; m.getOrPut(p.visita) { Fila(p.visita) } }
    for (j in dias) if (j.dia >= desde) {
        m.getOrPut(j.local) { Fila(j.local) }.sumar(j.gl, j.gv); m.getOrPut(j.visita) { Fila(j.visita) }.sumar(j.gv, j.gl)
    }
    // Solo se proyecta si el calendario trae el campeonato entero: todos contra todos, ida y vuelta.
    val n = m.size; val completa = pendientes.isNotEmpty() && !l.torneosCortos && m.values.sumOf { it.pj } / 2 + pendientes.size == n * (n - 1)
    return Tabla(m.values.sortedWith(orden(div).thenBy { e.nombre(it.clave) }), pendientes, u, completa)
}

/** Reparte goles según la matriz de marcadores. */
class Bombo(p: Prediccion) {
    private val acum = DoubleArray(121).also { a -> var s = 0.0; for (i in 0..10) for (j in 0..10) { s += p.matriz[i][j]; a[i * 11 + j] = s } }
    fun sacar(r: Random): Pair<Int, Int> {
        val x = r.nextDouble() * acum[120]; var lo = 0; var hi = 120
        while (lo < hi) { val m = (lo + hi) / 2; if (acum[m] < x) lo = m + 1 else hi = m }
        return lo / 11 to lo % 11
    }
}

/** Juega el resto del campeonato [veces] veces con el modelo y cuenta en qué puesto termina cada uno. */
fun proyectar(e: Estado, div: String, t: Tabla, veces: Int = 4000, semilla: Int = 7): List<Proyeccion> {
    val r = Random(semilla); val ids = t.filas.map { it.clave }; val n = ids.size; val pos = ids.withIndex().associate { it.value to it.index }
    val bombos = t.pendientes.map { Triple(pos.getValue(it.local), pos.getValue(it.visita), Bombo(e.predecir(it))) }
    val (_, arriba, abajo) = cupos(div); val brasil = div == "BRA"
    val c = IntArray(n); val a = IntArray(n); val d = IntArray(n); val s = LongArray(n)
    val pts = IntArray(n); val gan = IntArray(n); val dif = IntArray(n); val gf = IntArray(n)
    repeat(veces) {
        for ((i, f) in t.filas.withIndex()) { pts[i] = f.pts; gan[i] = f.g; dif[i] = f.dif; gf[i] = f.gf }
        for ((l, v, b) in bombos) {
            val (x, y) = b.sacar(r); gf[l] += x; gf[v] += y; dif[l] += x - y; dif[v] += y - x
            when { x > y -> { pts[l] += 3; gan[l]++ }; x < y -> { pts[v] += 3; gan[v]++ }; else -> { pts[l]++; pts[v]++ } }
        }
        val o = (0 until n).sortedByDescending { pts[it] * 1e9 + (if (brasil) gan[it] else 0) * 1e7 + (dif[it] + 300) * 1e4 + gf[it] * 10 + r.nextDouble() }
        for ((k, i) in o.withIndex()) { if (k == 0) c[i]++; if (k < arriba) a[i]++; if (k >= n - abajo) d[i]++; s[i] += pts[i].toLong() }
    }
    val v = veces.toDouble()
    return ids.indices.map { Proyeccion(ids[it], c[it] / v, a[it] / v, d[it] / v, s[it] / v) }.sortedWith(compareBy({ -it.puntos }, { it.descenso }))
}
