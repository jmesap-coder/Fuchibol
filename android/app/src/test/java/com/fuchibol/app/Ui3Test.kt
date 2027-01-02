package com.fuchibol.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

/**
 * UI-3: selector de equipos con Recientes, Favoritos, Todos, búsqueda global, sugerencia de la
 * liga del rival, liga como acceso secundario, recientes persistentes y P2 de homónimos.
 * Usa el estado real de la app, como el resto de pruebas de pantalla.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class Ui3Test {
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

    private fun asentar() { regla.waitForIdle(); Thread.sleep(200); regla.waitForIdle() }

    private fun buscar(texto: String) {
        regla.onNodeWithContentDescription("Buscar").performTextReplacement(texto)
        regla.waitForIdle()
    }

    private fun reabrir(m: Modelo, lado: Int) {
        m.ir(Ruta.Elegir(lado)); regla.waitForIdle(); Thread.sleep(250); regla.waitForIdle()
    }

    // ---------- persistencia y lógica ----------

    @Test fun recientesOrdenDedupeTopeYPersistencia() {
        val g = Gustos(app)
        for (k in listOf("A", "B", "C")) g.registrarReciente(k)
        assertEquals(listOf("C", "B", "A"), g.recientes.value)
        g.registrarReciente("B")
        assertEquals("El reciente ya conocido sube al principio sin duplicarse", listOf("B", "C", "A"), g.recientes.value)
        for (i in 1..12) g.registrarReciente("K$i")
        assertEquals("Tope de 10", 10, g.recientes.value.size)
        assertEquals("K12", g.recientes.value.first())
        assertEquals("Los últimos 10: K12..K3", (12 downTo 3).map { "K$it" }, g.recientes.value)
        // Se lee de SharedPreferences con una instancia nueva.
        assertEquals(g.recientes.value, Gustos(app).recientes.value)
    }

    @Test fun elegirRegistraRecienteEnTodosLosModosSinTocarFavoritos() {
        val m = modelo()
        m.elegir(0, "ESP|Real Madrid")
        assertEquals("ESP|Real Madrid", m.local)
        assertEquals("ESP|Real Madrid", m.repo.gustos.recientes.value.first())
        assertTrue(m.repo.gustos.favoritos.value.isEmpty())
        m.elegir(1, "ESP|Barcelona")
        assertEquals(listOf("ESP|Barcelona", "ESP|Real Madrid"), m.repo.gustos.recientes.value)
        // Favoritos: alternar y desalternar registra el equipo sin tocar el resto de listas.
        m.elegir(2, "ENG|Arsenal")
        assertTrue("ENG|Arsenal" in m.repo.gustos.favoritos.value)
        assertEquals("ENG|Arsenal", m.repo.gustos.recientes.value.first())
        m.elegir(2, "ENG|Arsenal")
        assertFalse("ENG|Arsenal" in m.repo.gustos.favoritos.value)
        assertTrue("ENG|Arsenal" in m.repo.gustos.recientes.value)
        // Torneo propio (lado >= 100).
        m.propios = listOf("ESP|Real Madrid", "ESP|Barcelona")
        m.elegir(100, "ENG|Arsenal")
        assertEquals("ENG|Arsenal", m.propios[0])
        assertEquals("ENG|Arsenal", m.repo.gustos.recientes.value.first())
        // Selección.
        m.elegir(0, "Colombia")
        assertEquals("Colombia", m.local)
        assertEquals("Colombia", m.repo.gustos.recientes.value.first())
        assertEquals(setOf("Colombia"), m.repo.gustos.recientes.value.take(1).toSet())
        assertTrue("Los recientes no alteran favoritos", "ENG|Arsenal" !in m.repo.gustos.favoritos.value)
    }

    @Test fun descripcionDeHomonimosConPais() {
        val e = modelo().repo.estado.value!!
        val claves = listOf("ENG|Liverpool", "x5492|Liverpool", "ESP|Real Madrid")
        val dup = nombresDuplicados(e, claves)
        assertEquals(setOf("Liverpool"), dup)
        assertEquals("Elegir Liverpool, Premier League · Inglaterra", descripcionEquipo(e, "ENG|Liverpool", dup))
        assertEquals("Elegir Liverpool, Uruguay", descripcionEquipo(e, "x5492|Liverpool", dup))
        assertEquals("Elegir Real Madrid", descripcionEquipo(e, "ESP|Real Madrid", dup))
        assertEquals("Quitar Liverpool, Uruguay", descripcionEquipo(e, "x5492|Liverpool", dup, "Quitar"))
        assertEquals("Agregar a favoritos Liverpool, Uruguay", descripcionEquipo(e, "x5492|Liverpool", dup, "Agregar a favoritos"))
        // Un nombre único no se alarga.
        assertEquals("Elegir Colombia", descripcionEquipo(e, "Colombia", dup))
    }

    @Test fun compatiblesSigueImpidiendoClubContraSeleccion() {
        val m = modelo()
        m.local = "ESP|Real Madrid"
        m.elegir(1, "Colombia")
        assertEquals("Colombia", m.visita)
        assertNull("Un club no puede enfrentar a una selección", m.local)
    }

    // ---------- selector: secciones y búsqueda ----------

    @Test fun seccionesPorDefectoConVaciosYFavoritoReactivo() {
        val m = modelo(); m.ir(Ruta.Elegir(0)); montar(m)
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Los equipos que elijas aparecerán aquí.").assertExists()
        regla.onNodeWithText("Favoritos").assertExists()
        regla.onNodeWithText("Marca equipos con la estrella para verlos primero.").assertExists()
        regla.onNodeWithText("Todos").assertExists()
        regla.onNodeWithText("Todas las ligas").assertExists()
        regla.onNodeWithText("Otros de copas").assertExists()
        // No hay rival: no hay sugerencia de liga.
        regla.onNodeWithText("Sugerencia:", substring = true).assertDoesNotExist()
        // Al marcar un favorito, la sección Favoritos se actualiza sola.
        regla.runOnIdle { m.repo.gustos.alternar("ESP|Real Madrid") }
        asentar()
        regla.onNodeWithText("Real Madrid").assertExists()
    }

    @Test fun busquedaGlobalDesdeElPrimerTextoYLimpiarVuelveASecciones() {
        val m = modelo(); m.ir(Ruta.Elegir(0)); montar(m)
        buscar("Flamengo")
        regla.onNodeWithText("Resultados").assertExists()
        // El nombre visible es "Flamengo"; el campo de búsqueda también contiene el texto, así que se busca la fila.
        regla.onNodeWithContentDescription("Elegir Flamengo").assertExists()
        regla.onNodeWithText("Todas las ligas").assertDoesNotExist()
        // Sin limpiar nada, la búsqueda ya era global (no se tocó ninguna liga).
        buscar("")
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Favoritos").assertExists()
        regla.onNodeWithText("Todos").assertExists()
        regla.onNodeWithText("Todas las ligas").assertExists()
        // Sin resultados.
        buscar("zzzz no existe")
        regla.onNodeWithText("Sin resultados").assertExists()
    }

    @Test fun elegirUnEquipoLoDejaEnRecientesAlReabrir() {
        val m = modelo(); m.ir(Ruta.Elegir(0)); montar(m)
        buscar("Real Madrid")
        regla.onNodeWithContentDescription("Elegir Real Madrid").performClick(); asentar()
        assertEquals("ESP|Real Madrid", m.local)
        assertEquals("ESP|Real Madrid", m.repo.gustos.recientes.value.first())
        assertTrue("Al elegir local se vuelve a la pantalla anterior", m.rutas.isEmpty())
        reabrir(m, 0)
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Real Madrid").assertExists()
        assertEquals("Recientes persiste en una lectura nueva", "ESP|Real Madrid", Gustos(app).recientes.value.first())
    }

    @Test fun elegirVisitanteYRecientesMantieneOrden() {
        val m = modelo(); m.ir(Ruta.Elegir(1)); montar(m)
        buscar("Real Madrid")
        regla.onNodeWithContentDescription("Elegir Real Madrid").performClick(); asentar()
        m.ir(Ruta.Elegir(1)); asentar()
        buscar("Barcelona")
        regla.onNodeWithContentDescription("Elegir Barcelona").performClick(); asentar()
        assertEquals(listOf("ESP|Barcelona", "ESP|Real Madrid"), m.repo.gustos.recientes.value)
        assertEquals("ESP|Barcelona", m.visita)
        reabrir(m, 1)
        // En Recientes, el más reciente va primero.
        val nodos = regla.onAllNodesWithText("Barcelona").fetchSemanticsNodes()
        assertTrue(nodos.isNotEmpty())
        regla.onNodeWithText("Recientes").assertExists()
    }

    // ---------- favoritos ----------

    @Test fun favoritosAlternaSinSalirDelSelector() {
        val m = modelo(); m.ir(Ruta.Elegir(2)); montar(m)
        regla.onNodeWithText("Tus equipos").assertExists()
        regla.onNodeWithText("Listo").assertExists()
        buscar("Arsenal")
        regla.onNodeWithContentDescription("Agregar a favoritos Arsenal").performClick(); asentar()
        assertTrue("ENG|Arsenal" in m.repo.gustos.favoritos.value)
        regla.onNodeWithContentDescription("Quitar de favoritos Arsenal").assertExists()
        regla.onNodeWithContentDescription("Quitar de favoritos Arsenal").performClick(); asentar()
        assertFalse("ENG|Arsenal" in m.repo.gustos.favoritos.value)
        regla.onNodeWithContentDescription("Agregar a favoritos Arsenal").assertExists()
        assertFalse("El modo favoritos no cierra el selector", m.rutas.isEmpty())
        assertEquals("ENG|Arsenal", m.repo.gustos.recientes.value.first())
    }

    @Test fun enTusEquiposTambienHaySelecciones() {
        val m = modelo(); m.ir(Ruta.Elegir(2)); montar(m)
        buscar("Colombia")
        regla.onNodeWithContentDescription("Agregar a favoritos Colombia").performClick(); asentar()
        assertTrue("Colombia" in m.repo.gustos.favoritos.value)
        regla.onNodeWithContentDescription("Quitar de favoritos Colombia").performClick(); asentar()
        assertFalse("Colombia" in m.repo.gustos.favoritos.value)
    }

    // ---------- sugerencia de la liga del rival ----------

    @Test fun sugerenciaDeLigaDelRivalParaVisitanteYParaLocal() {
        val m = modelo()
        m.local = "ESP|Real Madrid"; m.ir(Ruta.Elegir(1)); montar(m)
        regla.onNodeWithText("Sugerencia: La Liga · España").assertExists()
        regla.onNodeWithText("Barcelona").assertExists()
        // Local: ahora el rival es el visitante.
        regla.runOnIdle { m.volver(); m.visita = "ESP|Barcelona"; m.ir(Ruta.Elegir(0)) }; asentar()
        regla.onNodeWithText("Sugerencia: La Liga · España").assertExists()
        // "Real Madrid" queda más abajo en la lista de la liga: se desplaza hasta él.
        regla.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Real Madrid"))
        regla.onNodeWithText("Real Madrid").assertExists()
    }

    // ---------- liga como acceso secundario ----------

    @Test fun chipDeLigaFiltraYOtrosDeCopasSigueFuncionando() {
        val m = modelo(); val e = m.repo.estado.value!!
        m.ir(Ruta.Elegir(0)); montar(m)
        regla.onNodeWithText("La Liga").performScrollTo().performClick(); asentar()
        regla.onNode(hasText("La Liga · España") and isHeading()).assertExists()
        regla.onNodeWithText("Barcelona").assertExists()
        regla.onNodeWithText("Todas las ligas").performScrollTo().performClick(); asentar()
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Todos").assertExists()
        // Otros de copas = soloCopas; antes del cambio de UI-2/3 esta era la única vía de acceso.
        regla.onNodeWithText("Otros de copas").performScrollTo().performClick(); asentar()
        val copa = e.soloCopas.first()
        regla.onNodeWithText(e.nombre(copa)).assertExists()
        regla.onNodeWithText("Todas las ligas").performScrollTo().performClick(); asentar()
        regla.onNodeWithText("Recientes").assertExists()
    }

    // ---------- modos ----------

    @Test fun modoSeleccionesSoloOfreceSeleccionesYSinSugerenciaDeLiga() {
        val m = modelo(); m.modoSeleccion = true; m.ir(Ruta.Elegir(0)); montar(m)
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Favoritos").assertExists()
        regla.onNodeWithText("Todos").assertExists()
        regla.onNodeWithText("Todas las ligas").assertDoesNotExist()
        regla.onNodeWithText("Otros de copas").assertDoesNotExist()
        regla.onNodeWithText("Sugerencia:", substring = true).assertDoesNotExist()
        buscar("Colombia")
        regla.onNodeWithContentDescription("Elegir Colombia").performClick(); asentar()
        assertEquals("Colombia", m.local)
        assertTrue(m.rutas.isEmpty())
        // Un club no aparece en el catálogo de selecciones.
        reabrir(m, 0)
        buscar("Real Madrid")
        regla.onNodeWithText("Sin resultados").assertExists()
    }

    // ---------- recientes: tipo e inválidos ----------

    @Test fun recientesFiltraTipoYOmiteClavesInexistentes() {
        val m = modelo()
        m.repo.gustos.registrarReciente("XX|Fantasma")
        m.repo.gustos.registrarReciente("Colombia")
        m.repo.gustos.registrarReciente("ESP|Real Madrid")
        m.ir(Ruta.Elegir(0)); montar(m)
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Real Madrid").assertExists()
        regla.onNodeWithText("Fantasma").assertDoesNotExist()
        regla.onNodeWithText("Colombia").assertDoesNotExist()
    }

    // ---------- P2 homónimos en selector y onboarding ----------

    @Test fun homonimosEnElSelectorSeDistinguenPorPais() {
        val m = modelo(); m.ir(Ruta.Elegir(0)); montar(m)
        buscar("Liverpool")
        regla.onNodeWithContentDescription("Elegir Liverpool, Premier League · Inglaterra").assertExists()
        regla.onNodeWithContentDescription("Elegir Liverpool, Uruguay").assertExists()
    }

    @Test fun homonimosEnElOnboardingSeDistinguenPorPais() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        buscar("Liverpool")
        regla.onNodeWithContentDescription("Elegir Liverpool, Premier League · Inglaterra").assertExists()
        regla.onNodeWithContentDescription("Elegir Liverpool, Uruguay").assertExists()
        // Nombres únicos conservan su descripción corta.
        buscar("Real Madrid")
        regla.onNodeWithContentDescription("Elegir Real Madrid").assertExists()
    }

    // ---------- sugerencias de Predecir ----------

    @Test fun sugerenciasDePredecirRegistranAmbosEquipos() {
        val m = modelo(); val e = m.repo.estado.value!!
        m.pestana = 1; montar(m)
        val x = "COL|Millonarios"; val y = "COL|Atletico Nacional"
        regla.onNodeWithText(e.nombre(x)).performClick(); asentar()
        assertEquals(x, m.local)
        assertEquals(y, m.visita)
        val rec = m.repo.gustos.recientes.value
        assertTrue("El local elegido por sugerencia queda en Recientes", x in rec)
        assertTrue("El visitante elegido por sugerencia queda en Recientes", y in rec)
        assertEquals("El visitante se registra después del local", y, rec.first())
    }

    // ---------- capturas ----------

    @Test fun capturasUi3() {
        val m = modelo()
        m.repo.gustos.alternar("ESP|Real Madrid")
        m.repo.gustos.registrarReciente("ENG|Arsenal")
        m.repo.gustos.registrarReciente("COL|Millonarios")
        m.ir(Ruta.Elegir(0)); montar(m)
        regla.onRoot().captureRoboImage("build/pantallas/ui3_selector.png")
        m.volver(); m.local = "ESP|Real Madrid"; m.ir(Ruta.Elegir(1)); asentar()
        regla.onRoot().captureRoboImage("build/pantallas/ui3_sugerencia.png")
        buscar("Flamengo")
        regla.onRoot().captureRoboImage("build/pantallas/ui3_busqueda.png")
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f)
    fun capturaChica() {
        val m = modelo()
        m.repo.gustos.alternar("ESP|Real Madrid")
        m.repo.gustos.registrarReciente("ENG|Arsenal")
        m.ir(Ruta.Elegir(0)); montar(m)
        regla.onNodeWithText("Todas las ligas").assertIsDisplayed()
        regla.onNodeWithText("Recientes").assertExists()
        regla.onNodeWithText("Favoritos").assertExists()
        regla.onRoot().captureRoboImage("build/pantallas/ui3_chica.png")
    }
}
