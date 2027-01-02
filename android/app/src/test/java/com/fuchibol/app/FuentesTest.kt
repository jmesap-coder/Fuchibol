package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Lo que pasa cuando el teléfono baja resultados nuevos. */
class FuentesTest {
    private val e0 = """Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,FTR,HTHG,HTAG,HTR,Referee,HS,AS,HST,AST,B365H,B365D,B365A
E0,15/08/2026,20:00,Arsenal,Coventry,3,0,H,2,0,H,M Oliver,10,4,6,1,1.2,7,15
E0,10/10/2026,12:30,Arsenal,Leeds,2,2,D,1,0,H,"Taylor, A",14,9,5,4,1.44,4.5,7
E0,12/11/2026,19:30,Hull,Everton,1,0,H,0,0,D,A Taylor,9,8,3,2,,,
E0,mala,fila
E0,30/12/2026,19:30,Fulham,Arsenal,,,,,,,,,,,,5,4,1.6
"""
    private val extra = """Country,League,Season,Date,Time,Home,Away,HG,AG,Res,PSCH,PSCD,PSCA,AvgCH,AvgCD,AvgCA
Mexico,Liga MX,2025/2026,10/01/2026,02:00,Club America,Cruz Azul,2,1,H,1.9,3.5,4,1.88,3.4,3.9
Mexico,Liga MX,2023/2024,10/01/2024,02:00,Club America,Cruz Azul,0,1,A,1.9,3.5,4,1.88,3.4,3.9
"""

    @Test fun incorporaResultadosDeFootballData() {
        fun leerDato(n: String) = sinRecientes(n)
        val a = Estado.construir(::leerDato, Bajados()); val b = Estado.construir(::leerDato, Bajados(listOf(e0, "\uFEFF$extra", "<basura>", "")))
        fun buscar(e: Estado, l: String, v: String) = e.partidos.filter { it.div == "E0" && it.local == "ENG|$l" && it.visita == "ENG|$v" }
        assertNull(buscar(a, "Arsenal", "Leeds").single().gl)
        val p = buscar(b, "Arsenal", "Leeds").single(); assertEquals(2 to 2, p.gl to p.gv); assertEquals(5, p.tirosL)
        // un partido reprogramado no queda duplicado con la fecha vieja del calendario
        val q = buscar(b, "Hull", "Everton").single(); assertEquals(LocalDate.of(2026, 11, 12).toEpochDay().toInt(), q.dia)
        assertFalse(buscar(b, "Fulham", "Arsenal").single().jugado)
        // Arsenal 2-2 siendo favorito: baja; el partido de agosto ya estaba en el modelo y no se cuenta dos veces
        assertTrue(b.motor.clubes.getValue("ENG|Arsenal").elo < a.motor.clubes.getValue("ENG|Arsenal").elo)
        assertEquals(a.registros.size + 3, b.registros.size)
        assertEquals(LocalDate.of(2026, 1, 10).toEpochDay().toInt(), b.ligas.getValue("MEX").ultima)
        assertEquals(6, tabla(b, "E0").filas.first { it.clave == "ENG|Arsenal" }.pj)
        assertTrue(tabla(b, "E0").completa)
    }

    /** El final visto en vivo cierra el partido, y cuando llega la fuente de siempre no se cuenta otra vez. */
    @Test fun finalesEnVivo() {
        fun leerDato(n: String) = com.fuchibol.app.leerDato(n).let { t -> if (n == "semilla/resultados.csv") t.lines().filter { "30/12/2026" !in it }.joinToString("\n") else t }
        fun x(id: String, liga: String, inicio: String, l: String, v: String, gl: Int, gv: Int, detalle: String = "STATUS_FULL_TIME") = com.fuchibol.app.vivo.EnVivo(id, liga, java.time.Instant.parse(inicio).epochSecond, "post", detalle, "90'", com.fuchibol.app.vivo.Bando(l, "", gl, null), com.fuchibol.app.vivo.Bando(v, "", gv, null), emptyList())
        val ids = Estado.equivalencias(::leerDato).entries.associate { it.value to it.key }; fun id(k: String) = ids.getValue("ENG|$k")
        val l = listOf(x("1", "700", "2026-12-30T20:15:00Z", id("Fulham"), id("Arsenal"), 1, 2), x("2", "700", "2026-12-30T19:30:00Z", id("Man United"), id("Sunderland"), 2, 0), x("3", "19834", "2026-12-30T19:30:00Z", "1", "2", 2, 0))
        val dir = java.nio.file.Files.createTempDirectory("fin").toFile(); val f = java.io.File(dir, Finales.ARCHIVO); val g = Finales(f)
        assertTrue(g.anotar(l) { it.liga == "700" }); assertFalse(g.anotar(l) { it.liga == "700" }); assertFalse(Finales(f).anotar(l) { it.liga == "700" })
        val a = Estado.construir(::leerDato, Bajados()); val b = Estado.construir(::leerDato, Bajados(finales = f.readText()))
        val fulham = a.partidos.single { it.local == "ENG|Fulham" && it.visita == "ENG|Arsenal" && it.div == "E0" }; assertFalse(fulham.jugado)
        val p = b.buscar(a.clave(fulham))!!; assertEquals(1 to 2, p.gl to p.gv); assertEquals(a.registros.size + 2, b.registros.size); assertEquals(1, puntos(0, 2, p)); assertEquals(1, puntos(0, 1, p))
        val fd = "Div,Date,Time,HomeTeam,AwayTeam,FTHG,FTAG,HST,AST\nE0,30/12/2026,20:15,Fulham,Arsenal,1,2,3,6\n"; val c = Estado.construir(::leerDato, Bajados(listOf(fd), finales = f.readText()))
        assertEquals(b.registros.size, c.registros.size); assertEquals(b.partidos.size, c.partidos.size); assertEquals(3, c.buscar(a.clave(fulham))!!.tirosL)
        val t = java.time.Instant.parse("2026-12-31T02:13:00Z").epochSecond
        assertTrue(LocalDate.of(2026, 12, 30) in Finales.diasPendientes(a.partidos, t) { it.div == "E0" }); assertFalse(LocalDate.of(2026, 12, 30) in Finales.diasPendientes(listOf(p), t) { true })
    }

    @Test fun ligasConVariasVueltas() {
        fun leerDato(n: String) = sinRecientes(n)
        val csv = "Country,League,Season,Date,Time,Home,Away,HG,AG\nIreland,Premier Division,2026,01/03/2026,19:45,Galway,Bohemians,1,0\nIreland,Premier Division,2026,01/08/2026,19:45,Galway,Bohemians,0,2\n" +
            "Mexico,Liga MX,2026/2027,01/08/2026,02:00,Tigres UANL,Cruz Azul,2,1\n"
        val e = Estado.construir(::leerDato, Bajados(listOf(csv, csv)))
        val p = e.partidos.filter { it.div == "IRL" }; assertEquals(listOf(1, 0), p.map { it.gl }); assertEquals(2, p.map { e.clave(it) }.toSet().size)
        assertTrue(e.partidos.any { it.local == "MEX|U.A.N.L.- Tigres" && it.gl == 2 }); assertFalse("MEX|Tigres UANL" in e.motor.clubes)
    }

    @Test fun incorporaSelecciones() {
        val csv = "date,home_team,away_team,home_score,away_score,tournament,city,country,neutral\n2026-11-17,Iraq,Iran,1,1,Friendly,Basra,Iraq,FALSE\n2027-03-25,Colombia,Brazil,2,1,Friendly,\"Bogotá, D.C.\",Colombia,FALSE\n2027-03-29,Colombia,Peru,NA,NA,Friendly,Lima,Peru,FALSE\n"
        val a = Estado.construir(::leerDato, Bajados()); val b = Estado.construir(::leerDato, Bajados(selecciones = csv))
        assertTrue(b.selecciones.equipos.getValue("Colombia").elo > a.selecciones.equipos.getValue("Colombia").elo)
        assertEquals(a.jugadosSel.size + 1, b.jugadosSel.size)
        assertEquals(a.selecciones.equipos.getValue("Iran").elo, b.selecciones.equipos.getValue("Iran").elo, 0.0)
    }

    @Test fun proyeccionCuadra() {
        val e = Estado.construir(::leerDato, Bajados()); val t = tabla(e, "E0"); val ini = System.nanoTime(); val p = proyectar(e, "E0", t); println("proyección: ${(System.nanoTime() - ini) / 1000000} ms")
        assertEquals(20, p.size); assertEquals(1.0, p.sumOf { it.campeon }, 1e-9); assertEquals(4.0, p.sumOf { it.arriba }, 1e-9); assertEquals(3.0, p.sumOf { it.descenso }, 1e-9)
        for (d in Fuentes.EUROPA.values + "BRA") { val x = tabla(e, d); println("$d ${x.filas.size} equipos, faltan ${x.pendientes.size}, completa=${x.completa}") }
        val r = e.registros; println("examen: ${r.size}, ${r.count { it.acierto } * 100.0 / r.size}%")
        for ((d, l) in Fuentes.DATAHUB) { val n = e.partidos.count { it.div == l && it.jugado }; println("$d jugados=$n plantel=${e.plantel(l).size} hasta ${e.ligas.getValue(l).ultima?.let(::fechaLarga)}") }
    }

    @Test fun puntosYGuardado() {
        val r = Partido("E0", 1, null, "a", "b", 2, 1); assertEquals(listOf(3, 1, 0), listOf(puntos(2, 1, r), puntos(1, 0, r), puntos(1, 1, r)))
        val p = Pronostico("k|\"x", "E0", "a", "b", 5, 1, 2, 3, 4); val q = deTexto(aTexto(listOf(p))).single(); assertEquals(p.clave, q.clave); assertEquals(4, q.mv); assertTrue(deTexto("roto").isEmpty())
        assertEquals(100, pct3(doubleArrayOf(1 / 3.0, 1 / 3.0, 1 / 3.0)).sum())
    }

    /** La app trae los resultados recientes; si faltan muchos, el pronóstico lo avisa. */
    @Test fun resultadosAtrasados() {
        val h = LocalDate.of(2026, 12, 31); val a = Estado.construir(::leerDato, Bajados()); val b = Estado.construir(::sinRecientes, Bajados()); val d = h.toEpochDay().toInt()
        assertTrue("${a.atrasadas(d)}", "E0" !in a.atrasadas(d)); assertTrue("E0" in b.atrasadas(d))
        val p = b.partidos.first { !it.jugado && it.div == "E0" && it.dia > d }; assertNotNull(aviso(b, p.cruce(b), b.predecir(p), h)); assertNull(aviso(a, p.cruce(a), a.predecir(p), h))
    }

    /** Sin football-data.co.uk, los marcadores de ESPN deben traer lo mismo: goles y tiros al arco. */
    @Test fun resultadosDeEspn() {
        val r = Lector.resumirLiga(javaClass.getResource("/liga_E0.json")!!.readText())
        val e = Estado.construir(::sinRecientes, Bajados(ligas = listOf("E0" to r)))
        val fijo = Estado.construir(::leerDato, Bajados()).partidos.associateBy { Triple(it.local, it.visita, it.dia) }
        val l = e.partidos.filter { it.div == "E0" && it.jugado && it.dia >= LocalDate.of(2026, 12, 19).toEpochDay() }
        assertEquals(3, l.size)
        for (p in l) { val q = fijo.getValue(Triple(p.local, p.visita, p.dia)); assertEquals(listOf(q.gl, q.gv, q.tirosL, q.tirosV, q.remates, q.corners), listOf(p.gl, p.gv, p.tirosL, p.tirosV, p.remates, p.corners)); assertNotNull(p.remates) }
        // donde la fuente deja los tiros en cero, no se cuentan
        assertTrue(Lector.resumirLiga(javaClass.getResource("/liga_E0.json")!!.readText().replace(Regex("(\"name\":\"shotsOnTarget\"[^}]*\"displayValue\":\")\\d+"), "$10")).lines().all { it.split("\t").let { c -> c[5].isEmpty() && c[6].isEmpty() && c[7].isNotEmpty() } })
    }
}
