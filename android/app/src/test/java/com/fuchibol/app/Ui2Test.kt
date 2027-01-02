package com.fuchibol.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.juego.cruce
import com.fuchibol.app.ui.*
import com.fuchibol.app.vivo.Vivos
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * UI-2: navegar por fecha (Hoy, tira, calendario), filtros del día (Todos / Mis equipos /
 * Con campana), "Próximo de mis equipos", salto a la fecha desde el detalle y persistencia
 * de la última fecha elegida explícitamente.
 *
 * Borrador de trabajo (fuera del repo hasta el GO del Lead). Los nombres de los helpers
 * puros son los acordados en el plan: RANGO_DIAS, enRangoCalendario, coincideFiltro,
 * filtrarPartidos, diaElegido, proximoDeMisEquipos, aMillisUtc, fechaDeMillisUtc.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class Ui2Test {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()
    private val app: App get() = ApplicationProvider.getApplicationContext()

    private fun modelo(): Modelo = Modelo(app).also { m ->
        val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertNotNull("El estado no llegó a cargar", m.repo.estado.value)
    }

    private fun montar(m: Modelo) {
        regla.setContent { Tema(1) { Aplicacion(m) } }
        regla.waitForIdle(); Thread.sleep(250); regla.waitForIdle()
    }

    private fun esperar(ms: Long = 8000, cond: () -> Boolean) {
        val fin = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertTrue("Tiempo de espera agotado", cond())
    }

    /** Un día futuro dentro del rango con al menos [minimo] partidos (el que más tenga). */
    private fun diaFuturo(m: Modelo, minimo: Int = 1): LocalDate {
        val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val dias = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
            .groupBy { it.fechaLocal(ZONA) }
        val buenos = dias.filterValues { it.size >= minimo }
        assertTrue("La semilla debe traer un día futuro con $minimo partidos", buenos.isNotEmpty())
        return buenos.maxByOrNull { it.value.size }!!.key
    }

    /** Día futuro con dos partidos de cuatro equipos con nombres distintos (para filtros sin ambigüedad). */
    private fun diaYDosPartidos(m: Modelo): Triple<LocalDate, Partido, Partido> {
        val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val porDia = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
            .groupBy { it.fechaLocal(ZONA) }
        for ((dia, ps) in porDia) for (a in ps) for (b in ps) if (a !== b) {
            val nombres = listOf(e.nombre(a.local), e.nombre(a.visita), e.nombre(b.local), e.nombre(b.visita))
            if (setOf(a.local, a.visita, b.local, b.visita).size == 4 && nombres.toSet().size == 4) return Triple(dia, a, b)
        }
        error("No hay dos partidos con nombres distintos en un día futuro")
    }

    // ---------- lógica pura ----------

    @Test fun conversionDeFechasDelCalendario() {
        val d = LocalDate.of(2026, 9, 19)
        assertEquals(d, fechaDeMillisUtc(d.aMillisUtc()))
        // Cualquier instante del día UTC sigue siendo el mismo día.
        assertEquals(d, fechaDeMillisUtc(d.aMillisUtc() + 86_399_999L))
        // Un milisegundo antes cae en el día anterior.
        assertEquals(d.minusDays(1), fechaDeMillisUtc(d.aMillisUtc() - 1))
        assertEquals(0L, LocalDate.ofEpochDay(0).aMillisUtc())
    }

    @Test fun rangoDelCalendario() {
        val hoy = LocalDate.of(2026, 12, 31)
        assertTrue(enRangoCalendario(hoy.minusDays(150), hoy))
        assertTrue(enRangoCalendario(hoy.plusDays(120), hoy))
        assertFalse(enRangoCalendario(hoy.minusDays(151), hoy))
        assertFalse(enRangoCalendario(hoy.plusDays(121), hoy))
        assertEquals(-150..120, RANGO_DIAS)
    }

    @Test fun diaElegidoRespetaFechaEnRangoAunqueNoTengaPartidos() {
        val hoy = LocalDate.of(2026, 12, 31)
        val dias = listOf(hoy.minusDays(2), hoy.plusDays(5))
        val sinPartidos = hoy.plusDays(1)
        // La fecha guardada en rango se respeta aunque ese día no tenga partidos: estado vacío, no fallback.
        assertEquals(sinPartidos, diaElegido(sinPartidos, dias, hoy))
        // Sin fecha guardada: primer día con partidos desde hoy; si no hay, el último.
        assertEquals(hoy.plusDays(5), diaElegido(null, dias, hoy))
        // Si todos los días con partidos quedaron antes de hoy, se muestra el último.
        assertEquals(hoy.minusDays(3), diaElegido(null, listOf(hoy.minusDays(3)), hoy))
        // Guardada fuera de rango: fallback actual.
        assertEquals(hoy.plusDays(5), diaElegido(hoy.minusDays(200), dias, hoy))
        assertEquals(hoy.plusDays(5), diaElegido(hoy.plusDays(200), dias, hoy))
        // En el borde exacto del rango se respeta.
        assertEquals(hoy.minusDays(150), diaElegido(hoy.minusDays(150), dias, hoy))
        assertEquals(hoy.plusDays(120), diaElegido(hoy.plusDays(120), dias, hoy))
    }

    @Test fun filtrosCoincidenConFavoritosYCampanasExplicitas() {
        val hoy = LocalDate.of(2027, 1, 10)
        fun p(local: String, visita: String) = Partido("T", hoy.toEpochDay().toInt(), null, local, visita)
        val sinFavorito = p("A", "B")
        val conFavorito = p("C", "D")
        val fav = setOf("C")
        val campanas = setOf(Vivos.campana("A", "B", hoy.toEpochDay().toInt()))
        assertTrue(coincideFiltro(sinFavorito, FiltroPartidos.TODOS, fav, campanas))
        assertFalse(coincideFiltro(sinFavorito, FiltroPartidos.MIOS, fav, campanas))
        // Campana explícita aunque el partido no sea de un equipo favorito.
        assertTrue(coincideFiltro(sinFavorito, FiltroPartidos.CAMPANA, fav, campanas))
        assertTrue(coincideFiltro(conFavorito, FiltroPartidos.MIOS, fav, campanas))
        assertFalse(coincideFiltro(conFavorito, FiltroPartidos.CAMPANA, fav, campanas))
        assertEquals(listOf(sinFavorito), filtrarPartidos(listOf(sinFavorito, conFavorito), FiltroPartidos.CAMPANA, fav, campanas))
        assertEquals(listOf(sinFavorito, conFavorito), filtrarPartidos(listOf(sinFavorito, conFavorito), FiltroPartidos.TODOS, fav, campanas))
    }

    @Test fun proximoDeMisEquipos() {
        val hoy = LocalDate.of(2027, 1, 10)
        fun p(dia: LocalDate, local: String, visita: String, gl: Int? = null, gv: Int? = null) =
            Partido("T", dia.toEpochDay().toInt(), null, local, visita, gl, gv)
        val partidos = listOf(
            p(hoy, "A", "B"),
            p(hoy.plusDays(1), "C", "D"),
            p(hoy.plusDays(5), "A", "E"),
            p(hoy.minusDays(1), "A", "F"),
            p(hoy.plusDays(121), "A", "G"),
            p(hoy, "H", "I", 1, 0),
            p(hoy.plusDays(2), "H", "J"),
        )
        assertEquals(hoy, proximoDeMisEquipos(partidos, setOf("A"), hoy))
        assertEquals(hoy.plusDays(2), proximoDeMisEquipos(partidos, setOf("H"), hoy))
        assertEquals(hoy.plusDays(1), proximoDeMisEquipos(partidos, setOf("D"), hoy))
        assertNull("Sin favoritos no hay próximo", proximoDeMisEquipos(partidos, emptySet(), hoy))
        assertNull("Solo partidos jugados", proximoDeMisEquipos(listOf(p(hoy, "X", "Y", 1, 0)), setOf("X"), hoy))
        assertNull("Fuera del rango visible", proximoDeMisEquipos(listOf(p(hoy.plusDays(121), "Z", "W")), setOf("Z"), hoy))
    }

    // ---------- persistencia ----------

    @Test fun elegirDiaSePersisteYElAutomaticoNo() {
        val m = modelo()
        val d = LocalDate.now().plusDays(9)
        m.elegirDia(d)
        assertEquals(d, Gustos(app).diaGuardado())
        assertEquals(d, modelo().dia)
        // Un Modelo nuevo sin elección explícita no inventa fecha guardada.
        app.getSharedPreferences("gustos", android.content.Context.MODE_PRIVATE).edit().remove("ultimoDia").commit()
        assertNull(modelo().dia)
        assertNull(Gustos(app).diaGuardado())
    }

    // ---------- UI ----------

    @Test fun hoyVuelveYSePersiste() {
        val m = modelo(); val hoy = LocalDate.now()
        m.dia = diaFuturo(m)
        montar(m)
        regla.onNodeWithContentDescription("Fecha seleccionada:", substring = true).assertExists()
        regla.onNodeWithContentDescription("Ir a hoy").performClick(); regla.waitForIdle()
        assertEquals(hoy, m.dia)
        assertEquals(hoy, Gustos(app).diaGuardado())
        assertEquals(hoy, modelo().dia)
    }

    @Test fun calendarioSeAbreYCancela() {
        val m = modelo(); val dia = diaFuturo(m); m.dia = dia
        montar(m)
        regla.onNodeWithContentDescription("Elegir fecha en el calendario").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Elige una fecha").assertExists()
        regla.onNodeWithText("Cancelar").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Elige una fecha").assertDoesNotExist()
        assertEquals(dia, m.dia)
    }

    @Test fun filtroMisEquiposMuestraSoloLosDelFavorito() {
        val m = modelo(); val e = m.repo.estado.value!!
        val (dia, a, b) = diaYDosPartidos(m); m.dia = dia; m.repo.gustos.alternar(a.local)
        montar(m)
        regla.onNodeWithText("Mis equipos").performScrollTo().performClick(); regla.waitForIdle()
        assertEquals(FiltroPartidos.MIOS, m.filtro)
        regla.onNodeWithText(e.nombre(a.local)).assertExists()
        regla.onNodeWithText(e.nombre(b.local)).assertDoesNotExist()
    }

    @Test fun filtroConCampanaMuestraUnaCampanaExplicitaAunqueNoSeaFavorito() {
        val m = modelo(); val e = m.repo.estado.value!!
        val (dia, a, b) = diaYDosPartidos(m); m.dia = dia
        assertTrue("El caso es sin favoritos", m.repo.gustos.favoritos.value.isEmpty())
        m.repo.gustos.alternarCampana(Vivos.campana(a.local, a.visita, a.dia))
        montar(m)
        regla.onNodeWithText("Con campana").performScrollTo().performClick(); regla.waitForIdle()
        assertEquals(FiltroPartidos.CAMPANA, m.filtro)
        regla.onNodeWithText(e.nombre(a.local)).assertExists()
        regla.onNodeWithText(e.nombre(b.local)).assertDoesNotExist()
    }

    @Test fun vacioDeFiltroNoEsSilenciosoYVerTodosVuelveALaLista() {
        val m = modelo(); val e = m.repo.estado.value!!
        val (dia, a, _) = diaYDosPartidos(m); m.dia = dia
        montar(m)
        // Sin favoritos: Mis equipos queda vacío y lo dice.
        regla.onNodeWithText("Mis equipos").performScrollTo().performClick(); regla.waitForIdle()
        regla.onNodeWithText("No hay partidos de tus equipos este día").assertExists()
        regla.onNodeWithText("Ver todos").performClick(); regla.waitForIdle()
        assertEquals(FiltroPartidos.TODOS, m.filtro)
        assertTrue(regla.estaEnLaLista(e.nombre(a.local)))
        // Sin campanas: Con campana queda vacío y lo dice.
        // Los filtros suben con la lista: se vuelve arriba antes de tocarlos.
        assertTrue(regla.estaEnLaLista("Con campana"))
        regla.onNodeWithText("Con campana").performScrollTo().performClick(); regla.waitForIdle()
        regla.onNodeWithText("No hay partidos con campana este día").assertExists()
        regla.onNodeWithText("Ver todos").performClick(); regla.waitForIdle()
        assertEquals(FiltroPartidos.TODOS, m.filtro)
    }

    @Test fun diaSinPartidosMuestraEstadoVacioConSalida() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val conPartidos = e.partidos.map { it.fechaLocal(ZONA) }.toSet()
        val sinPartidos = generateSequence(hoy.minusDays(150)) { it.plusDays(1) }.take(271).first { it !in conPartidos }
        m.dia = sinPartidos
        montar(m)
        regla.onNodeWithText("No hay partidos este día").assertExists()
        regla.onNodeWithContentDescription("Ir al próximo partido de mis equipos").assertDoesNotExist()
        regla.onNodeWithText("Ir a hoy").performClick(); regla.waitForIdle()
        assertEquals(hoy, m.dia)
        assertEquals(hoy, Gustos(app).diaGuardado())
    }

    @Test fun diaSinPartidosConFavoritoOfreceIrAlProximo() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val conPartidos = e.partidos.map { it.fechaLocal(ZONA) }.toSet()
        val sinPartidos = generateSequence(hoy.minusDays(150)) { it.plusDays(1) }.take(271).first { it !in conPartidos }
        val candidatos = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) >= hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
        val favorito = candidatos.first().local
        val esperado = candidatos.filter { it.local == favorito || it.visita == favorito }.map { it.fechaLocal(ZONA) }.minOrNull()!!
        m.dia = sinPartidos; m.repo.gustos.alternar(favorito)
        montar(m)
        regla.onNodeWithText("No hay partidos este día").assertExists()
        // El atajo de la cabecera y la acción del vacío conviven; se toca la del vacío (la última).
        assertEquals(1, regla.onAllNodesWithText("Próximo de mis equipos").fetchSemanticsNodes().size)
        // El atajo de la cabecera es visible sin desplazar la fila de chips.
        regla.onNodeWithContentDescription("Ir al próximo partido de mis equipos").assertIsDisplayed()
        regla.onAllNodesWithText("Próximo de mis equipos").onLast().performClick(); regla.waitForIdle()
        assertEquals(esperado, m.dia)
        assertEquals(FiltroPartidos.MIOS, m.filtro)
    }

    @Test fun proximoDeMisEquiposLlevaAlDiaYAjustaElFiltro() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val candidatos = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) >= hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
        // Un favorito cuyo próximo partido sea posterior a hoy, si existe.
        val favorito = candidatos.flatMap { listOf(it.local, it.visita) }.distinct().firstOrNull { t ->
            candidatos.filter { it.local == t || it.visita == t }.map { it.fechaLocal(ZONA) }.minOrNull()?.let { it > hoy } == true
        } ?: candidatos.first().local
        val esperado = candidatos.filter { it.local == favorito || it.visita == favorito }.map { it.fechaLocal(ZONA) }.minOrNull()!!
        val otroDia = candidatos.map { it.fechaLocal(ZONA) }.firstOrNull { it != esperado } ?: hoy.minusDays(1)
        m.dia = otroDia; m.repo.gustos.alternar(favorito)
        montar(m)
        regla.onNodeWithContentDescription("Ir al próximo partido de mis equipos").assertIsDisplayed().performClick(); regla.waitForIdle()
        assertEquals(esperado, m.dia)
        assertEquals(FiltroPartidos.MIOS, m.filtro)
        assertEquals(esperado, Gustos(app).diaGuardado())
        // El listado se recalcula en segundo plano; espera a que el partido del favorito esté compuesto.
        regla.waitUntil(5000) { regla.onAllNodesWithText(e.nombre(favorito)).fetchSemanticsNodes().isNotEmpty() }
        regla.onNodeWithText(e.nombre(favorito)).assertExists()
    }

    @Test fun saltoDesdeElDetalleReseteaFiltroYVuelveALaFecha() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val p = e.partidos.first { !it.jugado && it.fechaLocal(ZONA) >= hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
        m.filtro = FiltroPartidos.CAMPANA
        m.ir(Ruta.Partido(p.cruce(e)))
        montar(m)
        regla.onNodeWithContentDescription("Ver los partidos de esa fecha").performClick(); regla.waitForIdle()
        assertEquals(FiltroPartidos.TODOS, m.filtro)
        assertEquals(p.fechaLocal(ZONA), m.dia)
        assertEquals(0, m.pestana)
        assertTrue(m.rutas.isEmpty())
        regla.onNodeWithContentDescription("Fecha seleccionada:", substring = true).assertExists()
        // Ese partido puede quedar más abajo de lo que cabe en la pantalla: hay que bajar hasta él.
        regla.waitUntil(5000) { regla.onAllNodesWithContentDescription("Cargando los partidos").fetchSemanticsNodes().isEmpty() }
        regla.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(e.nombre(p.local)))
        regla.onNodeWithText(e.nombre(p.local)).assertExists()
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f)
    fun controlesAccesiblesEnPantallaChica() {
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = LocalDate.now()
        val candidatos = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
        val favorito = candidatos.first().local
        val esperado = candidatos.filter { it.local == favorito || it.visita == favorito }.map { it.fechaLocal(ZONA) }.minOrNull()!!
        m.dia = diaFuturo(m); m.repo.gustos.alternar(favorito)
        montar(m)
        regla.onNodeWithContentDescription("Ir a hoy").assertIsDisplayed().performClick(); regla.waitForIdle()
        assertEquals(hoy, m.dia)
        regla.onNodeWithContentDescription("Ir al próximo partido de mis equipos").assertIsDisplayed().performClick(); regla.waitForIdle()
        assertEquals(esperado, m.dia)
        assertEquals(FiltroPartidos.MIOS, m.filtro)
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f)
    fun capturaPantallaChica() {
        val m = modelo(); val (dia, a, _) = diaYDosPartidos(m); m.dia = dia; m.repo.gustos.alternar(a.local)
        montar(m)
        regla.onNodeWithContentDescription("Ir a hoy").assertIsDisplayed()
        regla.onNodeWithContentDescription("Ir al próximo partido de mis equipos").assertIsDisplayed()
        regla.onRoot().captureRoboImage("build/pantallas/ui2_chica.png")
    }

    @Test fun capturasUi2() {
        val m = modelo(); val e = m.repo.estado.value!!
        val (dia, a, _) = diaYDosPartidos(m); m.dia = dia; m.repo.gustos.alternar(a.local)
        montar(m)
        regla.onRoot().captureRoboImage("build/pantallas/ui2_inicio.png")
        regla.onNodeWithText("Mis equipos").performScrollTo().performClick(); regla.waitForIdle()
        regla.onRoot().captureRoboImage("build/pantallas/ui2_filtro_mios.png")
        regla.onNodeWithContentDescription("Elegir fecha en el calendario").performClick(); regla.waitForIdle()
        regla.onNode(isDialog()).captureRoboImage("build/pantallas/ui2_calendario.png")
    }
}
