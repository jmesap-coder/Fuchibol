package com.fuchibol.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.motor.signoDe
import com.fuchibol.app.ui.*
import com.fuchibol.app.vivo.Vivos
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private val estado by lazy { Estado.construir(::leerDato, Bajados()) }
private fun dia(t: String) = LocalDate.parse(t).toEpochDay().toInt()

/** Cada resultado de la ficha de un equipo abre su partido, con un pronóstico que no conocía el marcador. */
class PasadosDatosTest {
    private fun abrir(e: Estado, j: Jugado): Partido { val c = e.partidoDe(j).cruce(e); return e.buscar(c.partido!!) ?: e.pasado(c.local, c.visita, c.dia!!)!! }

    @Test fun cadaResultadoAbreSuPartido() {
        val e = estado; val desde = dia("2024-07-01"); var n = 0
        val equipos = listOf("ENG|Leeds", "ENG|Arsenal", "ESP|Real Madrid", "COL|Millonarios", "COL|Atletico Nacional", "BRA|Flamengo RJ", "ARG|Boca Juniors", "MEX|Club America", "SCO|Celtic", "SUI|Basel", "Colombia", "Argentina", "Spain", "Japan") + e.soloCopas.take(5)
        for (k in equipos) { val l = e.jugados(k).sortedBy { it.dia }.takeLast(25); assertTrue(k, l.isNotEmpty())
            for (j in l) { val p = abrir(e, j); n++
                assertEquals(listOf(j.comp, j.local, j.visita, j.gl, j.gv), listOf(p.div, p.local, p.visita, p.gl, p.gv)); assertTrue("$k ${j.dia} ${p.dia}", kotlin.math.abs(p.dia - j.dia) <= 3) } }
        println("PASADOS abiertos $n")
        // en las copas el modelo necesita un año de partidos antes de poder decir algo
        val sin = (equipos.filter { it !in e.soloCopas }).flatMap { k -> e.jugados(k).sortedBy { it.dia }.takeLast(25).filter { it.dia >= desde && it.comp !in e.torneos }.filter { e.registroDe(e.partidoDe(it)) == null }.map { "${it.comp} ${it.local}-${it.visita} ${LocalDate.ofEpochDay(it.dia.toLong())}" } }
        assertEquals(emptyList<String>(), sin)
    }

    @Test fun leeds() {
        val e = estado; val l = e.jugados("ENG|Leeds").sortedBy { it.dia }.takeLast(25).map { e.registroDe(e.partidoDe(it)) }
        for (g in l) println("LEEDS " + g?.let { "${LocalDate.ofEpochDay(it.partido.dia.toLong())} ${it.partido.div} ${it.partido.local}-${it.partido.visita} ${it.partido.gl}-${it.partido.gv} decía ${it.marcador.local}-${it.marcador.visita} ${pct3(it.p)} despues=${it.despues}" })
        assertTrue(l.all { it != null })
        // lo posterior al entrenamiento lo calcula el teléfono; lo anterior viene reconstruido y se avisa
        val cierre = e.ligas.getValue("E0").cierre!!; for (g in l.filterNotNull().filter { it.partido.copa == null }) assertEquals(g.partido.dia <= cierre, g.despues)
    }

    /** Las reconstrucciones no entran en el recuento de aciertos y cada una es coherente. */
    @Test fun reconstruidos() {
        val e = estado; assertTrue(e.registros.none { it.despues })
        var n = 0
        for (l in leerDato("previos.tsv").lineSequence().filter { it.isNotEmpty() }) { val c = l.split('\t'); val a = c[4].toInt(); val b = c[5].toInt(); val q = listOf(a, b, 1000 - a - b); val (x, y) = c[6].split('-').map { it.toInt() }
            assertTrue(l, q.all { it in 0..1000 }); assertEquals(l, q.indices.maxBy { q[it] }, signoDe(x, y)); n++ }
        assertTrue(n > 20000)
    }

    /** El pronóstico de un partido es el mismo sea cual sea su marcador. */
    @Test fun noConoceElResultado() {
        fun con(gl: Int, gv: Int) = Estado.construir({ n -> leerDato(n).let { if (n == "semilla/resultados.csv") it.replace("E0,29/12/2026,19:30,Hull,Leeds,0,5,", "E0,29/12/2026,19:30,Hull,Leeds,$gl,$gv,") else it } }, Bajados())
        fun de(e: Estado) = e.registroDe(e.partidos.single { it.div == "E0" && it.local == "ENG|Hull" && it.visita == "ENG|Leeds" })!!
        val a = de(estado); val b = de(con(3, 0)); assertEquals(3, b.partido.gl); assertArrayEquals(a.p, b.p, 0.0); assertEquals(a.marcador, b.marcador)
    }

    /** Una selección que juega después del entrenamiento también conserva lo que decía el modelo antes. */
    @Test fun seleccionNueva() {
        val cab = "date,home_team,away_team,home_score,away_score,tournament,city,country,neutral\n"
        fun e(g: String) = Estado.construir(::leerDato, Bajados(selecciones = cab + "2027-03-25,Colombia,Brazil,$g,Friendly,Bogotá,Colombia,FALSE\n"))
        val x = e("2,1"); val j = x.jugados("Colombia").last(); val g = x.registroDe(x.partidoDe(j))!!; assertFalse(g.despues); assertEquals(2, g.partido.gl)
        val y = e("0,4"); assertArrayEquals(g.p, y.registroDe(y.partidoDe(y.jugados("Colombia").last()))!!.p, 0.0)
        assertArrayEquals(estado.selecciones.predecir("Colombia", "Brazil", 1, "Friendly", dia("2027-03-25")).p, g.p, 1e-12)
    }

    @Test fun nombresDeSelecciones() {
        for ((a, b) in listOf("Turkey" to "Türkiye", "Bosnia and Herzegovina" to "Bosnia-Herzegovina", "Saint Lucia" to "St. Lucia", "DR Congo" to "Congo DR", "Curaçao" to "Curacao", "Colombia" to "Colombia")) assertTrue(a, Vivos.mismaSeleccion(a, b))
        assertFalse(Vivos.mismaSeleccion("Guinea", "Guinea-Bissau")); assertFalse(Vivos.mismaSeleccion("Ireland", "Northern Ireland"))
    }
}

/** El camino completo en pantalla. Con FUCHIBOL_RED=1 trae de la fuente el relato de los partidos. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class PasadosTest {
    @get:Rule val regla = createComposeRule()
    private val red = System.getenv("FUCHIBOL_RED") == "1"

    private fun abrir(clave: String, tema: Int = 1, antes: (Modelo) -> Unit = {}): Modelo {
        val m = Modelo(ApplicationProvider.getApplicationContext<App>()); val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        antes(m); m.ir(Ruta.Equipo(clave)); if (red) Escudos.activo = true
        regla.setContent { Tema(tema) { Aplicacion(m) } }; regla.waitForIdle(); return m
    }
    private fun foto(n: String) { if (red) repeat(8) { Thread.sleep(300); regla.waitForIdle() }; regla.onRoot().captureRoboImage("build/pantallas/$n.png") }
    private fun tocar(marcador: String, rival: String) {
        val fila = hasText(rival) and hasText(marcador) and hasClickAction()
        regla.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(fila); regla.onAllNodes(fila).onFirst().performScrollTo().performClick(); regla.waitForIdle()
    }

    @Test fun desdeLeeds() {
        val m = abrir("ENG|Leeds") { m -> val e = m.repo.estado.value!!; val p = e.partidos.single { it.div == "E0" && it.local == "ENG|Hull" && it.visita == "ENG|Leeds" }; m.repo.gustos.guardar(Pronostico(e.clave(p), p.div, p.local, p.visita, p.dia, 0, 2, 1, 1)) }
        regla.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Últimos 10")); foto("pa0_leeds")
        tocar("5-0", estado.nombre("ENG|Hull")); val c = (m.rutas.last() as Ruta.Partido).c; assertEquals("ENG|Hull" to "ENG|Leeds", c.local to c.visita)
        regla.onNodeWithText("Cómo le fue al pronóstico").assertExists(); regla.onNodeWithText("El modelo", substring = true).assertExists(); regla.onNodeWithText("Tú pusiste 0-2: acertaste el resultado, 1 punto.").assertExists()
        if (red) regla.waitUntil(40000) { regla.onAllNodesWithText("Lo más importante").fetchSemanticsNodes().isNotEmpty() }
        foto("pa1_hull_leeds")
        regla.onNodeWithText("Equipos").performScrollTo().performClick(); regla.waitForIdle(); regla.onNodeWithText("Antes de este partido").assertExists(); foto("pa2_equipos")
        regla.onNodeWithText("Pronóstico").performScrollTo().performClick(); regla.waitForIdle(); regla.onNodeWithText("Cómo le fue al pronóstico").assertExists(); foto("pa3_pronostico")
        m.volver(); regla.waitForIdle(); assertTrue(m.rutas.last() is Ruta.Equipo)
    }

    @Test fun anteriorAlEntrenamiento() {
        val m = abrir("ENG|Leeds", 2); tocar("1-0", estado.nombre("ENG|Brighton")); assertEquals(dia("2026-05-17"), (m.rutas.last() as Ruta.Partido).c.dia)
        regla.onNodeWithText("Este pronóstico se calculó después", substring = true).assertExists()
        if (red) regla.waitUntil(40000) { regla.onAllNodesWithText("Lo más importante").fetchSemanticsNodes().isNotEmpty() }
        foto("pa4_anterior_noche")
    }

    @Test fun copa() { abrir("ENG|Leeds"); tocar("3-6", estado.nombre("ENG|Chelsea")); regla.onNodeWithText("Carabao Cup", substring = true).assertExists(); regla.onNodeWithText("Cómo le fue al pronóstico").assertExists(); foto("pa5_copa") }

    @Test fun seleccion() {
        val m = abrir("Colombia"); val e = m.repo.estado.value!!; val j = e.jugados("Colombia").maxBy { it.dia }; val casa = j.local == "Colombia"
        tocar(if (casa) "${j.gl}-${j.gv}" else "${j.gv}-${j.gl}", e.nombre(if (casa) j.visita else j.local)); assertNull((m.rutas.last() as Ruta.Partido).c.div)
        regla.onNodeWithText("Cómo le fue al pronóstico").assertExists()
        if (red) regla.waitUntil(60000) { regla.onAllNodesWithText("Lo más importante").fetchSemanticsNodes().isNotEmpty() }
        foto("pa6_seleccion")
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.4f) fun pantallaChica() { abrir("ENG|Leeds"); tocar("5-0", estado.nombre("ENG|Hull")); foto("pa7_chica") }

    /** Partidos de antes de lo que la app sigue, encontrados en la fuente. */
    @Test fun enLaFuente() {
        assumeTrue(red); val c = ApplicationProvider.getApplicationContext<App>(); val e = estado; var bien = 0; var n = 0
        for (k in listOf("ENG|Leeds", "COL|Millonarios", "Colombia", "Turkey")) for (j in e.jugados(k).sortedBy { it.dia }.takeLast(25).filterIndexed { i, _ -> i % 6 == 0 }) {
            val p = e.partidoDe(j); n++; val f = kotlinx.coroutines.runBlocking { runCatching { Vivos.ficha(c, p) } }; val ok = f.getOrNull()?.vivo?.let { it.local.goles == p.gl && it.visita.goles == p.gv } == true; if (ok) bien++
            println("FUENTE ${p.div} ${p.local}-${p.visita} ${LocalDate.ofEpochDay(p.dia.toLong())} ${p.gl}-${p.gv} $ok jugadas=${f.getOrNull()?.jugadas?.size} ${f.exceptionOrNull() ?: ""}")
        }
        println("FUENTE $bien/$n"); assertTrue(bien >= n * .8)
    }
}
