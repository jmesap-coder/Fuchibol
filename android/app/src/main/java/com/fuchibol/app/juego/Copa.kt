package com.fuchibol.app.juego

import com.fuchibol.app.motor.MotorSelecciones
import com.fuchibol.app.motor.Prediccion
import kotlin.random.Random

class Llave(val a: String, val b: String, val ga: Int? = null, val gb: Int? = null, val penales: Boolean = false, val pasa: String? = null)

/** Un torneo de eliminación directa en cancha neutral entre 16 selecciones. */
class Copa(val equipos: List<String>, val rondas: List<List<Llave>>) {
    val campeon: String? get() = rondas.last().singleOrNull()?.pasa
    val porJugar get() = rondas.last().any { it.pasa == null }

    companion object {
        val NOMBRES = listOf("Octavos", "Cuartos", "Semifinales", "Final")
        fun nueva(eq: List<String>) = Copa(eq, listOf(eq.chunked(2).map { Llave(it[0], it[1]) }))
        fun mejores(m: MotorSelecciones) = m.equipos.values.filter { it.fifa && m.ultima - it.ultimo < 500 }.sortedByDescending { it.elo }.take(16).map { it.clave }
    }

    fun jugarRonda(m: MotorSelecciones, r: Random = Random.Default): Copa {
        val hechas = rondas.last().map { l ->
            val (x, y) = Bombo(prediccion(m, l.a, l.b)).sacar(r); val pen = x == y
            Llave(l.a, l.b, x, y, pen, if (x > y || (pen && r.nextBoolean())) l.a else l.b)
        }
        val sig = if (hechas.size > 1) listOf(hechas.map { it.pasa!! }.chunked(2).map { Llave(it[0], it[1]) }) else emptyList()
        return Copa(equipos, rondas.dropLast(1) + listOf(hechas) + sig)
    }

    /** Probabilidad exacta de levantar la copa antes del primer partido (empate = penales a cara o cruz). */
    fun chances(m: MotorSelecciones): Map<String, Double> {
        val gana = HashMap<Pair<Int, Int>, Double>()
        fun p(i: Int, j: Int): Double = gana.getOrPut(i to j) {
            val x = prediccion(m, equipos[i], equipos[j]).p; val y = prediccion(m, equipos[j], equipos[i]).p
            (x[0] + x[1] / 2 + y[2] + y[1] / 2) / 2
        }
        var vivo = DoubleArray(equipos.size) { 1.0 }; var bloque = 1
        while (bloque < equipos.size) {
            val s = DoubleArray(equipos.size)
            for (i in equipos.indices) {
                val rival = (i / bloque) xor 1
                for (j in rival * bloque until (rival + 1) * bloque) s[i] += vivo[i] * vivo[j] * p(i, j)
            }
            vivo = s; bloque *= 2
        }
        return equipos.indices.associate { equipos[it] to vivo[it] }
    }

    private fun prediccion(m: MotorSelecciones, a: String, b: String): Prediccion = m.predecir(a, b, 0, "FIFA World Cup")
}
