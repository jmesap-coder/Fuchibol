package com.fuchibol.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Abre cada pantalla con los datos reales de la app y guarda cómo se ve en build/pantallas. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class PantallasTest {
    @get:Rule val regla = createComposeRule()
    private fun modelo() = Modelo(ApplicationProvider.getApplicationContext<App>()).also { m ->
        val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
    }

    private fun ver(nombre: String, vm: Modelo, tema: Int = 1, antes: () -> Unit = {}) {
        if (System.getenv("FUCHIBOL_RED") == "1") Escudos.activo = true // con internet, las capturas llevan los escudos de verdad
        regla.setContent { Tema(tema) { Aplicacion(vm) } }
        regla.waitForIdle(); Thread.sleep(1500); regla.waitForIdle(); antes(); regla.waitForIdle()
        if (Escudos.activo) repeat(15) { Thread.sleep(300); regla.waitForIdle() }
        regla.onRoot().captureRoboImage("build/pantallas/$nombre.png")
    }

    private fun proximo(e: Estado) = e.partidos.first { !it.jugado && it.dia > LocalDate.now().toEpochDay() && it.div == "E0" }

    @Test fun partidos() { val m = modelo(); ver("1_partidos", m) }
    @Test fun enVivo() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now().toEpochDay().toInt(); val l = e.partidos.filter { !it.jugado && it.dia >= hoy && it.div == "E0" }; val d = l.first().dia; m.dia = LocalDate.ofEpochDay(d.toLong())
        ver("1c_en_vivo", m) {
            com.fuchibol.app.vivo.Vivos.ahora.value = l.filter { it.dia == d }.take(5).mapIndexed { i, p ->
                fun b(n: Int) = com.fuchibol.app.vivo.Bando("$n", "", n, null)
                "${p.local}>${p.visita}" to com.fuchibol.app.vivo.EnVivo("$i", "700", p.inicio ?: (d * 86400L), if (i == 3) "post" else "in", listOf("STATUS_FIRST_HALF", "STATUS_HALFTIME", "STATUS_SECOND_HALF", "STATUS_FULL_TIME", "STATUS_SECOND_HALF")[i], listOf("23'", "45'", "90'+4'", "90'", "67'")[i], b(i % 3), b((i + 1) % 2), emptyList())
            }.toMap()
        }
    }
    /** Con internet: los escudos de verdad, bajados de la fuente. */
    private fun escudos(n: String, tema: Int, ir: (Modelo) -> Unit = {}) {
        org.junit.Assume.assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        Escudos.activo = true
        try { val m = modelo(); m.dia = LocalDate.of(2027, 1, 2); ir(m); ver(n, m, tema) { repeat(30) { regla.waitForIdle(); Thread.sleep(300) } } } finally { Escudos.activo = false }
    }
    @Test fun escudosReales() = escudos("e1_escudos", 1)
    @Test fun escudosRealesNoche() = escudos("e2_escudos_noche", 2)
    @Test fun escudosTabla() = escudos("e3_escudos_tabla", 1) { it.pestana = 2 }
    /** Un partido de verdad de la app con el relato y las estadísticas de uno real de la fuente. */
    private fun ficha(nombre: String, tema: Int = 1, enJuego: Boolean = false, texto: String? = null) {
        val m = modelo(); val e = m.repo.estado.value!!; val f = com.fuchibol.app.vivo.LectorFicha.leer(javaClass.getResource("/vivo/401940757.json")!!.readText())
        val p = e.partidos.last { it.jugado && it.div == "COL" }; m.ir(Ruta.Partido(p.cruce(e)))
        ver(nombre, m, tema) { com.fuchibol.app.vivo.Vivos.fichas.value = mapOf(com.fuchibol.app.vivo.Vivos.campana(p.local, p.visita, p.dia) to if (enJuego) f.copy(vivo = f.vivo.copy(estado = "in", detalle = "STATUS_SECOND_HALF"), jugadas = f.jugadas.dropLast(1), tanda = null) else f); if (texto != null) regla.onNodeWithText(texto).performClick() }
    }
    /** Con internet: dos pronósticos de partidos ya terminados se cierran solos al abrir la app. */
    @Test fun juegoSeCierra() {
        org.junit.Assume.assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        val m = modelo(); val e = m.repo.estado.value!!; m.pestana = 3; m.vistaTu = 0
        fun p(l: String, v: String) = e.partidos.single { it.div == "E0" && it.local == "ENG|$l" && it.visita == "ENG|$v" }
        for ((q, g) in listOf(p("Fulham", "Arsenal") to listOf(0, 2, 0, 1), p("Man United", "Sunderland") to listOf(3, 2, 2, 1))) { assertFalse(q.jugado); m.repo.gustos.guardar(Pronostico(e.clave(q), q.div, q.local, q.visita, q.dia, g[0], g[1], g[2], g[3])) }
        ver("j0_antes", m) { regla.onNodeWithText("Por definirse").assertExists(); regla.onRoot().captureRoboImage("build/pantallas/j0_antes.png")
            kotlinx.coroutines.runBlocking { m.repo.buscarFinales() }
            val fin = System.currentTimeMillis() + 60000; while (m.repo.estado.value === e && System.currentTimeMillis() < fin) { regla.waitForIdle(); Thread.sleep(200) } }
        assertNotSame(e, m.repo.estado.value); regla.onNodeWithText("Cerrados").assertExists(); regla.onNodeWithText("Por definirse").assertDoesNotExist()
        regla.onRoot().captureRoboImage("build/pantallas/j1_despues.png")
    }
    /** Con internet: alineaciones y cuotas de un partido ya jugado y de uno por jugar, traídas de la fuente. */
    private fun previa(n: String, tema: Int, texto: String?, p: (Estado) -> Partido) {
        org.junit.Assume.assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        val m = modelo(); m.ir(Ruta.Partido(p(m.repo.estado.value!!).cruce(m.repo.estado.value!!)))
        ver(n, m, tema) { regla.waitUntil(40000) { com.fuchibol.app.vivo.Vivos.fichas.value.isNotEmpty() }; if (texto != null) { regla.onNodeWithText(texto).performClick(); regla.waitForIdle(); regla.waitUntil(60000) { regla.onAllNodesWithText("Titular en", substring = true).fetchSemanticsNodes().isNotEmpty() || regla.onAllNodesWithText("Veces de titular", substring = true).fetchSemanticsNodes().isNotEmpty() } } }
    }
    private fun de(e: Estado, l: String, v: String) = e.partidos.last { it.div == "E0" && it.local == "ENG|$l" && it.visita == "ENG|$v" }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1500dp-xhdpi") fun alineacionesReales() = previa("o1_once", 2, "Alineaciones") { de(it, "Man United", "Sunderland") }
    @Test fun alineacionesAntes() = previa("o2_antes", 1, "Alineaciones") { de(it, "Leeds", "Everton") }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1100dp-xhdpi") fun cuotasAntes() = previa("o3_cuotas", 2, null) { de(it, "Leeds", "Everton") }
    @Test fun fichaResumen() = ficha("f1_resumen")
    @Test fun fichaEnJuegoNoche() = ficha("f2_en_juego", 2, true)
    @Test fun fichaEstadisticas() = ficha("f3_estadisticas", texto = "Estadísticas")
    @Test fun partidosNoche() { val m = modelo(); m.repo.gustos.alternar("ENG|Arsenal"); m.dia = LocalDate.of(2026, 9, 19); ver("1b_partidos_noche", m, 2) }
    @Test fun partido() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(proximo(e).cruce(e))); ver("2_partido", m) }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h2700dp-xhdpi") fun partidoEntero() { val m = modelo(); m.ir(Ruta.Partido(Cruce("COL|Millonarios", "COL|Atletico Nacional", "COL"))); ver("2b_partido_entero", m) }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h2300dp-xhdpi") fun seleccionesNoche() { val m = modelo(); m.ir(Ruta.Partido(Cruce("Colombia", "Argentina", sede = 0))); ver("2c_selecciones_noche", m, 2) }
    @Test fun predecirVacio() { val m = modelo(); m.pestana = 1; ver("3_predecir", m) }
    @Test fun predecirSelecciones() { val m = modelo(); m.pestana = 1; m.modoSeleccion = true; m.local = "Colombia"; m.visita = "Bosnia and Herzegovina"; ver("3b_predecir_sel", m) }
    @Test fun elegir() { val m = modelo(); m.pestana = 1; m.liga = "COL"; m.ir(Ruta.Elegir(0)); ver("4_elegir", m) }
    @Test fun tablas() { val m = modelo(); m.pestana = 2; ver("5_tablas", m) }
    @Test fun proyeccion() { val m = modelo(); m.pestana = 2; m.vista = 1; ver("5b_proyeccion", m) { Thread.sleep(4000) } }
    private fun copa(n: String, cod: String, vista: Int, tema: Int = 1, ed: Int? = null) { val m = modelo(); m.pestana = 2; m.liga = cod; m.vista = vista; if (ed != null) m.edicion = cod to ed; ver(n, m, tema) { Thread.sleep(2500) } }
    @Test fun champions() = copa("c1_ucl", "UCL", 0)
    @Test fun championsChances() = copa("c2_ucl_chances", "UCL", 1)
    @Test fun menuTablas() { val m = modelo(); m.pestana = 2; m.ir(Ruta.BuscarTabla); ver("t1_menu", m) }
    @Test fun menuPais() { val m = modelo(); m.pestana = 2; m.ir(Ruta.BuscarTabla); ver("t2_pais", m, 2) { val pais = hasText("Inglaterra") and hasStateDescription("Cerrado"); regla.onNode(hasScrollToNodeAction()).performScrollToNode(pais); regla.onNode(pais).performClick() } }
    @Test fun menuBuscar() {
        val m = modelo(); m.pestana = 2; m.ir(Ruta.BuscarTabla)
        ver("t3_buscar", m) { regla.onNodeWithContentDescription("Buscar").performTextInput("real madrid") }
        regla.onNodeWithText("Copa del Rey").performClick(); regla.waitForIdle(); assertEquals("CDR", m.liga); assertTrue(m.rutas.isEmpty())
    }
    @Test fun faCup() = copa("n1_facup", "FAC", 0)
    @Test fun copaDelRey() = copa("n2_rey", "CDR", 0, 2)
    @Test fun copaDeColombia() = copa("n3_colombia", "CCO", 0)
    @Test fun copaEscocia() = copa("n4_escocia", "SLC", 0)
    @Test fun copaFuerza() = copa("n5_fuerza", "CDR", 1)
    @Test fun partidoCopaNacional() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(e.partidos.first { !it.jugado && it.div == "CDR" && it.local[0] == 'x' }.cruce(e))); ver("n6_partido", m) }
    @Test fun diaCopaNacional() { val m = modelo(); val e = m.repo.estado.value!!; m.dia = e.partidos.first { !it.jugado && it.div == "CDR" }.fechaLocal(ZONA); ver("n7_dia", m) }
    @Test fun libertadores() = copa("c3_lib", "LIB", 0, ed = 2026)
    @Test fun libertadoresLlaves() = copa("c4_lib_llaves", "LIB", 1, 2, 2026)
    @Test fun libertadoresNueva() = copa("c5_lib27", "LIB", 0, ed = 2027)
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1450dp-xhdpi") fun betplay() = copa("c6_col", "COL", 0)
    @Test fun betplayAnual() = copa("c7_col_anual", "COL", 1)
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1450dp-xhdpi") fun premier() = copa("c8_premier", "E0", 0, 2)
    @Test fun mls() = copa("c9_mls", "USA", 0)
    @Test fun diaDeCopa() { val m = modelo(); m.dia = LocalDate.of(2027, 1, 20); ver("d1_dia_ucl", m) }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1900dp-xhdpi") fun partidoDeCopa() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(e.partidos.first { it.div == "UCL" && !it.jugado }.cruce(e))); ver("d2_partido_ucl", m) }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1900dp-xhdpi") fun copaConAltura() { val m = modelo(); val e = m.repo.estado.value!!; val alto = e.soloCopas.first { "Bolívar" in it || "Bolivar" in it }; m.ir(Ruta.Partido(Cruce(alto, "BRA|Flamengo RJ", "LIB", sede = 1))); ver("d8_altura", m) { regla.onAllNodesWithText("Altura", substring = true).onFirst().assertExists() } }
    @Test fun finalConPenales() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(e.partidos.last { it.div == "UCL" && it.copa!!.penales != null }.cruce(e))); ver("d3_penales", m) }
    @Test fun misMarcadoresVacio() { val m = modelo(); m.pestana = 3; m.vistaTu = 0; ver("8b_vacio", m, 2) }
    @Test fun predecirMixto() { val m = modelo(); m.pestana = 1; m.local = "BRA|Flamengo RJ"; m.visita = "ENG|Arsenal"; ver("d4_mixto", m) }
    @Test fun amistoso() { val m = modelo(); m.ir(Ruta.Partido(Cruce("BRA|Flamengo RJ", "ENG|Arsenal", com.fuchibol.app.motor.Torneo.AMISTOSO, sede = 0))); ver("d5_amistoso", m) }
    @Test fun clubDeCopas() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Equipo(e.soloCopas.first { "Olimpia" in it })); ver("d6_club", m) }
    @Test fun elegirDeCopas() { val m = modelo(); m.pestana = 1; m.ir(Ruta.Elegir(0)); ver("d7_elegir", m) { regla.onNodeWithText("Otros de copas").performClick(); Thread.sleep(500) } }
    @Test fun mundo() { val m = modelo(); m.pestana = 2; m.liga = "MUNDO"; ver("5c_mundo", m) }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1500dp-xhdpi") fun equipo() { val m = modelo(); m.ir(Ruta.Equipo("ESP|Real Madrid")); ver("6_equipo", m) }
    private fun torneo(n: String, cod: String, hoy: Boolean, tema: Int = 1, hacer: (Modelo) -> Unit = {}) {
        val m = modelo(); m.pestana = 1; m.vistaPron = 1; m.abrirTorneo(cod, hoy)
        ver(n, m, tema) { regla.waitUntil(20000) { m.sim != null }; hacer(m); regla.waitForIdle(); Thread.sleep(2500) }
    }
    private fun toca(t: String) { regla.onNodeWithText(t).performClick(); regla.waitForIdle() }
    /** Pone un marcador propio en la fecha que sigue, la juega y comprueba que se respetó. */
    @Test fun simularLiga() = torneo("s1_liga", "E0", true) { m ->
        val c = m.sim!!.let { s -> s.tablas.last().let { it.fechas[it.porJugar].first() } }; val e = m.repo.estado.value!!
        regla.onAllNodesWithText(e.nombre(c.local))[0].performClick(); regla.waitForIdle(); regla.onRoot().captureRoboImage("build/pantallas/s1_poner.png")
        regla.onNode(hasText("Guardar", substring = true)).performClick(); regla.waitForIdle()
        val r = m.sim!!.tablas.last().fechas.flatten().single { it.origen == Origen.TUYO }; toca("Jugar ${m.sim!!.turno}")
        val d = m.sim!!.tablas.last().fechas.flatten().single { it.local == r.local && it.visita == r.visita }; assertEquals(listOf(r.gl, r.gv, Origen.TUYO), listOf(d.gl, d.gv, d.origen))
    }
    @Test fun simularLigaTabla() = torneo("s2_tabla", "E0", true, 2) { toca("Tabla") }
    @Test fun simularCuadro() = torneo("s3_cuadro", "UCL", true, 2) { m -> repeat(3) { toca("Jugar ${m.sim!!.turno}") }; toca("Cuadro") }
    @Test fun simularTodo() = torneo("s4_campeon", MUNDIAL, false) { m -> toca("Jugar todo"); regla.waitUntil(20000) { m.sim?.campeon != null }; assertEquals(1, m.palmares[MUNDIAL]!!.size); regla.onNodeWithText("Simular de nuevo").assertExists() }
    @Test fun simularFavoritos() = torneo("s5_favoritos", "COL", false) { toca("Favoritos") }
    @Test fun simularPropio() = torneo("s6_propio", PROPIO, false) { m -> assertEquals(16, m.propios.size); toca("8 equipos"); assertEquals(8, m.propios.toSet().size) }
    @Test fun simularPropioFinal() = torneo("s7_propio_fin", PROPIO, false, 2) { m -> toca("Selecciones"); toca("Jugar todo"); regla.waitUntil(20000) { m.sim?.campeon != null } }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun simularChica() = torneo("s8_chica", "SP1", true, 2)
    @Test fun elegirTorneo() { val m = modelo(); m.pestana = 1; m.vistaPron = 1; m.ir(Ruta.ElegirTorneo); ver("s9_elegir", m) { Thread.sleep(3000) }; regla.onNodeWithContentDescription("Buscar").performTextInput("libertad"); regla.onNode(hasText("Libertadores", substring = true) and hasClickAction()).performClick(); regla.waitForIdle(); assertEquals("LIB", m.torneoSim); assertTrue(m.rutas.isEmpty()) }
    @Test fun juego() {
        val m = modelo(); val e = m.repo.estado.value!!; val g = m.repo.gustos
        for (p in e.partidos.filter { it.div == "E0" && it.jugado }.takeLast(4) + proximo(e)) g.guardar(Pronostico(e.clave(p), p.div, p.local, p.visita, p.dia, 2, 1, 1, 0))
        m.pestana = 3; m.vistaTu = 0; ver("8_juego", m)
    }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1500dp-xhdpi") fun aciertos() { val m = modelo(); m.pestana = 3; m.vistaTu = 1; ver("g1_aciertos", m, 2) { Thread.sleep(1500) } }
    @Test fun aciertosTuyos() {
        val m = modelo(); val e = m.repo.estado.value!!
        for (p in e.partidos.filter { it.div in setOf("E0", "SP1", "UCL") && it.jugado }.takeLast(12)) m.repo.gustos.guardar(Pronostico(e.clave(p), p.div, p.local, p.visita, p.dia, 2, 1, 1, 0))
        m.pestana = 3; m.vistaTu = 1; m.mios = true; m.todosLosMeses = true; ver("g2_aciertos_tuyos", m)
    }
    @Test fun jugar() { val m = modelo(); m.ir(Ruta.Jugar(Cruce("Colombia", "Brazil", sede = 1))); ver("9_jugar", m) }
    @Test fun jugarFinal() { val m = modelo(); m.ir(Ruta.Jugar(Cruce("COL|Millonarios", "COL|Atletico Nacional", "COL"))); ver("9b_final", m, 2) { toca("Ir al final") } }
    @Test fun jugarDesdeMinuto() { val m = modelo(); m.ir(Ruta.Jugar(Cruce("COL|Millonarios", "COL|Atletico Nacional", "COL"), Arranque(60, 1, 0, 1 to 2))); ver("9c_desde", m, 1) { toca("Ir al final") }; regla.onNodeWithText("Final fijado en 1-2").assertExists() }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun jugarChica() { val m = modelo(); m.ir(Ruta.Jugar(Cruce("COL|Millonarios", "COL|Atletico Nacional", "COL"))); ver("a_chica_jugar", m, 1) { toca("Ir al final") } }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun tablaChica() { val m = modelo(); m.pestana = 2; ver("a_chica_tabla", m, 2) }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun dueloChico() {
        val m = modelo(); val e = m.repo.estado.value!!
        for ((i, p) in e.partidos.filter { it.div == "E0" && it.jugado }.takeLast(12).withIndex()) m.repo.gustos.guardar(Pronostico(e.clave(p), p.div, p.local, p.visita, p.dia, i % 3, 1, 1, i % 2))
        m.pestana = 3; m.vistaTu = 0; ver("a_chica_duelo", m, 2)
    }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1300dp-xhdpi") fun predecirCondiciones() { val m = modelo(); m.pestana = 1; m.local = "COL|Millonarios"; m.visita = "COL|Atletico Nacional"; ver("3c_condiciones", m, 2) }

    /** El guion respeta el minuto y el marcador de partida, y el final si la persona lo fijó. */
    @Test fun guionCumple() {
        val p = predecir(modelo().repo.estado.value!!, Cruce("Colombia", "Brazil", sede = 1)); val r = kotlin.random.Random(3)
        repeat(300) {
            val g = guion(p, Arranque(60, 1, 0, 3 to 2), r); assertEquals(1 to 0, g.goles(60)); assertEquals(3 to 2, g.goles(90)); assertTrue(g.sucesos.all { it.minuto in 61..90 })
            val libre = guion(p, Arranque(), r); assertEquals(0 to 0, libre.goles(0)); for (m in 1..90) { val (a, b) = libre.goles(m - 1); val (c, d) = libre.goles(m); assertTrue(c >= a && d >= b) }
        }
        val n = 20000; val gana = (1..n).count { guion(p, Arranque(), r).goles(90).let { (a, b) -> a > b } }.toDouble() / n; assertEquals(p.p[0], gana, .015)
    }
    /** Lo que sube uno en la tabla lo bajan los demás, y las probabilidades del panorama son coherentes. */
    @Test fun panoramaCoherente() = torneo("s10_panorama", "COL", false) { m ->
        val s0 = m.sim!!; assertTrue(s0.movimientos(0).values.all { it == 0 }); val l = s0.panorama(200)
        assertEquals(1.0, l.sumOf { it.campeon }, 1e-9); assertEquals(8.0, l.sumOf { it.avanza!! }, 1e-9); assertTrue(l.all { it.campeon <= it.avanza!! + 1e-9 })
        repeat(4) { toca("Jugar ${m.sim!!.turno}") }; val v = m.sim!!.movimientos(0); assertEquals(0, v.values.sum()); assertTrue(v.values.any { it != 0 }); toca("Tabla")
    }
    @Test fun panoramaChampions() = torneo("s11_panorama_ucl", "UCL", true) { m -> val l = m.sim!!.panorama(100); assertEquals(24.0, l.sumOf { it.avanza!! }, 1e-9); assertEquals(1.0, l.sumOf { it.campeon }, 1e-9); toca("Favoritos") }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun predecirChica() { val m = modelo(); m.pestana = 1; m.local = "ENG|Man United"; m.visita = "ENG|Nott'm Forest"; ver("a_chica_predecir", m) }
    /** Al empezar, la simulación parte de la probabilidad del modelo; al terminar, del marcador. */
    @Test fun probabilidadEnMinuto() {
        val e = modelo().repo.estado.value!!; val p = predecir(e, Cruce("Colombia", "Brazil", sede = 1))
        for (k in 0..2) assertEquals(p.p[k], enMinuto(p, 0, 0, 0)[k], 1e-9)
        assertArrayEquals(doubleArrayOf(1.0, 0.0, 0.0), enMinuto(p, 90, 2, 1), 1e-9); assertArrayEquals(doubleArrayOf(0.0, 1.0, 0.0), enMinuto(p, 90, 1, 1), 1e-9)
        for (m in 0..90) assertEquals(1.0, enMinuto(p, m, 1, 0).sum(), 1e-9)
    }
    @Test fun tusEquipos() { val m = modelo(); for (k in listOf("COL|Millonarios", "ESP|Real Madrid", "Colombia")) m.repo.gustos.alternar(k); m.pestana = 3; m.vistaTu = 2; ver("u1_equipos", m) }
    @Test fun buscarEquipo() { val m = modelo(); m.ir(Ruta.Elegir(3)); ver("u2_buscar", m, 2) { regla.onNodeWithContentDescription("Buscar").performTextInput("colom") }; regla.onNodeWithContentDescription("Ver Colombia").performClick(); regla.waitForIdle(); assertEquals(Ruta.Equipo("Colombia"), m.rutas.last()) }
    @Test fun bienvenida() { val m = modelo(); m.abrirOnboarding(); ver("o4_bienvenida", m) { regla.onNodeWithContentDescription("Elegir Colombia").performClick() } }
    @Test fun calendario() { val m = modelo(); ver("o5_calendario", m) { regla.onNodeWithContentDescription("Elegir fecha en el calendario").performClick(); Thread.sleep(500) }; regla.onAllNodes(isRoot())[1].captureRoboImage("build/pantallas/o5_calendario.png") }
    /** Una fuente caída, otra que cambió de formato y una a medias: se ve en Ajustes, y en Partidos si es ESPN. */
    private fun conFallas(m: Modelo) {
        val t = System.currentTimeMillis(); val h = 3600_000L; m.repo.gustos.revisado = t - h; m.repo.gustos.version = VERSION
        m.repo.salud.value = mapOf(Sitio.FOOTBALL_DATA to Salud(t - 30 * h, t - h, 2, mapOf("a" to Paso.SIN_RESPUESTA, "b" to Paso.OMITIDO)), Sitio.ESPN to Salud(t - 5 * h, t - h, 1, mapOf("c" to Paso.SIN_RESPUESTA)),
            Sitio.OPENFOOTBALL to Salud(t - h, t - h, 9, emptyMap()), Sitio.DATAHUB to Salud(t - h, t - h, 5, mapOf("d" to Paso.SIN_RESPUESTA)), Sitio.SELECCIONES to Salud(t - 90 * h, t - h, 1, mapOf("e" to Paso.CAMBIO)))
    }
    @Test fun fuentesCaidasEnPartidos() { val m = modelo(); m.repo.gustos.alternar("COL|Millonarios"); conFallas(m); ver("1e_fuentes", m) { regla.onNodeWithText("ESPN no responde", substring = true).assertExists() } }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h2300dp-xhdpi") fun fuentesCaidasEnAjustes() { val m = modelo(); conFallas(m); m.ir(Ruta.Ajustes); ver("99b_fuentes", m) { regla.onNodeWithText("Cambió la forma de sus datos", substring = true).assertExists(); regla.onNodeWithText("Versión del 1 de enero de 2027.").assertExists() } }
    @Test @Config(sdk = [35], qualifiers = "w400dp-h1900dp-xhdpi") fun ajustes() { val m = modelo(); m.repo.gustos.alternar("COL|Millonarios"); m.repo.gustos.ponerAvisos(true); org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<App>()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(ApplicationProvider.getApplicationContext<App>())).setRequestPinAppWidgetSupported(true); m.ir(Ruta.Ajustes); ver("99_ajustes", m) { regla.onNodeWithText("Agregar tus partidos").assertExists(); regla.onNodeWithText("Widgets").assertExists(); regla.onNodeWithText("Mantén presionado", substring = true).assertExists() } }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.4f) fun pantallaChicaLetraGrande() { val m = modelo(); val e = m.repo.estado.value!!; m.ir(Ruta.Partido(proximo(e).cruce(e))); ver("a_chica", m) }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun listaChica() { ver("a_chica_lista", modelo()) }
}
