package com.fuchibol.app

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

/**
 * UI-1: activación inicial (onboarding de 3 pasos), tarjeta de Inicio y manejo del permiso
 * de notificaciones. Usa el estado real de la app, como PantallasTest.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class UiCambiosTest {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()
    private val app: App get() = ApplicationProvider.getApplicationContext()

    private fun modelo(): Modelo = Modelo(app).also { m ->
        val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertNotNull("El estado no llegó a cargar", m.repo.estado.value)
    }

    private fun esperar(ms: Long = 8000, cond: () -> Boolean) {
        val fin = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertTrue("Tiempo de espera agotado", cond())
    }

    private fun montar(m: Modelo) {
        regla.setContent { Tema(1) { Aplicacion(m) } }
        regla.waitForIdle(); Thread.sleep(250); regla.waitForIdle()
    }

    /** Escribe en el buscador del paso 1 y elige el equipo con ese nombre exacto. */
    private fun buscarY(texto: String) {
        regla.onNodeWithContentDescription("Buscar").performTextReplacement(texto)
        regla.waitForIdle()
    }

    private fun irAPaso2() {
        buscarY("Arsenal")
        regla.onNodeWithContentDescription("Elegir Arsenal").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Avisos de tus equipos").assertExists()
    }

    /** Espera una solicitud nueva; si ya hubo una, exige que el objeto cambie (no la anterior). */
    private fun esperarSolicitud(anterior: ShadowActivity.PermissionsRequest? = null): ShadowActivity.PermissionsRequest {
        val fin = System.currentTimeMillis() + 8000
        var r = Shadows.shadowOf(regla.activity).lastRequestedPermission
        while ((r == null || r === anterior) && System.currentTimeMillis() < fin) {
            ShadowLooper.idleMainLooper(); Thread.sleep(20)
            r = Shadows.shadowOf(regla.activity).lastRequestedPermission
        }
        assertTrue("Debe lanzarse una solicitud de permiso nueva", r != null && r !== anterior)
        return r!!
    }

    /** Simula el resultado del diálogo del sistema, como lo entregaría Android a la Activity. */
    private fun entregarPermiso(concedido: Boolean, explica: Boolean, anterior: ShadowActivity.PermissionsRequest? = null) {
        val req = esperarSolicitud(anterior)
        Shadows.shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, explica)
        if (concedido) Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) else Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val resultado = if (concedido) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        regla.runOnUiThread { regla.activity.onRequestPermissionsResult(req.requestCode, req.requestedPermissions, intArrayOf(resultado)) }
        regla.waitForIdle()
        // Al cerrarse el diálogo, Android reanuda la Activity: es cuando la pantalla re-evalúa el permiso.
        regla.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        regla.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        regla.waitForIdle(); Thread.sleep(150); regla.waitForIdle()
    }

    /** La decisión de "denegado para siempre" no depende de Android: se prueba aparte. */
    @Test fun decisionDenegacionPermanente() {
        assertFalse("Concedido nunca es denegado", AvisoPermiso.decision(concedido = true, pedido = true, explica = false, pidePermiso = true))
        assertFalse("Antes de pedirlo no se sabe", AvisoPermiso.decision(concedido = false, pedido = false, explica = false, pidePermiso = true))
        assertFalse("Si el sistema aún explica, se puede reintentar", AvisoPermiso.decision(concedido = false, pedido = true, explica = true, pidePermiso = true))
        assertTrue("Pedido, sin permiso y sin explicación", AvisoPermiso.decision(concedido = false, pedido = true, explica = false, pidePermiso = true))
        assertFalse("Antes de Android 13 no hay permiso que pedir", AvisoPermiso.decision(concedido = false, pedido = true, explica = false, pidePermiso = false))
    }

    @Test fun autoOnboardingEnInstalacionLimpia() {
        val m = modelo()
        assertTrue(m.repo.gustos.favoritos.value.isEmpty())
        assertFalse(m.repo.gustos.onboardingVisto.value)
        m.abrirSiCorresponde()
        esperar { m.rutas.lastOrNull() == Ruta.Onboarding }
        assertEquals(listOf<Ruta>(Ruta.Onboarding), m.rutas.toList())
        assertFalse("No se marca visto hasta saltar o terminar", m.repo.gustos.onboardingVisto.value)
    }

    @Test fun autoOnboardingNoSeRepiteSiSeSalto() {
        val m = modelo()
        m.repo.gustos.marcarOnboardingVisto()
        m.abrirSiCorresponde()
        ShadowLooper.idleMainLooper(); Thread.sleep(150)
        assertTrue(m.rutas.isEmpty())
        assertTrue(Gustos(app).onboardingVisto.value)
    }

    @Test fun autoOnboardingNoApareceConFavoritos() {
        val m = modelo()
        m.repo.gustos.alternar("ENG|Arsenal")
        m.abrirSiCorresponde()
        esperar { m.repo.gustos.onboardingVisto.value }
        assertTrue(m.rutas.isEmpty())
    }

    @Test fun usuarioConFavoritosQueLosQuitaNoRecibeOnboardingAutomatico() {
        val m = modelo()
        m.repo.gustos.alternar("ENG|Arsenal")
        m.abrirSiCorresponde()
        esperar { m.repo.gustos.onboardingVisto.value }
        // Quita su único equipo: la tarjeta vuelve a Inicio, pero la activación no se abre sola.
        m.repo.gustos.alternar("ENG|Arsenal")
        val m2 = modelo()
        m2.abrirSiCorresponde()
        ShadowLooper.idleMainLooper(); Thread.sleep(150)
        assertTrue("Un usuario existente no debe recibir el onboarding automático", m2.rutas.isEmpty())
        assertTrue(m2.repo.gustos.favoritos.value.isEmpty())
        // El acceso manual desde la tarjeta sigue funcionando.
        m2.abrirOnboarding()
        assertEquals(listOf<Ruta>(Ruta.Onboarding), m2.rutas.toList())
    }

    @Test fun avisoDeNotificacionTienePrioridadSobreOnboarding() {
        val m = modelo(); val e = m.repo.estado.value!!
        val p = e.partidos.first { it.local == "ENG|Arsenal" || it.visita == "ENG|Arsenal" }
        m.abrirPartido("${p.local}>${p.visita}>${p.dia}")
        esperar { m.rutas.lastOrNull() is Ruta.Partido }
        m.abrirSiCorresponde()
        ShadowLooper.idleMainLooper(); Thread.sleep(150)
        assertTrue("El aviso no debe quedar tapado por la activación", m.rutas.none { it == Ruta.Onboarding })
        assertEquals(1, m.rutas.size)
        assertFalse("El onboarding sigue pendiente para otro inicio", m.repo.gustos.onboardingVisto.value)
        // Otro arranque (nuevo ViewModel, mismos datos): ahora sí se ofrece la activación.
        val m2 = modelo()
        m2.abrirSiCorresponde()
        esperar { m2.rutas.lastOrNull() == Ruta.Onboarding }
    }

    @Test fun usuarioExistenteQueEntraPorAvisoQuedaMarcadoYNoRecibeOnboarding() {
        val m = modelo(); val e = m.repo.estado.value!!
        m.repo.gustos.alternar("ENG|Arsenal")
        val p = e.partidos.first { it.local == "ENG|Arsenal" || it.visita == "ENG|Arsenal" }
        m.abrirPartido("${p.local}>${p.visita}>${p.dia}")
        esperar { m.rutas.lastOrNull() is Ruta.Partido }
        m.abrirSiCorresponde()
        esperar { m.repo.gustos.onboardingVisto.value }
        assertTrue(m.rutas.none { it == Ruta.Onboarding })
        // Ya quitó sus equipos: un arranque normal no le ofrece el onboarding automático.
        m.repo.gustos.alternar("ENG|Arsenal")
        val m2 = modelo()
        m2.abrirSiCorresponde()
        ShadowLooper.idleMainLooper(); Thread.sleep(150)
        assertTrue(m2.rutas.isEmpty())
    }

    @Test fun montarAplicacionNoAbreOnboardingSolo() {
        val m = modelo()
        montar(m)
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        regla.onNodeWithText("Elige tus equipos").assertDoesNotExist()
        assertTrue("Aplicacion no dispara el onboarding por sí sola", m.rutas.isEmpty())
    }

    @Test fun tarjetaSeOcultaConFavoritos() {
        val m = modelo(); m.repo.gustos.alternar("ENG|Arsenal")
        montar(m)
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertDoesNotExist()
        assertTrue(m.rutas.isEmpty())
    }

    @Test fun tarjetaAbreOnboarding() {
        val m = modelo(); montar(m)
        regla.onNodeWithText("Elegir equipos").performClick(); regla.waitForIdle()
        assertEquals(listOf<Ruta>(Ruta.Onboarding), m.rutas.toList())
        regla.onNodeWithText("Elige tus equipos").assertExists()
    }

    @Test fun elegirMasDeTresYContinuarAplicaFavoritos() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        regla.onNodeWithText("Elige tus equipos").assertExists()
        buscarY("Real Madrid"); regla.onNodeWithContentDescription("Elegir Real Madrid").performClick(); regla.waitForIdle()
        buscarY("Barcelona"); regla.onNodeWithContentDescription("Elegir Barcelona").performClick(); regla.waitForIdle()
        buscarY("Arsenal"); regla.onNodeWithContentDescription("Elegir Arsenal").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Elegidos (3)").assertExists()
        // El cuarto también entra: no hay tope. "Chelsea" tiene un único nodo con ese nombre.
        buscarY("Chelsea"); regla.onNodeWithContentDescription("Elegir Chelsea").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Elegidos (4)").assertExists()
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        assertEquals(setOf("ESP|Real Madrid", "ESP|Barcelona", "ENG|Arsenal", "ENG|Chelsea"), m.repo.gustos.favoritos.value)
        regla.onNodeWithText("Avisos de tus equipos").assertExists()
    }

    @Test fun clubesSePuedenMarcarDespuesDeVariasSelecciones() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        for (n in listOf("Colombia", "Argentina", "Brasil", "Francia", "Millonarios", "Real Madrid")) {
            regla.onNodeWithContentDescription("Elegir $n").performScrollTo().performClick(); regla.waitForIdle()
        }
        regla.onNodeWithText("Elegidos (6)").assertExists()
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        assertEquals(setOf("Colombia", "Argentina", "Brazil", "France", "COL|Millonarios", "ESP|Real Madrid"), m.repo.gustos.favoritos.value)
    }

    @Test fun conFavoritosPreviosSeVenTodosYSePuedenQuitar() {
        val previos = listOf("ENG|Arsenal", "ESP|Real Madrid", "ESP|Barcelona", "ENG|Chelsea", "Colombia")
        val m = modelo(); previos.forEach { m.repo.gustos.alternar(it) }; m.abrirOnboarding(); montar(m)
        regla.onNodeWithText("Elegidos (5)").assertExists()
        regla.onNodeWithContentDescription("Quitar Chelsea de tus equipos").performScrollTo().performClick(); regla.waitForIdle()
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        assertEquals(previos.toSet() - "ENG|Chelsea", m.repo.gustos.favoritos.value)
    }

    @Test fun quitarUnElegidoAntesDeContinuar() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        buscarY("Real Madrid"); regla.onNodeWithContentDescription("Elegir Real Madrid").performClick(); regla.waitForIdle()
        regla.onNodeWithContentDescription("Quitar Real Madrid de tus equipos").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Elegidos (1)").assertDoesNotExist()
        regla.onNodeWithText("Continuar").assertIsNotEnabled()
        assertTrue(m.repo.gustos.favoritos.value.isEmpty())
    }

    @Test fun saltarEnPaso1DejaLaTarjetaYNoSeReabreSolo() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        regla.onNodeWithText("Elige tus equipos").assertExists()
        regla.onNodeWithText("Saltar").performClick(); regla.waitForIdle()
        esperar { m.rutas.isEmpty() }
        assertTrue(m.repo.gustos.onboardingVisto.value)
        assertTrue(m.repo.gustos.favoritos.value.isEmpty())
        assertTrue(Gustos(app).onboardingVisto.value)
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        val m2 = modelo()
        m2.abrirSiCorresponde()
        ShadowLooper.idleMainLooper(); Thread.sleep(150)
        assertTrue(m2.rutas.isEmpty())
    }

    @Test fun saltarEnPaso2ConservaFavoritosYSale() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Saltar").performClick(); regla.waitForIdle()
        esperar { m.rutas.isEmpty() }
        assertTrue(m.repo.gustos.onboardingVisto.value)
        assertEquals(setOf("ENG|Arsenal"), m.repo.gustos.favoritos.value)
        assertFalse("Saltar antes de continuar no activa los avisos", m.repo.gustos.avisos.value)
    }

    @Test fun permisoConcedidoYNotificacionDePrueba() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val m = modelo(); m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Notificaciones activas").assertExists()
        regla.onNodeWithText("Pronóstico del día, unas horas antes del partido").assertExists()
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Prueba un aviso").assertExists()
        regla.onNodeWithText("Enviar aviso de prueba").performClick(); regla.waitForIdle(); Thread.sleep(200)
        regla.onNodeWithText("Aviso de prueba enviado. Revisa tu barra de notificaciones.").assertExists()
        val nm = app.getSystemService(NotificationManager::class.java)
        val n = Shadows.shadowOf(nm).getNotification(NotificacionPrueba.ETIQUETA, NotificacionPrueba.ID)
        assertNotNull("La notificación de prueba debe publicarse en su tag e id", n)
        assertEquals("Debe usar el canal de los partidos", App.CANAL, n.channelId)
        assertEquals("Prueba: así se verán los avisos de tus equipos", n.extras.getString("android.title"))
        assertTrue("El texto debe anunciar los cinco tipos de aviso", n.extras.getString("android.text").orEmpty().contains("pronóstico del día"))
        // No colisiona con los ids/tags de los avisos de partidos (FIJA=1, MARCADOR=2, CABEZA=3, tag partido/...).
        assertTrue(NotificacionPrueba.ID !in listOf(1, 2, 3, 7))
        assertFalse(NotificacionPrueba.ETIQUETA.startsWith("partido-"))
        regla.onNodeWithText("Listo").performClick(); regla.waitForIdle()
        esperar { m.rutas.isEmpty() }
        assertTrue(m.repo.gustos.onboardingVisto.value)
        assertTrue("Continuar en el paso 2 activa los avisos", m.repo.gustos.avisos.value)
        assertEquals(setOf("ENG|Arsenal"), m.repo.gustos.favoritos.value)
    }

    @Test fun permisoSePideUnaVezAlTocarYQuedaRegistrado() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Permitir avisos").performClick(); regla.waitForIdle()
        val pedido = Shadows.shadowOf(regla.activity).lastRequestedPermission
        assertNotNull("Debe lanzarse la solicitud del sistema", pedido)
        assertTrue(pedido!!.requestedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue("Queda registrado que ya se pidió", m.repo.gustos.permisoPedido)
        // No se pide otra vez solo: sigue habiendo una única solicitud.
        ShadowLooper.idleMainLooper(); Thread.sleep(150); regla.waitForIdle()
        val otra = Shadows.shadowOf(regla.activity).lastRequestedPermission
        assertEquals(pedido.requestCode, otra.requestCode)
    }

    @Test fun denegacionPermanenteAbreAjustesYSinBucle() {
        val m = modelo(); m.repo.gustos.permisoPedido = true; m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Notificaciones bloqueadas").assertExists()
        regla.onNodeWithText("Abrir ajustes del sistema").assertExists()
        regla.onNodeWithText("Permitir avisos").assertDoesNotExist()
        regla.onNodeWithText("Volver a intentar").assertDoesNotExist()
        regla.onNodeWithText("Abrir ajustes del sistema").performClick(); regla.waitForIdle()
        val i = Shadows.shadowOf(regla.activity).nextStartedActivity
        assertNotNull("Debe abrir los ajustes del sistema", i)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, i!!.action)
        assertEquals(app.packageName, i.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertNull("No se debe lanzar otra solicitud de permiso", Shadows.shadowOf(regla.activity).lastRequestedPermission)
    }

    @Test fun primeraDenegacionPermiteReintentarSoloSiSeToca() {
        Shadows.shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
        val m = modelo(); m.repo.gustos.permisoPedido = true; m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Volver a intentar").assertExists()
        regla.onNodeWithText("Abrir ajustes del sistema").assertDoesNotExist()
        regla.onNodeWithText("Volver a intentar").performClick(); regla.waitForIdle()
        val pedido = Shadows.shadowOf(regla.activity).lastRequestedPermission
        assertNotNull(pedido)
        assertTrue(pedido!!.requestedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS))
    }

    @Test fun primeraDenegacionSeVeYSoloSeReintentaAlTocar() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Permitir avisos").performClick(); regla.waitForIdle()
        entregarPermiso(concedido = false, explica = true)
        regla.onNodeWithText("No se concedió el permiso. Puedes intentarlo de nuevo o continuar sin avisos.").assertExists()
        regla.onNodeWithText("Volver a intentar").assertExists()
        regla.onNodeWithText("Notificaciones bloqueadas").assertDoesNotExist()
        assertFalse("Denegar no debe activar avisos", m.repo.gustos.avisos.value)
        val primera = Shadows.shadowOf(regla.activity).lastRequestedPermission
        Thread.sleep(250); regla.waitForIdle()
        assertSame("No debe volver a pedirlo solo", primera, Shadows.shadowOf(regla.activity).lastRequestedPermission)
        // Segunda denegación, ya sin explicación del sistema: permanente y con camino a ajustes.
        regla.onNodeWithText("Volver a intentar").performClick(); regla.waitForIdle()
        entregarPermiso(concedido = false, explica = false, anterior = primera)
        regla.onNodeWithText("Notificaciones bloqueadas").assertExists()
        regla.onNodeWithText("Volver a intentar").assertDoesNotExist()
        regla.onNodeWithText("Abrir ajustes del sistema").assertExists()
        regla.onNodeWithText("Continuar sin avisos").assertExists()
        assertFalse(m.repo.gustos.avisos.value)
    }

    @Test fun ajustesReflejaDenegacionYSinBucle() {
        val m = modelo(); m.ir(Ruta.Ajustes); montar(m)
        regla.onNodeWithText("Avisarme de mis partidos").performScrollTo().performClick(); regla.waitForIdle()
        entregarPermiso(concedido = false, explica = true)
        regla.onNodeWithText("No se concedió el permiso de notificaciones. Puedes intentarlo de nuevo; si el sistema ya no muestra el diálogo, actívalo en los ajustes del sistema.").assertExists()
        regla.onNodeWithText("Las notificaciones están bloqueadas para Fuchibol", substring = true).assertDoesNotExist()
        assertFalse("Denegar no debe activar avisos", m.repo.gustos.avisos.value)
        val primera = Shadows.shadowOf(regla.activity).lastRequestedPermission
        Thread.sleep(200); regla.waitForIdle()
        assertSame("No debe volver a pedirlo solo", primera, Shadows.shadowOf(regla.activity).lastRequestedPermission)
        // Segundo intento explícito: ya no hay diálogo posible y se ofrece abrir los ajustes.
        regla.onNodeWithText("Avisarme de mis partidos").performScrollTo().performClick(); regla.waitForIdle()
        entregarPermiso(concedido = false, explica = false, anterior = primera)
        regla.onNodeWithText("Las notificaciones están bloqueadas para Fuchibol. Actívalas en los ajustes del sistema; aquí no volveremos a pedírtelo.").assertExists()
        regla.onNodeWithText("Abrir ajustes del sistema").assertExists()
        val ultima = Shadows.shadowOf(regla.activity).lastRequestedPermission
        regla.onNodeWithText("Abrir ajustes del sistema").performScrollTo().performClick(); regla.waitForIdle()
        val ajustes = Shadows.shadowOf(regla.activity).nextStartedActivity
        assertNotNull(ajustes)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, ajustes!!.action)
        assertEquals(app.packageName, ajustes.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertSame("Abrir ajustes no debe relanzar la solicitud", ultima, Shadows.shadowOf(regla.activity).lastRequestedPermission)
        assertFalse(m.repo.gustos.avisos.value)
    }

    @Test fun ajustesReevaluaElPermisoAlVolverALaApp() {
        Shadows.shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
        val m = modelo(); m.repo.gustos.permisoPedido = true; m.ir(Ruta.Ajustes); montar(m)
        val aviso = "No se concedió el permiso de notificaciones. Puedes intentarlo de nuevo; si el sistema ya no muestra el diálogo, actívalo en los ajustes del sistema."
        regla.onNodeWithText(aviso).assertExists()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        regla.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        regla.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        regla.waitForIdle(); Thread.sleep(250); regla.waitForIdle()
        regla.onNodeWithText(aviso).assertDoesNotExist()
    }

    @Test fun tarjetaVuelveAlQuitarElUltimoFavoritoAunqueLaListaEstenDesplazada() {
        val m = modelo(); val e = m.repo.estado.value!!
        val hoy = LocalDate.now()
        val porDia = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) > hoy }.groupBy { it.fechaLocal(ZONA) }
        val dia = porDia.maxByOrNull { it.value.size }!!.key
        assertTrue("Se necesita un día con varios partidos para desplazar la lista", porDia.getValue(dia).size >= 2)
        m.dia = dia
        // Un favorito que no juega ese día: el destacado dice "Partido destacado" y la tarjeta no está.
        val enEseDia = porDia.getValue(dia).flatMap { listOf(it.local, it.visita) }.toSet()
        val favorito = e.partidos.flatMap { listOf(it.local, it.visita) }.first { it !in enEseDia }
        m.repo.gustos.alternar(favorito)
        montar(m)
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertDoesNotExist()
        // Baja la lista del día futuro para que la cabecera de la tarjeta quede fuera de la ventana.
        val columna = regla.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Partido destacado", substring = true)))
        columna.performScrollToIndex(2)
        regla.waitForIdle()
        // Quitar el último equipo deja la tarjeta otra vez arriba: debe subir la lista y verse.
        regla.runOnIdle { m.repo.gustos.alternar(favorito) }
        regla.waitForIdle(); Thread.sleep(350); regla.waitForIdle()
        assertTrue(m.repo.gustos.favoritos.value.isEmpty())
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertIsDisplayed()
    }

    @Test fun permisoSeReevaluaAlVolverALaApp() {
        val m = modelo(); m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onNodeWithText("Permitir avisos").assertExists()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        regla.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        regla.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        regla.waitForIdle(); Thread.sleep(250); regla.waitForIdle()
        regla.onNodeWithText("Notificaciones activas").assertExists()
        regla.onNodeWithText("Permitir avisos").assertDoesNotExist()
    }

    @Test fun notificacionDePruebaSinPermisoNoFalla() {
        // Permiso denegado (estado por defecto de Robolectric): no publica y no lanza.
        assertFalse(NotificacionPrueba.enviar(app))
        val nm = app.getSystemService(NotificationManager::class.java)
        assertNull(Shadows.shadowOf(nm).getNotification(NotificacionPrueba.ETIQUETA, NotificacionPrueba.ID))
        // Con permiso sí publica, en el canal existente.
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(NotificacionPrueba.enviar(app))
        val n = Shadows.shadowOf(nm).getNotification(NotificacionPrueba.ETIQUETA, NotificacionPrueba.ID)
        assertNotNull(n)
        assertEquals(App.CANAL, n!!.channelId)
    }

    @Test fun capturasUi1() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val m = modelo(); montar(m)
        regla.onRoot().captureRoboImage("build/pantallas/ui1_inicio_tarjeta.png")
        regla.onNodeWithText("Elegir equipos").performClick(); regla.waitForIdle()
        buscarY("Real Madrid"); regla.onNodeWithContentDescription("Elegir Real Madrid").performClick(); regla.waitForIdle()
        buscarY("Colombia"); regla.onNodeWithContentDescription("Elegir Colombia").performClick(); regla.waitForIdle()
        regla.onNodeWithContentDescription("Buscar").performTextClearance(); regla.waitForIdle()
        regla.waitForIdle(); Thread.sleep(150); regla.waitForIdle()
        regla.onRoot().captureRoboImage("build/pantallas/ui1_paso1.png")
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        regla.waitForIdle(); Thread.sleep(150); regla.waitForIdle()
        regla.onRoot().captureRoboImage("build/pantallas/ui1_paso2.png")
        regla.onNodeWithText("Continuar").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Enviar aviso de prueba").performClick(); regla.waitForIdle(); Thread.sleep(200)
        regla.waitForIdle()
        regla.onRoot().captureRoboImage("build/pantallas/ui1_paso3.png")
    }

    @Test fun capturasUi1Bloqueado() {
        val m = modelo(); m.repo.gustos.permisoPedido = true; m.abrirOnboarding(); montar(m)
        irAPaso2()
        regla.onRoot().captureRoboImage("build/pantallas/ui1_paso2_bloqueado.png")
    }
}
