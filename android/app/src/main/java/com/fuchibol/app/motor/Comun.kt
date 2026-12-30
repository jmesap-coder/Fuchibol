package com.fuchibol.app.motor

import kotlinx.serialization.json.*
import kotlin.math.exp
import kotlin.math.max

/** Probabilidades y marcadores de un partido, listos para mostrar. */
class Prediccion(
    val local: String,
    val visita: String,
    /** gana local, empate, gana visitante */
    val p: DoubleArray,
    val golesLocal: Double,
    val golesVisita: Double,
    /** matriz[i][j] = P(local marca i, visitante marca j), 0..10 */
    val matriz: Array<DoubleArray>,
    val eloLocal: Double,
    val eloVisita: Double,
    val alertaEmpate: Boolean,
    val variables: Map<String, Double>,
) {
    val signo: Int get() = p.indices.maxBy { p[it] }

    /** Marcadores ordenados del más al menos probable. */
    val marcadores: List<Marcador> by lazy {
        buildList { for (i in 0..10) for (j in 0..10) add(Marcador(i, j, matriz[i][j])) }.sortedByDescending { it.p }
    }

    /** Marcador más probable entre los que coinciden con el resultado más probable. */
    val marcador: Marcador by lazy { marcadores.first { signoDe(it.local, it.visita) == signo } }

    fun suma(f: (Int, Int) -> Boolean): Double {
        var s = 0.0
        for (i in 0..10) for (j in 0..10) if (f(i, j)) s += matriz[i][j]
        return s
    }
}

data class Marcador(val local: Int, val visita: Int, val p: Double)

fun signoDe(gl: Int, gv: Int) = if (gl > gv) 0 else if (gl == gv) 1 else 2

/** Regresión lineal sobre variables estandarizadas; con varias filas de coeficientes es una multinomial. */
class Lineal(o: JsonObject) {
    val cols = o.getValue("cols").jsonArray.map { it.jsonPrimitive.content }
    private val media = o.vector("media")
    private val escala = o.vector("escala")
    private val relleno = o["relleno"]?.let { o.vector("relleno") }
    private val coef: List<DoubleArray> = o.getValue("coef").jsonArray.let { a ->
        if (a[0] is JsonArray) a.map { it.jsonArray.dobles() } else listOf(a.dobles())
    }
    private val b: DoubleArray = o.getValue("b").let { if (it is JsonArray) it.dobles() else doubleArrayOf(it.jsonPrimitive.double) }

    fun puntajes(x: Map<String, Double>): DoubleArray {
        val z = DoubleArray(cols.size) { k ->
            var v = x.getValue(cols[k])
            if (v.isNaN() && relleno != null) v = relleno[k]
            (v - media[k]) / escala[k]
        }
        return DoubleArray(coef.size) { c -> var s = b[c]; for (k in z.indices) s += coef[c][k] * z[k]; s }
    }

    fun probabilidades(x: Map<String, Double>): DoubleArray {
        val s = puntajes(x); val m = s.max()
        val e = DoubleArray(s.size) { exp(s[it] - m) }; val t = e.sum()
        return DoubleArray(e.size) { e[it] / t }
    }
}

private fun poisson(l: Double) = DoubleArray(11).also { p ->
    p[0] = exp(-l)
    for (k in 1..10) p[k] = p[k - 1] * l / k
}

/** Poisson con corrección de Dixon-Coles, reescalada para que cada resultado sume lo que dice el modelo 1X2, si lo hay. */
fun matrizMarcadores(lh: Double, la: Double, rho: Double, p: DoubleArray?): Array<DoubleArray> {
    val ph = poisson(lh); val pa = poisson(la)
    val m = Array(11) { i -> DoubleArray(11) { j -> ph[i] * pa[j] } }
    m[0][0] *= max(1 - lh * la * rho, 1e-6); m[0][1] *= 1 + lh * rho
    m[1][0] *= 1 + la * rho; m[1][1] *= max(1 - rho, 1e-6)
    if (p == null) return m
    val s = DoubleArray(3)
    for (i in 0..10) for (j in 0..10) s[signoDe(i, j)] += m[i][j]
    for (i in 0..10) for (j in 0..10) m[i][j] *= p[signoDe(i, j)] / s[signoDe(i, j)]
    return m
}

internal fun JsonArray.dobles() = DoubleArray(size) { get(it).jsonPrimitive.doubleOrNull ?: Double.NaN }
internal fun JsonObject.vector(k: String) = getValue(k).jsonArray.dobles()
internal fun JsonObject.d(k: String) = getValue(k).jsonPrimitive.doubleOrNull ?: Double.NaN
internal fun JsonObject.i(k: String) = getValue(k).jsonPrimitive.int
internal fun JsonObject.s(k: String) = getValue(k).jsonPrimitive.content
internal fun JsonArray.d(k: Int) = get(k).jsonPrimitive.doubleOrNull ?: Double.NaN
internal fun JsonArray.i(k: Int) = get(k).jsonPrimitive.int
internal fun JsonArray.s(k: Int) = get(k).jsonPrimitive.content
