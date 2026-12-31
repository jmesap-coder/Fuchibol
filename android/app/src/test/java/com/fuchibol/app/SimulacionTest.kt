package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SimulacionTest {
    companion object { val e by lazy { Estado.construir(::leerDato, Bajados()) }; val t by lazy { Torneador(e) } }

    /** Todo torneo que se ofrece se puede jugar hasta el final, y sus cuentas cuadran. */
    @Test fun todosTerminan() {
        val r = Random(5); val t0 = System.nanoTime()
        println("SIM lista ${t.lista.size} en ${(System.nanoTime() - t0) / 1000000} ms")
        for (x in t.lista) for (hoy in listOfNotNull(true.takeIf { x.hoy }, false.takeIf { x.cero })) {
            val f = t.formato(x.codigo, hoy, listOf("COL|Millonarios", "ENG|Arsenal", "BRA|Flamengo RJ", "ESP|Real Madrid"), r) ?: error("${x.codigo} $hoy")
            var s = Simulacion(f); val pasos = ArrayList<String>(); while (s.campeon == null) { pasos += s.turno; s = s.avanzar(r) }
            println("SIM ${x.codigo} ${if (hoy) "hoy" else "cero"} ${f.nombre}: ${pasos.size} pasos ${pasos.first()} .. ${pasos.takeLast(5)} campeon ${e.nombre(s.campeon!!)}")
            for (et in s.tablas) { val fs = et.tablas(f.orden); for (g in fs) { assertEquals("${x.codigo}", g.first().pj, g.maxOf { it.pj }); if (!hoy || x.codigo in setOf("E0", "SP1")) assertEquals("${x.codigo} $hoy", 1, g.map { it.pj }.toSet().size.let { if (it == 2 && g.size % 2 == 1) 1 else it }) }; for (fe in et.fechas) assertEquals(fe.size * 2, fe.flatMap { listOf(it.local, it.visita) }.toSet().size); assertEquals(0, fs.flatten().sumOf { it.dif }) }
            for ((a, b) in s.rondas.zipWithNext()) assertTrue(b.llaves.flatMap { listOfNotNull(it.a, it.b) }.containsAll(a.llaves.map { it.pasa!! }))
            for (y in s.rondas) assertEquals(y.llaves.flatMap { listOfNotNull(it.a, it.b) }.toSet().size, y.llaves.sumOf { if (it.b == null) 1L else 2L }.toInt())
        }
    }

    @Test fun laLigaSeJuegaEntera() {
        val s = Simulacion(t.formato("E0", true)!!).terminar(Random(1)); val g = s.tablas.single().tablas(s.formato.orden).single(); assertEquals(20, g.size); assertTrue(g.all { it.pj == 38 }); assertEquals(s.campeon, g.first().clave)
        val c = Simulacion(t.formato("COL", false, r = Random(2))!!).terminar(Random(2)); assertEquals(2, c.tablas.size); assertTrue(c.tablas[1].tablas(c.formato.orden).flatten().all { it.pj == 6 }); assertEquals(2, c.rondas.single().llaves.single().partidos.size)
        println("SIM equipos " + e.ligas.values.filter { it.ultima != null }.map { l -> "${l.codigo}:${e.plantel(l.codigo).size}/${tabla(e, l.codigo).filas.size}" })
        val m = Simulacion(t.formato(MUNDIAL, false, r = Random(3))!!).terminar(Random(3)); assertEquals(listOf(16, 8, 4, 2, 1), m.rondas.map { it.llaves.size })
        val u = Simulacion(t.formato("UCL", false)!!).terminar(Random(4)); assertEquals(listOf(8, 8, 4, 2, 1), u.rondas.map { it.llaves.size }); assertTrue(u.tablas.single().tablas(u.formato.orden).single().all { it.pj == 8 })
        assertEquals(24, u.rondas.take(2).flatMap { r -> r.llaves.flatMap { listOf(it.a, it.b) } }.toSet().size)
    }

    @Test fun elMarcadorDeLaPersonaManda() {
        var s = Simulacion(t.formato("E0", true)!!); val c = s.tablas.last().let { it.fechas[it.porJugar][0] }
        s = s.fijar(c, 9, 0); val i = s.tablas.last().porJugar; assertEquals(Origen.TUYO, s.tablas.last().fechas[i][0].origen)
        val q = s.avanzar(Random(1)); assertEquals(9 to 0, q.tablas.last().fechas[i][0].let { it.gl to it.gv }); assertTrue(q.tablas.last().fechas[i].all { it.jugado })
        assertNull(s.fijar(s.tablas.last().fechas[i][0], null, null).tablas.last().fechas[i][0].gl)
        // con un 9-0 en la final propia, gana siempre
        val p = Simulacion(t.formato(PROPIO, false, listOf("COL|Junior", "ESP|Real Madrid"))!!).let { it.fijar(it.rondas[0].llaves[0].partidos[0], 1, 0) }; repeat(20) { assertEquals("COL|Junior", p.terminar(Random(it)).campeon) }
    }

    /** Repetir la simulación da lo mismo que el cálculo que ya muestra la app. */
    @Test fun favoritosCoincidenConLaProyeccion() {
        val t0 = System.nanoTime(); val f = Simulacion(t.formato("E0", true)!!).favoritos(3000).toMap(); println("SIM 3000 ligas en ${(System.nanoTime() - t0) / 1000000} ms")
        for (p in proyectar(e, "E0", tabla(e, "E0"))) assertEquals(p.clave, p.campeon, f[p.clave] ?: 0.0, .04)
        val u = Simulacion(t.formato("UCL", true)!!).favoritos(3000).toMap()
        for (c in chances(e, campana(e, "UCL", edicionActual(e, "UCL", java.time.LocalDate.now().toEpochDay().toInt())!!))) assertEquals(c.clave, c.campeon, u[c.clave] ?: 0.0, .05)
    }

    /** Las horas confirmadas de la fuente llegan al calendario sin repetir partidos; las provisionales se ignoran. */
    @Test fun horas() {
        val dir = java.io.File(System.getenv("FUCHIBOL_HORAS") ?: return)
        val h = dir.listFiles()!!.map { it.nameWithoutExtension to Lector.resumirHoras(it.readText()) }; val b = Estado.construir(::leerDato, Bajados(horas = h))
        println("HORAS KB=${h.sumOf { it.second.length } / 1000}")
        fun sin(x: Estado, d: String) = x.partidos.filter { it.div == d && !it.jugado && it.dia in 20819..20839 }.let { l -> "${l.count { it.inicio != null }}/${l.size}" }
        for ((d, t) in h.sortedBy { it.first }) println("HORAS $d lineas=${t.lines().count { it.isNotEmpty() }} antes ${sin(e, d)} ahora ${sin(b, d)}")
        val p = b.partidos.single { it.div == "SP1" && it.local == "ESP|Real Madrid" && it.visita == "ESP|Getafe" }; assertEquals("10:15", p.hora(java.time.ZoneId.of("America/Bogota")))
        for (d in listOf("E0", "SP1", "I1", "D1", "F1")) { val x = tabla(b, d); assertTrue(d, x.completa); assertEquals(tabla(e, d).pendientes.size, x.pendientes.size) }
        val dup = b.partidos.filter { !it.jugado && it.copa == null }.groupBy { Triple(it.div, it.local, it.visita) }.filter { g -> g.value.zipWithNext().any { (x, y) -> y.dia - x.dia < 10 } }; assertTrue("$dup", dup.isEmpty())
        val mismoDia = b.partidos.filter { !it.jugado && it.copa == null }.flatMap { listOf(it.local to it.dia, it.visita to it.dia) }.groupingBy { it }.eachCount().filter { it.value > 1 }; assertTrue("$mismoDia", mismoDia.isEmpty())
    }
}
