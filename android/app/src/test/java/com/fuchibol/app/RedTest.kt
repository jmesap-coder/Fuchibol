package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Baja las fuentes reales y arma el estado con ellas. Solo corre con FUCHIBOL_RED=1, porque necesita internet. */
class RedTest {
    @Test fun fuentesReales() {
        assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        val hoy = LocalDate.now(); val dir = File(System.getProperty("java.io.tmpdir"), "fuchibol-red").apply { deleteRecursively() }
        val f = Fuentes(dir); val r = runBlocking { f.bajar(hoy) }
        val faltan = f.lista(hoy).filter { !File(dir, it.archivo).exists() }.map { it.url }
        println("RED salud=" + f.salud().map { (o, s) -> "$o ${s.total} ${s.fallas}" }); println("RED bien=${r.bien}/${r.total} faltan=$faltan MB=${dir.walk().sumOf { it.length() } / 1e6}")
        val r2 = runBlocking { f.bajar(hoy) }; println("RED segunda vez: cambios=${r2.cambios} bien=${r2.bien}/${r2.total}")
        val a = Estado.construir(::leerDato, Bajados()); val t = System.nanoTime(); val e = Estado.construir(::leerDato, f.leer())
        println("RED construir ${(System.nanoTime() - t) / 1000000} ms")
        for ((d, l) in e.ligas) {
            val nuevos = e.motor.clubes.filter { it.key !in a.motor.clubes && it.value.div == d }.keys
            println("RED $d hasta ${l.ultima?.let(LocalDate::ofEpochDay.let { g -> { x: Int -> g(x.toLong()) } })} antes ${a.ligas.getValue(d).ultima?.let { LocalDate.ofEpochDay(it.toLong()) }} plantel=${e.plantel(d).size} proximos=${e.partidos.count { !it.jugado && it.div == d && it.dia >= hoy.toEpochDay() }} nuevos=$nuevos")
        }
        for (d in listOf("SP1", "I1", "D1", "F1", "E0")) { val l = e.partidos.filter { !it.jugado && it.div == d && it.dia in hoy.toEpochDay()..hoy.toEpochDay() + 7 }; println("RED horas $d ${l.count { it.inicio != null }}/${l.size}") }
        // cada resultado de los archivos tiene que estar una sola vez en la app
        val crudos = f.leer().footballData.flatMap { t -> Lector({ a.ligas.getValue(it).pais }, { emptyList() }, emptyMap()).footballData(t) }.filter { it.jugado && it.dia > (a.ligas[it.div]?.cierre ?: 99999) }
        for ((d, l) in crudos.groupBy { it.div }) { val n = e.registros.count { it.partido.div == d }; if (n != l.size) println("RED cuenta $d archivo=${l.size} app=$n") }
        val dup = e.partidos.filter { it.jugado }.groupBy { Triple(it.dia, it.local, it.visita) }.filter { it.value.size > 1 }
        println("RED duplicados=${dup.size} registros=${e.registros.size} acierto=${e.registros.count { it.acierto } * 100.0 / e.registros.size}")
        for (d in Fuentes.EUROPA.values) tabla(e, d).let { println("RED tabla $d ${it.filas.size} faltan=${it.pendientes.size} completa=${it.completa}") }
        assertTrue(dup.isEmpty()); assertTrue(r.bien > r.total * 0.8)
        // se compara con el modelo solo: los resultados que trae la app pueden ser de hoy mismo
        val solo = Estado.construir(::sinRecientes, Bajados()); for (d in listOf("E1", "P1", "ARG", "BRA", "MEX")) assertTrue(d, e.ligas.getValue(d).ultima!! > solo.ligas.getValue(d).ultima!!)
        assertTrue("${f.salud().mapValues { it.value.fallas }}", f.salud().size == Sitio.entries.size && f.salud().values.none { it.cambio || it.recorte })
    }
}
