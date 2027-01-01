package com.fuchibol.app.juego

import com.fuchibol.app.motor.Prediccion
import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

/** De dónde parte una simulación: minuto y marcador con que empieza, y el marcador final si la persona lo fijó. */
data class Arranque(val minuto: Int = 0, val a: Int = 0, val b: Int = 0, val fin: Pair<Int, Int>? = null)

enum class Hecho(val seCuenta: Boolean) { GOL(true), AL_ARCO(false), FUERA(false), CORNER(false), FALTA(false), AMARILLA(true), ROJA(true), CAMBIO(true) }

class Suceso(val minuto: Int, val local: Boolean, val hecho: Hecho)

/** Un partido ya escrito, minuto a minuto. La pantalla solo lo va mostrando. */
class Guion(val desde: Arranque, val sucesos: List<Suceso>) {
    fun goles(minuto: Int): Pair<Int, Int> { val g = sucesos.filter { it.hecho == Hecho.GOL && it.minuto <= minuto }; val l = g.count { it.local }; return desde.a + l to desde.b + g.size - l }
    fun cuenta(h: Hecho, local: Boolean, minuto: Int) = sucesos.count { it.hecho == h && it.local == local && it.minuto <= minuto }
}

private fun pois(l: Double) = DoubleArray(11).also { x -> x[0] = exp(-l); for (i in 1..10) x[i] = x[i - 1] * l / i }

/**
 * Probabilidad de cada marcador final con el partido empezado: lo que va más los goles que se esperan en lo que falta.
 * El índice es lo que marca cada uno de ahí en adelante. Se corrige para que en el minuto cero dé lo mismo que el modelo.
 */
internal fun loQueFalta(p: Prediccion, minuto: Int, a: Int, b: Int): Array<DoubleArray> {
    val resta = (90 - minuto).coerceAtLeast(0) / 90.0; val base = DoubleArray(3)
    pois(p.golesLocal).let { x -> val y = pois(p.golesVisita); for (i in 0..10) for (j in 0..10) base[signo(i - j)] += x[i] * y[j] }
    val x = pois(p.golesLocal * resta); val y = pois(p.golesVisita * resta); val f = DoubleArray(3) { (p.p[it] / base[it]).pow(resta) }
    val m = Array(11) { i -> DoubleArray(11) { j -> x[i] * y[j] * f[signo(a + i - b - j)] } }; val s = m.sumOf { it.sum() }
    for (i in 0..10) for (j in 0..10) m[i][j] /= s
    return m
}

private fun signo(d: Int) = if (d > 0) 0 else if (d == 0) 1 else 2

/** Probabilidad de que gane el local, empaten o gane el visitante, en ese minuto y con ese marcador. */
internal fun enMinuto(p: Prediccion, minuto: Int, a: Int, b: Int): DoubleArray {
    val m = loQueFalta(p, minuto, a, b); val o = DoubleArray(3); for (i in 0..10) for (j in 0..10) o[signo(a + i - b - j)] += m[i][j]; return o
}

/**
 * Promedios por equipo en 65.829 partidos de liga desde 2017 (modelo_clubes/data/Matches.csv) y cuánto cambian con la ventaja del equipo,
 * medida como probabilidad de ganar menos probabilidad de perder.
 */
private val RITMO = listOf(Triple(Hecho.FUERA, 7.61, 4.03), Triple(Hecho.AL_ARCO, 2.91, 1.70), Triple(Hecho.CORNER, 4.93, 2.91), Triple(Hecho.FALTA, 12.54, -.79), Triple(Hecho.AMARILLA, 2.0, -.57), Triple(Hecho.ROJA, .099, -.048))

private fun Random.cuantos(l: Double): Int { if (l <= 0) return 0; val t = exp(-l); var k = 0; var q = nextDouble(); while (q > t) { k++; q *= nextDouble() }; return k }

/** Una versión posible del partido. Los goles salen del modelo; lo demás, de los promedios, y no mueve el resultado. */
fun guion(p: Prediccion, d: Arranque, r: Random): Guion {
    val (ga, gb) = d.fin?.let { (x, y) -> (x - d.a).coerceAtLeast(0) to (y - d.b).coerceAtLeast(0) } ?: if (d.minuto == 0) Bombo(p).sacar(r) else {
        val m = loQueFalta(p, d.minuto, d.a, d.b); var q = r.nextDouble(); var s = 0 to 0
        afuera@ for (i in 0..10) for (j in 0..10) { q -= m[i][j]; if (q <= 0) { s = i to j; break@afuera } }
        s
    }
    fun minuto() = r.nextInt(d.minuto + 1, 91)
    val out = ArrayList<Suceso>()
    val libres = (d.minuto + 1..90).shuffled(r); (0 until minOf(ga + gb, libres.size)).forEach { out += Suceso(libres[it], it < ga, Hecho.GOL) }
    val resta = (90 - d.minuto) / 90.0
    for (local in listOf(true, false)) {
        val ventaja = (p.p[0] - p.p[2]) * if (local) 1 else -1; val animo = r.nextDouble(.72, 1.28)
        for ((h, base, k) in RITMO) repeat(r.cuantos((base + k * ventaja).coerceAtLeast(.02) * resta * if (h == Hecho.FUERA || h == Hecho.AL_ARCO || h == Hecho.CORNER) animo else 1.0)) { out += Suceso(minuto(), local, h) }
        repeat(r.nextInt(3, 6)) { val m = minOf(90, 46 + (r.nextInt(0, 23) + r.nextInt(0, 23))); if (m > d.minuto) out += Suceso(m, local, Hecho.CAMBIO) }
    }
    return Guion(d, out.sortedBy { it.minuto })
}
