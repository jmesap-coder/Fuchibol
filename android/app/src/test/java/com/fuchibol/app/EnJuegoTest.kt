package com.fuchibol.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.ui.*
import com.fuchibol.app.vivo.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.*
import java.time.format.DateTimeFormatter

private val estado by lazy { Estado.construir(::leerDato, Bajados()) }
private fun comienzo(p: Partido) = p.inicio ?: (p.dia * 86400L + 43200)
private fun van(p: Partido, a: Int, b: Int, minuto: String = "63'", est: String = "in") = "${p.local}>${p.visita}" to EnVivo(p.copa?.id ?: p.clave(0), "", comienzo(p), est, if (est == "post") "STATUS_FULL_TIME" else "STATUS_SECOND_HALF", minuto, Bando("1", "", a, null), Bando("2", "", b, null), emptyList())
private fun fecha(e: Estado, div: String, n: Int, sirve: (Partido) -> Boolean = { true }): List<Partido> { val l = e.partidos.filter { it.div == div && !it.jugado && !it.aplazado && sirve(it) }.sortedBy(::comienzo); return l.filter { it.dia <= l.first().dia + 2 }.take(n) }
private fun List<Fila>.datos() = map { listOf(it.clave, it.pj, it.g, it.e, it.p, it.gf, it.gc, it.pts) }

class EnJuegoDatosTest {
    private val e get() = estado
    private fun de(div: String, v: List<Pair<String, EnVivo>>, horas: Int = 1) = parciales(e, div, v.toMap(), v.first().second.inicio + horas * 3600)

    /** La tabla con parciales es exactamente la que queda si los partidos terminan así. */
    @Test fun comoSiTerminaran() {
        val ps = fecha(e, "E0", 3); val goles = listOf(2 to 1, 0 to 0, 1 to 4); val l = de("E0", ps.mapIndexed { i, p -> van(p, goles[i].first, goles[i].second) }); assertEquals(ps.size, l.size)
        val base = tabla(e, "E0"); val con = tabla(e, "E0", l); val f = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val filas = ps.mapIndexed { i, p -> "E0,${LocalDate.ofEpochDay(p.dia.toLong()).format(f)},15:00,${p.local.substringAfter('|')},${p.visita.substringAfter('|')},${goles[i].first},${goles[i].second}," }
        val fin = Estado.construir({ n -> leerDato(n).let { if (n == "semilla/resultados.csv") it.trimEnd() + "\n" + filas.joinToString("\n") + "\n" else it } }, Bajados())
        assertEquals(tabla(fin, "E0").filas.datos(), con.filas.datos()); assertEquals(base.pendientes.size - ps.size, con.pendientes.size); assertEquals(base.filas.sumOf { it.pj } + 2 * ps.size, con.filas.sumOf { it.pj })
        val m = movida(listOf(base.filas), listOf(con.filas), l); assertEquals(0, m.movio.values.sum()); assertEquals(2 * ps.size, m.parciales.size)
        val x = m.parciales.getValue(ps[2].visita); assertEquals("4-1", x.marcador(ps[2].visita)); assertEquals("1-4", x.marcador(ps[2].local)); assertEquals(ps[2].local, x.rival(ps[2].visita))
        assertEquals(tabla(e, "E0").filas.datos(), base.filas.datos())
    }

    @Test fun soloLosQueSeJuegan() {
        val p = fecha(e, "E0", 1).single()
        assertTrue(de("E0", listOf(van(p, 0, 0, "", "pre"))).isEmpty()); assertTrue("lectura vieja", de("E0", listOf(van(p, 1, 0)), 6).isEmpty()); assertTrue(de("SP1", listOf(van(p, 1, 0))).isEmpty())
        assertTrue(de("E0", listOf(van(p, 1, 0, "90'", "post")), 6).single().terminado)
        assertTrue(hayCerca(e, "E0", comienzo(p) + 3600)); assertFalse(hayCerca(e, "E0", LocalDate.of(2028, 7, 1).toEpochDay() * 86400))
    }

    @Test fun copas() {
        val ps = fecha(e, "UCL", 4) { deTabla(it) }; val ed = ps[0].copa!!.edicion; val l = de("UCL", ps.map { van(it, 3, 0) }); assertEquals(ps.size, l.size); val a = campana(e, "UCL", ed); val b = campana(e, "UCL", ed, l)
        assertEquals(a.grupos.sumOf { g -> g.filas.sumOf { it.pj } } + 2 * ps.size, b.grupos.sumOf { g -> g.filas.sumOf { it.pj } })
        for (p in ps) { val f = { c: EnCurso -> c.grupos.single().filas.single { it.clave == p.local } }; assertEquals(f(a).pts + 3, f(b).pts); assertEquals(f(a).gf + 3, f(b).gf) }
        // en todas las competiciones se puede armar, con el primer partido que viene en juego
        for (d in e.ligas.keys + e.torneos.keys) { val p = e.partidos.filter { it.div == d && !it.jugado }.minByOrNull(::comienzo) ?: continue; val x = de(d, listOf(van(p, 1, 0))).single()
            val filas = if (p.copa != null) campana(e, d, p.copa!!.edicion, listOf(x)).grupos.flatMap { it.filas } else tabla(e, d, listOf(x)).filas
            val antes = if (p.copa != null) campana(e, d, p.copa!!.edicion).grupos.flatMap { it.filas } else tabla(e, d).filas
            val m = movida(listOf(antes), listOf(filas), listOf(x)); if (p.copa == null || deTabla(p)) assertEquals(d, antes.sumOf { it.pj } + 2, filas.sumOf { it.pj }); println("ENJUEGO $d ${LocalDate.ofEpochDay(p.dia.toLong())} equipos ${antes.size}->${filas.size} pj ${antes.sumOf { it.pj }}->${filas.sumOf { it.pj }} parciales=${m.parciales.size} movio=${m.movio.size}") }
    }

    /** La primera fecha de un torneo corto no se suma a la tabla del anterior. */
    @Test fun torneoNuevo() {
        val p = e.partidos.filter { it.div == "COL" && !it.jugado }.minByOrNull(::comienzo); assumeTrue(p != null); val antes = tabla(e, "COL"); assumeTrue(p!!.dia - antes.hasta!! > 25)
        val t = tabla(e, "COL", de("COL", listOf(van(p, 1, 0)))); assertFalse(t.soloRegular); assertEquals(2, t.filas.sumOf { it.pj }); assertEquals(p.local, t.filas.first().clave)
        assertTrue(movida(listOf(antes.filas), listOf(t.filas), de("COL", listOf(van(p, 1, 0)))).movio.isEmpty())
    }

    @Test fun torneoDelPartido() {
        val l = e.jugadosClubes.filter { it.comp == "E0" }.map(e::partidoDe); assertTrue(enTabla(e, l.last())); assertFalse(enTabla(e, l.first())); assertTrue(enTabla(e, fecha(e, "E0", 1).single()))
        val c = e.jugadosClubes.filter { it.comp == "COL" }.map(e::partidoDe); assertTrue(enTabla(e, c.last())); assertFalse(enTabla(e, c.first()))
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class EnJuegoTest {
    @get:Rule val regla = createComposeRule()
    private val red = System.getenv("FUCHIBOL_RED") == "1"
    private val deVerdad = Vivos.fuente
    @Before fun sinFuente() { Vivos.fuente = "http://127.0.0.1:1" }
    @After fun limpiar() { Vivos.fuente = deVerdad; Vivos.ahora.value = emptyMap(); relojVivo = { System.currentTimeMillis() / 1000 } }

    private fun modelo(): Modelo {
        val m = Modelo(ApplicationProvider.getApplicationContext<App>()); val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        return m
    }
    private fun asentar() { repeat(6) { regla.waitForIdle(); Thread.sleep(200) }; regla.waitForIdle() }
    private fun foto(n: String) { if (red) repeat(10) { Thread.sleep(300); regla.waitForIdle() }; regla.onRoot().captureRoboImage("build/pantallas/$n.png") }
    private fun ver(m: Modelo, tema: Int = 1) { if (red) Escudos.activo = true; regla.setContent { Tema(tema) { Aplicacion(m) } }; asentar() }
    private fun jugando(ps: List<Partido>) { Vivos.ahora.value = ps.mapIndexed { i, p -> van(p, listOf(2, 0, 1, 3)[i % 4], listOf(1, 0, 2, 0)[i % 4], if (i == 3) "90'" else "${20 + 17 * i}'", if (i == 3) "post" else "in") }.toMap(); val t = comienzo(ps.first()) + 3600; relojVivo = { t } }
    private fun tab(t: String) { regla.onNode(hasText(t) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performScrollTo().performClick(); asentar() }

    private fun enElPartido(n: String, tema: Int = 1, completa: Boolean = false) {
        val m = modelo(); val e = m.repo.estado.value!!; val ps = fecha(e, "E0", 4); jugando(ps); m.tablaCompleta = completa; m.ir(Ruta.Partido(ps[0].cruce(e))); ver(m, tema); tab("Tabla")
        regla.onNodeWithText("Posiciones en vivo", substring = true).assertExists(); regla.onNodeWithContentDescription("Va 2-1 contra ${e.nombre(ps[0].visita)}", substring = true).assertExists()
        regla.onNodeWithContentDescription("Va 1-2 contra ${e.nombre(ps[0].local)}", substring = true).assertExists(); foto(n)
    }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1450dp-xhdpi") fun liga() = enElPartido("t1_partido")
    @Test fun ligaNoche() = enElPartido("t2_partido_noche", 2, true)
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun ligaChica() = enElPartido("t3_chica", 2, true)

    @Test fun competiciones() {
        val m = modelo(); val e = m.repo.estado.value!!; val ps = fecha(e, "E0", 4); jugando(ps); m.pestana = 2; ver(m); regla.onNodeWithText("Posiciones en vivo", substring = true).assertExists(); foto("t4_competiciones")
        // un gol cambia la tabla sin salir de la pantalla
        Vivos.ahora.value += van(ps[0], 5, 1); asentar(); regla.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Ver tabla completa"))).performScrollToNode(hasContentDescription("Va 5-1", substring = true))
        Vivos.ahora.value = emptyMap(); asentar(); regla.onNodeWithText("Posiciones en vivo", substring = true).assertDoesNotExist()
    }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1450dp-xhdpi") fun champions() { val m = modelo(); val e = m.repo.estado.value!!; val ps = fecha(e, "UCL", 4) { deTabla(it) }; jugando(ps); m.ir(Ruta.Partido(ps[0].cruce(e))); ver(m, 2); tab("Tabla"); regla.onNodeWithText("Posiciones en vivo", substring = true).assertExists(); foto("t5_ucl") }
    @Test fun sinGrupos() {
        val m = modelo(); val e = m.repo.estado.value!!; val ps = fecha(e, "FAC", 2); jugando(ps); m.ir(Ruta.Partido(ps[0].cruce(e))); ver(m); tab("Llaves"); regla.onAllNodesWithText("La probabilidad de pasar es la de antes", substring = true).onFirst().assertExists(); foto("t6_llaves")
        regla.onNodeWithText("Ver toda la competición").performScrollTo().performClick(); asentar(); assertEquals("FAC", m.liga); assertTrue(m.rutas.isEmpty()); assertEquals(2, m.pestana)
    }
    @Test fun betplay() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(e.partidos.last { it.jugado && it.div == "COL" }.cruce(e))); ver(m); tab("Tabla"); regla.onNodeWithText("fase regular", substring = true).assertExists(); foto("t7_betplay") }
    @Test fun sinTabla() { val m = modelo(); m.ir(Ruta.Partido(Cruce("Colombia", "Argentina", sede = 0))); ver(m); regla.onNodeWithText("Tabla").assertDoesNotExist() }

    /** Con internet: lo que se está jugando de verdad en este momento. */
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1450dp-xhdpi") fun deVerdad() {
        assumeTrue(red); Vivos.fuente = deVerdad; val m = modelo(); val app = ApplicationProvider.getApplicationContext<App>()
        kotlinx.coroutines.runBlocking { m.repo.actualizar(true); Vivos.refrescar(app); m.repo.incorporar() }; val e = m.repo.estado.value!!
        val l = (e.ligas.keys + e.torneos.keys).associateWith { parciales(e, it, Vivos.ahora.value, relojVivo()) }.filter { it.value.isNotEmpty() }
        for ((d, x) in l) println("VERDAD $d " + x.joinToString { "${it.partido.local} ${it.gl}-${it.gv} ${it.partido.visita} ${it.minuto}" })
        val (d, x) = l.maxByOrNull { (_, v) -> v.count { !it.terminado } } ?: return println("VERDAD nada en juego")
        println("VERDAD elegida $d"); m.ir(Ruta.Partido(x.first().partido.cruce(e))); ver(m); regla.onNode(hasText("Tabla") or hasText("Llaves")).performScrollTo().performClick(); asentar(); foto("t8_de_verdad")
    }
}
