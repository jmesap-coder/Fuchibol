package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class CopasTest {
    private fun recurso(n: String) = javaClass.getResource("/copas/$n")!!.readText()
    private val e by lazy { Estado.construir(::leerDato, Bajados()) }

    @Test fun mismoResultadoQuePython() {
        val m = MotorCopas(Json.parseToJsonElement(leerDato("copas.json")).jsonObject, MotorClubes(Json.parseToJsonElement(leerDato("clubes.json")).jsonObject), Json.parseToJsonElement(leerDato("nacionales.json")).jsonObject)
        val nac = Json.parseToJsonElement(recurso("nacionales.json")).jsonArray.map { it.jsonArray }
        for (r in nac) { val p = m.predecir(r[0].jsonPrimitive.content, r[1].jsonPrimitive.content, r[2].jsonPrimitive.content, r[3].jsonPrimitive.int == 1).p; for (k in 0..2) assertEquals("${r[1]} ${r[2]}", r[4 + k].jsonPrimitive.double, p[k], 2e-4) }
        assertTrue(nac.size > 100)
        val ref = Json.parseToJsonElement(recurso("ref.json")).jsonArray.map { it.jsonArray }
        for (r in ref) { val p = m.predecir(r[0].jsonPrimitive.content, r[1].jsonPrimitive.content, r[2].jsonPrimitive.content, false).p; for (k in 0..2) assertEquals("${r[1]} ${r[2]}", r[3 + k].jsonPrimitive.double, p[k], 2e-4) }
        assertTrue(ref.size > 100)
    }

    /** La altura solo cuenta en las copas de la Conmebol, en casa del que juega alto y para quien no está acostumbrado. */
    @Test fun altura() {
        val bolivar = "x2681|Bolívar"; val strongest = "x2687|The Strongest"; val fla = "BRA|Flamengo RJ"; val c = e.copas
        assertEquals(2.14, c.sube("SA", bolivar, fla, false), 1e-9); assertEquals(0.0, c.sube("SA", bolivar, strongest, false), 1e-9); assertEquals(0.0, c.sube("SA", fla, bolivar, false), 1e-9)
        assertEquals(0.0, c.sube("SA", bolivar, fla, true), 1e-9); assertEquals(0.0, c.sube("FI", bolivar, fla, false), 1e-9)
        val cruce = Cruce(bolivar, fla, "LIB"); assertTrue(factores(e, cruce, predecir(e, cruce)).any { it.titulo == "Altura" && "3.640 metros" in it.texto })
        val otro = Cruce(fla, bolivar, "LIB"); assertTrue(factores(e, otro, predecir(e, otro)).none { it.titulo == "Altura" })
    }

    /** Lo que lee el teléfono debe coincidir con lo que leyó el ajuste: goles a los 90, alargue, penales, grupo y edición. */
    private fun comparar(texto: String, cod: String, semilla: Map<String, Partido>): Int {
        val ids = Estado.equivalencias(::leerDato); var n = 0
        for (p in Lector({ "" }, { emptyList() }, emptyMap()).copa(Lector.resumirCopa(texto), cod, ids)) {
            val s = semilla[p.copa!!.id] ?: continue; if (s.div != cod && cod != "") continue; n++; val q = s.copa!!; val c = p.copa
            assertEquals(c.id, listOf(s.local, s.visita, s.gl, s.gv, s.inicio, q.edicion, q.etapa, q.alargue, q.penales), listOf(p.local, p.visita, p.gl, p.gv, p.inicio, c.edicion, c.etapa, c.alargue, c.penales))
            if (c.grupo.startsWith("Group") || q.grupo.startsWith("Group")) assertEquals(q.grupo, c.grupo)
        }
        return n
    }
    private val semilla by lazy { Lector({ "" }, { emptyList() }, emptyMap()).run { copasSemilla(leerDato("copas.tsv")) + copasSemilla(leerDato("nacionales.tsv")) }.associate { it.first.copa!!.id to it.first } }

    @Test fun alargueYPenales() { assertEquals(11, comparar(recurso("muestra.json"), "", semilla)) }

    @Test fun todosLosArchivos() {
        val dir = File("/tmp/espn/cop"); assumeTrue(dir.exists()); var n = 0
        for ((slug, cod) in Fuentes.COPAS) for (a in 2023..2027) File(dir, "${slug}_$a.json").takeIf { it.exists() }?.let { n += comparar(it.readText(), cod, semilla) }
        val nac = File("/tmp/espn/nac2"); for ((slug, cod) in Fuentes.NACIONALES + Fuentes.SUPERCOPAS) for (a in 2024..2027) File(nac, "${slug}_$a.json").takeIf { it.exists() }?.let { n += comparar(it.readText(), cod, semilla) }
        println("COPAS comparados $n de ${semilla.size}"); assertTrue(n > semilla.size * .98)
    }

    @Test fun faseDeLiga() {
        val c = campana(e, "UCL", 2026); val g = c.grupos.single(); assertEquals(36, g.filas.size); assertEquals(144, g.filas.sumOf { it.pj } / 2 + g.pendientes.size)
        val t0 = System.nanoTime(); val l = chances(e, c); println("COPAS chances ${(System.nanoTime() - t0) / 1000000} ms " + l.sortedByDescending { it.campeon }.take(8).map { "${e.nombre(it.clave)} ${pct(it.campeon)} ${pct(it.directo)} ${pct(it.sigue)}" })
        assertEquals(1.0, l.sumOf { it.campeon }, 1e-6); assertEquals(8.0, l.sumOf { it.directo }, 1e-6); assertEquals(24.0, l.sumOf { it.sigue }, 1e-6)
        for (x in l) assertTrue(x.sigue >= x.directo)
    }

    @Test fun gruposYLlaves() {
        val c = campana(e, "LIB", 2026); assertEquals(8, c.grupos.size); assertTrue(c.grupos.all { it.filas.size == 4 && it.filas.all { f -> f.pj == 6 } }); assertEquals("Grupo A", c.grupos[0].nombre)
        // desempate entre sí: Independiente del Valle queda por encima de Rosario Central
        assertTrue(c.grupos[7].filas[0].clave.endsWith("Independiente del Valle"))
        for (r in c.rondas) println("COPAS LIB ${r.nombre}: " + r.llaves.joinToString { "${e.nombre(it.a)} ${it.golesA}-${it.golesB} ${e.nombre(it.b)} pasa ${it.pasa?.let(e::nombre)}" })
        // quien pasa una ronda aparece en la siguiente
        val orden = listOf("round-of-16", "quarterfinals", "semifinals", "final").map { k -> c.rondas.single { it.etapa == k } }
        for ((a, b) in orden.zipWithNext()) assertEquals(a.llaves.map { it.pasa }.toSet(), b.llaves.flatMap { listOf(it.a, it.b) }.toSet())
        val n = campana(e, "LIB", 2027).rondas.flatMap { it.llaves }; println("COPAS LIB 2027 " + n.joinToString { "${e.nombre(it.a)} ${pct(it.probA)} ${e.nombre(it.b)}" }); assertTrue(n.all { it.probA in 0.02..0.98 })
        var abiertas = 0
        for (k in e.torneos.keys) for (a in ediciones(e, k)) for (r in campana(e, k, a).rondas) for (l in r.llaves) if (l.pasa == null && l.partidos.all { it.jugado }) { abiertas++; println("COPAS sin definir $k $a ${r.etapa} ${l.a} ${l.b} ${l.golesA}-${l.golesB}") }
        assertEquals(0, abiertas)
        println("COPAS etapas " + e.partidos.mapNotNull { it.copa?.etapa }.distinct().associateWith(::nombreEtapa)); println("COPAS grupos " + e.torneos.keys.flatMap { k -> ediciones(e, k).take(1).flatMap { a -> campana(e, k, a).grupos.map { "$k ${it.nombre} ${it.filas.size}" } } })
    }

    @Test fun copasNacionales() {
        for (t in e.torneos.values.filter { it.nacional && !it.supercopa }) {
            assertTrue(t.codigo, t.codigo in Estado.ORDEN); val eds = ediciones(e, t.codigo); val c = campana(e, t.codigo, eds.first { a -> e.partidos.any { it.div == t.codigo && it.copa!!.edicion == a && it.jugado } })
            println("NAC ${t.nombre} ${nombreEdicion(t.codigo, c.edicion)} de $eds grupos=${c.grupos.map { it.nombre + it.filas.size }} " + c.rondas.joinToString { "${it.nombre}:${it.llaves.size}/${it.llaves.count { l -> l.pasa == null }}" })
            for (a in eds) { val r = campana(e, t.codigo, a).rondas; for (k in listOf("round-of-16" to 8, "quarterfinals" to 4, "semifinals" to 2, "final" to 1)) r.firstOrNull { it.etapa == k.first && it.llaves.all { l -> l.pasa != null } }?.let { assertEquals("${t.codigo} $a ${k.first}", k.second, it.llaves.size) }
                // quien pasa una ronda aparece en la siguiente
                for ((x, y) in listOf("quarterfinals" to "semifinals", "semifinals" to "final")) { val p = r.firstOrNull { it.etapa == x }; val q = r.firstOrNull { it.etapa == y || (y == "final" && it.etapa == "finals") }; if (p != null && q != null && q.llaves.all { it.pasa != null }) assertEquals("${t.codigo} $a", p.llaves.map { it.pasa }.toSet(), q.llaves.flatMap { listOf(it.a, it.b) }.toSet()) } }
        }
        println("NAC etapas " + e.partidos.filter { e.torneos[it.div]?.nacional == true }.map { it.copa!!.etapa }.distinct().associateWith(::nombreEtapa))
        fun ver(a: String, b: String) = predecir(e, Cruce(a, b, Torneo.AMISTOSO)).also { println("NAC $a - $b ${pct3(it.p)} ${it.marcador.local}-${it.marcador.visita}") }
        assertTrue(ver("ENG|Arsenal", "ENG|Barrow").p[0] > .8); assertTrue(ver("ENG|Arsenal", "ENG|Leeds").p[0] in .3..0.8); ver("COL|Millonarios", "COL|Real Cartagena"); ver("ESP|Alcorcon", "ESP|Real Madrid")
        for (p in e.partidos.filter { !it.jugado && e.torneos[it.div]?.nacional == true }.take(60)) { val r = e.predecir(p); println("NAC ${p.div} ${e.nombre(p.local)} - ${e.nombre(p.visita)} ${pct3(r.p)}") }
        println("NAC aficionado en escala internacional " + e.soloCopas.map { it to e.copas.indice(it) }.sortedByDescending { it.second }.let { it.take(12) + it.takeLast(4) }.map { "${e.nombre(it.first)} ${it.second.toInt()}" })
    }

    @Test fun clubesDeDistintasLigas() {
        val r = predecir(e, Cruce("ESP|Real Madrid", "COL|Millonarios", Torneo.AMISTOSO)); println("COPAS RMA-MIL ${r.p.toList()} ${r.golesLocal} ${r.golesVisita}")
        assertEquals(1.0, r.p.sum(), 1e-9); assertTrue(r.p[0] > .7)
        val n = predecir(e, Cruce("ENG|Arsenal", "BRA|Flamengo RJ", Torneo.AMISTOSO, sede = 0)); val s = predecir(e, Cruce("BRA|Flamengo RJ", "ENG|Arsenal", Torneo.AMISTOSO, sede = 0)); assertEquals(n.p[0], s.p[2], 1e-9)
        println("COPAS fuerza " + (e.motor.clubes.keys + e.soloCopas).sortedByDescending { e.copas.fuerza(it) }.take(25).map { "${e.nombre(it)} ${e.copas.indice(it).toInt()}" })
    }

    @Test fun reclasificacionColombiana() { val (a, f) = reclasificacion(e)!!; println("COPAS reclasificación $a " + f.take(8).map { "${e.nombre(it.clave)} ${it.pts} (${it.pj})" }) }

    /** Los puestos no se pisan y caben en la liga. */
    @Test fun puestos() {
        val bajado = System.getenv("FUCHIBOL_BAJADO"); val x = if (bajado == null) e else Estado.construir(::leerDato, Fuentes(File(bajado)).leer())
        for ((d, l) in x.ligas) { val p = Puestos.liga(d); assertNotNull(d, p); var u = 0; for (t in p!!.tramos) { assertTrue(d, t.desde > u && t.hasta >= t.desde); u = t.hasta }
            val n = if (l.ultima == null) 0 else tabla(x, d).filas.size; val t = tabla(x, d); println("COPAS puestos $d equipos=$n ultimo=$u regular=${t.soloRegular} pj=${t.filas.map { it.pj }.distinct()} " + t.filas.take(8).map { "${it.clave.drop(4)} ${it.pts}" }); if ((bajado != null || (l.ultima ?: 0) > 20600) && d != "ARG" && d != "USA" && n > 0 && p.tramos.last().zona == Zona.BAJA) assertEquals(d, n, u) }
    }
}
