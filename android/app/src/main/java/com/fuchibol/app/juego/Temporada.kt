package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Jugado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.Prediccion
import com.fuchibol.app.motor.signoDe
import java.time.LocalDate
import kotlin.random.Random

class Fila(val clave: String) {
    var pj = 0; var g = 0; var e = 0; var p = 0; var gf = 0; var gc = 0
    /** Puntos que no salen de ganar o empatar en los 90 minutos. */
    var extra = 0
    val pts get() = 3 * g + e + extra
    val dif get() = gf - gc
    fun sumar(a: Int, b: Int) { pj++; gf += a; gc += b; when (signoDe(a, b)) { 0 -> g++; 1 -> e++; else -> p++ } }
}

class Tabla(val filas: List<Fila>, val pendientes: List<Partido>, val hasta: Int?, val completa: Boolean, val soloRegular: Boolean = false, val jugados: List<Jugado> = emptyList())

/** Chances de cada equipo al final del campeonato. [arriba] es el corte de la columna del medio (cupo directo a la copa principal, ascenso...). */
class Proyeccion(val clave: String, val campeon: Double, val arriba: Double, val descenso: Double, val puntos: Double)

fun cupos(div: String): Triple<String, Int, Int> {
    val l = Puestos.liga(div)?.tramos.orEmpty(); val primero = l.firstOrNull { it.directo }
    val nombre = when (primero?.zona) { Zona.SUBE -> "Asciende"; Zona.ORO -> if (div == "BRA") "Libertad." else "Champions"; else -> "Top 4" }
    return Triple(nombre, primero?.takeIf { it.zona == Zona.SUBE || it.zona == Zona.ORO }?.hasta ?: 4, l.filter { it.zona == Zona.BAJA && it.directo }.sumOf { it.hasta - it.desde + 1 })
}

internal fun orden(div: String): Comparator<Fila> =
    if (div == "BRA") compareBy({ -it.pts }, { -it.g }, { -it.dif }, { -it.gf }) else compareBy({ -it.pts }, { -it.dif }, { -it.gf })

/** Primer día del torneo que se jugaba el día [u]. En los torneos cortos, el que sigue al último receso. */
internal fun inicioTorneo(e: Estado, div: String, u: Int, dias: List<Int> = e.jugadosClubes.filter { it.comp == div && u - it.dia in 0 until 370 }.map { it.dia }): Int {
    val l = e.ligas.getValue(div)
    if (!l.torneosCortos) return LocalDate.of(l.temporada(u), if (l.calendario) 1 else 7, 1).toEpochDay().toInt()
    var ini = u
    for (d in dias.distinct().sortedDescending()) { if (ini - d > 25) break; ini = d }
    return ini
}

/** La tabla del último torneo. Con [vivos] queda como si los partidos en juego terminaran como van. */
fun tabla(e: Estado, div: String, vivos: List<Parcial> = emptyList()): Tabla {
    val l = e.ligas.getValue(div); val u = (listOfNotNull(l.ultima) + vivos.map { it.partido.dia }).maxOrNull() ?: return Tabla(emptyList(), emptyList(), null, false)
    val dias = e.jugadosClubes.filter { it.comp == div && u - it.dia < 370 } + vivos.map { it.jugado() }; val enJuego = vivos.map { it.partido }.toSet()
    val desde = inicioTorneo(e, div, u, dias.map { it.dia })
    val m = LinkedHashMap<String, Fila>()
    val calendario = e.partidos.filter { it.div == div && it.dia >= desde && l.temporada(it.dia) == l.temporada(u) }
    // si ya se jugó la fase final, lo que hay en el calendario es del torneo siguiente
    val (js, cortada) = faseRegular(dias.filter { it.dia >= desde }.sortedBy { it.dia },
        // en los torneos cortos, lo que está más lejos puede ser ya del torneo siguiente
        calendario.filter { !it.jugado && it !in enJuego && (!l.torneosCortos || it.dia - u <= 7) })
    val pendientes = if (cortada) emptyList() else calendario.filter { !it.jugado && it !in enJuego }
    for (p in pendientes) { m.getOrPut(p.local) { Fila(p.local) }; m.getOrPut(p.visita) { Fila(p.visita) } }
    for (j in js) {
        m.getOrPut(j.local) { Fila(j.local) }.sumar(j.gl, j.gv); m.getOrPut(j.visita) { Fila(j.visita) }.sumar(j.gv, j.gl)
    }
    // Solo se proyecta si el calendario trae el campeonato entero: todos contra todos, ida y vuelta.
    val n = m.size; val completa = pendientes.isNotEmpty() && !l.torneosCortos && m.values.sumOf { it.pj } / 2 + pendientes.size == n * (n - 1)
    return Tabla(m.values.sortedWith(orden(div).thenBy { e.nombre(it.clave) }), pendientes, u, completa, cortada, js)
}

/** Reclasificación de la liga colombiana: todos los partidos de liga del año, con sus fases finales. */
fun reclasificacion(e: Estado, vivos: List<Parcial> = emptyList()): Pair<Int, List<Fila>>? {
    val anio = LocalDate.ofEpochDay(((listOfNotNull(e.ligas.getValue("COL").ultima) + vivos.map { it.partido.dia }).maxOrNull() ?: return null).toLong()).year; val m = HashMap<String, Fila>()
    for (j in e.jugadosClubes + vivos.map { it.jugado() }) if (j.comp == "COL" && LocalDate.ofEpochDay(j.dia.toLong()).year == anio) { m.getOrPut(j.local) { Fila(j.local) }.sumar(j.gl, j.gv); m.getOrPut(j.visita) { Fila(j.visita) }.sumar(j.gv, j.gl) }
    return anio to m.values.sortedWith(orden("COL").thenBy { e.nombre(it.clave) })
}

/**
 * Deja por fuera lo que no suma en la tabla: repechajes contra equipos de otra división y fases finales (liguilla, cuadrangulares,
 * playoffs). La fase regular termina el último día en que todos llevan los mismos partidos, si después muchos ya no juegan más.
 */
private fun faseRegular(js: List<Jugado>, porJugar: List<Partido>): Pair<List<Jugado>, Boolean> {
    val total = HashMap<String, Int>(); for (j in js) { total.merge(j.local, 1, Int::plus); total.merge(j.visita, 1, Int::plus) }
    val max = total.values.maxOrNull() ?: return js to false
    val ajenos = if (max >= 12) total.filter { it.value <= max / 4 }.keys else emptySet()
    val l = js.filter { it.local !in ajenos && it.visita !in ajenos }; val n = total.size - ajenos.size
    val pj = HashMap<String, Int>(); var corte = -1
    for ((i, j) in l.withIndex()) {
        pj.merge(j.local, 1, Int::plus); pj.merge(j.visita, 1, Int::plus)
        if ((i == l.lastIndex || l[i + 1].dia != j.dia) && pj.size == n && pj.values.min() == pj.values.max() && pj.values.max() >= 12) corte = i
    }
    if (corte < 0 || corte == l.lastIndex) return l to false
    // si los demás también tienen partidos por jugar, es una fecha que apenas empieza y no una fase final
    val siguen = (l.drop(corte + 1).flatMap { listOf(it.local, it.visita) } + porJugar.flatMap { listOf(it.local, it.visita) }.filter { it in pj }).toSet().size
    return if (siguen <= n * .7) l.take(corte + 1) to true else l to false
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

/** Juega una vez los partidos que faltan de una tabla y devuelve el orden final. Reutiliza sus arreglos entre una vez y otra. */
class Simulador(e: Estado, private val filas: List<Fila>, pendientes: List<Partido>, private val porGanados: Boolean = false) {
    private val n = filas.size; private val pos = filas.withIndex().associate { it.value.clave to it.index }
    private val bombos = pendientes.filter { it.local in pos && it.visita in pos }.map { Triple(pos.getValue(it.local), pos.getValue(it.visita), Bombo(e.predecir(it))) }
    val pts = IntArray(n); private val gan = IntArray(n); private val dif = IntArray(n); private val gf = IntArray(n)

    fun jugar(r: Random): List<Int> {
        for ((i, f) in filas.withIndex()) { pts[i] = f.pts; gan[i] = f.g; dif[i] = f.dif; gf[i] = f.gf }
        for ((l, v, b) in bombos) {
            val (x, y) = b.sacar(r); gf[l] += x; gf[v] += y; dif[l] += x - y; dif[v] += y - x
            when { x > y -> { pts[l] += 3; gan[l]++ }; x < y -> { pts[v] += 3; gan[v]++ }; else -> { pts[l]++; pts[v]++ } }
        }
        val c = DoubleArray(n) { pts[it] * 1e9 + (if (porGanados) gan[it] else 0) * 1e7 + (dif[it] + 300) * 1e4 + gf[it] * 10 + r.nextDouble() }
        return (0 until n).sortedByDescending { c[it] }
    }
}

/** Juega el resto del campeonato [veces] veces con el modelo y cuenta en qué puesto termina cada uno. */
fun proyectar(e: Estado, div: String, t: Tabla, veces: Int = 4000, semilla: Int = 7): List<Proyeccion> {
    val r = Random(semilla); val n = t.filas.size; val s = Simulador(e, t.filas, t.pendientes, div == "BRA"); val (_, arriba, abajo) = cupos(div)
    val c = IntArray(n); val a = IntArray(n); val d = IntArray(n); val sp = LongArray(n)
    repeat(veces) { for ((k, i) in s.jugar(r).withIndex()) { if (k == 0) c[i]++; if (k < arriba) a[i]++; if (k >= n - abajo) d[i]++; sp[i] += s.pts[i].toLong() } }
    val v = veces.toDouble()
    return t.filas.indices.map { Proyeccion(t.filas[it].clave, c[it] / v, a[it] / v, d[it] / v, sp[it] / v) }.sortedWith(compareBy({ -it.puntos }, { it.descenso }))
}
