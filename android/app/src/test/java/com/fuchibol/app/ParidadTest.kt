package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.motor.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.ln

fun leerDato(n: String) = File("src/main/assets/datos/$n").readText()
/** Los datos de la app sin los resultados recientes: la referencia para probar cómo se incorporan los que se bajan. */
fun sinRecientes(n: String) = if (n == "semilla/resultados.csv") "Date,HomeTeam,AwayTeam\n" else leerDato(n)

/** El teléfono debe dar exactamente lo mismo que los modelos de Python. */
class ParidadTest {
    private fun par(n: String) = Json.parseToJsonElement(File("src/test/resources/paridad/$n.json").readText()).jsonObject
    private fun JsonArray.d(k: Int) = get(k).jsonPrimitive.double
    private fun JsonArray.i(k: Int) = get(k).jsonPrimitive.int
    private fun JsonArray.s(k: Int) = get(k).jsonPrimitive.content

    private fun clubes(m: MotorClubes, casos: JsonArray): Double {
        var peor = 0.0
        for (c in casos.map { it.jsonArray }) {
            val r = m.predecir(c.i(3), c.s(0), c.s(1), c.s(2))
            val suyo = doubleArrayOf(*r.p, r.golesLocal, r.golesVisita, r.eloLocal, r.eloVisita)
            suyo.forEachIndexed { k, v -> val e = abs(v - c.d(4 + k)); if (e > 1e-6) fail("$c\n${suyo.toList()}"); peor = maxOf(peor, e) }
            assertEquals(1.0, r.matriz.sumOf { it.sum() }, 1e-9)
        }
        return peor
    }

    @Test fun clubesRecienCargado() {
        val m = MotorClubes(Json.parseToJsonElement(leerDato("clubes.json")).jsonObject); val c = par("clubes").getValue("base").jsonArray
        println("clubes base: ${c.size} casos, error máximo ${clubes(m, c)}")
    }

    @Test fun clubesTrasResultadosNuevos() {
        val t = System.nanoTime(); val e = Estado.construir({ n ->
            if (n == "semilla/resultados.csv") sinRecientes(n)
            // la referencia de Python se sacó cuando la liga colombiana llegaba hasta mayo de 2025
            else if (n == "semilla/historico.tsv") leerDato(n).lineSequence().filter { it.isNotEmpty() && (!it.startsWith("COL") || it.split('\t')[1] <= "2025-05-04") }.joinToString("\n")
            else leerDato(n)
        }, Bajados()); println("construir: ${(System.nanoTime() - t) / 1000000} ms")
        val c = par("clubes").getValue("luego").jsonArray
        println("clubes al día: ${c.size} casos, error máximo ${clubes(e.motor, c)}")
        val r = e.registros
        println("examen: ${r.size} partidos, acierto ${r.count { it.acierto } * 100.0 / r.size}, log-loss ${r.map { -ln(it.p[signoDe(it.partido.gl!!, it.partido.gv!!)]) }.average()}")
        for (d in Fuentes.EUROPA.values) {
            val n = e.partidos.filter { it.div == d && it.jugado }.size; val h = e.jugadosClubes.count { it.comp == d && it.dia >= 20635 }
            println("$d calendario=$n historial=$h plantel=${e.plantel(d).size}")
        }
        println("COL ${e.plantel("COL")} BRA ${e.plantel("BRA").size} ARG ${e.plantel("ARG").size} MEX ${e.plantel("MEX").size}")
    }

    /** Con los resultados incluidos en la app: goles, tiros al arco, tiros totales y córners de más de veinte ligas. */
    @Test fun clubesConResultadosRecientes() {
        val c = Json.parseToJsonElement(File("src/test/resources/paridad/recientes.json").readText()).jsonArray
        println("clubes con recientes: ${c.size} casos, error máximo ${clubes(Estado.construir(::leerDato, Bajados()).motor, c)}")
    }

    @Test fun selecciones() {
        val m = MotorSelecciones(Json.parseToJsonElement(leerDato("selecciones.json")).jsonObject); val p = par("selecciones"); var peor = 0.0
        fun revisar(k: String, dia: Int) = p.getValue(k).jsonArray.map { it.jsonArray }.forEach { c ->
            val r = m.predecir(c.s(0), c.s(1), c.i(2), c.s(3), dia)
            val suyo = doubleArrayOf(*r.p, r.golesLocal, r.golesVisita, r.eloLocal, r.eloVisita, r.matriz[1][1])
            suyo.forEachIndexed { i, v -> val e = abs(v - c.d(4 + i)); if (e > 1e-6) fail("$c\n${suyo.toList()}"); peor = maxOf(peor, e) }
        }
        val dic = java.time.LocalDate.of(2026, 12, 15).toEpochDay().toInt()
        revisar("antes", dic)
        for (n in p.getValue("nuevos").jsonArray.map { it.jsonArray }) assertTrue(m.registrar(n.i(0), n.s(1), n.s(2), n.i(3), n.i(4), n.s(5), n.i(6)))
        revisar("luego", dic)
        println("selecciones: error máximo $peor")
    }
}
